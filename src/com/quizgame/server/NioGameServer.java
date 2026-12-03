package com.quizgame.server;

import com.quizgame.common.Protocol;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * [Concept 2] Java NIO Non-Blocking Selector TCP Server.
 * Multiplexes client connections on a single event-loop thread using newline-framed UTF-8 messages.
 */
public class NioGameServer implements Runnable {

    private final GameState gameState;
    private final Map<SocketChannel, StringBuilder> readBuffers = new ConcurrentHashMap<>();
    private final AtomicLong commandsHandled = new AtomicLong(0);
    private volatile boolean running = true;
    private Selector selector;
    private ServerSocketChannel serverChannel;
    private Thread nioThread;

    public NioGameServer(GameState gameState) {
        this.gameState = gameState;
    }

    @Override
    public void run() {
        this.nioThread = Thread.currentThread();
        try {
            selector = Selector.open();
            serverChannel = ServerSocketChannel.open();
            serverChannel.setOption(StandardSocketOptions.SO_REUSEADDR, true);
            serverChannel.configureBlocking(false);
            serverChannel.bind(new InetSocketAddress(Protocol.NIO_GAME_PORT));
            serverChannel.register(selector, SelectionKey.OP_ACCEPT);

            System.out.println("[NIO Server] Listening for non-blocking TCP connections on port " + Protocol.NIO_GAME_PORT);

            while (running) {
                selector.select(250);
                Iterator<SelectionKey> keyIterator = selector.selectedKeys().iterator();
                while (keyIterator.hasNext()) {
                    SelectionKey key = keyIterator.next();
                    keyIterator.remove();

                    if (!key.isValid()) {
                        continue;
                    }
                    try {
                        if (key.isAcceptable()) {
                            handleAccept(key);
                        } else if (key.isReadable()) {
                            handleRead(key);
                        }
                    } catch (IOException ex) {
                        closeClient(key, (SocketChannel) key.channel());
                    }
                }
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("[NIO Server] Fatal error: " + e.getMessage());
            }
        } finally {
            shutdownResources();
        }
    }

    private void handleAccept(SelectionKey key) throws IOException {
        ServerSocketChannel ssc = (ServerSocketChannel) key.channel();
        SocketChannel client = ssc.accept();
        if (client == null) {
            return;
        }
        client.configureBlocking(false);
        client.setOption(StandardSocketOptions.TCP_NODELAY, true);
        client.register(selector, SelectionKey.OP_READ);
        readBuffers.put(client, new StringBuilder());
        System.out.println("[NIO Server] Accepted client: " + client.getRemoteAddress());
    }

    private void handleRead(SelectionKey key) throws IOException {
        SocketChannel client = (SocketChannel) key.channel();
        ByteBuffer buffer = ByteBuffer.allocate(1024);
        int bytesRead = client.read(buffer);

        if (bytesRead == -1) {
            closeClient(key, client);
            return;
        }
        if (bytesRead == 0) {
            return;
        }

        buffer.flip();
        String chunk = StandardCharsets.UTF_8.decode(buffer).toString();
        StringBuilder sb = readBuffers.computeIfAbsent(client, c -> new StringBuilder());
        sb.append(chunk);

        int newlineIndex;
        while ((newlineIndex = sb.indexOf("\n")) != -1) {
            String line = sb.substring(0, newlineIndex).replace("\r", "");
            sb.delete(0, newlineIndex + 1);
            if (!line.isEmpty()) {
                handleCommand(client, line);
            }
        }
    }

    private void handleCommand(SocketChannel client, String line) {
        String[] parts = line.split("\\|", -1);
        String command = parts[0].trim();
        commandsHandled.incrementAndGet();

        switch (command) {
            case Protocol.CMD_JOIN -> {
                if (parts.length < 3) {
                    sendToChannel(client, Protocol.MSG_ERROR + "|Invalid JOIN format");
                    return;
                }
                String playerName = parts[1];
                int udpPort;
                try {
                    udpPort = Integer.parseInt(parts[2].trim());
                    if (udpPort <= 0 || udpPort > 65535) {
                        throw new NumberFormatException("Port out of range");
                    }
                } catch (NumberFormatException e) {
                    sendToChannel(client, Protocol.MSG_ERROR + "|Invalid client UDP port");
                    return;
                }
                try {
                    InetAddress remoteIp = ((InetSocketAddress) client.getRemoteAddress()).getAddress();
                    InetSocketAddress udpAddr = new InetSocketAddress(remoteIp, udpPort);
                    GameState.PlayerSession session = gameState.registerPlayer(playerName, client, udpAddr);
                    System.out.println("[NIO Server] [" + Thread.currentThread().getName() + "] Player joined: "
                            + session.name + " (UDP " + udpAddr + ")");
                } catch (IOException e) {
                    sendToChannel(client, Protocol.MSG_ERROR + "|Could not determine client address");
                }
            }
            case Protocol.CMD_ANSWER -> {
                if (parts.length < 3) {
                    sendToChannel(client, Protocol.MSG_ERROR + "|Invalid ANSWER format");
                    return;
                }
                boolean accepted = gameState.submitAnswer(client, parts[1], parts[2]);
                System.out.println("[NIO Server] [" + Thread.currentThread().getName() + "] ANSWER from "
                        + parts[1].trim() + ": " + parts[2].trim().toUpperCase()
                        + (accepted ? " (accepted)" : " (ignored)"));
            }
            case Protocol.CMD_START -> {
                System.out.println("[NIO Server] [" + Thread.currentThread().getName() + "] START_GAME requested");
                if (!gameState.startGame()) {
                    sendToChannel(client, Protocol.MSG_ERROR + "|Cannot start game right now");
                }
            }
            default -> sendToChannel(client, Protocol.MSG_ERROR + "|Unknown command: " + command);
        }
    }

    public boolean isRunning() {
        return running && nioThread != null && nioThread.isAlive();
    }

    public long getCommandsHandled() {
        return commandsHandled.get();
    }

    /**
     * Broadcasts a newline-framed UTF-8 message to all registered player TCP channels.
     */
    public void broadcast(String message) {
        String framed = message.endsWith("\n") ? message : message + "\n";
        byte[] bytes = framed.getBytes(StandardCharsets.UTF_8);

        for (GameState.PlayerSession player : gameState.getAllPlayers()) {
            SocketChannel channel = player.tcpChannel;
            if (channel == null || !channel.isOpen()) {
                continue;
            }
            try {
                writeFully(channel, bytes);
            } catch (IOException e) {
                System.err.println("[NIO Server] Write failed for " + player.name + ", disconnecting.");
                closeChannelOnly(channel);
            }
        }
    }

    /**
     * Sends a single newline-framed message to one specific client channel.
     */
    public void sendToChannel(SocketChannel channel, String message) {
        if (channel == null || !channel.isOpen()) {
            return;
        }
        String framed = message.endsWith("\n") ? message : message + "\n";
        try {
            writeFully(channel, framed.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            closeChannelOnly(channel);
        }
    }

    private void writeFully(SocketChannel channel, byte[] bytes) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        int zeroWrites = 0;
        synchronized (channel) {
            while (buf.hasRemaining()) {
                int written = channel.write(buf);
                if (written == 0) {
                    zeroWrites++;
                    if (zeroWrites > 200) {
                        throw new IOException("Channel write stalled");
                    }
                    Thread.yield();
                } else {
                    zeroWrites = 0;
                }
            }
        }
    }

    private void closeClient(SelectionKey key, SocketChannel client) {
        if (key != null) {
            key.cancel();
        }
        closeChannelOnly(client);
    }

    private void closeChannelOnly(SocketChannel client) {
        if (client != null) {
            readBuffers.remove(client);
            gameState.removePlayerByChannel(client);
            try {
                client.close();
            } catch (IOException ignored) {
            }
        }
    }

    public void stop() {
        running = false;
        if (selector != null) {
            selector.wakeup();
        }
    }

    private void shutdownResources() {
        for (SocketChannel ch : readBuffers.keySet()) {
            try {
                ch.close();
            } catch (IOException ignored) {
            }
        }
        readBuffers.clear();
        if (serverChannel != null) {
            try {
                serverChannel.close();
            } catch (IOException ignored) {
            }
        }
        if (selector != null) {
            try {
                selector.close();
            } catch (IOException ignored) {
            }
        }
    }
}
