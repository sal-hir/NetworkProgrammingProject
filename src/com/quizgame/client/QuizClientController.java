package com.quizgame.client;

import com.quizgame.common.Protocol;

import javax.swing.SwingUtilities;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Client-side networking controller handling UDP discovery, ephemeral UDP timer reception,
 * persistent TCP game stream communication, and blocking TCP match receipt downloads.
 */
public class QuizClientController {

    /**
     * UI listener invoked safely on the Swing Event Dispatch Thread.
     */
    public interface QuizListener {
        void onLobbyUpdate(int playerCount, List<String> playerNames);
        void onQuestionReceived(int round, int totalRounds, String prompt,
                                String optA, String optB, String optC, String optD);
        void onRoundResult(String correctLetter, String explanation, String leaderboardCsv);
        void onScoreUpdate(String leaderboardCsv);
        void onGameOver(String winnerName, String leaderboardCsv);
        void onTimerUpdate(int secondsRemaining);
        void onStatusUpdate(String statusText);
        void onErrorMessage(String errorMessage);
        void onDisconnected(String reason);

        /** [Member 3] UDP timer packet statistics (sequence, received, out-of-order, lost). */
        default void onUdpTimerStats(long lastSeq, long received, long outOfOrder, long lost) {
        }
    }

    private final QuizListener listener;

    private volatile boolean connected = false;
    private volatile String serverIp = "127.0.0.1";
    private volatile String playerName = "Player";

    private Socket tcpSocket;
    private PrintWriter tcpOut;
    private BufferedReader tcpIn;
    private TimerUDPListener udpTimerListener; // [Member 3] UDP countdown receiver thread

    public QuizClientController(QuizListener listener) {
        this.listener = listener;
    }

    public boolean isConnected() {
        return connected;
    }

    public String getServerIp() {
        return serverIp;
    }

    public String getPlayerName() {
        return playerName;
    }

    /**
     * Sends UDP discovery probes to broadcast and localhost, returning the discovered IP
     * or defaulting to "127.0.0.1" if no responder replies within the timeout.
     */
    public String discoverServer() {
        try (DatagramSocket ds = new DatagramSocket()) {
            ds.setBroadcast(true);
            ds.setSoTimeout(1500);

            byte[] reqBytes = Protocol.DISCOVER_REQ.getBytes(StandardCharsets.UTF_8);

            try {
                DatagramPacket broadcastPacket = new DatagramPacket(
                        reqBytes, reqBytes.length,
                        InetAddress.getByName("255.255.255.255"),
                        Protocol.UDP_DISCOVERY_PORT
                );
                ds.send(broadcastPacket);
            } catch (IOException ignored) {
            }

            try {
                DatagramPacket localPacket = new DatagramPacket(
                        reqBytes, reqBytes.length,
                        InetAddress.getByName("127.0.0.1"),
                        Protocol.UDP_DISCOVERY_PORT
                );
                ds.send(localPacket);
            } catch (IOException ignored) {
            }

            byte[] buf = new byte[512];
            DatagramPacket reply = new DatagramPacket(buf, buf.length);
            ds.receive(reply);

            String payload = new String(reply.getData(), reply.getOffset(), reply.getLength(), StandardCharsets.UTF_8).trim();
            String[] parts = payload.split("\\|");
            if (parts.length >= 2 && Protocol.DISCOVER_RES.equals(parts[0])) {
                String discoveredIp = parts[1].trim();
                if (!discoveredIp.isEmpty()) {
                    return discoveredIp;
                }
            }
        } catch (SocketTimeoutException ignored) {
        } catch (IOException ignored) {
        }
        return "127.0.0.1";
    }

    /**
     * Connects to the server over TCP, binds an ephemeral UDP port (0) to prevent BindException
     * across multiple local clients, sends JOIN, and starts daemon reader threads.
     */
    public synchronized void connect(String serverIp, String playerName) throws IOException {
        disconnect();

        String cleanIp = (serverIp == null || serverIp.trim().isEmpty()) ? "127.0.0.1" : serverIp.trim();
        String cleanName = (playerName == null || playerName.trim().isEmpty())
                ? "Player"
                : playerName.trim().replaceAll("[|,:\\r\\n]", "_");

        this.serverIp = cleanIp;
        this.playerName = cleanName;

        // [Member 3] Ephemeral UDP port + dedicated listener thread for TIME/STATUS datagrams
        udpTimerListener = new TimerUDPListener(new TimerUDPListener.Callback() {
            @Override
            public void onTime(int secondsRemaining) {
                SwingUtilities.invokeLater(() -> listener.onTimerUpdate(secondsRemaining));
            }

            @Override
            public void onStatus(String text) {
                SwingUtilities.invokeLater(() -> listener.onStatusUpdate(text));
            }

            @Override
            public void onStats(long lastSeq, long received, long outOfOrder, long lost) {
                SwingUtilities.invokeLater(() -> listener.onUdpTimerStats(lastSeq, received, outOfOrder, lost));
            }
        });
        int localUdpPort = udpTimerListener.getLocalPort();

        try {
            tcpSocket = new Socket(cleanIp, Protocol.NIO_GAME_PORT);
            tcpSocket.setTcpNoDelay(true);
            tcpOut = new PrintWriter(new OutputStreamWriter(tcpSocket.getOutputStream(), StandardCharsets.UTF_8), true);
            tcpIn = new BufferedReader(new InputStreamReader(tcpSocket.getInputStream(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            udpTimerListener.stop();
            udpTimerListener = null;
            throw e;
        }

        connected = true;

        udpTimerListener.start();

        Thread tcpThread = new Thread(this::runTcpLoop, "client-tcp-reader");
        tcpThread.setDaemon(true);
        tcpThread.start();

        sendTcpLine(Protocol.CMD_JOIN + "|" + cleanName + "|" + localUdpPort);
    }

    public void sendAnswer(String choice) {
        if (!connected || choice == null) {
            return;
        }
        sendTcpLine(Protocol.CMD_ANSWER + "|" + playerName + "|" + choice.trim().toUpperCase());
    }

    public void requestStartGame() {
        if (!connected) {
            return;
        }
        sendTcpLine(Protocol.CMD_START);
    }

    private synchronized void sendTcpLine(String message) {
        if (tcpOut != null) {
            tcpOut.print(message + "\n");
            tcpOut.flush();
        }
    }

    /**
     * Connects to the blocking TCP ReceiptServer (port 5002), downloads the formatted receipt,
     * saves it to <playerName>_MatchReceipt.txt, and returns the receipt text.
     */
    public String downloadReceipt() throws IOException {
        StringBuilder receipt = new StringBuilder();
        try (Socket receiptSocket = new Socket(serverIp, Protocol.BLOCKING_RECEIPT_PORT);
             PrintWriter out = new PrintWriter(
                     new OutputStreamWriter(receiptSocket.getOutputStream(), StandardCharsets.UTF_8), true);
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(receiptSocket.getInputStream(), StandardCharsets.UTF_8))) {

            receiptSocket.setSoTimeout(5000);
            out.print(Protocol.CMD_GET_RECEIPT + "|" + playerName + "\n");
            out.flush();

            String line;
            while ((line = in.readLine()) != null) {
                if (Protocol.END_OF_RECEIPT.equals(line.trim())) {
                    break;
                }
                receipt.append(line).append(System.lineSeparator());
            }
        }

        String receiptText = receipt.toString();
        String safeFilePrefix = playerName.replaceAll("[^a-zA-Z0-9._-]", "_");
        Path outFile = Paths.get(safeFilePrefix + "_MatchReceipt.txt");
        Files.writeString(outFile, receiptText, StandardCharsets.UTF_8);
        return receiptText;
    }

    private void runTcpLoop() {
        String disconnectReason = "Connection closed by server.";
        try {
            String line;
            while (connected && (line = tcpIn.readLine()) != null) {
                handleTcpMessage(line);
            }
        } catch (IOException e) {
            if (connected) {
                disconnectReason = "Disconnected: " + e.getMessage();
            }
        } finally {
            boolean wasConnected = connected;
            disconnect();
            if (wasConnected) {
                String finalReason = disconnectReason;
                SwingUtilities.invokeLater(() -> listener.onDisconnected(finalReason));
            }
        }
    }

    private void handleTcpMessage(String line) {
        String[] parts = line.split("\\|", -1);
        if (parts.length == 0) {
            return;
        }
        String type = parts[0];

        switch (type) {
            case Protocol.MSG_LOBBY -> {
                int count = 0;
                if (parts.length > 1) {
                    try {
                        count = Integer.parseInt(parts[1].trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
                List<String> names = (parts.length > 2 && !parts[2].isEmpty())
                        ? List.of(parts[2].split(","))
                        : List.of();
                int finalCount = count;
                SwingUtilities.invokeLater(() -> listener.onLobbyUpdate(finalCount, names));
            }
            case Protocol.MSG_QUESTION -> {
                if (parts.length >= 8) {
                    int round = parseIntSafe(parts[1], 1);
                    int total = parseIntSafe(parts[2], 6);
                    SwingUtilities.invokeLater(() -> listener.onQuestionReceived(
                            round, total, parts[3], parts[4], parts[5], parts[6], parts[7]
                    ));
                }
            }
            case Protocol.MSG_ROUND_RESULT -> {
                if (parts.length >= 4) {
                    SwingUtilities.invokeLater(() -> listener.onRoundResult(parts[1], parts[2], parts[3]));
                }
            }
            case Protocol.MSG_SCORE -> {
                if (parts.length >= 2) {
                    SwingUtilities.invokeLater(() -> listener.onScoreUpdate(parts[1]));
                }
            }
            case Protocol.MSG_GAME_OVER -> {
                if (parts.length >= 3) {
                    SwingUtilities.invokeLater(() -> listener.onGameOver(parts[1], parts[2]));
                }
            }
            case Protocol.MSG_ERROR -> {
                String err = parts.length >= 2 ? parts[1] : "Server error";
                SwingUtilities.invokeLater(() -> listener.onErrorMessage(err));
            }
            default -> {
            }
        }
    }

    private static int parseIntSafe(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public synchronized void disconnect() {
        connected = false;
        if (tcpSocket != null) {
            try {
                tcpSocket.close();
            } catch (IOException ignored) {
            }
            tcpSocket = null;
        }
        if (udpTimerListener != null) {
            udpTimerListener.stop();
            udpTimerListener = null;
        }
        tcpOut = null;
        tcpIn = null;
    }
}
