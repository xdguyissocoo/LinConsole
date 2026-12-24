package com.linconsole.desktop;

import java.util.ArrayDeque;
import java.util.Queue;

/** Thread-safe snapshot of one connected phone controller plus queued discrete events. */
public final class ControllerState {
    public static final class SliceEvent {
        public final double x1, y1, x2, y2;
        public final long time;
        public SliceEvent(double x1, double y1, double x2, double y2, long time) {
            this.x1 = x1; this.y1 = y1; this.x2 = x2; this.y2 = y2; this.time = time;
        }
    }

    public static final class MotionEvent {
        public final String type;
        public final double power, x, y;
        public final long time;
        public MotionEvent(String type, double power, double x, double y, long time) {
            this.type = type; this.power = power; this.x = x; this.y = y; this.time = time;
        }
    }

    public final int slot;
    public volatile boolean connected;
    public volatile String deviceId = "";
    public volatile String name = "Remote";
    public volatile String ip = "";
    public volatile long lastSeen = System.currentTimeMillis();
    public volatile long latencyMs = 0;

    // Latest continuous state (normalized tilt -1..1, raw accel m/s^2, gyro rad/s, stick -1..1)
    public volatile double tiltX, tiltY, yaw, roll, pitch, pointerX, pointerY;
    public volatile double ax, ay, az;
    public volatile double gx, gy, gz;
    public volatile double stickX, stickY;
    public volatile long buttons;

    // Edge detection helpers
    private volatile long prevButtons;

    private final Queue<SliceEvent> slices = new ArrayDeque<SliceEvent>();
    private final Queue<MotionEvent> motions = new ArrayDeque<MotionEvent>();
    private final Queue<String[]> events = new ArrayDeque<String[]>();

    public ControllerState(int slot) { this.slot = slot; }

    public synchronized void reset(String deviceId, String name, String ip) {
        this.connected = true;
        this.deviceId = deviceId;
        this.name = name;
        this.ip = ip;
        this.lastSeen = System.currentTimeMillis();
        this.tiltX = this.tiltY = this.yaw = this.roll = this.pitch = 0;
        this.pointerX = this.pointerY = 0;
        this.ax = 0; this.ay = 9.81; this.az = 0;
        this.gx = this.gy = this.gz = 0;
        this.stickX = this.stickY = 0;
        this.buttons = 0;
        this.prevButtons = 0;
        slices.clear(); motions.clear(); events.clear();
    }

    public synchronized void clear() {
        this.connected = false;
        this.deviceId = "";
        this.ip = "";
        this.buttons = 0;
        this.prevButtons = 0;
        slices.clear(); motions.clear(); events.clear();
    }

    public synchronized void updateState(double tiltX, double tiltY, double yaw,
                                         double ax, double ay, double az,
                                         double gx, double gy, double gz,
                                         double stickX, double stickY, long buttons, long latencyMs,
                                         double pointerX, double pointerY, double roll, double pitch) {
        this.tiltX = tiltX; this.tiltY = tiltY; this.yaw = yaw;
        this.pointerX = pointerX; this.pointerY = pointerY;
        this.roll = roll; this.pitch = pitch;
        this.ax = ax; this.ay = ay; this.az = az;
        this.gx = gx; this.gy = gy; this.gz = gz;
        this.stickX = stickX; this.stickY = stickY;
        this.prevButtons = this.buttons;
        this.buttons = buttons;
        this.lastSeen = System.currentTimeMillis();
        this.latencyMs = latencyMs;
    }

    public synchronized void updateState(double tiltX, double tiltY, double yaw,
                                         double ax, double ay, double az,
                                         double gx, double gy, double gz,
                                         double stickX, double stickY, long buttons, long latencyMs) {
        updateState(tiltX, tiltY, yaw, ax, ay, az, gx, gy, gz, stickX, stickY, buttons, latencyMs, 0, 0, 0, 0);
    }

    public synchronized void addSlice(double x1, double y1, double x2, double y2) {
        long now = System.currentTimeMillis();
        slices.add(new SliceEvent(x1, y1, x2, y2, now));
        while (slices.size() > 24) slices.poll();
        lastSeen = now;
    }

    public synchronized void addMotion(String type, double power, double x, double y) {
        long now = System.currentTimeMillis();
        motions.add(new MotionEvent(type, power, x, y, now));
        while (motions.size() > 24) motions.poll();
        lastSeen = now;
    }

    public synchronized void addEvent(String[] ev) {
        events.add(ev);
        while (events.size() > 24) events.poll();
        lastSeen = System.currentTimeMillis();
    }

    public synchronized SliceEvent pollSlice() { return slices.poll(); }
    public synchronized MotionEvent pollMotion() { return motions.poll(); }
    public synchronized String[] pollEvent() { return events.poll(); }

    public boolean pressed(long mask) { return (buttons & mask) != 0; }
    public boolean justPressed(long mask) { return (buttons & mask) != 0 && (prevButtons & mask) == 0; }

    /** Combined steering from phone tilt, virtual stick and D-pad (-1..1). */
    public double steer() {
        double s = -tiltX * 1.35 + stickX;
        if (pressed(Protocol.BTN_LEFT)) s -= 1.0;
        if (pressed(Protocol.BTN_RIGHT)) s += 1.0;
        return Math.max(-1.0, Math.min(1.0, s));
    }

    public boolean isAlive(int timeoutMs) {
        return connected && (System.currentTimeMillis() - lastSeen) < timeoutMs;
    }
}
