package com.eventalpha.billing;

import com.eventalpha.config.AppConfig;
import java.util.List;

/**
 * Keeps sources without a commercial licence out of a paid service. SEC data is free to reuse; the terms of
 * TDnet's website and CNINFO do not allow it, so both need an explicit licence before real money is taken.
 */
public final class SourceLicences {
    public static final String DEFAULT_COLLECTORS = "sec,jpx,cninfo";

    private SourceLicences() {
    }

    public static List<String> unlicensed(AppConfig config) {
        List<String> licensed = config.list("EVENT_ALPHA_LICENSED_SOURCES", "");
        return config.list("EVENT_ALPHA_COLLECTORS", DEFAULT_COLLECTORS).stream()
                .filter(source -> !"sec".equals(source) && !licensed.contains(source)).toList();
    }

    /** Stops the start-up when real payments are on. Stripe's test keys take no money, so they are allowed. */
    public static void requireForPayments(AppConfig config) {
        String key = config.get("STRIPE_SECRET_KEY");
        List<String> unlicensed = unlicensed(config);
        if (key == null || key.matches("(sk|rk)_test.*") || unlicensed.isEmpty()) {
            return;
        }
        throw new IllegalStateException("已配置正式收款密钥，但这些数据源没有商业授权：" + String.join("、", unlicensed)
                + "。请设置 EVENT_ALPHA_COLLECTORS=sec；如果已经取得书面授权，再把它们写进 EVENT_ALPHA_LICENSED_SOURCES。");
    }
}
