package com.eventalpha.api;

import com.eventalpha.data.PlatformService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;

public class EventAlphaServer {
    private final HttpServer httpServer;
    private final PlatformService platformService;

    public EventAlphaServer(int port) throws IOException {
        this.httpServer = HttpServer.create(new InetSocketAddress(port), 0);
        this.httpServer.setExecutor(Executors.newFixedThreadPool(8));
        this.platformService = new PlatformService();
        registerContexts();
    }

    public void start() {
        httpServer.start();
    }

    private void registerContexts() {
        httpServer.createContext("/", exchange -> withErrorHandling(exchange, this::handleIndex));
        httpServer.createContext("/api/health", exchange -> withErrorHandling(exchange, this::handleHealth));
        httpServer.createContext("/api/dashboard", exchange -> withErrorHandling(exchange, this::handleDashboard));
        httpServer.createContext("/api/events", exchange -> withErrorHandling(exchange, this::handleEvents));
        httpServer.createContext("/api/calendar", exchange -> withErrorHandling(exchange, this::handleCalendar));
        httpServer.createContext("/api/watchlist", exchange -> withErrorHandling(exchange, this::handleWatchlist));
        httpServer.createContext("/api/brief", exchange -> withErrorHandling(exchange, this::handleBrief));
        httpServer.createContext("/api/alerts", exchange -> withErrorHandling(exchange, this::handleAlerts));
        httpServer.createContext("/api/templates", exchange -> withErrorHandling(exchange, this::handleTemplates));
    }

    private void handleIndex(HttpExchange exchange) throws IOException {
        if (handleOptions(exchange)) {
            return;
        }
        enforceGet(exchange);
        if (!"/".equals(exchange.getRequestURI().getPath())) {
            sendJson(exchange, 404, errorBody("Not found", exchange.getRequestURI().getPath()));
            return;
        }
        sendJson(exchange, 200, Map.of(
                "name", "Event Alpha API",
                "status", "ok",
                "version", "mvp-1",
                "docs", List.of(
                        "/api/health",
                        "/api/dashboard",
                        "/api/events",
                        "/api/events/{id}",
                        "/api/calendar",
                        "/api/watchlist",
                        "/api/brief",
                        "/api/alerts",
                        "/api/templates",
                        "/api/events?limit=20&offset=0&sortBy=score&sortDir=desc"
                )
        ));
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        enforceGet(exchange);
        sendJson(exchange, 200, Map.of("status", "ok", "service", "event-alpha-backend"));
    }

    private void handleDashboard(HttpExchange exchange) throws IOException {
        enforceGet(exchange);
        sendJson(exchange, 200, platformService.getDashboard());
    }

    private void handleEvents(HttpExchange exchange) throws IOException {
        enforceGet(exchange);
        String path = exchange.getRequestURI().getPath();
        if ("/api/events".equals(path)) {
            sendJson(exchange, 200, platformService.getEvents(parseQuery(exchange.getRequestURI())));
            return;
        }

        if (path.startsWith("/api/events/")) {
            String eventId = path.substring("/api/events/".length());
            Optional<Map<String, Object>> event = platformService.getEventDetail(eventId);
            if (event.isPresent()) {
                sendJson(exchange, 200, event.get());
            } else {
                sendJson(exchange, 404, Map.of(
                        "message", "Event not found",
                        "eventId", eventId
                ));
            }
            return;
        }

        sendJson(exchange, 404, errorBody("Not found", path));
    }

    private void handleCalendar(HttpExchange exchange) throws IOException {
        enforceGet(exchange);
        sendJson(exchange, 200, platformService.getCalendar());
    }

    private void handleWatchlist(HttpExchange exchange) throws IOException {
        enforceGet(exchange);
        sendJson(exchange, 200, platformService.getWatchlist());
    }

    private void handleBrief(HttpExchange exchange) throws IOException {
        enforceGet(exchange);
        sendJson(exchange, 200, platformService.getBrief());
    }

    private void handleAlerts(HttpExchange exchange) throws IOException {
        enforceGet(exchange);
        sendJson(exchange, 200, platformService.getAlerts());
    }

    private void handleTemplates(HttpExchange exchange) throws IOException {
        enforceGet(exchange);
        sendJson(exchange, 200, platformService.getTemplates());
    }

    private void withErrorHandling(HttpExchange exchange, ExchangeHandler handler) throws IOException {
        try {
            if (handleOptions(exchange)) {
                return;
            }
            handler.handle(exchange);
        } catch (IllegalArgumentException exception) {
            sendJson(exchange, 400, errorBody(exception.getMessage(), exchange.getRequestURI().getPath()));
        } catch (MethodNotAllowedException exception) {
            sendJson(exchange, 405, errorBody(exception.getMessage(), exchange.getRequestURI().getPath()));
        } catch (Exception exception) {
            sendJson(exchange, 500, Map.of(
                    "message", "Unexpected server error",
                    "path", exchange.getRequestURI().getPath(),
                    "detail", exception.getMessage() == null ? "n/a" : exception.getMessage()
            ));
        } finally {
            exchange.close();
        }
    }

    private void sendJson(HttpExchange exchange, int statusCode, Map<String, Object> body) throws IOException {
        applyCors(exchange);
        byte[] responseBytes = JsonUtil.toJson(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(statusCode, responseBytes.length);
        try (OutputStream outputStream = exchange.getResponseBody()) {
            outputStream.write(responseBytes);
        }
    }

    private boolean handleOptions(HttpExchange exchange) throws IOException {
        if (!"OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
            return false;
        }
        applyCors(exchange);
        exchange.sendResponseHeaders(204, -1);
        return true;
    }

    private void enforceGet(HttpExchange exchange) {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            throw new MethodNotAllowedException("Only GET is supported in this MVP");
        }
    }

    private void applyCors(HttpExchange exchange) {
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
    }

    private Map<String, String> parseQuery(URI requestUri) {
        if (requestUri.getRawQuery() == null || requestUri.getRawQuery().isBlank()) {
            return Collections.emptyMap();
        }

        Map<String, String> query = new HashMap<>();
        String[] pairs = requestUri.getRawQuery().split("&");
        for (String pair : pairs) {
            String[] parts = pair.split("=", 2);
            String key = decode(parts[0]);
            String value = parts.length > 1 ? decode(parts[1]) : "";
            query.put(key, value);
        }
        return query;
    }

    private String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private Map<String, Object> errorBody(String message, String path) {
        return Map.of(
                "message", message == null ? "Bad request" : message,
                "path", path
        );
    }

    @FunctionalInterface
    private interface ExchangeHandler {
        void handle(HttpExchange exchange) throws IOException;
    }

    private static class MethodNotAllowedException extends RuntimeException {
        private MethodNotAllowedException(String message) {
            super(message);
        }
    }
}
