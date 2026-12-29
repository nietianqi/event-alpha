package com.eventalpha.alerts;

import com.eventalpha.api.ForbiddenException;
import com.eventalpha.api.ServiceUnavailableException;
import com.eventalpha.auth.MailSender;
import com.eventalpha.billing.PlanTier;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.Json;
import com.eventalpha.data.PlatformService;
import com.eventalpha.data.store.JsonRecordStore;
import com.eventalpha.model.EventSignal;
import com.eventalpha.rules.RuleService;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Mails the triggers of users who asked for it: instantly on paid plans, once a day on every plan. Both are
 * off until the user turns them on. If the program stops between sending and saving, a mail can be repeated,
 * which is better than losing an alert.
 */
public final class EmailAlertService {
    /** Alerts wait this long for the mail server or the next day's limit; triggers are kept a day longer. */
    private static final Duration MAX_ALERT_AGE = RuleService.LOOKBACK.minusDays(1);
    private static final int MAX_ITEMS_PER_MAIL = 100;

    private final JsonRecordStore settings;
    private final DeliveryLog log;
    private final MailSender mail;
    private final RuleService rules;
    private final PlatformService platform;
    private final Function<String, PlanTier> tiers;
    private final Function<String, String> addresses;
    private final Clock clock;
    private final String siteUrl;
    private final int dailyLimit;
    private final int digestHour;
    private final ZoneId digestZone;

    /** @param mail null when no mail server is configured */
    public EmailAlertService(AppConfig config, MailSender mail, RuleService rules, PlatformService platform,
                             Function<String, PlanTier> tiers, Function<String, String> addresses, Clock clock) {
        this.settings = new JsonRecordStore(config.storageDir().resolve("email_settings.db.json"), "userId");
        this.log = new DeliveryLog(config.storageDir());
        this.mail = mail;
        this.rules = rules;
        this.platform = platform;
        this.tiers = tiers;
        this.addresses = addresses;
        this.clock = clock;
        this.siteUrl = config.get("EVENT_ALPHA_PUBLIC_URL", "http://localhost:5173").replaceAll("/+$", "");
        this.dailyLimit = config.integer("EVENT_ALPHA_EMAIL_DAILY_LIMIT", 50, 1, 1000);
        this.digestHour = config.integer("EVENT_ALPHA_DIGEST_HOUR", 8, 0, 23);
        this.digestZone = ZoneId.of(config.get("EVENT_ALPHA_DIGEST_ZONE", "Asia/Shanghai"));
    }

    public Map<String, Object> view(String userId) {
        Map<String, Object> record = settings.find(item -> userId.equals(item.get("userId"))).orElse(Map.of());
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("available", mail != null);
        output.put("instant", Json.bool(record.get("instant"), false));
        output.put("digest", Json.bool(record.get("digest"), false));
        output.put("instantAllowed", tiers.apply(userId).paid());
        output.put("digestTime", String.format("%02d:00（%s）", digestHour, digestZone.getId()));
        output.put("lastError", record.get("lastError"));
        return output;
    }

    public Map<String, Object> save(String userId, boolean instant, boolean digest) {
        if (mail == null && (instant || digest)) {
            throw new ServiceUnavailableException("发信邮箱还没有配置，暂时不能开启邮件");
        }
        if (instant && !tiers.apply(userId).paid()) {
            throw new ForbiddenException("即时邮件需要 Pro 或 Desk 套餐");
        }
        Instant now = clock.instant();
        update(userId, record -> {
            if (instant && !Json.bool(record.get("instant"), false)) {
                record.put("instantSince", now.toString());
            }
            if (digest && !Json.bool(record.get("digest"), false)) {
                record.put("lastDigestDate", now.atZone(digestZone).toLocalDate().toString());
            }
            record.put("instant", instant);
            record.put("digest", digest);
            record.put("lastError", null);
            record.put("failures", 0);
            record.put("nextAttemptAt", null);
            if (record.get("unsubscribeToken") == null) {
                byte[] bytes = new byte[24];
                new SecureRandom().nextBytes(bytes);
                record.put("unsubscribeToken", HexFormat.of().formatHex(bytes));
            }
        });
        return view(userId);
    }

    /** Works without signing in, because the link in a mail must be enough to stop further mail. */
    public void unsubscribe(String token) {
        Map<String, Object> record = settings.find(item -> token != null && token.equals(item.get("unsubscribeToken")))
                .orElseThrow(() -> new IllegalArgumentException("退订链接无效"));
        update(String.valueOf(record.get("userId")), item -> {
            item.put("instant", false);
            item.put("digest", false);
        });
    }

    private synchronized void update(String userId, Consumer<Map<String, Object>> change) {
        Map<String, Object> record = settings.find(item -> userId.equals(item.get("userId"))).orElseGet(LinkedHashMap::new);
        record.put("userId", userId);
        change.accept(record);
        settings.put(record);
    }

    /** Sends everything that is due. Called from one background thread. */
    public void deliverDue() {
        if (mail == null) {
            return;
        }
        for (Map<String, Object> record : settings.list(item -> true)) {
            Instant nextAttempt = Json.instant(record.get("nextAttemptAt"));
            if (nextAttempt != null && nextAttempt.isAfter(clock.instant())) {
                continue;
            }
            try {
                deliver(record);
            } catch (RuntimeException exception) {
                // One damaged account must not stop the others.
                System.err.println("[Mail] user " + record.get("userId") + ": " + exception);
            }
        }
    }

    private void deliver(Map<String, Object> record) {
        String userId = String.valueOf(record.get("userId"));
        PlanTier tier = tiers.apply(userId);
        Instant now = clock.instant();
        if (Json.bool(record.get("instant"), false) && tier.paid() && belowDailyLimit(record, now)) {
            Instant since = Json.instant(record.get("instantSince"));
            Instant oldest = now.minus(MAX_ALERT_AGE);
            List<Map<String, Object>> due = rules.unmailed(userId, tier, since.isAfter(oldest) ? since : oldest);
            if (!due.isEmpty()) {
                send(record, tier, due.subList(0, Math.min(MAX_ITEMS_PER_MAIL, due.size())), "instant", now);
                return;
            }
        }
        ZonedDateTime local = now.atZone(digestZone);
        String today = local.toLocalDate().toString();
        if (Json.bool(record.get("digest"), false) && local.getHour() >= digestHour && !today.equals(record.get("lastDigestDate"))) {
            List<Map<String, Object>> recent = rules.triggeredSince(userId, tier, now.minus(Duration.ofDays(1)));
            if (recent.isEmpty()) {
                update(userId, item -> item.put("lastDigestDate", today));
            } else {
                send(record, tier, recent, "digest", now);
            }
        }
    }

    private boolean belowDailyLimit(Map<String, Object> record, Instant now) {
        return !now.atZone(digestZone).toLocalDate().toString().equals(record.get("sentDate"))
                || Json.integer(record.get("sentCount"), 0) < dailyLimit;
    }

    private void send(Map<String, Object> record, PlanTier tier, List<Map<String, Object>> triggers, String type, Instant now) {
        String userId = String.valueOf(record.get("userId"));
        Map<String, Object> first = triggers.get(0);
        String subject = "digest".equals(type) ? "Event Alpha 每日汇总：" + triggers.size() + " 条提醒"
                : "Event Alpha：" + first.get("ticker") + " " + first.get("eventLabel")
                + (triggers.size() > 1 ? " 等 " + triggers.size() + " 条" : "");
        try {
            mail.send(addresses.apply(userId), subject, body(triggers, tier, String.valueOf(record.get("unsubscribeToken"))));
        } catch (IOException exception) {
            String error = exception.getMessage() == null ? "网络连接失败" : exception.getMessage();
            log.write(type, userId, triggers, clock.instant(), error);
            int failures = Json.integer(record.get("failures"), 0) + 1;
            update(userId, item -> {
                item.put("failures", failures);
                item.put("lastError", "最近一次邮件发送失败，稍后会自动重试");
                item.put("nextAttemptAt", now.plus(Duration.ofMinutes(Math.min(60, 1L << Math.min(failures, 6)))).toString());
            });
            return;
        }
        Instant sentAt = clock.instant();
        log.write(type, userId, triggers, sentAt, null);
        if ("instant".equals(type)) {
            rules.markMailed(userId, triggers.stream().map(item -> String.valueOf(item.get("id"))).toList(), sentAt);
        }
        String today = now.atZone(digestZone).toLocalDate().toString();
        update(userId, item -> {
            item.put("failures", 0);
            item.put("lastError", null);
            item.put("nextAttemptAt", null);
            if ("digest".equals(type)) {
                item.put("lastDigestDate", today);
            } else {
                item.put("sentCount", today.equals(item.get("sentDate")) ? Json.integer(item.get("sentCount"), 0) + 1 : 1);
                item.put("sentDate", today);
            }
        });
    }

    private String body(List<Map<String, Object>> triggers, PlanTier tier, String unsubscribeToken) {
        StringBuilder text = new StringBuilder();
        for (Map<String, Object> trigger : triggers) {
            String eventId = String.valueOf(trigger.get("eventId"));
            String official = platform.visibleEvent(eventId, tier).map(EventSignal::raw).map(raw -> raw.sourceUrl()).orElse("");
            text.append(trigger.get("ticker")).append(' ').append(trigger.get("companyName")).append('\n')
                    .append(trigger.get("title")).append('\n')
                    .append(content(trigger))
                    .append("触发原因：").append(String.join("；", Json.strings(trigger.get("reasons")))).append('\n')
                    .append("官方发布：").append(trigger.get("publishedAt")).append("（UTC）\n")
                    .append("详情：").append(siteUrl).append("/#/events?id=").append(eventId).append('\n')
                    .append("原文：").append(official).append("\n\n");
        }
        return text.append("公开披露信息的整理，不构成投资建议。一切以官方原文为准。\n")
                .append("停止接收邮件：").append(siteUrl).append("/#/unsubscribe?token=").append(unsubscribeToken).append('\n')
                .toString();
    }

    private static String content(Map<String, Object> trigger) {
        List<String> details = Json.strings(trigger.get("details"));
        return details.isEmpty() ? "类型：" + trigger.get("eventLabel") + "，优先级 " + trigger.get("score") + "\n"
                : "变化：" + trigger.get("eventLabel") + "\n" + String.join("\n", details) + "\n";
    }

    public Map<String, Object> latencyReport() throws IOException {
        return log.report(clock.instant().minus(Duration.ofDays(30)));
    }
}
