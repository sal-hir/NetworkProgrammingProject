package com.quizgame.server;

import com.quizgame.common.Protocol;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/**
 * Main server entry point that coordinates all five Java network services and provides a console control loop.
 */
public class ServerMain {

    public static void main(String[] args) throws IOException {
        GameState gameState = new GameState();

        DiscoveryResponder discoveryResponder = new DiscoveryResponder();
        NioGameServer nioGameServer = new NioGameServer(gameState);
        TimerBroadcaster timerBroadcaster = new TimerBroadcaster(gameState);
        ReceiptServer receiptServer = new ReceiptServer(gameState);
        WebBoardHTTP webBoardHTTP = new WebBoardHTTP(gameState);

        gameState.setNioServer(nioGameServer);
        gameState.setTimerBroadcaster(timerBroadcaster);

        Thread discoveryThread = new Thread(discoveryResponder, "discovery-responder");
        Thread nioThread = new Thread(nioGameServer, "nio-game-server");
        Thread receiptThread = new Thread(receiptServer, "receipt-server");

        discoveryThread.setDaemon(true);
        nioThread.setDaemon(true);
        receiptThread.setDaemon(true);

        discoveryThread.start();
        nioThread.start();
        timerBroadcaster.start();
        receiptThread.start();
        webBoardHTTP.start();

        printStartupBanner(discoveryResponder.getAdvertisedIp());

        try (BufferedReader console = new BufferedReader(new InputStreamReader(System.in))) {
            String line;
            while ((line = console.readLine()) != null) {
                String cmd = line.trim().toLowerCase();
                if ("start".equals(cmd)) {
                    if (gameState.startGame()) {
                        System.out.println("[ServerMain] Match started!");
                    } else {
                        System.out.println("[ServerMain] Cannot start match (need at least 1 player and not IN_PROGRESS).");
                    }
                } else if ("status".equals(cmd)) {
                    System.out.println("[ServerMain] Phase=" + gameState.getPhase()
                            + ", Round=" + gameState.getCurrentRoundNumber() + "/" + gameState.getTotalRounds()
                            + ", Scores=" + gameState.getLeaderboardCsv()
                            + ", NIO thread alive=" + nioGameServer.isRunning()
                            + ", NIO commands=" + nioGameServer.getCommandsHandled()
                            + ", UDP timer thread alive=" + timerBroadcaster.isRunning()
                            + ", UDP datagrams sent=" + timerBroadcaster.getPacketsSent());
                } else if ("quit".equals(cmd) || "exit".equals(cmd)) {
                    System.out.println("[ServerMain] Shutting down all services...");
                    break;
                } else if (!cmd.isEmpty()) {
                    System.out.println("[ServerMain] Unknown command. Use 'start', 'status', or 'quit'.");
                }
            }
        } finally {
            discoveryResponder.stop();
            nioGameServer.stop();
            timerBroadcaster.stop();
            receiptServer.stop();
            webBoardHTTP.stop();
        }
    }

    private static void printStartupBanner(String lanIp) {
        System.out.println();
        System.out.println("============================================================");
        System.out.println("  REAL-TIME MULTIPLAYER QUIZ SERVER STARTED");
        System.out.println("============================================================");
        System.out.println("  LAN IP Address          : " + lanIp);
        System.out.println("  [1] UDP LAN Discovery   : Port " + Protocol.UDP_DISCOVERY_PORT);
        System.out.println("  [2] NIO TCP Game Engine : Port " + Protocol.NIO_GAME_PORT);
        System.out.println("  [3] UDP Timer Outbound  : Port " + Protocol.UDP_TIMER_PORT);
        System.out.println("  [4] TCP Receipt Server  : Port " + Protocol.BLOCKING_RECEIPT_PORT);
        System.out.println("  [5] HTTP Live WebBoard  : http://localhost:" + Protocol.HTTP_WEB_PORT);
        System.out.println("------------------------------------------------------------");
        System.out.println("  Type 'start' and press ENTER to begin the quiz,");
        System.out.println("  click 'Start Game' in any client, or type 'quit' to exit.");
        System.out.println("============================================================");
    }
}
