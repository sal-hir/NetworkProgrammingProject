package com.quizgame.client;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/**
 * ============================================================================
 *  MEMBER 3  -  UDP & MULTITHREADING  :  Client-side countdown receiver
 * ============================================================================
 *
 * Runs on its own background {@link Thread} ("client-udp-timer-listener") so that the
 * blocking {@link DatagramSocket#receive(DatagramPacket)} call never freezes the Swing
 * GUI or the TCP game reader thread.
 *
 * <ul>
 *   <li>Binds an <b>ephemeral</b> UDP port ({@code new DatagramSocket(0)}): the OS picks a
 *       free port, so several players can run on the same PC without a BindException.
 *       The port number is sent to the server inside the TCP JOIN message.</li>
 *   <li>Uses {@link DatagramSocket#setSoTimeout(int)} so the loop wakes up regularly and can
 *       notice {@link #stop()} instead of blocking forever.</li>
 *   <li>Because UDP may <b>lose</b>, <b>duplicate</b> or <b>reorder</b> packets, every datagram
 *       carries a sequence number ({@code TIME|9|42}). A TIME tick older than the newest one
 *       already shown is discarded (so the clock never jumps backwards), and gaps in the
 *       sequence are counted as lost packets.</li>
 * </ul>
 */
public class TimerUDPListener implements Runnable {

    /** Callbacks are invoked on the listener thread; the caller must hop to the EDT itself. */
    public interface Callback {
        void onTime(int secondsRemaining);

        void onStatus(String text);

        default void onStats(long lastSeq, long received, long outOfOrder, long lost) {
        }
    }

    private static final String THREAD_NAME = "client-udp-timer-listener";
    private static final int RECEIVE_TIMEOUT_MS = 1000;
    private static final int MAX_DATAGRAM_SIZE = 1024;

    private final Callback callback;
    private final DatagramSocket socket;
    private volatile boolean running = false;
    private Thread thread;

    // Packet statistics (only touched by the listener thread, read by others -> volatile)
    private volatile long received = 0;
    private volatile long outOfOrder = 0;
    private volatile long sequencedReceived = 0;
    private volatile long firstSeq = -1;
    private volatile long maxSeq = -1;
    private volatile long lastTimeSeq = -1;

    /**
     * Opens the UDP socket on an ephemeral port chosen by the operating system.
     */
    public TimerUDPListener(Callback callback) throws SocketException {
        this.callback = callback;
        this.socket = new DatagramSocket(0);
        this.socket.setSoTimeout(RECEIVE_TIMEOUT_MS);
    }

    /** The local UDP port the server must send countdown datagrams to. */
    public int getLocalPort() {
        return socket.getLocalPort();
    }

    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        thread = new Thread(this, THREAD_NAME);
        thread.setDaemon(true);
        thread.start();
        System.out.println("[UDP Timer Client] Thread '" + THREAD_NAME + "' listening on UDP port " + getLocalPort());
    }

    @Override
    public void run() {
        byte[] buffer = new byte[MAX_DATAGRAM_SIZE];
        while (running && !socket.isClosed()) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet); // blocks this thread only (max 1s because of SO_TIMEOUT)
                String msg = new String(packet.getData(), packet.getOffset(), packet.getLength(),
                        StandardCharsets.UTF_8).trim();
                handleDatagram(msg, packet);
            } catch (SocketTimeoutException idle) {
                // no packet this second - just loop and re-check 'running'
            } catch (IOException e) {
                if (running) {
                    System.err.println("[UDP Timer Client] Receive error: " + e.getMessage());
                }
                break;
            }
        }
        System.out.println("[UDP Timer Client] Listener stopped. " + statsSummary());
    }

    /**
     * Parses {@code TYPE|payload|seq}. Older servers without a sequence number are still accepted.
     */
    void handleDatagram(String msg, DatagramPacket packet) {
        int firstBar = msg.indexOf('|');
        if (firstBar < 0) {
            return;
        }
        String type = msg.substring(0, firstBar);
        String rest = msg.substring(firstBar + 1);

        long seq = -1;
        int lastBar = rest.lastIndexOf('|');
        if (lastBar >= 0) {
            try {
                seq = Long.parseLong(rest.substring(lastBar + 1).trim());
                rest = rest.substring(0, lastBar);
            } catch (NumberFormatException noSeq) {
                seq = -1; // payload had no trailing sequence number
            }
        }

        received++;
        if (seq >= 0) {
            sequencedReceived++;
            if (firstSeq < 0) {
                firstSeq = seq;
            }
            if (seq < maxSeq) {
                outOfOrder++;
            }
            maxSeq = Math.max(maxSeq, seq);
        }

        if ("TIME".equals(type)) {
            if (seq >= 0 && seq < lastTimeSeq) {
                // A late tick (e.g. "TIME|7" arriving after "TIME|6") - ignore it so the clock never goes back
                System.out.println("[UDP Timer Client] Discarded late tick seq=" + seq + " (newest=" + lastTimeSeq + ")");
                publishStats();
                return;
            }
            lastTimeSeq = Math.max(lastTimeSeq, seq);
            try {
                int seconds = Integer.parseInt(rest.trim());
                System.out.println("[UDP Timer Client] [" + Thread.currentThread().getName() + "] seq=" + seq
                        + " TIME|" + seconds + " from " + packet.getAddress().getHostAddress() + ":" + packet.getPort());
                callback.onTime(seconds);
            } catch (NumberFormatException ignored) {
            }
        } else if ("STATUS".equals(type)) {
            callback.onStatus(rest);
        }
        publishStats();
    }

    private void publishStats() {
        callback.onStats(maxSeq, received, outOfOrder, getLostCount());
    }

    /**
     * Packets we should have seen (first..max sequence) minus packets we actually received.
     * Reordered packets that eventually arrive are therefore not counted as lost.
     */
    public long getLostCount() {
        if (firstSeq < 0) {
            return 0;
        }
        long expected = maxSeq - firstSeq + 1;
        return Math.max(0, expected - sequencedReceived);
    }

    public String statsSummary() {
        return "received=" + received + ", outOfOrder=" + outOfOrder + ", lost=" + getLostCount();
    }

    public synchronized void stop() {
        running = false;
        socket.close(); // unblocks receive() immediately
        if (thread != null) {
            thread.interrupt();
        }
    }
}
