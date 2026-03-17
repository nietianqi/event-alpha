package com.eventalpha;

import com.eventalpha.api.EventAlphaServer;

public class Application {
    public static void main(String[] args) throws Exception {
        int port = resolvePort(args);
        EventAlphaServer server = new EventAlphaServer(port);
        server.start();
        System.out.println("Event Alpha backend running on http://localhost:" + port);
    }

    private static int resolvePort(String[] args) {
        if (args != null && args.length > 0) {
            return Integer.parseInt(args[0]);
        }

        String envPort = System.getenv("EVENT_ALPHA_PORT");
        if (envPort != null && !envPort.isBlank()) {
            return Integer.parseInt(envPort);
        }
        return 8080;
    }
}
