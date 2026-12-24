package com.linconsole.desktop;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Local-network controller server (UDP discovery + paired TCP control channel). */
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

    public final ControllerState[] states = new ControllerState[Protocol.MAX_SLOTS];
    private final Map<Integer, Client> clients = new ConcurrentHashMap<Integer, Client>();
    private final SecureRandom rnd = new SecureRandom();
    private final Listener listener;
    private final String pcName;
    private final String deviceId;
    private volatile String pin;
    private volatile String activeGame = "home";
    private volatile boolean running;
    private ServerSocket serverSocket;
    private DatagramSocket beaconSocket;
    private Thread acceptThread, beaconThread, watchdogThread;
    private int tcpPort = Protocol.TCP_PORT;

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
            // Port may be taken by another instance; still accept TCP connections.
            beaconSocket = null;
            listener.onLog("UDP beacon unavailable: " + e.getMessage());
        }
        acceptThread = new Thread(this::acceptLoop, "LC-Accept");
        acceptThread.setDaemon(true);
        acceptThread.start();
        if (beaconSocket != null) {
            beaconThread = new Thread(this::beaconLoop, "LC-Beacon");
            beaconThread.setDaemon(true);
            beaconThread.start();
        }
        watchdogThread = new Thread(this::watchdogLoop, "LC-Watchdog");
        watchdogThread.setDaemon(true);
        watchdogThread.start();
        listener.onLog("Console ready on LAN port " + tcpPort + " (PIN " + pin + ")");
    }

    public void stop() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (Exception ignored) {}
        try { if (beaconSocket != null) beaconSocket.close(); } catch (Exception ignored) {}
        for (Client c : new ArrayList<Client>(clients.values())) {
            try { c.socket.close(); } catch (Exception ignored) {}
        }
        clients.clear();
        for (ControllerState s : states) s.clear();
    }

    public String getPin() { return pin; }
    public void setPin(String newPin) { this.pin = newPin; }
    public void setActiveGame(String id) { this.activeGame = id; }
    public String getDeviceId() { return deviceId; }
    public int getTcpPort() { return tcpPort; }
    public int connectedCount() { return clients.size(); }
    public boolean isConnected(int slot) { return clients.containsKey(slot); }

    public void disconnectSlot(int slot, String reason) {
        Client c = clients.remove(slot);
        if (c != null) {
            send(c, Protocol.S_KICK, reason);
            try { c.socket.close(); } catch (Exception ignored) {}
            states[slot].clear();
            listener.onControllerDisconnected(slot);
            listener.onLog("Disconnected " + states[slot].name + " (" + reason + ")");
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

    private void beaconLoop() {
        byte[] buf = new byte[0];
        while (running) {
            try {
                String msg = Protocol.join(Protocol.S_BEACON, Protocol.MAGIC, pcName,
                        String.valueOf(tcpPort), deviceId, pin, activeGame,
                        String.valueOf(clients.size())) + "\n";
                buf = msg.getBytes("UTF-8");
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                pkt.setAddress(InetAddress.getByName("255.255.255.255"));
                pkt.setPort(Protocol.UDP_PORT);
                beaconSocket.send(pkt);
            } catch (Exception e) {
                // ignore transient broadcast errors
            }
            try { Thread.sleep(1200); } catch (InterruptedException e) { break; }
        }
    }

    private void watchdogLoop() {
        while (running) {
            long now = System.currentTimeMillis();
            for (Client c : new ArrayList<Client>(clients.values())) {
                if (now - c.lastPing > 8000) {
                    disconnectSlot(c.slot, "timeout");
                }
            }
            try { Thread.sleep(1500); } catch (InterruptedException e) { break; }
        }
    }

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
            sock.setSoTimeout(12000);
            BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), "UTF-8"));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(sock.getOutputStream(), "UTF-8"));

            // First message must be PAIR or JOIN (token gating like LINKCTRL)
            String line = in.readLine();
            if (line == null) { sock.close(); return; }
            String[] parts = Protocol.split(line);
            String cmd = parts.length > 0 ? parts[0] : "";
            Client client = null;

            if (Protocol.C_PAIR.equals(cmd)) {
                if (parts.length < 4) { sendRaw(out, Protocol.join(Protocol.S_PAIR_FAIL, "bad-request")); sock.close(); return; }
                String id = parts[1], nickname = parts[2], suppliedPin = parts[3];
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
                ControllerState st = states[slot];
                st.reset(id, nickname, remoteIp);
                client = new Client(sock, out, slot, id, token);
                clients.put(slot, client);
                send(client, Protocol.S_PAIR_OK, token, String.valueOf(slot), pin);
                listener.onControllerConnected(slot, st);
                listener.onLog("Paired " + nickname + " as P" + (slot + 1) + " (" + remoteIp + ")");
            } else if (Protocol.C_JOIN.equals(cmd)) {
                if (parts.length < 3) { sendRaw(out, Protocol.join(Protocol.S_JOIN_FAIL, "bad-request")); sock.close(); return; }
                String id = parts[1], token = parts[2];
                int slot = -1;
                for (Client c : clients.values()) {
                    if (c.deviceId.equals(id) && c.token.equals(token)) { slot = c.slot; break; }
                }
                if (slot < 0) {
                    sendRaw(out, Protocol.join(Protocol.S_JOIN_FAIL, "not-paired"));
                    sock.close(); return;
                }
                client = clients.get(slot);
                // Replace previous socket for this slot (unless it is this same connection)
                if (client.socket != sock) {
                    try { client.socket.close(); } catch (Exception ignored) {}
                }
                client = new Client(sock, out, slot, id, token);
                clients.put(slot, client);
                states[slot].ip = remoteIp;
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
                                Protocol.l(a, 12, 0), latency);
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
                listener.onLog("P" + (cl.slot + 1) + " disconnected");
            }
            try { sock.close(); } catch (Exception ignored) {}
        }
    }

    private int freeSlot() {
        for (int i = 0; i < Protocol.MAX_SLOTS; i++) {
            if (!clients.containsKey(i)) return i;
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
