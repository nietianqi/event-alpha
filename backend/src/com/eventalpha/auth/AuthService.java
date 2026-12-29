package com.eventalpha.auth;

import com.eventalpha.api.ServiceUnavailableException;
import com.eventalpha.api.TooManyRequestsException;
import com.eventalpha.api.UnauthorizedException;
import com.eventalpha.billing.Entitlement;
import com.eventalpha.data.Json;
import com.eventalpha.data.store.Hashes;
import com.eventalpha.data.store.JsonRecordStore;
import java.io.IOException;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Accounts and sign-in sessions, both kept on disk. Sessions are stored as hashes, so a leaked file does
 * not contain usable tokens. The plan is not stored here: it always comes from paid orders.
 */
public final class AuthService {
    static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]{1,64}@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+$");
    private static final Duration CODE_TTL = Duration.ofMinutes(10);
    private static final Duration SEND_COOLDOWN = Duration.ofSeconds(60);
    private static final Duration SESSION_TTL = Duration.ofDays(7);
    private static final Duration LOCK_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_CODE_ATTEMPTS = 5;
    private static final int MAX_LOGIN_FAILURES = 8;
    private static final int MAX_CODES_PER_CLIENT = 20;
    private static final int PBKDF2_ITERATIONS = 310_000;

    private final SecureRandom random = new SecureRandom();
    private final JsonRecordStore users;
    private final JsonRecordStore sessions;
    private final MailSender mailSender;
    private final boolean showCode;
    private final Clock clock;
    private final Function<String, Entitlement> entitlements;
    private final Map<String, PendingCode> codes = new HashMap<>();
    private final Map<String, Attempts> attempts = new HashMap<>();

    private static final class PendingCode {
        private final String codeHash;
        private final Instant sentAt;
        private int failures;

        private PendingCode(String codeHash, Instant sentAt) {
            this.codeHash = codeHash;
            this.sentAt = sentAt;
        }
    }

    private record Attempts(int count, Instant windowStart) {
    }

    /** @param mailSender null when no mail server is configured */
    public AuthService(Path storageDir, MailSender mailSender, boolean showCode, Clock clock,
                       Function<String, Entitlement> entitlements) {
        this.users = new JsonRecordStore(storageDir.resolve("users.db.json"), "id");
        this.sessions = new JsonRecordStore(storageDir.resolve("sessions.db.json"), "tokenHash");
        this.mailSender = mailSender;
        this.showCode = showCode;
        this.clock = clock;
        this.entitlements = entitlements;
        Instant now = clock.instant();
        sessions.remove(session -> expired(session, now));
    }

    public Map<String, Object> sendCode(String rawEmail, String client) {
        String email = requireEmail(rawEmail);
        if (mailSender == null && !showCode) {
            throw new ServiceUnavailableException("验证码邮件服务还没有配置，暂时不能注册");
        }
        Instant now = clock.instant();
        String code = String.format("%06d", random.nextInt(1_000_000));
        PendingCode pending = new PendingCode(Hashes.sha256(email + ":" + code), now);
        synchronized (this) {
            PendingCode current = codes.get(email);
            if (current != null && current.sentAt.plus(SEND_COOLDOWN).isAfter(now)) {
                long wait = Duration.between(now, current.sentAt.plus(SEND_COOLDOWN)).toSeconds();
                throw new TooManyRequestsException("请稍后再试，" + Math.max(1, wait) + " 秒后可重发");
            }
            if (countAttempt("code:" + client, now) > MAX_CODES_PER_CLIENT) {
                throw new TooManyRequestsException("获取验证码过于频繁，请 15 分钟后再试");
            }
            codes.values().removeIf(item -> item.sentAt.plus(CODE_TTL).isBefore(now));
            codes.put(email, pending);
        }
        if (mailSender != null) {
            try {
                mailSender.send(email, "Event Alpha 验证码",
                        "你的验证码是 " + code + "，10 分钟内有效。\n如果不是你本人操作，请忽略这封邮件。\n");
            } catch (IOException exception) {
                synchronized (this) {
                    codes.remove(email, pending);
                }
                System.err.println("[Auth] mail failed: " + exception.getMessage());
                throw new ServiceUnavailableException("验证码邮件发送失败，请稍后再试", exception);
            }
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("message", mailSender == null ? "调试模式：验证码没有发送邮件" : "验证码已发送");
        payload.put("email", email.charAt(0) + "***" + email.substring(email.indexOf('@')));
        payload.put("expiresInSec", CODE_TTL.toSeconds());
        payload.put("cooldownSec", SEND_COOLDOWN.toSeconds());
        if (showCode) {
            payload.put("previewCode", code);
        }
        return payload;
    }

    public synchronized Map<String, Object> register(String rawEmail, String rawCode, String password) {
        String email = requireEmail(rawEmail);
        if (password == null || password.length() < 8 || password.length() > 64) {
            throw new IllegalArgumentException("密码长度需在 8-64 位之间");
        }
        verifyCode(email, rawCode == null ? "" : rawCode.trim());
        if (findByEmail(email) != null) {
            throw new IllegalArgumentException("该邮箱已注册，请直接登录");
        }
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        String saltHex = HexFormat.of().formatHex(salt);
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", UUID.randomUUID().toString().replace("-", ""));
        user.put("email", email);
        user.put("nickname", email.substring(0, Math.min(24, email.indexOf('@'))));
        user.put("passwordSalt", saltHex);
        user.put("passwordIterations", PBKDF2_ITERATIONS);
        user.put("passwordHash", hashPassword(password, saltHex, PBKDF2_ITERATIONS));
        user.put("createdAt", clock.instant().toString());
        users.put(user);
        codes.remove(email);
        return startSession(user);
    }

    private void verifyCode(String email, String code) {
        PendingCode pending = codes.get(email);
        if (pending == null || pending.sentAt.plus(CODE_TTL).isBefore(clock.instant())) {
            throw new IllegalArgumentException("验证码已失效，请重新获取");
        }
        if (!constantTimeEquals(pending.codeHash, Hashes.sha256(email + ":" + code))) {
            pending.failures++;
            if (pending.failures >= MAX_CODE_ATTEMPTS) {
                codes.remove(email);
                throw new TooManyRequestsException("验证码错误次数过多，请重新获取");
            }
            throw new IllegalArgumentException("验证码错误");
        }
    }

    public Map<String, Object> login(String rawEmail, String password) {
        String email = requireEmail(rawEmail);
        String key = "login:" + email;
        Instant now = clock.instant();
        synchronized (this) {
            Attempts previous = attempts.get(key);
            if (previous != null && previous.count() >= MAX_LOGIN_FAILURES
                    && previous.windowStart().plus(LOCK_WINDOW).isAfter(now)) {
                throw new TooManyRequestsException("登录失败次数过多，请 15 分钟后再试");
            }
        }
        Map<String, Object> user = findByEmail(email);
        // Hash even when the account does not exist, so response time does not reveal which emails are registered.
        String salt = user == null ? "00" : Json.text(user.get("passwordSalt"));
        int iterations = user == null ? PBKDF2_ITERATIONS : Json.integer(user.get("passwordIterations"), PBKDF2_ITERATIONS);
        String actual = hashPassword(password == null ? "" : password, salt, iterations);
        if (user == null || !constantTimeEquals(actual, Json.text(user.get("passwordHash"), ""))) {
            synchronized (this) {
                countAttempt(key, now);
            }
            throw new UnauthorizedException("邮箱或密码错误");
        }
        synchronized (this) {
            attempts.remove(key);
        }
        return startSession(user);
    }

    private int countAttempt(String key, Instant now) {
        attempts.values().removeIf(item -> item.windowStart().plus(LOCK_WINDOW).isBefore(now));
        return attempts.merge(key, new Attempts(1, now),
                (old, fresh) -> new Attempts(old.count() + 1, old.windowStart())).count();
    }

    private Map<String, Object> startSession(Map<String, Object> user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = clock.instant();
        Map<String, Object> session = new LinkedHashMap<>();
        session.put("tokenHash", Hashes.sha256(token));
        session.put("userId", user.get("id"));
        session.put("createdAt", now.toString());
        session.put("expiresAt", now.plus(SESSION_TTL).toString());
        sessions.update(List.of(session), existing -> expired(existing, now));
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("token", token);
        payload.put("user", publicUser(user));
        return payload;
    }

    /** Returns the signed-in user's id, or null for a missing, unknown or expired token. */
    public String userIdForToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String hash = Hashes.sha256(token.trim());
        Instant now = clock.instant();
        return sessions.find(session -> hash.equals(session.get("tokenHash")) && !expired(session, now))
                .map(session -> String.valueOf(session.get("userId")))
                .orElse(null);
    }

    public Map<String, Object> user(String userId) {
        return publicUser(requireUser(userId));
    }

    public synchronized Map<String, Object> updateNickname(String userId, String rawNickname) {
        String nickname = Json.text(rawNickname);
        if (nickname == null || nickname.length() < 2 || nickname.length() > 24) {
            throw new IllegalArgumentException("昵称长度需在 2-24 个字符之间");
        }
        Map<String, Object> user = requireUser(userId);
        user.put("nickname", nickname);
        users.put(user);
        return publicUser(user);
    }

    public void logout(String token) {
        if (token != null && !token.isBlank()) {
            String hash = Hashes.sha256(token.trim());
            sessions.remove(session -> hash.equals(session.get("tokenHash")));
        }
    }

    private Map<String, Object> requireUser(String userId) {
        return users.find(user -> user.get("id").equals(userId))
                .orElseThrow(() -> new UnauthorizedException("未登录或登录已失效"));
    }

    private Map<String, Object> findByEmail(String email) {
        return users.find(user -> email.equals(user.get("email"))).orElse(null);
    }

    private Map<String, Object> publicUser(Map<String, Object> user) {
        String id = String.valueOf(user.get("id"));
        Entitlement entitlement = entitlements.apply(id);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("email", user.get("email"));
        payload.put("nickname", user.get("nickname"));
        payload.put("plan", entitlement.tier().code());
        payload.put("planExpiresAt", entitlement.expiresAt() == null ? null : entitlement.expiresAt().toString());
        payload.put("nextPlan", entitlement.nextTier().paid() ? entitlement.nextTier().code() : null);
        payload.put("nextPlanExpiresAt", entitlement.nextExpiresAt() == null ? null : entitlement.nextExpiresAt().toString());
        payload.put("createdAt", user.get("createdAt"));
        payload.put("capabilities", entitlement.tier().capabilities());
        return payload;
    }

    private static boolean expired(Map<String, Object> session, Instant now) {
        Instant expiresAt = Json.instant(session.get("expiresAt"));
        return expiresAt == null || !expiresAt.isAfter(now);
    }

    private static String requireEmail(String value) {
        String email = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 254 || !EMAIL_PATTERN.matcher(email).matches()) {
            throw new IllegalArgumentException("请输入有效邮箱");
        }
        return email;
    }

    private static String hashPassword(String password, String saltHex, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), HexFormat.of().parseHex(saltHex), iterations, 256);
            return HexFormat.of().formatHex(
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static boolean constantTimeEquals(String left, String right) {
        return MessageDigest.isEqual(left.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                right.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }
}
