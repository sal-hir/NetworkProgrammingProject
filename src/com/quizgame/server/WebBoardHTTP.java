package com.quizgame.server;

import com.quizgame.common.Protocol;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * [Concept 5] Built-in HTTP/1.1 Live Leaderboard Server using com.sun.net.httpserver.HttpServer.
 */
public class WebBoardHTTP {

    private final GameState gameState;
    private HttpServer server;
    private ExecutorService executor;

    public WebBoardHTTP(GameState gameState) {
        this.gameState = gameState;
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(Protocol.HTTP_WEB_PORT), 0);
        server.createContext("/", this::handleDashboardHtml);
        server.createContext("/api/scores", this::handleScoresJson);
        executor = Executors.newCachedThreadPool();
        server.setExecutor(executor);
        server.start();
        System.out.println("[HTTP WebBoard] Live leaderboard available at http://localhost:" + Protocol.HTTP_WEB_PORT);
    }

    private void handleDashboardHtml(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendResponse(exchange, 405, "text/plain; charset=UTF-8", "Method Not Allowed");
            return;
        }

        List<GameState.PlayerSession> players = gameState.getSortedPlayers();
        String phase = gameState.getPhase().name();
        int round = gameState.getCurrentRoundNumber();
        int totalRounds = gameState.getTotalRounds();
        int timeLeft = gameState.getPhase() == GameState.Phase.IN_PROGRESS
                ? (gameState.isBetweenRounds() ? 0 : gameState.getSecondsRemaining())
                : 0;

        StringBuilder rows = new StringBuilder();
        if (players.isEmpty()) {
            rows.append("<tr><td colspan=\"4\" style=\"text-align:center;color:#64748b;\">No players connected yet</td></tr>");
        } else {
            for (int i = 0; i < players.size(); i++) {
                GameState.PlayerSession p = players.get(i);
                String statusBadge = p.answeredCurrentRound ? "Answered" : "Waiting";
                rows.append("<tr>")
                        .append("<td>#").append(i + 1).append("</td>")
                        .append("<td><strong>").append(escapeHtml(p.name)).append("</strong></td>")
                        .append("<td>").append(p.score.get()).append("</td>")
                        .append("<td>").append(statusBadge).append("</td>")
                        .append("</tr>");
            }
        }

        String html = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8">
                  <meta http-equiv="refresh" content="2">
                  <meta name="viewport" content="width=device-width, initial-scale=1.0">
                  <title>Java Network Quiz - Live Scoreboard</title>
                  <style>
                    body { font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif; background: #0f172a; color: #e2e8f0; margin: 0; padding: 32px; }
                    .container { max-width: 760px; margin: 0 auto; background: #1e293b; border-radius: 12px; padding: 24px 28px; box-shadow: 0 10px 30px rgba(0,0,0,0.35); }
                    h1 { margin-top: 0; color: #38bdf8; font-size: 1.75rem; }
                    .stats { display: flex; gap: 16px; flex-wrap: wrap; margin-bottom: 20px; }
                    .stat-card { background: #0f172a; padding: 12px 16px; border-radius: 8px; flex: 1; min-width: 140px; }
                    .stat-label { font-size: 0.75rem; text-transform: uppercase; color: #94a3b8; letter-spacing: 0.05em; }
                    .stat-value { font-size: 1.25rem; font-weight: 700; margin-top: 4px; color: #f8fafc; }
                    table { width: 100%; border-collapse: collapse; background: #0f172a; border-radius: 8px; overflow: hidden; }
                    th, td { padding: 12px 14px; text-align: left; border-bottom: 1px solid #1e293b; }
                    th { background: #334155; color: #f1f5f9; font-weight: 600; }
                    tr:last-child td { border-bottom: none; }
                    .footer { margin-top: 16px; font-size: 0.85rem; color: #94a3b8; }
                    a { color: #38bdf8; }
                  </style>
                </head>
                <body>
                  <div class="container">
                    <h1>Real-Time Multiplayer Quiz Leaderboard</h1>
                    <div class="stats">
                      <div class="stat-card"><div class="stat-label">Game Phase</div><div class="stat-value">""" + escapeHtml(phase) + """
                </div></div>
                      <div class="stat-card"><div class="stat-label">Question</div><div class="stat-value">""" + round + " / " + totalRounds + """
                </div></div>
                      <div class="stat-card"><div class="stat-label">Time Remaining</div><div class="stat-value">""" + timeLeft + """
                s</div></div>
                    </div>
                    <table>
                      <thead>
                        <tr><th>Rank</th><th>Player</th><th>Score</th><th>Round Status</th></tr>
                      </thead>
                      <tbody>""" + rows + """
                </tbody>
                    </table>
                    <div class="footer">Auto-refreshes every 2 seconds &bull; JSON API: <a href="/api/scores">/api/scores</a></div>
                  </div>
                </body>
                </html>
                """;

        sendResponse(exchange, 200, "text/html; charset=UTF-8", html);
    }

    private void handleScoresJson(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendResponse(exchange, 405, "application/json; charset=UTF-8", "{\"error\":\"Method Not Allowed\"}");
            return;
        }

        List<GameState.PlayerSession> players = gameState.getSortedPlayers();
        StringBuilder playersJson = new StringBuilder("[");
        for (int i = 0; i < players.size(); i++) {
            GameState.PlayerSession p = players.get(i);
            if (i > 0) {
                playersJson.append(',');
            }
            playersJson.append("{")
                    .append("\"name\":\"").append(escapeJson(p.name)).append("\",")
                    .append("\"score\":").append(p.score.get()).append(",")
                    .append("\"answered\":").append(p.answeredCurrentRound)
                    .append("}");
        }
        playersJson.append("]");

        String json = "{"
                + "\"phase\":\"" + gameState.getPhase().name() + "\","
                + "\"round\":" + gameState.getCurrentRoundNumber() + ","
                + "\"totalRounds\":" + gameState.getTotalRounds() + ","
                + "\"secondsRemaining\":" + gameState.getSecondsRemaining() + ","
                + "\"players\":" + playersJson
                + "}";

        sendResponse(exchange, 200, "application/json; charset=UTF-8", json);
    }

    private static void sendResponse(HttpExchange exchange, int statusCode, String contentType, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String escapeHtml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String escapeJson(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }
}
