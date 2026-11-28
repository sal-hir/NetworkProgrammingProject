package com.quizgame.server;

import com.quizgame.common.Protocol;
import com.quizgame.common.Question;
import com.quizgame.common.QuestionBank;

import java.net.InetSocketAddress;
import java.nio.channels.SocketChannel;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Thread-safe central state coordinator shared across all five server network services.
 */
public class GameState {

    public enum Phase {
        LOBBY,
        IN_PROGRESS,
        GAME_OVER
    }

    /**
     * Represents a connected player's TCP game channel, UDP timer endpoint, and live score.
     */
    public static final class PlayerSession {
        public final String name;
        public final SocketChannel tcpChannel;
        public final InetSocketAddress udpAddress;
        public final AtomicInteger score = new AtomicInteger(0);
        public volatile boolean answeredCurrentRound = false;
        public volatile String lastChoice = "-";

        public PlayerSession(String name, SocketChannel tcpChannel, InetSocketAddress udpAddress) {
            this.name = name;
            this.tcpChannel = tcpChannel;
            this.udpAddress = udpAddress;
        }
    }

    private volatile Phase phase = Phase.LOBBY;
    private final ConcurrentHashMap<String, PlayerSession> players = new ConcurrentHashMap<>();
    private final List<Question> questions = QuestionBank.getDefaultQuestions();
    private final AtomicInteger currentRoundIndex = new AtomicInteger(-1);
    private final AtomicInteger secondsRemaining = new AtomicInteger(Protocol.ROUND_DURATION_SECONDS);
    private final List<String> matchHistoryLog = Collections.synchronizedList(new ArrayList<>());

    private volatile boolean betweenRounds = false;
    private final AtomicInteger intermissionTicks = new AtomicInteger(0);

    private volatile NioGameServer nioServer;
    private volatile TimerBroadcaster timerBroadcaster;

    public void setNioServer(NioGameServer nioServer) {
        this.nioServer = nioServer;
    }

    public void setTimerBroadcaster(TimerBroadcaster timerBroadcaster) {
        this.timerBroadcaster = timerBroadcaster;
    }

    public Phase getPhase() {
        return phase;
    }

    public int getTotalRounds() {
        return questions.size();
    }

    /**
     * Returns 1-based round number when active or finished, or 0 in LOBBY.
     */
    public int getCurrentRoundNumber() {
        if (phase == Phase.LOBBY) {
            return 0;
        }
        int idx = currentRoundIndex.get();
        if (idx < 0) {
            return 0;
        }
        return Math.min(idx + 1, questions.size());
    }

    public int getSecondsRemaining() {
        return Math.max(0, secondsRemaining.get());
    }

    public boolean isBetweenRounds() {
        return betweenRounds;
    }

    public Collection<PlayerSession> getAllPlayers() {
        return players.values();
    }

    public List<PlayerSession> getSortedPlayers() {
        return players.values().stream()
                .sorted(Comparator.comparingInt((PlayerSession p) -> p.score.get()).reversed()
                        .thenComparing(p -> p.name, String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toList());
    }

    /**
     * Registers a new player session, resolves duplicate names, and broadcasts the updated lobby.
     */
    public synchronized PlayerSession registerPlayer(String rawName, SocketChannel channel, InetSocketAddress udpAddr) {
        String baseName = sanitizePlayerName(rawName);
        String assignedName = baseName;
        int suffix = 2;
        while (players.containsKey(assignedName)) {
            assignedName = baseName + "_" + suffix;
            suffix++;
        }

        // Remove any stale session associated with the same channel before inserting
        removeExistingChannelSilently(channel);

        PlayerSession session = new PlayerSession(assignedName, channel, udpAddr);
        players.put(assignedName, session);
        matchHistoryLog.add("Player joined: " + assignedName + " (UDP " + udpAddr.getAddress().getHostAddress() + ":" + udpAddr.getPort() + ")");

        broadcastLobby();
        return session;
    }

    /**
     * Removes a disconnected player by TCP channel and updates remaining clients.
     */
    public synchronized void removePlayerByChannel(SocketChannel channel) {
        String removedName = removeExistingChannelSilently(channel);
        if (removedName != null) {
            matchHistoryLog.add("Player disconnected: " + removedName);
            broadcastLobby();
            if (phase == Phase.IN_PROGRESS && !betweenRounds && !players.isEmpty()) {
                boolean allAnswered = players.values().stream().allMatch(p -> p.answeredCurrentRound);
                if (allAnswered) {
                    finishCurrentRound();
                }
            }
        }
    }

    private String removeExistingChannelSilently(SocketChannel channel) {
        if (channel == null) {
            return null;
        }
        for (Map.Entry<String, PlayerSession> entry : players.entrySet()) {
            if (entry.getValue().tcpChannel == channel) {
                players.remove(entry.getKey());
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * Starts a new match if not already running and at least one player is connected.
     */
    public synchronized boolean startGame() {
        if (phase == Phase.IN_PROGRESS || players.isEmpty()) {
            return false;
        }
        for (PlayerSession p : players.values()) {
            p.score.set(0);
            p.answeredCurrentRound = false;
            p.lastChoice = "-";
        }
        matchHistoryLog.clear();
        matchHistoryLog.add("Match started with " + players.size() + " player(s).");
        currentRoundIndex.set(0);
        betweenRounds = false;
        intermissionTicks.set(0);
        phase = Phase.IN_PROGRESS;
        startRound(0);
        return true;
    }

    /**
     * Prepares and broadcasts question round at the specified 0-based index.
     */
    public synchronized void startRound(int index) {
        if (index < 0 || index >= questions.size()) {
            return;
        }
        for (PlayerSession p : players.values()) {
            p.answeredCurrentRound = false;
            p.lastChoice = "-";
        }
        betweenRounds = false;
        secondsRemaining.set(Protocol.ROUND_DURATION_SECONDS);
        Question q = questions.get(index);

        String msg = String.join("|",
                Protocol.MSG_QUESTION,
                String.valueOf(index + 1),
                String.valueOf(questions.size()),
                sanitizeWireField(q.getPrompt()),
                sanitizeWireField(q.getOptionA()),
                sanitizeWireField(q.getOptionB()),
                sanitizeWireField(q.getOptionC()),
                sanitizeWireField(q.getOptionD())
        );

        broadcastTcp(msg);
        sendUdp(Protocol.MSG_TIME + "|" + Protocol.ROUND_DURATION_SECONDS);
        sendUdp(Protocol.MSG_STATUS + "|Round " + (index + 1) + " of " + questions.size() + " started!");
    }

    /**
     * Records a player's answer for the active round, updates scores, and ends early if all answered.
     */
    public synchronized boolean submitAnswer(String playerName, String choice) {
        return submitAnswer(null, playerName, choice);
    }

    /**
     * Overload that falls back to channel lookup if the client's name was deduplicated on join.
     */
    public synchronized boolean submitAnswer(SocketChannel channel, String playerName, String choice) {
        if (phase != Phase.IN_PROGRESS || betweenRounds) {
            return false;
        }
        PlayerSession player = resolvePlayer(channel, playerName);
        if (player == null || player.answeredCurrentRound) {
            return false;
        }
        int roundIdx = currentRoundIndex.get();
        if (roundIdx < 0 || roundIdx >= questions.size()) {
            return false;
        }

        String normalizedChoice = choice == null ? "" : choice.trim().toUpperCase();
        if (!normalizedChoice.equals("A")
                && !normalizedChoice.equals("B")
                && !normalizedChoice.equals("C")
                && !normalizedChoice.equals("D")) {
            return false;
        }

        player.answeredCurrentRound = true;
        player.lastChoice = normalizedChoice;

        Question currentQuestion = questions.get(roundIdx);
        boolean correct = currentQuestion.isCorrect(normalizedChoice);
        if (correct) {
            player.score.addAndGet(Protocol.POINTS_PER_CORRECT_ANSWER);
        }

        matchHistoryLog.add(String.format(
                "Q%d: %s answered %s (%s)",
                roundIdx + 1,
                player.name,
                normalizedChoice,
                correct ? "+" + Protocol.POINTS_PER_CORRECT_ANSWER : "0"
        ));

        broadcastTcp(Protocol.MSG_SCORE + "|" + getLeaderboardCsv());
        sendUdp(Protocol.MSG_STATUS + "|" + player.name + " locked in an answer!");

        boolean allAnswered = !players.isEmpty() && players.values().stream().allMatch(p -> p.answeredCurrentRound);
        if (allAnswered) {
            finishCurrentRound();
        }
        return true;
    }

    /**
     * Called once per second by TimerBroadcaster while the game is IN_PROGRESS.
     */
    public synchronized void tickTimer() {
        if (phase != Phase.IN_PROGRESS) {
            return;
        }
        if (betweenRounds) {
            int left = intermissionTicks.decrementAndGet();
            if (left <= 0) {
                startRound(currentRoundIndex.get());
            }
            return;
        }

        int sec = secondsRemaining.decrementAndGet();
        int clamped = Math.max(0, sec);
        sendUdp(Protocol.MSG_TIME + "|" + clamped);

        if (sec <= 0) {
            finishCurrentRound();
        }
    }

    /**
     * Finalizes the active round, broadcasts ROUND_RESULT, and advances or ends the match.
     */
    public synchronized void finishCurrentRound() {
        if (phase != Phase.IN_PROGRESS || betweenRounds) {
            return;
        }
        int idx = currentRoundIndex.get();
        if (idx < 0 || idx >= questions.size()) {
            return;
        }

        Question q = questions.get(idx);
        String leaderboard = getLeaderboardCsv();
        String roundResultMsg = String.join("|",
                Protocol.MSG_ROUND_RESULT,
                q.getCorrectOption(),
                sanitizeWireField(q.getExplanation()),
                leaderboard
        );
        broadcastTcp(roundResultMsg);

        matchHistoryLog.add("Q" + (idx + 1) + " Answer: " + q.getCorrectOption() + " | Scores: " + leaderboard);

        int nextIndex = currentRoundIndex.incrementAndGet();
        if (nextIndex < questions.size()) {
            betweenRounds = true;
            intermissionTicks.set(3);
            sendUdp(Protocol.MSG_STATUS + "|Next question in 3 seconds...");
        } else {
            phase = Phase.GAME_OVER;
            betweenRounds = false;
            secondsRemaining.set(0);
            String winner = determineWinnerName();
            matchHistoryLog.add("Match finished! Winner: " + winner + " | Final Scores: " + leaderboard);
            broadcastTcp(Protocol.MSG_GAME_OVER + "|" + winner + "|" + leaderboard);
            sendUdp(Protocol.MSG_STATUS + "|Game Over! Winner: " + winner);
        }
    }

    /**
     * Builds a formatted ASCII match receipt for the requested player.
     */
    public synchronized String buildFormattedReceipt(String rawPlayerName) {
        String requestedName = rawPlayerName == null ? "" : rawPlayerName.trim();
        List<PlayerSession> ranked = getSortedPlayers();

        PlayerSession target = null;
        int rank = -1;
        for (int i = 0; i < ranked.size(); i++) {
            if (ranked.get(i).name.equalsIgnoreCase(requestedName)) {
                target = ranked.get(i);
                rank = i + 1;
                break;
            }
        }

        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        StringBuilder sb = new StringBuilder();
        sb.append("====================================================\n");
        sb.append("          JAVA NETWORK QUIZ - MATCH RECEIPT         \n");
        sb.append("====================================================\n");
        sb.append("Generated   : ").append(timestamp).append('\n');
        sb.append("Game Phase  : ").append(phase.name()).append('\n');
        sb.append("Player Name : ").append(target != null ? target.name : requestedName).append('\n');
        if (target != null) {
            sb.append("Final Score : ").append(target.score.get()).append(" pts\n");
            sb.append("Final Rank  : #").append(rank).append(" of ").append(ranked.size()).append('\n');
        } else {
            sb.append("Final Score : N/A (not currently connected)\n");
            sb.append("Final Rank  : N/A\n");
        }
        sb.append("----------------------------------------------------\n");
        sb.append("FINAL LEADERBOARD:\n");
        if (ranked.isEmpty()) {
            sb.append("  (No connected players)\n");
        } else {
            for (int i = 0; i < ranked.size(); i++) {
                PlayerSession p = ranked.get(i);
                sb.append(String.format("  #%d %-20s %d pts%n", i + 1, p.name, p.score.get()));
            }
        }
        sb.append("----------------------------------------------------\n");
        sb.append("MATCH LOG:\n");
        synchronized (matchHistoryLog) {
            if (matchHistoryLog.isEmpty()) {
                sb.append("  (No match events recorded yet)\n");
            } else {
                for (String entry : matchHistoryLog) {
                    sb.append("  * ").append(entry).append('\n');
                }
            }
        }
        sb.append("====================================================");
        return sb.toString();
    }

    /**
     * Returns comma-separated player:score pairs ordered by rank, or "None:0" if empty.
     */
    public String getLeaderboardCsv() {
        List<PlayerSession> sorted = getSortedPlayers();
        if (sorted.isEmpty()) {
            return "None:0";
        }
        return sorted.stream()
                .map(p -> p.name + ":" + p.score.get())
                .collect(Collectors.joining(","));
    }

    private void broadcastLobby() {
        List<String> names = getSortedPlayers().stream()
                .map(p -> p.name)
                .collect(Collectors.toList());
        String csvNames = names.isEmpty() ? "" : String.join(",", names);
        broadcastTcp(Protocol.MSG_LOBBY + "|" + names.size() + "|" + csvNames);
    }

    private String determineWinnerName() {
        List<PlayerSession> sorted = getSortedPlayers();
        if (sorted.isEmpty()) {
            return "No Players";
        }
        int topScore = sorted.get(0).score.get();
        List<String> winners = sorted.stream()
                .filter(p -> p.score.get() == topScore)
                .map(p -> p.name)
                .collect(Collectors.toList());
        return String.join(" & ", winners);
    }

    private PlayerSession resolvePlayer(SocketChannel channel, String playerName) {
        if (playerName != null) {
            PlayerSession byName = players.get(playerName.trim());
            if (byName != null) {
                return byName;
            }
        }
        if (channel != null) {
            for (PlayerSession p : players.values()) {
                if (p.tcpChannel == channel) {
                    return p;
                }
            }
        }
        return null;
    }

    private void broadcastTcp(String message) {
        NioGameServer server = this.nioServer;
        if (server != null) {
            server.broadcast(message);
        }
    }

    private void sendUdp(String payload) {
        TimerBroadcaster broadcaster = this.timerBroadcaster;
        if (broadcaster != null) {
            broadcaster.sendUdpToAll(payload);
        }
    }

    private static String sanitizePlayerName(String rawName) {
        if (rawName == null) {
            return "Player";
        }
        String cleaned = rawName.trim().replaceAll("[|,:\\r\\n]", "_");
        return cleaned.isEmpty() ? "Player" : cleaned;
    }

    private static String sanitizeWireField(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("|", "/").replace("\r", " ").replace("\n", " ").trim();
    }
}
