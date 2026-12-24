package com.linconsole.desktop;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Local-network controller server (bidirectional UDP discovery + token-gated TCP channel). */
public final class ConsoleServer {
    public interface Listener {
        void onControllerConnected(int slot, ControllerState state);
        void onControllerDisconnected(int slot);
        void onConsoleMessage(int slot, String type, String[] args);
        void onLog(String message);
    }

    private static final class Client {
        final Socket socket;
        final BufferedWriter out;
        final int slot;
        final String deviceId;
        final String token;
        volatile long lastPing = System.currentTimeMillis();
        Client(Socket s, BufferedWriter o, int slot, String id, String token) {
            this.socket = s; this.out = o; this.slot = slot; this.deviceId = id; this.token = token;
        }
    }

    /** Persisted pairing so a brief Wi-Fi / socket drop can rejoin without re-entering the PIN. */
    private static final class Pairing {
        final int slot;
        final String deviceId, token, nickname;
        volatile long expires;
        Pairing(int slot, String deviceId, String token, String nickname) {
            this.slot = slot; this.deviceId = deviceId; this.token = token; this.nickname = nickname;
            this.expires = System.currentTimeMillis() + 30L * 60 * 1000;
        }
        boolean valid() { return System.currentTimeMillis() < expires; }
    }

    public final ControllerState[] states = new ControllerState[Protocol.MAX_SLOTS];
    private final Map<Integer, Client> clients = new ConcurrentHashMap<Integer, Client>();
    private final Map<String, Pairing> pairings = new ConcurrentHashMap<String, Pairing>();
    private final SecureRandom rnd = new SecureRandom();
    private final Listener listener;
    private final String pcName;
    private final String deviceId;
    private volatile String pin;
    private volatile String activeGame = "home";
    private volatile boolean running;
    private ServerSocket serverSocket;
    private DatagramSocket beaconSocket;
    private Thread acceptThread, beaconThread, discoverThread, watchdogThread;
    private final int tcpPort = Protocol.TCP_PORT;

    public ConsoleServer(String pcName, String pin, Listener listener) {
        this.pcName = pcName;
        this.pin = pin;
        this.listener = listener;
        this.deviceId = "LC-" + randomHex(4).toUpperCase();
        for (int i = 0; i < Protocol.MAX_SLOTS; i++) states[i] = new ControllerState(i);
    }

    public void start() {
        if (running) return;
        running = true;
        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress(tcpPort));
        } catch (IOException e) {
            listener.onLog("TCP bind failed on " + tcpPort + ": " + e.getMessage());
            running = false;
            return;
        }
        try {
            beaconSocket = new DatagramSocket(null);
            beaconSocket.setReuseAddress(true);
            beaconSocket.setBroadcast(true);
            beaconSocket.bind(new InetSocketAddress(Protocol.UDP_PORT));
        } catch (SocketException e) {
            beaconSocket = null;
            listener.onLog("UDP discovery unavailable: " + e.getMessage());
        }
        acceptThread = new Thread(this::acceptLoop, "LC-Accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        if (beaconSocket != null) {
            discoverThread = new Thread(this::discoverLoop, "LC-Discover");
            discoverThread.setDaemon(true);
            discoverThread.start();
            beaconThread = new Thread(this::beaconLoop, "LC-Beacon");
            beaconThread.setDaemon(true);
            beaconThread.start();
        }
        watchdogThread = new Thread(this::watchdogLoop, "LC-Watchdog");
        watchdogThread.setDaemon(true);
        watchdogThread.start();
        listener.onLog("Console ready: " + joinLanIps() + " | PIN " + pin);
    }

    public void stop() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) {}
        try { if (beaconSocket != null) beaconSocket.close(); } catch (Exception ignored) {}
        for (Client c : new ArrayList<Client>(clients.values())) {
            try { c.socket.close(); } catch (Exception ignored) {}
        }
        clients.clear();
        // Give lingering accepted sockets a moment to release the local TCP port on restart
        try { Thread.sleep(150); } catch (InterruptedException ignored) {}
        pairings.clear();
        for (ControllerState s : states) s.clear();
    }

    public String getPin() { return pin; }
    public void setPin(String newPin) { this.pin = newPin; }
    public void setActiveGame(String id) { this.activeGame = id; }
    public String getDeviceId() { return deviceId; }
    public int getTcpPort() { return tcpPort; }
    public int connectedCount() { return clients.size(); }
    public boolean isConnected(int slot) { return clients.containsKey(slot); }
    public List<String> getLanIps() { return localLanIps(); }

    public void disconnectSlot(int slot, String reason) {
        Client c = clients.remove(slot);
        if (c != null) {
            send(c, Protocol.S_KICK, reason);
            try { c.socket.close(); } catch (Exception ignored) {}
            states[slot].clear();
            listener.onControllerDisconnected(slot);
            listener.onLog("Disconnected " + c.deviceId + " (P" + (slot + 1) + ", " + reason + ")");
        }
    }

    public void buzz(int slot, int durationMs) {
        broadcast(Protocol.S_BUZZ, String.valueOf(Math.max(20, Math.min(1000, durationMs))), "0");
    }

    public void broadcast(String type, String... args) {
        String line = Protocol.join(type, args);
        for (Client c : clients.values()) send(c, line);
    }

    public void sendHud(String line1, String line2, String line3) {
        broadcast(Protocol.S_HUD, line1, line2, line3);
    }

    public void announceGame(String id, String title) {
        activeGame = id;
        broadcast(Protocol.S_LAUNCH, id, title);
    }

    private static void send(Client c, String type, String... args) {
        send(c, Protocol.join(type, args));
    }

    private static void send(Client c, String line) {
        try {
            synchronized (c.out) {
                c.out.write(line);
                c.out.write('\n');
                c.out.flush();
            }
        } catch (Exception ignored) {}
    }

    private void acceptLoop() {
        while (running) {
            try {
                final Socket sock = serverSocket.accept();
                Thread t = new Thread(() -> handleClient(sock), "LC-Client");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) {
                if (!running) break;
            }
        }
    }

    private byte[] beaconBytes() {
        return Protocol.join(Protocol.S_BEACON, Protocol.MAGIC, pcName,
                String.valueOf(tcpPort), deviceId, pin, activeGame,
                String.valueOf(clients.size())) .concat("\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    /** Answer unicast DISCOVER probes immediately with a BEACON from the receiving interface IP. */
    private void discoverLoop() {
        byte[] buf = new byte[1024];
        while (running && beaconSocket != null) {
            try {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                beaconSocket.receive(pkt);
                String msg = new String(pkt.getData(), 0, pkt.getLength(), "UTF-8").trim();
                String[] a = Protocol.split(msg);
                if (a.length < 1 || !Protocol.C_DISCOVER.equals(a[0])) continue;
                String ip = pkt.getAddress().getHostAddress();
                if (!Protocol.isPrivateLan(ip)) continue;
                byte[] reply = beaconBytes();
                DatagramPacket out = new DatagramPacket(reply, reply.length, pkt.getAddress(), pkt.getPort());
                beaconSocket.send(out);
                listener.onLog("Discovery probe from " + ip + " -> sent BEACON");
            } catch (Exception e) {
                if (!running) break;
            }
        }
    }

    /** Broadcast beacons on every LAN interface (and 255.255.255.255) so phones on any subnet find us. */
    private void beaconLoop() {
        while (running) {
            try {
                byte[] buf = beaconBytes();
                for (InetAddress addr : broadcastTargets()) {
                    try {
                        DatagramPacket pkt = new DatagramPacket(buf, buf.length, addr, Protocol.UDP_PORT);
                        beaconSocket.send(pkt);
                    } catch (Exception ignored) {}
                }
            } catch (Exception ignored) {}
            try { Thread.sleep(1200); } catch (InterruptedException e) { break; }
        }
    }

    private static List<InetAddress> broadcastTargets() {
        List<InetAddress> out = new ArrayList<InetAddress>();
        try { out.add(InetAddress.getByName("255.255.255.255")); } catch (Exception ignored) {}
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                    InetAddress ip = ia.getAddress();
                    if (!(ip instanceof Inet4Address) || ip.isLoopbackAddress() || ip.isLinkLocalAddress()) continue;
                    byte[] addr = ip.getAddress();
                    byte[] mask = ia.getBroadcast() != null ? ia.getBroadcast().getAddress() : null;
                    if (mask != null) {
                        try { out.add(InetAddress.getByAddress(mask)); continue; } catch (Exception ignored) {}
                    }
                    short prefix = ia.getNetworkPrefixLength();
                    if (prefix <= 0 || prefix >= 32) continue;
                    int m = 0xffffffff << (32 - prefix);
                    byte[] bcast = new byte[4];
                    for (int i = 0; i < 4; i++) bcast[i] = (byte) ((addr[i] & 0xff) | ((m >>> (24 - 8 * i)) & 0xff));
                    try { out.add(InetAddress.getByAddress(bcast)); } catch (Exception ignored) {}
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    private static List<String> localLanIps() {
        List<String> out = new ArrayList<String>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                String n = ni.getName().toLowerCase();
                if (n.startsWith("docker") || n.startsWith("veth") || n.startsWith("virbr")
                        || n.startsWith("tun") || n.startsWith("tap") || n.startsWith("ppp")) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && Protocol.isPrivateLan(a.getHostAddress())
                            && !a.isLinkLocalAddress()) out.add(a.getHostAddress());
                }
            }
        } catch (Exception ignored) {}
        if (out.isEmpty()) out.add("127.0.0.1");
        return out;
    }

    private String joinLanIps() {
        StringBuilder sb = new StringBuilder();
        for (String ip : localLanIps()) { if (sb.length() > 0) sb.append(", "); sb.append(ip); }
        return sb.toString();
    }

    private void watchdogLoop() {
        while (running) {
            long now = System.currentTimeMillis();
            for (Client c : new ArrayList<Client>(clients.values())) {
                if (now - c.lastPing > 9000) disconnectSlot(c.slot, "timeout");
            }
            for (Pairing p : new ArrayList<Pairing>(pairings.values())) {
                if (now - p.expires > 0 && !clients.containsKey(p.slot)) pairings.remove(key(p.deviceId, p.token));
            }
            try { Thread.sleep(1500); } catch (InterruptedException e) { break; }
        }
    }

    private static String key(String id, String token) { return id + "|" + token; }

    private void handleClient(Socket sock) {
        String remoteIp = sock.getInetAddress().getHostAddress();
        if (!Protocol.isPrivateLan(remoteIp)) {
            listener.onLog("Rejected non-LAN connection from " + remoteIp);
            try { sock.close(); } catch (Exception ignored) {}
            return;
        }
        Client cl = null;
        try {
            sock.setTcpNoDelay(true);
            sock.setSoTimeout(12000); // handshake only; removed once paired
            BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), "UTF-8"));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(sock.getOutputStream(), "UTF-8"));

            String line = in.readLine();
            if (line == null) { sock.close(); return; }
            String[] parts = Protocol.split(line);
            String cmd = parts.length > 0 ? parts[0] : "";
            Client client = null;

            if (Protocol.C_PAIR.equals(cmd)) {
                if (parts.length < 4) { sendRaw(out, Protocol.join(Protocol.S_PAIR_FAIL, "bad-request")); sock.close(); return; }
                String id = parts[1], nickname = parts[2], suppliedPin = parts[3].trim();
                if (!pin.equals(suppliedPin)) {
                    sendRaw(out, Protocol.join(Protocol.S_PAIR_FAIL, "wrong-pin"));
                    listener.onLog("Wrong PIN from " + remoteIp);
                    sock.close(); return;
                }
                int slot = freeSlot();
                if (slot < 0) {
                    sendRaw(out, Protocol.join(Protocol.S_PAIR_FAIL, "console-full"));
                    sock.close(); return;
                }
                String token = randomHex(12);
                Pairing pairing = new Pairing(slot, id, token, nickname);
                pairings.put(key(id, token), pairing);
                // If this device had an older token, drop it
                for (Pairing old : new ArrayList<Pairing>(pairings.values())) {
                    if (old != pairing && old.deviceId.equals(id)) pairings.remove(key(old.deviceId, old.token));
                }
                ControllerState st = states[slot];
                st.reset(id, nickname, remoteIp);
                client = new Client(sock, out, slot, id, token);
                clients.put(slot, client);
                sock.setSoTimeout(0);
                send(client, Protocol.S_PAIR_OK, token, String.valueOf(slot), pin);
                listener.onControllerConnected(slot, st);
                listener.onLog("Paired " + nickname + " as P" + (slot + 1) + " (" + remoteIp + ")");
            } else if (Protocol.C_JOIN.equals(cmd)) {
                if (parts.length < 3) { sendRaw(out, Protocol.join(Protocol.S_JOIN_FAIL, "bad-request")); sock.close(); return; }
                String id = parts[1], token = parts[2];
                Pairing pairing = pairings.get(key(id, token));
                if (pairing == null) {
                    // Fallback for clients still using a live token
                    for (Client c : clients.values()) {
                        if (c.deviceId.equals(id) && c.token.equals(token)) {
                            pairing = new Pairing(c.slot, id, token, states[c.slot].name);
                            pairings.put(key(id, token), pairing);
                            break;
                        }
                    }
                }
                if (pairing == null || !pairing.valid()) {
                    sendRaw(out, Protocol.join(Protocol.S_JOIN_FAIL, "not-paired"));
                    sock.close(); return;
                }
                int slot = pairing.slot;
                pairing.expires = System.currentTimeMillis() + 30L * 60 * 1000;
                Client prev = clients.get(slot);
                if (prev != null && prev.socket != sock) {
                    try { prev.socket.close(); } catch (Exception ignored) {}
                }
                client = new Client(sock, out, slot, id, token);
                clients.put(slot, client);
                states[slot].reset(id, pairing.nickname, remoteIp);
                sock.setSoTimeout(0);
                send(client, Protocol.S_JOIN_OK, String.valueOf(slot), activeGame, pin, pcName);
                listener.onControllerConnected(slot, states[slot]);
                listener.onLog("Reconnected P" + (slot + 1) + " (" + remoteIp + ")");
            } else {
                sendRaw(out, Protocol.join(Protocol.S_JOIN_FAIL, "pair-first"));
                sock.close(); return;
            }

            cl = client;
            String msg;
            while (running && (msg = in.readLine()) != null) {
                long now = System.currentTimeMillis();
                long gap = now - cl.lastPing;
                cl.lastPing = now;
                String[] a = Protocol.split(msg);
                if (a.length == 0) continue;
                String type = a[0];
                int slot = cl.slot;
                if (Protocol.C_JOIN.equals(type)) {
                    if (a.length >= 3 && cl.deviceId.equals(a[1]) && cl.token.equals(a[2])) {
                        send(cl, Protocol.S_JOIN_OK, String.valueOf(slot), activeGame, pin, pcName);
                    } else {
                        send(cl, Protocol.S_JOIN_FAIL, "bad-token");
                    }
                } else if (Protocol.C_STATE.equals(type)) {
                    if (a.length >= 13) {
                        long latency = Math.max(0, Math.min(999, gap));
                        states[slot].updateState(
                                Protocol.d(a, 1, 0), Protocol.d(a, 2, 0), Protocol.d(a, 3, 0),
                                Protocol.d(a, 4, 0), Protocol.d(a, 5, 9.81), Protocol.d(a, 6, 0),
                                Protocol.d(a, 7, 0), Protocol.d(a, 8, 0), Protocol.d(a, 9, 0),
                                Protocol.d(a, 10, 0), Protocol.d(a, 11, 0),
                                Protocol.l(a, 12, 0), latency,
                                Protocol.d(a, 13, 0), Protocol.d(a, 14, 0),
                                Protocol.d(a, 15, 0), Protocol.d(a, 16, 0));
                    }
                } else if (Protocol.C_SLICE.equals(type)) {
                    if (a.length >= 5) {
                        states[slot].addSlice(Protocol.d(a, 1, 0), Protocol.d(a, 2, 0),
                                Protocol.d(a, 3, 0), Protocol.d(a, 4, 0));
                    }
                } else if (Protocol.C_MOTION.equals(type)) {
                    if (a.length >= 2) {
                        states[slot].addMotion(a[1], Protocol.d(a, 2, 1),
                                Protocol.d(a, 3, 0), Protocol.d(a, 4, 0));
                    }
                } else if (Protocol.C_EVENT.equals(type)) {
                    if (a.length >= 2) {
                        String[] ev = new String[a.length - 1];
                        System.arraycopy(a, 1, ev, 0, ev.length);
                        states[slot].addEvent(ev);
                        listener.onConsoleMessage(slot, ev[0], ev);
                    }
                } else if (Protocol.C_TAP.equals(type)) {
                    states[slot].addMotion("TAP", 1, Protocol.d(a, 1, 0.5), Protocol.d(a, 2, 0.5));
                } else if (Protocol.C_PING.equals(type)) {
                    send(cl, Protocol.S_PONG);
                } else if (Protocol.C_BYE.equals(type)) {
                    break;
                }
            }
        } catch (Exception e) {
            // connection closed
        } finally {
            if (cl != null && clients.get(cl.slot) == cl) {
                clients.remove(cl.slot);
                states[cl.slot].clear();
                listener.onControllerDisconnected(cl.slot);
                listener.onLog("P" + (cl.slot + 1) + " disconnected (token kept for auto-rejoin)");
            }
            try { sock.close(); } catch (Exception ignored) {}
        }
    }

    private boolean hasLivePairing(int slot) {
        for (Pairing p : pairings.values()) {
            if (p.slot == slot && p.valid()) return true;
        }
        return false;
    }

    private int freeSlot() {
        for (int i = 0; i < Protocol.MAX_SLOTS; i++) {
            if (!clients.containsKey(i) && !hasLivePairing(i)) return i;
        }
        return -1;
    }

    private static void sendRaw(BufferedWriter out, String line) {
        try { out.write(line); out.write('\n'); out.flush(); } catch (Exception ignored) {}
    }

    private String randomHex(int bytes) {
        byte[] b = new byte[bytes];
        rnd.nextBytes(b);
        StringBuilder sb = new StringBuilder(bytes * 2);
        for (byte x : b) sb.append(String.format("%02x", x & 0xff));
        return sb.toString();
    }

    /** Generate a fresh 6-digit pairing PIN. */
    public static String newPin() {
        return String.format("%06d", new SecureRandom().nextInt(1000000));
    }
}
