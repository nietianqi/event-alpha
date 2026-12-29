package com.eventalpha;

import com.eventalpha.api.EventAlphaServer;
import com.eventalpha.billing.SourceLicences;
import com.eventalpha.config.AppConfig;
import java.time.Clock;

public class Application {
    public static void main(String[] args) throws Exception {
        forcePipeLoopbackOverTcp();
        AppConfig config = AppConfig.load();
        int port = resolvePort(args, config);
        EventAlphaServer server = new EventAlphaServer(port, config, Clock.systemUTC());
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        server.start();
        System.out.println("Event Alpha backend running on http://localhost:" + port);
        if (config.get("EVENT_ALPHA_SEC_CONTACT") == null) {
            System.out.println("Note: EVENT_ALPHA_SEC_CONTACT is not set; SEC may refuse requests without a real contact.");
        }
        if (config.get("STRIPE_SECRET_KEY") != null && !SourceLicences.unlicensed(config).isEmpty()) {
            System.out.println("Warning: Stripe test mode with unlicensed sources " + SourceLicences.unlicensed(config)
                    + ". The server will refuse to start with a live Stripe key.");
        }
    }

    private static void forcePipeLoopbackOverTcp() {
        try {
            Class<?> pipeImplClass = Class.forName("sun.nio.ch.PipeImpl");
            java.lang.reflect.Field noUnixDomainSockets = pipeImplClass.getDeclaredField("noUnixDomainSockets");
            noUnixDomainSockets.setAccessible(true);
            noUnixDomainSockets.setBoolean(null, true);
        } catch (Throwable ignored) {
            // Best effort compatibility workaround for environments where UDS loopback is unavailable.
        }
    }

    private static int resolvePort(String[] args, AppConfig config) {
        return args != null && args.length > 0
                ? Integer.parseInt(args[0])
                : config.integer("EVENT_ALPHA_PORT", 8080, 1, 65535);
    }
}
