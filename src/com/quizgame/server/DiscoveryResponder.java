package com.quizgame.server;

import com.quizgame.common.Protocol;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;

/**
 * [Concept 1] Addressing & UDP Broadcast Discovery Responder.
 * Inspects local NetworkInterfaces to advertise the host's IPv4 address over UDP port 5003.
 */
public class DiscoveryResponder implements Runnable {

    private final String advertisedIp;
    private volatile boolean running = true;
    private DatagramSocket socket;

    public DiscoveryResponder() {
        this.advertisedIp = resolveBestLocalIpv4();
    }

    public String getAdvertisedIp() {
        return advertisedIp;
    }

    /**
     * Enumerates all active NetworkInterfaces and selects the best non-loopback IPv4 LAN address,
     * preferring physical LAN/Wi-Fi adapters over virtual host-only interfaces.
     */
    private String resolveBestLocalIpv4() {
        String preferredLanCandidate = null;
        String virtualLanCandidate = null;
        String anyNonLoopbackCandidate = null;

        System.out.println("[Discovery] Enumerating local NetworkInterfaces:");
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface nif = interfaces.nextElement();
                if (!nif.isUp()) {
                    continue;
                }
                String displayLower = nif.getDisplayName() == null ? "" : nif.getDisplayName().toLowerCase();
                boolean looksVirtual = nif.isVirtual()
                        || displayLower.contains("virtualbox")
                        || displayLower.contains("host-only")
                        || displayLower.contains("vmware")
                        || displayLower.contains("hyper-v")
                        || displayLower.contains("vethernet");

                Enumeration<InetAddress> addresses = nif.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress addr = addresses.nextElement();
                    if (addr instanceof Inet4Address) {
                        System.out.printf("  - %-20s (%s) IPv4=%s loopback=%b siteLocal=%b%n",
                                nif.getName(), nif.getDisplayName(),
                                addr.getHostAddress(), addr.isLoopbackAddress(), addr.isSiteLocalAddress());

                        if (!addr.isLoopbackAddress()) {
                            if (addr.isSiteLocalAddress()) {
                                if (!looksVirtual && preferredLanCandidate == null) {
                                    preferredLanCandidate = addr.getHostAddress();
                                } else if (looksVirtual && virtualLanCandidate == null) {
                                    virtualLanCandidate = addr.getHostAddress();
                                }
                            } else if (anyNonLoopbackCandidate == null) {
                                anyNonLoopbackCandidate = addr.getHostAddress();
                            }
                        }
                    }
                }
            }
        } catch (SocketException e) {
            System.err.println("[Discovery] Error enumerating network interfaces: " + e.getMessage());
        }

        if (preferredLanCandidate != null) {
            return preferredLanCandidate;
        }
        if (virtualLanCandidate != null) {
            return virtualLanCandidate;
        }
        if (anyNonLoopbackCandidate != null) {
            return anyNonLoopbackCandidate;
        }
        try {
            return InetAddress.getLocalHost().getHostAddress();
        } catch (Exception e) {
            return "127.0.0.1";
        }
    }

    @Override
    public void run() {
        try (DatagramSocket ds = new DatagramSocket(null)) {
            ds.setReuseAddress(true);
            ds.setBroadcast(true);
            ds.setSoTimeout(500);
            ds.bind(new InetSocketAddress(Protocol.UDP_DISCOVERY_PORT));
            this.socket = ds;

            System.out.println("[Discovery] Listening for UDP broadcasts on port "
                    + Protocol.UDP_DISCOVERY_PORT + " (Advertising IP: " + advertisedIp + ")");

            byte[] buffer = new byte[512];
            while (running) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    ds.receive(packet);
                } catch (SocketTimeoutException ignored) {
                    continue;
                }

                String request = new String(packet.getData(), packet.getOffset(), packet.getLength(), StandardCharsets.UTF_8).trim();
                if (Protocol.DISCOVER_REQ.equals(request)) {
                    String response = String.join("|",
                            Protocol.DISCOVER_RES,
                            advertisedIp,
                            String.valueOf(Protocol.NIO_GAME_PORT),
                            String.valueOf(Protocol.BLOCKING_RECEIPT_PORT),
                            String.valueOf(Protocol.HTTP_WEB_PORT)
                    );
                    byte[] replyBytes = response.getBytes(StandardCharsets.UTF_8);
                    DatagramPacket replyPacket = new DatagramPacket(
                            replyBytes,
                            replyBytes.length,
                            packet.getAddress(),
                            packet.getPort()
                    );
                    ds.send(replyPacket);
                    System.out.println("[Discovery] Replied to " + packet.getAddress().getHostAddress()
                            + ":" + packet.getPort() + " -> " + response);
                }
            }
        } catch (IOException e) {
            if (running) {
                System.err.println("[Discovery] Responder error: " + e.getMessage());
            }
        }
    }

    public void stop() {
        running = false;
        if (socket != null && !socket.isClosed()) {
            socket.close();
        }
    }
}
