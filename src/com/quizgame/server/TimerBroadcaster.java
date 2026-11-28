package com.quizgame.server;

import com.quizgame.common.Protocol;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;

/**
 * ============================================================================
 *  MEMBER 3  -  UDP & MULTITHREADING  :  Live Round Countdown Timer (Port 5001)
 * ============================================================================
 *
 * Lecture concepts demonstrated:
 *  1. UDP (connectionless datagrams)  - {@link DatagramSocket} + {@link DatagramPacket}.
 *     No connection or handshake: every tick is a separate packet sent to each player's
 *     own UDP port (which the client sent when it joined over TCP).
 *  2. Multithreading - a dedicated background {@link Thread} ("udp-timer-thread")
 *     implements {@link Runnable} and ticks once per second. The NIO game thread
 *     (Member 2) is never blocked by the countdown, and the countdown is never
 *     blocked by players answering.
 *  3. Thread safety / coordination - a {@code volatile} running flag, an
 *     {@link AtomicLong} packet sequence counter, {@code synchronized} socket
 *     sends (several threads may push STATUS packets at once), and
 *     {@link Thread#interrupt()} for a clean shutdown.
 *
 * Wire format (plain text, '|' separated, as agreed in the project blueprint):
 * <pre>
 *     TIME|9|42            -> 9 seconds left, datagram sequence number 42
 *     STATUS|Round 2 of 6 started!|43
 * </pre>
 * The trailing sequence number exists because UDP gives NO delivery or ordering
 * guarantees: the client uses it to discard late / out-of-order ticks and to count
 * lost packets (see {@code com.quizgame.client.TimerUDPListener}).
 */
public class TimerBroadcaster implements Runnable {

    /** One countdown step = 1 second. */
    private static final long TICK_INTERVAL_NANOS = 1_000_000_000L;
    private static final String THREAD_NAME = "udp-timer-thread";

    private final GameState gameState;

    /** Monotonic sequence number stamped on every datagram (shared by all senders). */
    private final AtomicLong sequence = new AtomicLong(0);
    private final AtomicLong packetsSent = new AtomicLong(0);
    private final AtomicLong ticks = new AtomicLong(0);

    /** Written by the main thread (start/stop), read by the timer thread -> volatile. */
    private volatile boolean running = false;

    private DatagramSocket socket;
    private Thread timerThread;

    public TimerBroadcaster(GameState gameState) {
        this.gameState = gameState;
    }

    /**
     * Binds the outbound UDP socket on port 5001 and starts the background countdown thread.
     */
    public synchronized void start() throws IOException {
        if (running) {
            return;
        }
        socket = new DatagramSocket(null);
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(Protocol.UDP_TIMER_PORT));

        running = true;
        timerThread = new Thread(this, THREAD_NAME);
        timerThread.setDaemon(true);                     // never keeps the JVM alive on exit
        timerThread.setPriority(Thread.NORM_PRIORITY + 1); // ticks should be punctual
        timerThread.start();

        System.out.println("[UDP Timer] Thread '" + THREAD_NAME + "' started. Sending countdown datagrams from UDP port "
                + Protocol.UDP_TIMER_PORT);
    }

    /**
     * Body of the background timer thread.
     * <p>
     * Uses a drift-corrected schedule: instead of a plain {@code sleep(1000)} (which slowly
     * drifts because sending packets also takes time), it computes the absolute time of the
     * next tick and sleeps only for the time remaining until then.
     */
    @Override
    public void run() {
        long nextTick = System.nanoTime() + TICK_INTERVAL_NANOS;

        while (running && !Thread.currentThread().isInterrupted()) {
            try {
                long sleepNanos = nextTick - System.nanoTime();
                if (sleepNanos > 0) {
                    Thread.sleep(sleepNanos / 1_000_000L, (int) (sleepNanos % 1_000_000L));
                }
                nextTick += TICK_INTERVAL_NANOS;

                if (gameState.getPhase() == GameState.Phase.IN_PROGRESS) {
                    ticks.incrementAndGet();
                    // GameState decides the game logic (decrement, end round, intermission)
                    // and calls back sendUdpToAll(...) to push TIME|n / STATUS packets.
                    gameState.tickTimer();
                }
            } catch (InterruptedException e) {
                // stop() interrupts us -> restore flag and leave the loop
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                // A bad tick must never kill the timer thread
                System.err.println("[UDP Timer] Tick error: " + e.getMessage());
            }
        }
        System.out.println("[UDP Timer] Thread '" + THREAD_NAME + "' stopped after " + ticks.get()
                + " ticks, " + packetsSent.get() + " datagrams sent.");
    }

    /**
     * Sends a UTF-8 UDP datagram to every registered player's UDP endpoint.
     * Can be called from the timer thread (TIME ticks) and from the NIO thread (STATUS
     * messages such as "Alice locked in an answer!"), so the actual send is synchronized.
     */
    public void sendUdpToAll(String payload) {
        DatagramSocket s = this.socket;
        if (s == null || s.isClosed() || payload == null) {
            return;
        }

        long seq = sequence.incrementAndGet();
        byte[] bytes = (payload + "|" + seq).getBytes(StandardCharsets.UTF_8);

        int delivered = 0;
        for (GameState.PlayerSession player : gameState.getAllPlayers()) {
            InetSocketAddress target = player.udpAddress;
            if (target == null) {
                continue;
            }
            // Connectionless: the destination address travels inside each packet
            DatagramPacket packet = new DatagramPacket(bytes, bytes.length, target);
            try {
                synchronized (s) {
                    s.send(packet);
                }
                delivered++;
                packetsSent.incrementAndGet();
            } catch (SocketException closed) {
                return; // socket closed during shutdown
            } catch (IOException e) {
                System.err.println("[UDP Timer] Failed sending to " + player.name + ": " + e.getMessage());
            }
        }

        if (payload.startsWith(Protocol.MSG_TIME + "|") && delivered > 0) {
            System.out.println("[UDP Timer] [" + Thread.currentThread().getName() + "] seq=" + seq
                    + " " + payload + " -> " + delivered + " player(s)");
        }
    }

    /** Total datagrams sent so far (handy for the 'status' console command / demo). */
    public long getPacketsSent() {
        return packetsSent.get();
    }

    public boolean isRunning() {
        return running && timerThread != null && timerThread.isAlive();
    }

    /**
     * Stops the timer thread (interrupt + join) and closes the UDP socket.
     */
    public synchronized void stop() {
        running = false;
        if (timerThread != null) {
            timerThread.interrupt();
            try {
                timerThread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
    }
}
