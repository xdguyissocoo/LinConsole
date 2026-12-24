package com.linconsole.controller;

import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Bidirectional LAN console discovery + token-gated TCP controller channel. */
public final class ControllerClient {
    public static final class ConsoleInfo {
        public String name, ip, deviceId, pin, gameId;
        public int tcpPort, slotsUsed;
        public long lastSeen;
        public ConsoleInfo(String[] a, String ip) {
            // BEACON|MAGIC|name|tcpPort|deviceId|pin|gameId|slotsUsed
            this.name = a.length > 2 ? a[2] : "LinConsole";
            this.tcpPort = Protocol.i(a, 3, Protocol.TCP_PORT);
            this.deviceId = a.length > 4 ? a[4] : "";
            this.pin = a.length > 5 ? a[5] : "";
            this.gameId = a.length > 6 ? a[6] : "home";
            this.slotsUsed = Protocol.i(a, 7, 0);
            this.ip = ip;
            this.lastSeen = System.currentTimeMillis();
        }
    }

    public interface Listener {
        void onDiscovery(List<ConsoleInfo> consoles);
        void onStatus(String status, boolean connected);
        void onMessage(String type, String[] args);
    }

    private final String deviceId;
    private final Listener listener;
    private final Map<String, ConsoleInfo> discovered = new ConcurrentHashMap<String, ConsoleInfo>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler worker;
    private final List<String> probeTargets = new ArrayList<String>();

    private DatagramSocket discoverySocket;
    private WifiManager.MulticastLock multicastLock;
    private volatile boolean running, connected;
    private volatile Socket socket;
    private volatile BufferedWriter writer;
    private volatile String token = "", nickname = "Wii Remote", pcIp = "";
    private volatile int slot = -1, pcPort = Protocol.TCP_PORT;
    private final Object writeLock = new Object();

    public ControllerClient(String deviceId, String nickname, Listener listener) {
        this.deviceId = deviceId;
        this.nickname = nickname;
        this.listener = listener;
        android.os.HandlerThread th = new android.os.HandlerThread("LC-Net");
        th.start();
        worker = new Handler(th.getLooper());
    }

    public void setMulticastLock(WifiManager.MulticastLock lock) { this.multicastLock = lock; }
    public void addProbeTarget(String ip) {
        if (ip != null && !ip.isEmpty() && !probeTargets.contains(ip)) probeTargets.add(ip);
    }

    public void startDiscovery() {
        running = true;
        acquireLock();
        try {
            discoverySocket = new DatagramSocket(null);
            discoverySocket.setReuseAddress(true);
            discoverySocket.setBroadcast(true);
            discoverySocket.bind(new InetSocketAddress(Protocol.UDP_PORT));
        } catch (Exception e) {
            try { if (discoverySocket != null) discoverySocket.close(); } catch (Exception ignored) {}
            discoverySocket = null;
            status("Discovery socket unavailable - enter PC IP manually", false);
        }
        if (discoverySocket != null) worker.post(this::discoverLoop);
        worker.post(this::keepAliveLoop);
    }

    private void acquireLock() {
        try { if (multicastLock != null && !multicastLock.isHeld()) multicastLock.acquire(); }
        catch (Exception ignored) {}
    }

    /** Forget the pairing and stop all networking (used by Disconnect). */
    public void disconnect() {
        token = "";
        closeSocket();
        connected = false;
    }

    public void stop() {
        running = false;
        connected = false;
        closeSocket();
        if (discoverySocket != null) { try { discoverySocket.close(); } catch (Exception ignored) {} discoverySocket = null; }
    }

    public boolean isConnected() { return connected; }
    public int getSlot() { return slot; }
    public String getToken() { return token; }
    public String getPcIp() { return pcIp; }
    public List<ConsoleInfo> getConsoles() { return new ArrayList<ConsoleInfo>(discovered.values()); }

    /** Pair with a console using the 6-digit PIN shown on the TV/PC screen. */
    public void connect(final String ip, final int port, final String pin, final String nick) {
        this.nickname = nick == null || nick.isEmpty() ? "Wii Remote" : nick;
        this.pcIp = ip;
        this.pcPort = port > 0 ? port : Protocol.TCP_PORT;
        this.token = "";
        addProbeTarget(ip);
        worker.post(() -> doConnect(ip, pcPort, pin));
    }

    /** Reconnect with an existing pairing token (no PIN needed). */
    public void reconnect() {
        if (token.isEmpty() || pcIp.isEmpty()) return;
        worker.post(() -> doJoin(pcIp, pcPort, token));
    }

    private void doConnect(String ip, int port, String pin) {
        status("Connecting to " + ip + ":" + port + "...", false);
        Socket s = null;
        try {
            s = new Socket();
            s.connect(new InetSocketAddress(ip, port > 0 ? port : Protocol.TCP_PORT), 4000);
            s.setTcpNoDelay(true);
            s.setSoTimeout(6000);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"));
            sendRaw(out, Protocol.join(Protocol.C_PAIR, deviceId, nickname, pin));
            String line = in.readLine();
            String[] a = Protocol.split(line);
            if (a.length < 1 || !Protocol.S_PAIR_OK.equals(a[0])) {
                String code = a.length > 1 ? a[1] : "no-response";
                String reason = "wrong-pin".equals(code) ? "Wrong PIN - check TV screen and press R for a new one"
                        : "console-full".equals(code) ? "All 4 controller slots are in use"
                        : "Pair failed: " + code;
                status(reason, false);
                s.close();
                return;
            }
            String newToken = a[1];
            int newSlot = Protocol.i(a, 2, 0);
            s.setSoTimeout(0);
            startSession(s, in, out, newToken, newSlot);
            status("Paired as P" + (newSlot + 1) + "  •  " + ip, true);
        } catch (java.net.SocketTimeoutException e) {
            status("Timed out connecting to " + ip + " - check PC IP / firewall", false);
            try { if (s != null) s.close(); } catch (Exception ignored) {}
        } catch (Exception e) {
            status("Connect failed: " + e.getMessage(), false);
            try { if (s != null) s.close(); } catch (Exception ignored) {}
        }
    }

    private void doJoin(String ip, int port, String tok) {
        Socket s = null;
        try {
            s = new Socket();
            s.connect(new InetSocketAddress(ip, port > 0 ? port : Protocol.TCP_PORT), 3000);
            s.setTcpNoDelay(true);
            s.setSoTimeout(5000);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"));
            sendRaw(out, Protocol.join(Protocol.C_JOIN, deviceId, tok));
            String line = in.readLine();
            String[] a = Protocol.split(line);
            if (a.length < 1 || !Protocol.S_JOIN_OK.equals(a[0])) {
                s.close();
                if (a.length > 1 && "not-paired".equals(a[1])) {
                    this.token = "";
                    status("Pairing expired - tap CONNECT with the PIN", false);
                } else {
                    status("Reconnect rejected - tap CONNECT with the PIN", false);
                }
                return;
            }
            s.setSoTimeout(0);
            int sl = Protocol.i(a, 1, 0);
            startSession(s, in, out, tok, sl);
            status("Reconnected as P" + (sl + 1) + "  •  " + ip, true);
        } catch (Exception e) {
            try { if (s != null) s.close(); } catch (Exception ignored) {}
            status("Waiting for console (" + ip + ")...", false);
        }
    }

    private void startSession(Socket s, BufferedReader in, BufferedWriter out, String tok, int sl) {
        closeSocket();
        this.socket = s;
        this.writer = out;
        this.token = tok;
        this.slot = sl;
        this.connected = true;
        worker.post(() -> readLoop(s, in));
    }

    private void readLoop(Socket s, BufferedReader in) {
        try {
            String line;
            while (running && (line = in.readLine()) != null) {
                String[] a = Protocol.split(line);
                if (a.length == 0) continue;
                if (Protocol.S_KICK.equals(a[0])) {
                    status("Disconnected by console", false);
                    message(a[0], a);
                    break;
                }
                message(a[0], a);
            }
        } catch (Exception ignored) {}
        if (socket == s) {
            connected = false;
            socket = null;
            writer = null;
            // Keep token so keepAliveLoop can transparently rejoin after a Wi-Fi blip
            status(token.isEmpty() ? "Disconnected - tap CONNECT to pair" : "Connection lost - reconnecting...", false);
            message("DISCONNECTED", new String[0]);
        }
        try { s.close(); } catch (Exception ignored) {}
    }

    private void discoverLoop() {
        byte[] buf = new byte[1024];
        long lastProbe = 0;
        while (running && discoverySocket != null) {
            try {
                long now = System.currentTimeMillis();
                if (now - lastProbe > 1400) {
                    lastProbe = now;
                    sendProbes();
                }
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                discoverySocket.receive(pkt);
                String msg = new String(pkt.getData(), 0, pkt.getLength(), "UTF-8").trim();
                String[] a = Protocol.split(msg);
                if (a.length >= 2 && Protocol.S_BEACON.equals(a[0]) && Protocol.MAGIC.equals(a[1])) {
                    ConsoleInfo info = new ConsoleInfo(a, pkt.getAddress().getHostAddress());
                    discovered.put(info.ip, info);
                    // Remember the exact IP the beacon came from for deterministic TCP pairing
                    addProbeTarget(info.ip);
                    publishDiscovery();
                }
            } catch (Exception e) {
                if (!running) break;
            }
        }
    }

    private void sendProbes() {
        try {
            byte[] probe = (Protocol.C_DISCOVER + "\n").getBytes(StandardCharsets.UTF_8);
            List<String> targets = new ArrayList<String>(probeTargets);
            targets.add("255.255.255.255");
            for (String t : targets) {
                try {
                    DatagramPacket p = new DatagramPacket(probe, probe.length, InetAddress.getByName(t), Protocol.UDP_PORT);
                    discoverySocket.send(p);
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
    }

    private void keepAliveLoop() {
        while (running) {
            try { Thread.sleep(1200); } catch (InterruptedException e) { break; }
            acquireLock();
            Iterator<ConsoleInfo> it = discovered.values().iterator();
            boolean changed = false;
            while (it.hasNext()) {
                if (System.currentTimeMillis() - it.next().lastSeen > 7000) { it.remove(); changed = true; }
            }
            if (changed) publishDiscovery();
            if (connected) {
                send(Protocol.join(Protocol.C_PING));
            } else if (!token.isEmpty() && !pcIp.isEmpty()) {
                doJoin(pcIp, pcPort, token);
            }
        }
    }

    private void publishDiscovery() {
        final List<ConsoleInfo> list = getConsoles();
        main.post(() -> listener.onDiscovery(list));
    }

    private void status(final String s, final boolean conn) {
        main.post(() -> listener.onStatus(s, conn));
    }

    private void message(final String type, final String[] args) {
        main.post(() -> listener.onMessage(type, args));
    }

    public void send(String line) {
        BufferedWriter w = writer;
        if (w == null || !connected) return;
        synchronized (writeLock) {
            try {
                w.write(line);
                w.write('\n');
                w.flush();
            } catch (Exception e) {
                connected = false;
            }
        }
    }

    public void sendState(double tiltX, double tiltY, double yaw,
                          double ax, double ay, double az,
                          double gx, double gy, double gz,
                          double stickX, double stickY, long buttons,
                          double pointerX, double pointerY, double roll, double pitch) {
        send(Protocol.join(Protocol.C_STATE,
                String.valueOf(tiltX), String.valueOf(tiltY), String.valueOf(yaw),
                String.valueOf(ax), String.valueOf(ay), String.valueOf(az),
                String.valueOf(gx), String.valueOf(gy), String.valueOf(gz),
                String.valueOf(stickX), String.valueOf(stickY), String.valueOf(buttons),
                String.valueOf(pointerX), String.valueOf(pointerY), String.valueOf(roll), String.valueOf(pitch)));
    }

    public void sendState(double tiltX, double tiltY, double yaw,
                          double ax, double ay, double az,
                          double gx, double gy, double gz,
                          double stickX, double stickY, long buttons) {
        sendState(tiltX, tiltY, yaw, ax, ay, az, gx, gy, gz, stickX, stickY, buttons, 0, 0, 0, 0);
    }

    public void sendMotion(String type, double power, double x, double y) {
        send(Protocol.join(Protocol.C_MOTION, type, String.valueOf(power),
                String.valueOf(x), String.valueOf(y)));
    }

    public void sendSlice(double x1, double y1, double x2, double y2) {
        send(Protocol.join(Protocol.C_SLICE, String.valueOf(x1), String.valueOf(y1),
                String.valueOf(x2), String.valueOf(y2)));
    }

    public void sendEvent(String name, String value) {
        send(Protocol.join(Protocol.C_EVENT, name, value == null ? "" : value));
    }

    private void closeSocket() {
        BufferedWriter w = writer;
        if (w != null) {
            synchronized (writeLock) {
                try { w.write(Protocol.join(Protocol.C_BYE) + "\n"); w.flush(); } catch (Exception ignored) {}
            }
        }
        Socket s = socket;
        socket = null; writer = null;
        if (s != null) { try { s.close(); } catch (Exception ignored) {} }
    }

    private static void sendRaw(BufferedWriter out, String line) throws Exception {
        out.write(line);
        out.write('\n');
        out.flush();
    }
}
