package com.eventalpha.data.source;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** HTTP access for collectors, with time limits so one slow source cannot block the others. */
public final class SourceHttp {
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(25);
    public static final String DEFAULT_USER_AGENT = "EventAlpha/1.0";

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    private final long minIntervalMillis;
    private long lastRequestAt;

    public SourceHttp(long minIntervalMillis) {
        this.minIntervalMillis = minIntervalMillis;
    }

    String get(String url, String userAgent, String accept) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", userAgent)
                .header("Accept", accept)
                .GET(), url);
    }

    /** Reads at most maxBytes of the response; large filings carry their exhibits after the main document. */
    public String getUpTo(String url, String userAgent, int maxBytes) throws IOException, InterruptedException {
        pace();
        HttpResponse<InputStream> response = client.send(HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", userAgent)
                .timeout(REQUEST_TIMEOUT)
                .GET().build(), HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream body = response.body()) {
            if (response.statusCode() != 200) {
                throw new HttpStatusException(response.statusCode(), URI.create(url).getHost());
            }
            return new String(body.readNBytes(maxBytes), StandardCharsets.UTF_8);
        }
    }

    String send(HttpRequest.Builder request, String url) throws IOException, InterruptedException {
        pace();
        HttpResponse<String> response = client.send(request.timeout(REQUEST_TIMEOUT).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new HttpStatusException(response.statusCode(), URI.create(url).getHost());
        }
        return response.body();
    }

    private synchronized void pace() throws InterruptedException {
        long wait = lastRequestAt + minIntervalMillis - System.currentTimeMillis();
        if (wait > 0) {
            Thread.sleep(wait);
        }
        lastRequestAt = System.currentTimeMillis();
    }

    public static final class HttpStatusException extends IOException {
        private static final long serialVersionUID = 1L;

        private final int status;

        HttpStatusException(int status, String host) {
            super(host + " returned HTTP " + status);
            this.status = status;
        }

        public int status() {
            return status;
        }
    }
}
