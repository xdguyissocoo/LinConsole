package com.linconsole.controller;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Interactive Wii-style remote: swipe/slice pad + D-pad + A/B/+/-/HOME + tilt level. */
public final class RemoteView extends View {
    public interface Listener {
        void onButton(long bit, boolean down, String eventName);
        void onSlice(double x1, double y1, double x2, double y2);
        void onMotion(String type, double power, double x, double y);
    }

    private static final class BladePt { float x, y; long t; BladePt(float x, float y) { this.x = x; this.y = y; t = System.currentTimeMillis(); } }
    private static final class Swipe { float sx, sy, lx, ly; long st; boolean inPad; }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Map<Integer, Swipe> swipes = new HashMap<Integer, Swipe>();
    private final Map<Integer, Long> activeButtons = new HashMap<Integer, Long>();
    private final List<BladePt> blade = new ArrayList<BladePt>();
    private final List<Long> heldBits = new ArrayList<Long>();

    private Listener listener;
    private String gameId = "home";
    private String hint = "Swipe to slice / swing";
    private double tiltX, tiltY;
    private boolean connected;
    private int slot = -1;
    private long lastMotion = 0;

    public RemoteView(Context c) { super(c); setFocusable(true); }
    public RemoteView(Context c, AttributeSet a) { super(c, a); setFocusable(true); }

    public void setListener(Listener l) { this.listener = l; }
    public void setGame(String id, String hint) { this.gameId = id; this.hint = hint; invalidate(); }
    public void setTilt(double x, double y) { this.tiltX = x; this.tiltY = y; invalidate(); }
    public void setConnection(boolean conn, int slot) { this.connected = conn; this.slot = slot; invalidate(); }
    public long getHeldButtons() {
        long m = 0;
        for (Long b : heldBits) m |= b;
        return m;
    }

    private float padBottom() { return getHeight() * 0.60f; }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w < 10 || h < 10) return;
        float padB = padBottom();

        // Gesture / slice pad
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(10, 15, 32));
        c.drawRect(0, 0, w, padB, paint);
        paint.setColor(Color.rgb(25, 45, 75));
        for (int x = 0; x < w; x += 44) c.drawLine(x, 0, x, padB, paint);
        for (int y = 0; y < padB; y += 44) c.drawLine(0, y, w, y, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setColor(connected ? Color.rgb(50, 220, 255) : Color.rgb(70, 95, 125));
        c.drawRect(2, 2, w - 2, padB - 2, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.rgb(120, 225, 255));
        paint.setTextSize(26);
        c.drawText("MOTION  /  SLICE PAD", w / 2, 40, paint);
        paint.setTextSize(17);
        paint.setColor(Color.rgb(200, 215, 235));
        c.drawText(hint, w / 2, 70, paint);

        // Blade trail
        long now = System.currentTimeMillis();
        while (!blade.isEmpty() && now - blade.get(0).t > 240) blade.remove(0);
        for (int pass = 0; pass < 2; pass++) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(pass == 0 ? 16 : 6);
            paint.setColor(pass == 0 ? Color.argb(110, 90, 230, 255) : Color.WHITE);
            for (int i = 1; i < blade.size(); i++) {
                BladePt a = blade.get(i - 1), b = blade.get(i);
                c.drawLine(a.x, a.y, b.x, b.y, paint);
            }
        }

        // Remote body
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(18, 24, 40));
        c.drawRect(0, padB, w, h, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.rgb(80, 110, 150));
        paint.setStrokeWidth(2);
        c.drawLine(0, padB, w, padB, paint);

        float cy = padB + (h - padB) * 0.56f;
        rect.set(w * 0.06f, padB + 22, w * 0.94f, h - 18);
        paint.setColor(Color.rgb(28, 36, 56));
        paint.setStyle(Paint.Style.FILL);
        c.drawRoundRect(rect, 34, 34, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(connected ? Color.rgb(60, 220, 150) : Color.rgb(90, 110, 140));
        paint.setStrokeWidth(3);
        c.drawRoundRect(rect, 34, 34, paint);

        // Player LEDs
        for (int i = 0; i < 4; i++) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor((connected && slot == i) ? Color.rgb(70, 240, 160) : Color.rgb(60, 75, 95));
            c.drawCircle(w * (0.42f + i * 0.053f), padB + 48, 6, paint);
        }

        // Tilt bubble level (top center of remote)
        float lx = w * 0.5f, ly = padB + (h - padB) * 0.28f, lr = Math.min(46, (h - padB) * 0.20f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setColor(Color.rgb(90, 130, 180));
        c.drawCircle(lx, ly, lr, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(255, 90, 130));
        float bx = lx + (float) Math.max(-1, Math.min(1, tiltX)) * (lr - 10);
        float by = ly + (float) Math.max(-1, Math.min(1, tiltY)) * (lr - 10);
        c.drawCircle(bx, by, 9, paint);

        // D-pad (left)
        float dx = w * 0.22f, dy = cy;
        float dSize = Math.min(58, (h - padB) * 0.28f);
        paint.setStyle(Paint.Style.FILL);
        boolean up = heldBits.contains(Protocol.BTN_UP), down = heldBits.contains(Protocol.BTN_DOWN);
        boolean left = heldBits.contains(Protocol.BTN_LEFT), right = heldBits.contains(Protocol.BTN_RIGHT);
        paint.setColor(up ? Color.rgb(70, 220, 255) : Color.rgb(55, 68, 92));
        c.drawRoundRect(dx - dSize * 0.34f, dy - dSize * 1.05f, dSize * 0.68f, dSize * 0.95f, 8, 8, paint);
        paint.setColor(down ? Color.rgb(70, 220, 255) : Color.rgb(55, 68, 92));
        c.drawRoundRect(dx - dSize * 0.34f, dy + dSize * 0.10f, dSize * 0.68f, dSize * 0.95f, 8, 8, paint);
        paint.setColor(left ? Color.rgb(70, 220, 255) : Color.rgb(55, 68, 92));
        c.drawRoundRect(dx - dSize * 1.05f, dy - dSize * 0.34f, dSize * 0.95f, dSize * 0.68f, 8, 8, paint);
        paint.setColor(right ? Color.rgb(70, 220, 255) : Color.rgb(55, 68, 92));
        c.drawRoundRect(dx + dSize * 0.10f, dy - dSize * 0.34f, dSize * 0.95f, dSize * 0.68f, 8, 8, paint);

        // A / B buttons (right)
        float br = Math.min(44, (h - padB) * 0.20f);
        float ax = w * 0.68f, ay = cy + br * 0.45f;
        float bx2 = w * 0.84f, by2 = cy - br * 0.45f;
        paint.setColor(heldBits.contains(Protocol.BTN_A) ? Color.rgb(120, 255, 170) : Color.rgb(55, 195, 125));
        c.drawCircle(ax, ay, br, paint);
        paint.setColor(heldBits.contains(Protocol.BTN_B) ? Color.rgb(255, 140, 160) : Color.rgb(230, 65, 95));
        c.drawCircle(bx2, by2, br, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setARGB(255, 255, 255, 255);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(br * 0.95f);
        c.drawText("A", ax, ay + br * 0.35f, paint);
        c.drawText("B", bx2, by2 + br * 0.35f, paint);

        // Small + / - / HOME buttons
        float sr = Math.min(24, (h - padB) * 0.11f);
        paint.setColor(heldBits.contains(Protocol.BTN_PLUS) ? Color.rgb(120, 225, 255) : Color.rgb(70, 88, 116));
        c.drawCircle(w * 0.40f, cy - sr * 1.6f, sr, paint);
        paint.setColor(heldBits.contains(Protocol.BTN_MINUS) ? Color.rgb(120, 225, 255) : Color.rgb(70, 88, 116));
        c.drawCircle(w * 0.40f, cy + sr * 1.6f, sr, paint);
        paint.setColor(heldBits.contains(Protocol.BTN_HOME) ? Color.rgb(255, 225, 90) : Color.rgb(70, 88, 116));
        c.drawCircle(w * 0.52f, cy + sr * 1.6f, sr, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(sr * 1.3f);
        c.drawText("+", w * 0.40f, cy - sr * 1.6f + sr * 0.45f, paint);
        c.drawText("-", w * 0.40f, cy + sr * 1.6f + sr * 0.45f, paint);
        c.drawText("H", w * 0.52f, cy + sr * 1.6f + sr * 0.45f, paint);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked(), idx = e.getActionIndex(), pid = e.getPointerId(idx);
        float x = e.getX(idx), y = e.getY(idx);
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (y < padBottom()) {
                Swipe s = new Swipe();
                s.sx = s.lx = x; s.sy = s.ly = y; s.st = System.currentTimeMillis(); s.inPad = true;
                swipes.put(pid, s);
                blade.add(new BladePt(x, y));
            } else {
                long bit = hitButton(x, y);
                if (bit != 0) {
                    activeButtons.put(pid, bit);
                    heldBits.add(bit);
                    if (listener != null) listener.onButton(bit, true, eventName(bit));
                } else {
                    // tap on remote body without hitting a button = generic A tap
                    activeButtons.put(pid, Protocol.BTN_A);
                    heldBits.add(Protocol.BTN_A);
                    if (listener != null) listener.onButton(Protocol.BTN_A, true, "A");
                }
            }
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                int id = e.getPointerId(i);
                float px = e.getX(i), py = e.getY(i);
                Swipe s = swipes.get(id);
                if (s != null) {
                    blade.add(new BladePt(px, py));
                    if (listener != null) {
                        listener.onSlice(s.lx / getWidth(), s.ly / padBottom(), px / getWidth(), py / padBottom());
                    }
                    s.lx = px; s.ly = py;
                } else if (activeButtons.containsKey(id)) {
                    long bit = activeButtons.get(id);
                    long nb = hitButton(px, py);
                    if (nb != bit) {
                        heldBits.remove(bit);
                        if (listener != null) listener.onButton(bit, false, eventName(bit));
                        if (nb != 0) {
                            activeButtons.put(id, nb); heldBits.add(nb);
                            if (listener != null) listener.onButton(nb, true, eventName(nb));
                        } else activeButtons.remove(id);
                    }
                }
            }
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL) {
            Swipe s = swipes.remove(pid);
            if (s != null && listener != null) {
                float dx = s.lx - s.sx, dy = s.ly - s.sy;
                double dist = Math.hypot(dx, dy) / Math.max(1, getWidth());
                long now = System.currentTimeMillis();
                if (dist > 0.11 && now - lastMotion > 130) {
                    lastMotion = now;
                    double power = Math.min(1.5, dist * 2.2);
                    double nx = dx / Math.max(1, getWidth()), ny = dy / Math.max(1, padBottom());
                    String type = motionForSwipe(dx, dy, dist);
                    listener.onMotion(type, power, nx, ny);
                }
            }
            Long bit = activeButtons.remove(pid);
            if (bit != null) {
                heldBits.remove(bit);
                if (listener != null) listener.onButton(bit, false, eventName(bit));
            }
            invalidate();
            return true;
        }
        return super.onTouchEvent(e);
    }

    private String motionForSwipe(float dx, float dy, double dist) {
        if ("sports".equals(gameId)) {
            if ("bowling".equals(currentSport)) return "THROW";
            if ("boxing".equals(currentSport)) return dx < 0 ? "PUNCH_L" : "PUNCH_R";
            return "SWING";
        }
        if ("kart".equals(gameId)) return "SHAKE";
        return dist > 0.25 ? "SWING" : "TAP";
    }

    private String currentSport = "";
    public void setSport(String sport) { this.currentSport = sport; }

    private long hitButton(float x, float y) {
        float w = getWidth(), h = getHeight(), padB = padBottom();
        float cy = padB + (h - padB) * 0.56f;
        float dx = w * 0.22f;
        float dSize = Math.min(58, (h - padB) * 0.28f);
        if (Math.abs(x - dx) < dSize * 1.05f && Math.abs(y - cy) < dSize * 1.05f) {
            if (Math.abs(x - dx) > Math.abs(y - cy)) return x < dx ? Protocol.BTN_LEFT : Protocol.BTN_RIGHT;
            return y < cy ? Protocol.BTN_UP : Protocol.BTN_DOWN;
        }
        float br = Math.min(44, (h - padB) * 0.20f);
        if (Math.hypot(x - w * 0.68f, y - (cy + br * 0.45f)) < br * 1.2f) return Protocol.BTN_A;
        if (Math.hypot(x - w * 0.84f, y - (cy - br * 0.45f)) < br * 1.2f) return Protocol.BTN_B;
        float sr = Math.min(24, (h - padB) * 0.11f) * 1.4f;
        if (Math.hypot(x - w * 0.40f, y - (cy - sr * 1.0f)) < sr) return Protocol.BTN_PLUS;
        if (Math.hypot(x - w * 0.40f, y - (cy + sr * 1.0f)) < sr) return Protocol.BTN_MINUS;
        if (Math.hypot(x - w * 0.52f, y - (cy + sr * 1.0f)) < sr) return Protocol.BTN_HOME;
        return 0;
    }

    private static String eventName(long bit) {
        if (bit == Protocol.BTN_A) return "A";
        if (bit == Protocol.BTN_B) return "B";
        if (bit == Protocol.BTN_HOME) return "HOME";
        if (bit == Protocol.BTN_UP) return "UP";
        if (bit == Protocol.BTN_DOWN) return "DOWN";
        if (bit == Protocol.BTN_LEFT) return "LEFT";
        if (bit == Protocol.BTN_RIGHT) return "RIGHT";
        if (bit == Protocol.BTN_PLUS) return "PLUS";
        if (bit == Protocol.BTN_MINUS) return "MINUS";
        return "BTN";
    }
}
