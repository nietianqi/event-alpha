package com.eventalpha.auth;

import com.eventalpha.config.AppConfig;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/** Minimal SMTP client for plain-text mail: implicit TLS (465), STARTTLS (587), or no TLS for a local relay. */
public final class SmtpMailSender implements MailSender {
    private static final int TIMEOUT_MILLIS = 10_000;

    private final String host;
    private final int port;
    private final String user;
    private final String password;
    private final String from;
    private final String security;

    private SmtpMailSender(String host, int port, String user, String password, String from, String security) {
        this.host = host;
        this.port = port;
        this.user = user;
        this.password = password;
        this.from = from;
        this.security = security;
    }

    /** Returns null when no SMTP server is configured. */
    public static SmtpMailSender fromConfig(AppConfig config) {
        String host = config.get("EVENT_ALPHA_SMTP_HOST");
        if (host == null) {
            return null;
        }
        String security = config.get("EVENT_ALPHA_SMTP_SECURITY", "ssl").toLowerCase(Locale.ROOT);
        int defaultPort = switch (security) {
            case "ssl" -> 465;
            case "starttls" -> 587;
            case "none" -> 25;
            default -> throw new IllegalStateException("EVENT_ALPHA_SMTP_SECURITY must be ssl, starttls or none");
        };
        String user = config.get("EVENT_ALPHA_SMTP_USER");
        if ("none".equals(security) && user != null) {
            throw new IllegalStateException("SMTP login needs EVENT_ALPHA_SMTP_SECURITY=ssl or starttls");
        }
        String from = config.get("EVENT_ALPHA_SMTP_FROM", user);
        if (from == null || !AuthService.EMAIL_PATTERN.matcher(from).matches()) {
            throw new IllegalStateException("EVENT_ALPHA_SMTP_FROM must be a plain email address");
        }
        return new SmtpMailSender(host, config.integer("EVENT_ALPHA_SMTP_PORT", defaultPort, 1, 65535), user,
                config.get("EVENT_ALPHA_SMTP_PASSWORD", ""), from, security);
    }

    @Override
    public void send(String recipient, String subject, String body) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), TIMEOUT_MILLIS);
            socket.setSoTimeout(TIMEOUT_MILLIS);
            if ("ssl".equals(security)) {
                socket = secure(socket);
            }
            Connection connection = new Connection(socket);
            connection.expect(220);
            connection.command("EHLO event-alpha", 250);
            if ("starttls".equals(security)) {
                connection.command("STARTTLS", 220);
                socket = secure(socket);
                connection = new Connection(socket);
                connection.command("EHLO event-alpha", 250);
            }
            if (user != null) {
                connection.command("AUTH LOGIN", 334);
                connection.command(base64(user), 334);
                connection.command(base64(password), 235);
            }
            connection.command("MAIL FROM:<" + from + ">", 250);
            connection.command("RCPT TO:<" + recipient + ">", 250);
            connection.command("DATA", 354);
            connection.command(message(recipient, subject, body) + "\r\n.", 250);
            connection.write("QUIT");
        } finally {
            socket.close();
        }
    }

    private Socket secure(Socket plain) throws IOException {
        SSLSocket socket = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                .createSocket(plain, host, port, true);
        SSLParameters parameters = socket.getSSLParameters();
        parameters.setEndpointIdentificationAlgorithm("HTTPS");
        socket.setSSLParameters(parameters);
        socket.startHandshake();
        return socket;
    }

    /** The body is base64, so it cannot contain a line that ends the message early. */
    private String message(String recipient, String subject, String body) {
        return String.join("\r\n",
                "From: Event Alpha <" + from + ">",
                "To: <" + recipient + ">",
                "Subject: " + encodedHeader(subject),
                "Date: " + DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(ZoneOffset.UTC)),
                "Message-ID: <" + UUID.randomUUID() + from.substring(from.indexOf('@')) + ">",
                "MIME-Version: 1.0",
                "Content-Type: text/plain; charset=UTF-8",
                "Content-Transfer-Encoding: base64",
                "",
                Base64.getMimeEncoder().encodeToString(body.getBytes(StandardCharsets.UTF_8)));
    }

    /** Each encoded word may be at most 75 characters long, so longer subjects are folded. */
    private static String encodedHeader(String value) {
        StringBuilder output = new StringBuilder();
        StringBuilder chunk = new StringBuilder();
        for (int codePoint : value.replaceAll("\\p{Cntrl}", " ").codePoints().toArray()) {
            String next = Character.toString(codePoint);
            if ((chunk + next).getBytes(StandardCharsets.UTF_8).length > 42) {
                output.append("=?UTF-8?B?").append(base64(chunk.toString())).append("?=\r\n ");
                chunk.setLength(0);
            }
            chunk.append(next);
        }
        return output.append("=?UTF-8?B?").append(base64(chunk.toString())).append("?=").toString();
    }

    private static String base64(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static final class Connection {
        private final BufferedReader reader;
        private final OutputStream output;

        private Connection(Socket socket) throws IOException {
            this.reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            this.output = socket.getOutputStream();
        }

        private void command(String line, int expected) throws IOException {
            write(line);
            expect(expected);
        }

        private void write(String line) throws IOException {
            output.write((line + "\r\n").getBytes(StandardCharsets.UTF_8));
            output.flush();
        }

        private void expect(int expected) throws IOException {
            String line;
            do {
                line = reader.readLine();
                if (line == null) {
                    throw new IOException("SMTP server closed the connection");
                }
            } while (line.length() > 3 && line.charAt(3) == '-');
            if (!line.startsWith(String.valueOf(expected))) {
                throw new IOException("SMTP server answered: " + line);
            }
        }
    }
}
