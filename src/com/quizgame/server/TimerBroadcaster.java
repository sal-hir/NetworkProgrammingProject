package com.quizgame.server;

import com.quizgame.common.Protocol;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * [Concept 3] UDP & Multithreaded Countdown Ticker.
 * Uses a ScheduledExecutorService to drive round timers and push UDP datagrams to clients.
 */
public class TimerBroadcaster {

    private final GameState gameState;
    private final ScheduledExecutorService scheduler;
    private DatagramSocket socket;
    private volatile boolean started = false;

    public TimerBroadcaster(GameState gameState) {
        this.gameState = gameState;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "udp-timer-broadcaster");
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * Binds the outbound UDP socket on port 5001 and starts the 1-second countdown scheduler.
     */
    public synchronized void start() throws IOException {
        if (started) {
            return;
        }
        socket = new DatagramSocket(null);
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(Protocol.UDP_TIMER_PORT));
        started = true;

        scheduler.scheduleAtFixedRate(() -> {
            try {
                if (gameState.getPhase() == GameState.Phase.IN_PROGRESS) {
                    gameState.tickTimer();
                }
            } catch (Exception e) {
                System.err.println("[UDP Timer] Tick error: " + e.getMessage());
            }
        }, 1, 1, TimeUnit.SECONDS);

        System.out.println("[UDP Timer] Broadcasting countdown packets from UDP port " + Protocol.UDP_TIMER_PORT);
    }

    /**
     * Sends a UTF-8 UDP datagram payload to every registered player's ephemeral UDP endpoint.
     */
    public void sendUdpToAll(String payload) {
        if (socket == null || socket.isClosed() || payload == null) {
            return;
        }
        byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
        for (GameState.PlayerSession player : gameState.getAllPlayers()) {
            InetSocketAddress target = player.udpAddress;
            if (target == null) {
                continue;
            }
            DatagramPacket packet = new DatagramPacket(bytes, bytes.length, target);
            try {
                synchronized (socket) {
                    socket.send(packet);
                }
            } catch (IOException e) {
                System.err.println("[UDP Timer] Failed sending to " + player.name + ": " + e.getMessage());
            }
        }
    }

    public void stop() {
        scheduler.shutdownNow();
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
    }
}
