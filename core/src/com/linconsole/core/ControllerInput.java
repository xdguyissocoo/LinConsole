package com.linconsole.core;

import java.util.ArrayDeque;
import java.util.Queue;

/** Platform-neutral controller state shared by desktop remotes and mobile touch/tilt input. */
public class ControllerInput {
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
    public volatile boolean connected = true;
    public volatile double tiltX, tiltY, yaw, roll, pitch;
    /** Virtual Wii IR pointer position on the TV (-1..1), derived from phone orientation. */
    public volatile double pointerX, pointerY;
    public volatile double ax, ay, az;
    public volatile double gx, gy, gz;
    public volatile double stickX, stickY;
    public volatile long buttons;
    private volatile long prevButtons;

    private final Queue<SliceEvent> slices = new ArrayDeque<SliceEvent>();
    private final Queue<MotionEvent> motions = new ArrayDeque<MotionEvent>();
    private final Queue<String[]> events = new ArrayDeque<String[]>();

    public ControllerInput(int slot) { this.slot = slot; }

    public synchronized void reset() {
        this.tiltX = this.tiltY = this.yaw = this.roll = this.pitch = 0;
        this.pointerX = this.pointerY = 0;
        this.ax = 0; this.ay = 9.81; this.az = 0;
        this.gx = this.gy = this.gz = 0;
        this.stickX = this.stickY = 0;
        this.buttons = 0;
        this.prevButtons = 0;
        slices.clear(); motions.clear(); events.clear();
    }

    public synchronized boolean hasPending() {
        return buttons != 0 || !slices.isEmpty() || !motions.isEmpty() || !events.isEmpty();
    }

    public synchronized void clear() {
        this.buttons = 0;
        this.prevButtons = 0;
        slices.clear(); motions.clear(); events.clear();
    }

    public synchronized void updateState(double tiltX, double tiltY, double yaw,
                                         double ax, double ay, double az,
                                         double gx, double gy, double gz,
                                         double stickX, double stickY, long buttons,
                                         double pointerX, double pointerY, double roll, double pitch) {
        this.tiltX = tiltX; this.tiltY = tiltY; this.yaw = yaw;
        this.pointerX = pointerX; this.pointerY = pointerY;
        this.roll = roll; this.pitch = pitch;
        this.ax = ax; this.ay = ay; this.az = az;
        this.gx = gx; this.gy = gy; this.gz = gz;
        this.stickX = stickX; this.stickY = stickY;
        this.prevButtons = this.buttons;
        this.buttons = buttons;
    }

    public synchronized void updateState(double tiltX, double tiltY, double yaw,
                                         double ax, double ay, double az,
                                         double gx, double gy, double gz,
                                         double stickX, double stickY, long buttons) {
        updateState(tiltX, tiltY, yaw, ax, ay, az, gx, gy, gz, stickX, stickY, buttons, 0, 0, 0, 0);
    }

    public synchronized void addSlice(double x1, double y1, double x2, double y2) {
        long now = System.currentTimeMillis();
        slices.add(new SliceEvent(x1, y1, x2, y2, now));
        while (slices.size() > 24) slices.poll();
    }

    public synchronized void addMotion(String type, double power, double x, double y) {
        long now = System.currentTimeMillis();
        motions.add(new MotionEvent(type, power, x, y, now));
        while (motions.size() > 24) motions.poll();
    }

    public synchronized void addEvent(String[] ev) {
        events.add(ev);
        while (events.size() > 24) events.poll();
    }

    public synchronized SliceEvent pollSlice() { return slices.poll(); }
    public synchronized MotionEvent pollMotion() { return motions.poll(); }
    public synchronized String[] pollEvent() { return events.poll(); }

    public boolean pressed(long mask) { return (buttons & mask) != 0; }
    public boolean justPressed(long mask) { return (buttons & mask) != 0 && (prevButtons & mask) == 0; }

    /** Combined steering from phone tilt, virtual stick and D-pad (-1..1). */
    public double steer() {
        double s = -tiltX * 1.35 + stickX;
        if (pressed(Buttons.LEFT)) s -= 1.0;
        if (pressed(Buttons.RIGHT)) s += 1.0;
        return Gfx.clamp(s, -1.0, 1.0);
    }
}
