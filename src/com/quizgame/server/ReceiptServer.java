package com.quizgame.server;

import com.quizgame.common.Protocol;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * [Concept 4] Blocking TCP Server + Fixed Thread Pool.
 * Exports multi-line formatted match receipts to clients over port 5002.
 */
public class ReceiptServer implements Runnable {

    private final GameState gameState;
    private final ExecutorService pool = Executors.newFixedThreadPool(8);
    private volatile boolean running = true;
    private ServerSocket serverSocket;

    public ReceiptServer(GameState gameState) {
        this.gameState = gameState;
    }

    @Override
    public void run() {
        try (ServerSocket ss = new ServerSocket(Protocol.BLOCKING_RECEIPT_PORT)) {
            this.serverSocket = ss;
            System.out.println("[Receipt Server] Blocking TCP receipt exporter listening on port "
                    + Protocol.BLOCKING_RECEIPT_PORT);

            while (running) {
                try {
                    Socket clientSocket = ss.accept();
                    pool.submit(() -> handleReceiptRequest(clientSocket));
                } catch (IOException e) {
                    if (running) {
                        System.err.println("[Receipt Server] Accept error: " + e.getMessage());
                    }
                }
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("[Receipt Server] Startup error: " + e.getMessage());
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private void handleReceiptRequest(Socket clientSocket) {
        try (Socket socket = clientSocket;
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(
                     new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {

            socket.setSoTimeout(5000);
            String requestLine = in.readLine();
            if (requestLine == null) {
                return;
            }

            String[] parts = requestLine.split("\\|", 2);
            if (parts.length == 2 && Protocol.CMD_GET_RECEIPT.equals(parts[0].trim())) {
                String playerName = parts[1].trim();
                String receipt = gameState.buildFormattedReceipt(playerName);
                out.println(receipt);
                out.println(Protocol.END_OF_RECEIPT);
                System.out.println("[Receipt Server] Exported receipt for " + playerName);
            } else {
                out.println("ERROR: Invalid receipt request. Expected GET_RECEIPT|<playerName>");
                out.println(Protocol.END_OF_RECEIPT);
            }
        } catch (IOException e) {
            System.err.println("[Receipt Server] Client handling error: " + e.getMessage());
        }
    }

    public void stop() {
        running = false;
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }
        pool.shutdownNow();
    }
}
