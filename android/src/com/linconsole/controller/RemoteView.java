package com.linconsole.controller;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Vertical Wii Remote for 3D LinSports: motion-tracking wireframe + IR pointer,
 * circular D-pad, A/B, +/-/HOME and live swing arc.
 */
public final class RemoteView extends View {
    public interface Listener {
        void onButton(long bit, boolean down, String eventName);
        void onSlice(double x1, double y1, double x2, double y2);
        void onMotion(String type, double power, double x, double y);
        void onSport(int sport); // 1 tennis, 2 bowling, 3 boxing
    }

    private static final class SwingPt { float x, y; long t; SwingPt(float x, float y) { this.x = x; this.y = y; this.t = System.currentTimeMillis(); } }
    private static final class Swipe { float sx, sy, lx, ly; long st; }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Map<Integer, Swipe> swipes = new HashMap<Integer, Swipe>();
    private final Map<Integer, Long> activeButtons = new HashMap<Integer, Long>();
    private final List<SwingPt> trail = new ArrayList<SwingPt>();
    private final List<Long> heldBits = new ArrayList<Long>();

    private Listener listener;
    private String hint = "Tilt / swing phone to play";
    private double tiltX, tiltY, yaw, roll, pitch, pointerX, pointerY;
    private boolean connected;
    private int slot = -1, sport = 1;
    private long lastMotion = 0;

    // Layout (recomputed on draw and touch)
    private float bw, bh, bl, bt, cx, dcy, dr, ay, by, ar, br, hy, py, ny, sy, sr;
    private RectF tennisRect = new RectF(), bowlingRect = new RectF(), boxingRect = new RectF();
    private RectF motionRect = new RectF();

    public RemoteView(Context c) { super(c); setFocusable(true); }
    public RemoteView(Context c, AttributeSet a) { super(c, a); setFocusable(true); }

    public void setListener(Listener l) { this.listener = l; }
    public void setGame(String id, String hint) { this.hint = hint; invalidate(); }
    public void setSport(int sport) { this.sport = sport; invalidate(); }
    public void setTilt(double x, double y) { this.tiltX = x; this.tiltY = y; invalidate(); }
    public void setOrientation(double roll, double pitch, double yaw, double px, double py) {
        this.roll = roll; this.pitch = pitch; this.yaw = yaw;
        this.pointerX = px; this.pointerY = py;
        invalidate();
    }
    public void setConnection(boolean conn, int slot) { this.connected = conn; this.slot = slot; invalidate(); }
    public long getHeldButtons() {
        long m = 0;
        for (Long b : heldBits) m |= b;
        return m;
    }

    private void layout() {
        float w = getWidth(), h = getHeight();
        float sportY = 58, sportH = 42;
        float sw = Math.min((w - 44) / 3f, 130);
        float sx0 = (w - sw * 3 - 16) / 2f;
        tennisRect.set(sx0, sportY, sx0 + sw, sportY + sportH);
        bowlingRect.set(sx0 + sw + 8, sportY, sx0 + sw * 2 + 8, sportY + sportH);
        boxingRect.set(sx0 + sw * 2 + 16, sportY, sx0 + sw * 3 + 16, sportY + sportH);

        bw = Math.min(w * 0.74f, 380);
        bh = Math.max(360, h - sportY - sportH - 44);
        bl = (w - bw) / 2f;
        bt = sportY + sportH + 16;
        cx = bl + bw / 2f;

        motionRect.set(bl + 16, bt + 34, bl + bw - 16, bt + bh * 0.32f);
        dcy = bt + bh * 0.44f;
        dr = Math.min(bw * 0.21f, 58);
        hy = bt + bh * 0.575f;
        py = bt + bh * 0.70f;
        ny = bt + bh * 0.795f;
        ar = Math.min(bw * 0.16f, 48);
        ay = bt + bh * 0.705f;
        br = Math.min(bw * 0.13f, 40);
        by = bt + bh * 0.825f;
        sy = bt + bh * 0.925f;
        sr = 6;
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = getWidth(), h = getHeight();
        if (w < 40 || h < 100) return;
        layout();

        // Backdrop
        paint.setShader(new LinearGradient(0, 0, 0, h, Color.rgb(10, 16, 32), Color.rgb(6, 10, 22), Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        paint.setColor(Color.rgb(28, 52, 80));
        for (int y = 0; y < h; y += 40) c.drawLine(0, y, w, y, paint);

        // Header
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.rgb(90, 235, 175));
        paint.setTextSize(19);
        paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        c.drawText("LINSPORTS 3D  •  WII MOTION REMOTE", w / 2, 28, paint);
        paint.setTextSize(12);
        paint.setTypeface(android.graphics.Typeface.DEFAULT);
        paint.setColor(connected ? Color.rgb(120, 240, 170) : Color.rgb(255, 165, 120));
        c.drawText(connected ? "PAIRED P" + (slot + 1) + "  •  MOTION TRACKING LIVE"
                : "Not paired - tap console or enter PIN above", w / 2, 46, paint);

        // Sport-only selector
        drawSportBtn(c, tennisRect, 1, "TENNIS", Color.rgb(60, 175, 235));
        drawSportBtn(c, bowlingRect, 2, "BOWLING", Color.rgb(235, 175, 55));
        drawSportBtn(c, boxingRect, 3, "BOXING", Color.rgb(235, 75, 95));

        // Vertical Wii Remote body
        rect.set(bl, bt, bl + bw, bt + bh);
        paint.setShader(new LinearGradient(bl, bt, bl + bw, bt + bh,
                Color.rgb(238, 243, 248), Color.rgb(188, 200, 214), Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(225, 232, 240));
        c.drawRoundRect(rect, bw * 0.14f, bw * 0.14f, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        paint.setColor(connected ? Color.rgb(80, 225, 165) : Color.rgb(125, 140, 160));
        c.drawRoundRect(rect, bw * 0.14f, bw * 0.14f, paint);

        // IR sensor bar at the top tip
        rect.set(bl + bw * 0.22f, bt + 10, bl + bw * 0.78f, bt + 24);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(28, 34, 46));
        c.drawRoundRect(rect, 6, 6, paint);
        paint.setColor(Color.rgb(255, 85, 105));
        c.drawCircle(bl + bw * 0.34f, bt + 17, 3.5f, paint);
        c.drawCircle(bl + bw * 0.66f, bt + 17, 3.5f, paint);

        // Motion / IR pointer tracking panel
        drawMotionPanel(c);

        // Circular Wii D-pad
        drawCircularDPad(c);

        // + / - / HOME
        float smallR = Math.min(17, bw * 0.052f);
        c.drawCircle(cx - bw * 0.22f, hy, smallR, paint);
        drawSmallLabel(c, "+", cx - bw * 0.22f, hy, smallR, heldBits.contains(Protocol.BTN_PLUS));
        c.drawCircle(cx + bw * 0.22f, hy, smallR, paint);
        drawSmallLabel(c, "-", cx + bw * 0.22f, hy, smallR, heldBits.contains(Protocol.BTN_MINUS));
        c.drawCircle(cx, hy, smallR * 1.12f, paint);
        drawSmallLabel(c, "H", cx, hy, smallR * 1.12f, heldBits.contains(Protocol.BTN_HOME));

        // A button (main)
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(heldBits.contains(Protocol.BTN_A) ? Color.rgb(110, 255, 175) : Color.rgb(55, 195, 130));
        c.drawCircle(cx, ay, ar, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.rgb(255, 255, 255));
        paint.setStrokeWidth(2);
        c.drawCircle(cx, ay, ar, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(ar * 0.95f);
        paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        c.drawText("A", cx, ay + ar * 0.34f, paint);

        // B trigger (lower, crescent style)
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(heldBits.contains(Protocol.BTN_B) ? Color.rgb(255, 145, 165) : Color.rgb(215, 65, 95));
        c.drawCircle(cx, by, br, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(br * 0.85f);
        c.drawText("B", cx, by + br * 0.30f, paint);

        // Player LEDs + speaker grille
        for (int i = 0; i < 4; i++) {
            paint.setColor((connected && slot == i) ? Color.rgb(70, 245, 160) : Color.rgb(150, 160, 175));
            c.drawCircle(cx - 27 + i * 18, sy, sr, paint);
        }
        paint.setColor(Color.rgb(120, 132, 150));
        for (int i = 0; i < 6; i++) c.drawCircle(cx - 20 + i * 8, sy + 22, 1.6f, paint);

        // Hint at the very bottom
        paint.setTextSize(11);
        paint.setTypeface(android.graphics.Typeface.DEFAULT);
        paint.setColor(Color.rgb(140, 190, 225));
        c.drawText(hint, w / 2, h - 8, paint);
    }

    private void drawSportBtn(Canvas c, RectF r, int id, String label, int color) {
        boolean sel = sport == id;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(sel ? color : Color.rgb(28, 42, 64));
        c.drawRoundRect(r, 10, 10, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(sel ? Color.WHITE : Color.rgb(65, 90, 120));
        paint.setStrokeWidth(sel ? 2.5f : 1f);
        c.drawRoundRect(r, 10, 10, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(sel ? Color.rgb(10, 14, 26) : Color.rgb(200, 218, 235));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(13);
        paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        c.drawText(label, r.centerX(), r.centerY() + 5, paint);
    }

    private void drawMotionPanel(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(16, 24, 42));
        c.drawRoundRect(motionRect, 12, 12, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.rgb(70, 160, 215));
        paint.setStrokeWidth(1.5f);
        c.drawRoundRect(motionRect, 12, 12, paint);

        float cx1 = motionRect.left + motionRect.width() * 0.28f;
        float cy1 = motionRect.centerY();
        float cx2 = motionRect.left + motionRect.width() * 0.74f;
        float cy2 = motionRect.centerY();
        float unit = Math.min(motionRect.width() * 0.20f, motionRect.height() * 0.34f);

        // 3D wireframe Wii Remote rotated by roll / pitch / yaw
        double cr = Math.cos(roll), sr = Math.sin(roll);
        double cp = Math.cos(pitch), sp = Math.sin(pitch);
        double cyw = Math.cos(yaw), syw = Math.sin(yaw);
        double[][] box = {
            {-0.25, -1.0, -0.12}, {0.25, -1.0, -0.12}, {0.25, 1.0, -0.12}, {-0.25, 1.0, -0.12},
            {-0.25, -1.0,  0.12}, {0.25, -1.0,  0.12}, {0.25, 1.0,  0.12}, {-0.25, 1.0,  0.12}
        };
        float[][] p = new float[8][2];
        for (int i = 0; i < 8; i++) {
            double x = box[i][0], y = box[i][1], z = box[i][2];
            // roll (around long axis), pitch, yaw
            double x1 = x * cr - y * sr, y1 = x * sr + y * cr;
            double y2 = y1 * cp - z * sp, z2 = y1 * sp + z * cp;
            double x3 = x1 * cyw + z2 * syw, z3 = -x1 * syw + z2 * cyw;
            double persp = 2.8 / (2.8 + z3 * 0.6);
            p[i][0] = (float) (cx1 + x3 * unit * persp);
            p[i][1] = (float) (cy1 + y2 * unit * persp);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(55, 90, 220, 255));
        android.graphics.Path frontFace = new android.graphics.Path();
        frontFace.moveTo(p[0][0], p[0][1]);
        for (int i = 1; i < 4; i++) frontFace.lineTo(p[i][0], p[i][1]);
        frontFace.close();
        c.drawPath(frontFace, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(Color.rgb(110, 230, 255));
        for (int a = 0; a < 4; a++) {
            int b = (a + 1) % 4;
            c.drawLine(p[a][0], p[a][1], p[b][0], p[b][1], paint);
            c.drawLine(p[a + 4][0], p[a + 4][1], p[b + 4][0], p[b + 4][1], paint);
            c.drawLine(p[a][0], p[a][1], p[a + 4][0], p[a + 4][1], paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(connected ? Color.rgb(90, 255, 165) : Color.rgb(130, 150, 175));
        c.drawCircle((p[0][0] + p[1][0]) / 2, (p[0][1] + p[1][1]) / 2, 3.5f, paint);

        // Virtual IR pointer on a mini TV screen
        float tvW = motionRect.width() * 0.38f, tvH = motionRect.height() * 0.62f;
        float tvL = cx2 - tvW / 2, tvT = cy2 - tvH / 2;
        rect.set(tvL, tvT, tvL + tvW, tvT + tvH);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(8, 26, 44));
        c.drawRoundRect(rect, 5, 5, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.rgb(60, 130, 180));
        paint.setStrokeWidth(1.5f);
        c.drawRoundRect(rect, 5, 5, paint);
        // sensor bar dots at top edge
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(255, 90, 110));
        c.drawCircle(tvL + tvW * 0.25f, tvT + 4, 2.5f, paint);
        c.drawCircle(tvL + tvW * 0.75f, tvT + 4, 2.5f, paint);
        // crosshair from orientation-derived pointer
        float px = tvL + (float) (tvW * (0.5 + clamp(pointerX, -1, 1) * 0.44));
        float py = tvT + (float) (tvH * (0.5 + clamp(pointerY, -1, 1) * 0.44));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(Color.rgb(100, 255, 210));
        c.drawCircle(px, py, 9, paint);
        c.drawLine(px - 15, py, px - 5, py, paint);
        c.drawLine(px + 5, py, px + 15, py, paint);
        c.drawLine(px, py - 15, px, py - 5, paint);
        c.drawLine(px, py + 5, px, py + 15, paint);

        // Live swing trail
        long now = System.currentTimeMillis();
        while (!trail.isEmpty() && now - trail.get(0).t > 320) trail.remove(0);
        for (int pass = 0; pass < 2; pass++) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(pass == 0 ? 9 : 3);
            paint.setColor(pass == 0 ? Color.argb(110, 90, 230, 255) : Color.WHITE);
            for (int i = 1; i < trail.size(); i++) {
                SwingPt a = trail.get(i - 1), b = trail.get(i);
                c.drawLine(a.x, a.y, b.x, b.y, paint);
            }
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(Color.rgb(140, 215, 255));
        paint.setTextSize(10);
        c.drawText("3D ORIENTATION", cx1, motionRect.bottom - 7, paint);
        c.drawText("IR POINTER", cx2, motionRect.bottom - 7, paint);
    }

    private void drawCircularDPad(Canvas c) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(45, 54, 68));
        c.drawCircle(cx, dcy, dr, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(Color.rgb(95, 110, 130));
        c.drawCircle(cx, dcy, dr, paint);
        long[] dirs = {Protocol.BTN_UP, Protocol.BTN_RIGHT, Protocol.BTN_DOWN, Protocol.BTN_LEFT};
        for (int k = 0; k < 4; k++) {
            boolean on = heldBits.contains(dirs[k]);
            double a0 = -Math.PI * 0.75 + k * Math.PI * 0.5;
            double a1 = a0 + Math.PI * 0.5;
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(cx, dcy);
            for (int s = 0; s <= 8; s++) {
                double a = a0 + (a1 - a0) * s / 8.0;
                path.lineTo((float) (cx + Math.cos(a) * (dr - 3)), (float) (dcy + Math.sin(a) * (dr - 3)));
            }
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? Color.rgb(75, 225, 255) : Color.rgb(70, 82, 100));
            c.drawPath(path, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.rgb(30, 38, 50));
        c.drawCircle(cx, dcy, dr * 0.30f, paint);
    }

    private void drawSmallLabel(Canvas c, String label, float x, float y, float r, boolean on) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(on ? Color.rgb(100, 225, 255) : Color.rgb(70, 82, 100));
        c.drawCircle(x, y, r, paint);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(r * 1.25f);
        paint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        c.drawText(label, x, y + r * 0.42f, paint);
    }

    private static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked(), idx = e.getActionIndex(), pid = e.getPointerId(idx);
        float x = e.getX(idx), y = e.getY(idx);
        layout();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (sport >= 1 && sport <= 3 && (tennisRect.contains(x, y) || bowlingRect.contains(x, y) || boxingRect.contains(x, y))) {
                int s = tennisRect.contains(x, y) ? 1 : bowlingRect.contains(x, y) ? 2 : 3;
                if (listener != null) listener.onSport(s);
                invalidate();
                return true;
            }
            if (motionRect.contains(x, y)) {
                Swipe sw = new Swipe();
                sw.sx = sw.lx = x; sw.sy = sw.ly = y; sw.st = System.currentTimeMillis();
                swipes.put(pid, sw);
                trail.add(new SwingPt(x, y));
                invalidate();
                return true;
            }
            long bit = hitButton(x, y);
            if (bit != 0) {
                activeButtons.put(pid, bit);
                if (!heldBits.contains(bit)) heldBits.add(bit);
                if (listener != null) listener.onButton(bit, true, eventName(bit));
            } else {
                // Anywhere else on the vertical body = motion swipe / swing gesture
                Swipe sw = new Swipe();
                sw.sx = sw.lx = x; sw.sy = sw.ly = y; sw.st = System.currentTimeMillis();
                swipes.put(pid, sw);
                trail.add(new SwingPt(x, y));
            }
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                int id = e.getPointerId(i);
                float px = e.getX(i), py = e.getY(i);
                Swipe sw = swipes.get(id);
                if (sw != null) {
                    trail.add(new SwingPt(px, py));
                    if (listener != null) {
                        listener.onSlice((sw.lx - motionRect.left) / motionRect.width(),
                                (sw.ly - motionRect.top) / motionRect.height(),
                                (px - motionRect.left) / motionRect.width(),
                                (py - motionRect.top) / motionRect.height());
                    }
                    sw.lx = px; sw.ly = py;
                } else if (activeButtons.containsKey(id)) {
                    long bit = activeButtons.get(id);
                    long nb = hitButton(px, py);
                    if (nb != bit) {
                        activeButtons.put(id, nb);
                        heldBits.remove(bit);
                        if (listener != null) listener.onButton(bit, false, eventName(bit));
                        if (nb != 0) {
                            if (!heldBits.contains(nb)) heldBits.add(nb);
                            if (listener != null) listener.onButton(nb, true, eventName(nb));
                        }
                    }
                }
            }
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL) {
            Swipe sw = swipes.remove(pid);
            if (sw != null && listener != null) {
                float dx = x - sw.sx, dy = y - sw.sy;
                double dist = Math.hypot(dx, dy) / Math.max(1, bw);
                long now = System.currentTimeMillis();
                if (dist > 0.08 && now - lastMotion > 110) {
                    lastMotion = now;
                    double power = Math.min(1.5, dist * 2.6);
                    String type = motionForSwipe(dx, dy);
                    listener.onMotion(type, power, clamp(dx / Math.max(1, bw), -1, 1), clamp(-dy / Math.max(1, bh), -1, 1));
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

    private String motionForSwipe(float dx, float dy) {
        if (sport == 2) return "THROW";
        if (sport == 3) return dx < 0 ? "PUNCH_L" : "PUNCH_R";
        return "SWING";
    }

    private long hitButton(float x, float y) {
        float smallR = Math.min(17, bw * 0.052f);
        if (Math.hypot(x - cx, y - hy) < smallR * 1.35f) return Protocol.BTN_HOME;
        if (Math.hypot(x - (cx - bw * 0.22f), y - hy) < smallR * 1.25f) return Protocol.BTN_PLUS;
        if (Math.hypot(x - (cx + bw * 0.22f), y - hy) < smallR * 1.25f) return Protocol.BTN_MINUS;
        if (Math.hypot(x - cx, y - ay) < ar * 1.2f) return Protocol.BTN_A;
        if (Math.hypot(x - cx, y - by) < br * 1.25f) return Protocol.BTN_B;
        double d = Math.hypot(x - cx, y - dcy);
        if (d > dr * 0.25f && d < dr * 1.1f) {
            double ang = Math.atan2(y - dcy, x - cx);
            // UP=-pi/2, RIGHT=0, DOWN=pi/2, LEFT=pi
            if (ang >= -Math.PI * 0.75 && ang < -Math.PI * 0.25) return Protocol.BTN_UP;
            if (ang >= -Math.PI * 0.25 && ang < Math.PI * 0.25) return Protocol.BTN_RIGHT;
            if (ang >= Math.PI * 0.25 && ang < Math.PI * 0.75) return Protocol.BTN_DOWN;
            return Protocol.BTN_LEFT;
        }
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
