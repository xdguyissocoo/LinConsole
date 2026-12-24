package com.linconsole.mobile;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Handler;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;

import com.linconsole.core.Buttons;
import com.linconsole.core.ControllerInput;
import com.linconsole.core.Game;
import com.linconsole.core.GCanvas;
import com.linconsole.core.Gfx;
import com.linconsole.core.Keys;
import com.linconsole.core.games.FruitNinjaGame;
import com.linconsole.core.games.KartRacerGame;
import com.linconsole.core.games.SportsGame;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Standalone phone-only LinConsole: plays all three games natively with touch + tilt. */
public final class MobileActivity extends Activity {
    private GameSurface surface;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(Color.rgb(8, 12, 26));
            getWindow().setNavigationBarColor(Color.rgb(8, 12, 26));
        }
        surface = new GameSurface(this);
        setContentView(surface);
    }

    @Override protected void onPause() {
        super.onPause();
        if (surface != null) surface.pause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (surface != null) surface.resume();
    }

    @Override protected void onDestroy() {
        if (surface != null) surface.stop();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (surface == null || surface.activeGame == null) super.onBackPressed();
        else surface.goHome();
    }

    private static final class BladePt {
        float x, y; long t;
        BladePt(float x, float y) { this.x = x; this.y = y; this.t = System.currentTimeMillis(); }
    }
    private static final class Swipe {
        float sx, sy, lx, ly; long st; boolean pad;
    }

    private static final class GameSurface extends SurfaceView
            implements SurfaceHolder.Callback, Runnable, SensorEventListener {
        private final MobileContext ctx;
        private final SensorManager sensorManager;
        private final Handler main = new Handler();
        private final List<Game> games = new ArrayList<Game>();
        private final List<BladePt> blade = new ArrayList<BladePt>();
        private final Map<Integer, Swipe> swipes = new HashMap<Integer, Swipe>();
        private final Map<Integer, Long> heldButtons = new HashMap<Integer, Long>();
        private final List<Long> pressed = new ArrayList<Long>();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        private volatile boolean running;
        private volatile Thread thread;
        private Game activeGame;
        private int selected = 0;
        private double t = 0, lastShake = 0;
        private double[] grav = {0, 9.81, 0}, prevAcc = {0, 9.81, 0};
        private int w = 1280, h = 720;
        private long lastMotion = 0;

        GameSurface(Activity a) {
            super(a);
            getHolder().addCallback(this);
            setFocusable(true);
            ctx = new MobileContext(a, this::goHome);
            sensorManager = (SensorManager) a.getSystemService(Context.SENSOR_SERVICE);
            games.add(new FruitNinjaGame());
            games.add(new SportsGame());
            games.add(new KartRacerGame());
        }

        void pause() {
            running = false;
            if (sensorManager != null) sensorManager.unregisterListener(this);
            try { if (thread != null) thread.join(500); } catch (Exception ignored) {}
            thread = null;
            ctx.input().clear();
        }

        void resume() {
            if (sensorManager != null) {
                Sensor acc = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (acc != null) sensorManager.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
                Sensor gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
                if (gyro != null) sensorManager.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
            }
            if (!running && getHolder().getSurface() != null && getHolder().getSurface().isValid()) {
                running = true;
                thread = new Thread(this, "LinConsole-Mobile");
                thread.start();
            }
        }

        void stop() {
            pause();
            if (activeGame != null) activeGame.dispose();
        }

        @Override public void surfaceCreated(SurfaceHolder holder) { resume(); }
        @Override public void surfaceChanged(SurfaceHolder holder, int fmt, int width, int height) {
            w = Math.max(320, width); h = Math.max(240, height);
            ctx.resize(w, h);
        }
        @Override public void surfaceDestroyed(SurfaceHolder holder) { pause(); }

        @Override public void run() {
            long last = System.nanoTime();
            while (running) {
                long now = System.nanoTime();
                double dt = Math.min(0.05, (now - last) / 1e9);
                last = now;
                t += dt;
                try {
                    Canvas c = null;
                    try {
                        c = getHolder().lockCanvas();
                        if (c != null) {
                            GCanvas g = new AndroidCanvas(c);
                            update(dt);
                            render(g);
                        }
                    } finally {
                        if (c != null) getHolder().unlockCanvasAndPost(c);
                    }
                } catch (Exception e) {
                    // Never let a transient surface error kill the game thread
                }
                try { Thread.sleep(10); } catch (InterruptedException ignored) {}
            }
        }

        private void launch(int i) {
            if (i < 0 || i >= games.size()) return;
            goHome();
            activeGame = games.get(i);
            selected = i;
            activeGame.init(ctx);
            ctx.sound("menu");
            ctx.input().clear();
            blade.clear();
        }

        void goHome() {
            if (activeGame != null) {
                activeGame.dispose();
                activeGame = null;
                ctx.input().clear();
                pressed.clear();
                heldButtons.clear();
                swipes.clear();
            }
        }

        private void update(double dt) {
            long now = System.currentTimeMillis();
            while (!blade.isEmpty() && now - blade.get(0).t > 240) blade.remove(0);
            if (activeGame == null) return;
            ctx.resize(w, h);
            // Deliver discrete button events created by the touch overlay
            ControllerInput in = ctx.input();
            String[] ev;
            while ((ev = in.pollEvent()) != null) {
                activeGame.onControllerEvent(0, "EVENT", ev, ctx);
            }
            activeGame.update(dt, ctx);
        }

        private void render(GCanvas g) {
            if (activeGame == null) renderHome(g);
            else {
                activeGame.render(g, w, h, ctx);
                drawTouchOverlay(g);
            }
            drawBlade(g);
        }

        private void drawBlade(GCanvas g) {
            if (blade.size() < 2 || activeGame == null || "kart".equals(activeGame.id())) return;
            for (int pass = 0; pass < 2; pass++) {
                g.setStrokeWidth(pass == 0 ? 14 : 5);
                g.setStrokeCapRound();
                g.setColor(pass == 0 ? Gfx.argb(110, 90, 230, 255) : Gfx.rgb(255, 255, 255));
                for (int i = 1; i < blade.size(); i++) {
                    BladePt a = blade.get(i - 1), b = blade.get(i);
                    g.drawLine((int) a.x, (int) a.y, (int) b.x, (int) b.y);
                }
            }
        }

        private float padBottom() { return h * 0.62f; }

        private void drawTouchOverlay(GCanvas g) {
            // Remote panel + motion/slice pad divider
            float padB = padBottom();
            g.setColor(Gfx.argb(180, 8, 12, 26));
            g.fillRect(0, (int) padB, w, h - (int) padB);
            g.setColor(Gfx.argb(210, 70, 180, 255));
            g.fillRect(0, (int) padB, w, 3);

            float cy = padB + (h - padB) * 0.54f;
            float s = Math.min(w / 900f, (h - padB) / 240f);
            float dSize = Math.min(58 * s, (h - padB) * 0.28f);
            float dx = w * 0.16f;
            boolean up = pressed.contains(Buttons.BTN_UP), down = pressed.contains(Buttons.BTN_DOWN);
            boolean left = pressed.contains(Buttons.BTN_LEFT), right = pressed.contains(Buttons.BTN_RIGHT);
            g.setColor(up ? Gfx.rgb(70, 220, 255) : Gfx.rgb(45, 58, 82));
            g.fillRoundRect((int) (dx - dSize * 0.34f), (int) (cy - dSize * 1.05f), (int) (dSize * 0.68f), (int) (dSize * 0.95f), (int) (dSize * 0.16f), (int) (dSize * 0.16f));
            g.setColor(down ? Gfx.rgb(70, 220, 255) : Gfx.rgb(45, 58, 82));
            g.fillRoundRect((int) (dx - dSize * 0.34f), (int) (cy + dSize * 0.10f), (int) (dSize * 0.68f), (int) (dSize * 0.95f), (int) (dSize * 0.16f), (int) (dSize * 0.16f));
            g.setColor(left ? Gfx.rgb(70, 220, 255) : Gfx.rgb(45, 58, 82));
            g.fillRoundRect((int) (dx - dSize * 1.05f), (int) (cy - dSize * 0.34f), (int) (dSize * 0.95f), (int) (dSize * 0.68f), (int) (dSize * 0.16f), (int) (dSize * 0.16f));
            g.setColor(right ? Gfx.rgb(70, 220, 255) : Gfx.rgb(45, 58, 82));
            g.fillRoundRect((int) (dx + dSize * 0.10f), (int) (cy - dSize * 0.34f), (int) (dSize * 0.95f), (int) (dSize * 0.68f), (int) (dSize * 0.16f), (int) (dSize * 0.16f));

            float br = Math.min(46 * s, (h - padB) * 0.24f);
            float ax = w * 0.74f, ay = cy + br * 0.35f;
            float bx = w * 0.88f, by = cy - br * 0.35f;
            g.setColor(pressed.contains(Buttons.BTN_A) ? Gfx.rgb(120, 255, 170) : Gfx.rgb(45, 170, 105));
            g.fillOval((int) (ax - br), (int) (ay - br), (int) (br * 2), (int) (br * 2));
            g.setColor(pressed.contains(Buttons.BTN_B) ? Gfx.rgb(255, 140, 160) : Gfx.rgb(205, 55, 85));
            g.fillOval((int) (bx - br), (int) (by - br), (int) (br * 2), (int) (br * 2));
            Gfx.centerText(g, "A", (int) ax, (int) (ay + br * 0.35f), Gfx.font((int) (br), true), Gfx.rgb(255, 255, 255));
            Gfx.centerText(g, "B", (int) bx, (int) (by + br * 0.35f), Gfx.font((int) (br), true), Gfx.rgb(255, 255, 255));

            float hr = Math.min(28 * s, (h - padB) * 0.14f);
            g.setColor(Gfx.rgb(70, 88, 116));
            g.fillOval((int) (w * 0.50f - hr), (int) (cy - hr), (int) (hr * 2), (int) (hr * 2));
            Gfx.centerText(g, "HOME", (int) (w * 0.50f), (int) (cy + hr * 0.35f),
                    Gfx.font((int) (hr * 0.62f), true), Gfx.rgb(255, 255, 255));

            float sr = Math.min(20 * s, (h - padB) * 0.10f);
            g.setColor(ctx.isSoundEnabled() ? Gfx.rgb(60, 175, 235) : Gfx.rgb(95, 100, 115));
            g.fillOval((int) (w * 0.50f - sr), (int) (cy - hr * 2.3f - sr), (int) (sr * 2), (int) (sr * 2));
            Gfx.centerText(g, ctx.isSoundEnabled() ? "♪" : "×", (int) (w * 0.50f),
                    (int) (cy - hr * 2.3f + sr * 0.35f), Gfx.font((int) (sr * 1.2f), true), Gfx.rgb(255, 255, 255));

            // Hint / HUD
            Gfx.centerText(g, ctx.hudLine(), (int) (w * 0.5f), (int) (padB + 26 * s),
                    Gfx.font((int) Math.max(14, 18 * s), true), Gfx.rgb(135, 225, 255));
            Gfx.centerText(g, activeGame.controlHint(), (int) (w * 0.5f), (int) (padB + 48 * s),
                    Gfx.font((int) Math.max(12, 14 * s), false), Gfx.rgb(200, 215, 235));
        }

        private void renderHome(GCanvas g) {
            double s = Math.min(w, h) / 720.0;
            Gfx.starfield(g, w, h, (long) (t * 1000), 85);
            g.setColor(Gfx.argb(45, 40, 180, 255));
            for (int i = 0; i < 12; i++) {
                double gy = h * 0.74 + i * i * 2.6 * s + (t * 26 * s) % (22 * s);
                if (gy < h) g.drawLine(0, (int) gy, w, (int) gy);
            }
            Gfx.centerGlowText(g, "LinConsole Mobile", w / 2, (int) (86 * s),
                    Gfx.font((int) (56 * s), true), Gfx.rgb(255, 255, 255), Gfx.rgb(50, 200, 255));
            Gfx.centerText(g, "SOLO PLAY  •  SWIPE + TILT  •  NO PC REQUIRED", w / 2, (int) (118 * s),
                    Gfx.font((int) (17 * s), false), Gfx.rgb(160, 205, 245));

            int[] colors = { Gfx.rgb(255, 92, 130).argb, Gfx.rgb(60, 220, 130).argb, Gfx.rgb(255, 195, 45).argb };
            double cw = Math.min(300 * s, w / 3.6), gap = 20 * s;
            double total = cw * games.size() + gap * (games.size() - 1);
            double x0 = (w - total) / 2, y = h * 0.28;
            for (int i = 0; i < games.size(); i++) {
                double x = x0 + i * (cw + gap), ch = Math.min(290 * s, h * 0.50);
                boolean sel = i == selected;
                double pulse = sel ? 0.5 + 0.5 * Math.sin(t * 4) : 0;
                Gfx.roundRectBorder(g, x, y, cw, ch, 18 * s, Gfx.argb(225, 15, 24, 42),
                        sel ? Gfx.argb((int) (150 + pulse * 100), (colors[i] >> 16) & 255,
                                (colors[i] >> 8) & 255, colors[i] & 255) : Gfx.argb(140, 70, 90, 120),
                        sel ? 3.5f * (float) s : 1.5f * (float) s);
                Gfx.centerText(g, games.get(i).title(), (int) (x + cw / 2), (int) (y + 170 * s),
                        Gfx.font((int) (24 * s), true), Gfx.rgb(255, 255, 255));
                Gfx.centerText(g, games.get(i).subtitle(), (int) (x + cw / 2), (int) (y + 198 * s),
                        Gfx.font((int) (14 * s), false), Gfx.rgb(180, 205, 230));
                Gfx.roundRect(g, x + cw / 2 - 52 * s, y + 220 * s, 104 * s, 30 * s, 8 * s,
                        sel ? new com.linconsole.core.Color(colors[i]) : Gfx.rgb(45, 60, 85));
                Gfx.centerText(g, sel ? "TAP TO PLAY" : "SELECT", (int) (x + cw / 2), (int) (y + 240 * s),
                        Gfx.font((int) (13 * s), true), sel ? Gfx.rgb(10, 14, 26) : Gfx.rgb(200, 215, 235));
                drawHomeArt(g, i, x + cw / 2, y + 82 * s, s);
            }

            Gfx.centerText(g, "Tilt phone to steer/aim  •  Swipe the upper pad to slice/swing  •  Use D-pad & A/B below",
                    w / 2, (int) (h - 64 * s), Gfx.font((int) (15 * s), false), Gfx.rgb(145, 190, 225));
            Gfx.centerText(g, "Want to play on Linux TV? Install LinConsole-Android.apk (Remote) + LinConsole-Linux.zip",
                    w / 2, (int) (h - 38 * s), Gfx.font((int) (13 * s), false), Gfx.rgb(100, 220, 165));
        }

        private void drawHomeArt(GCanvas g, int idx, double cx, double cy, double s) {
            GCanvas g2 = g.create();
            g2.translate(cx, cy);
            if (idx == 0) {
                com.linconsole.core.Color[] fc = {
                    Gfx.rgb(38, 184, 78), Gfx.rgb(255, 148, 28), Gfx.rgb(226, 45, 58), Gfx.rgb(124, 196, 52)
                };
                double[] xs = {-52, -16, 22, 58}, ys = {10, -16, 8, -20};
                for (int i = 0; i < 4; i++) {
                    g2.setColor(fc[i]);
                    g2.fillOval((int) (xs[i] * s - 20 * s), (int) (ys[i] * s - 20 * s), (int) (40 * s), (int) (40 * s));
                }
                g2.setStrokeWidth(5 * (float) s);
                g2.setColor(Gfx.rgb(255, 255, 255));
                g2.drawLine((int) (-80 * s), (int) (38 * s), (int) (80 * s), (int) (-40 * s));
            } else if (idx == 1) {
                g2.setColor(Gfx.rgb(40, 130, 200));
                g2.fillOval((int) (-78 * s), (int) (-34 * s), (int) (156 * s), (int) (86 * s));
                g2.setStrokeWidth(3 * (float) s);
                g2.setColor(Gfx.rgb(255, 255, 255));
                g2.drawOval((int) (-78 * s), (int) (-34 * s), (int) (156 * s), (int) (86 * s));
                g2.drawLine(0, (int) (-34 * s), 0, (int) (52 * s));
                g2.setColor(Gfx.rgb(230, 245, 40));
                g2.fillOval((int) (18 * s), (int) (-54 * s), (int) (26 * s), (int) (26 * s));
            } else {
                g2.setColor(Gfx.rgb(60, 65, 75));
                g2.fillPolygon(new int[]{(int) (-100 * s), (int) (100 * s), (int) (40 * s), (int) (-40 * s)},
                        new int[]{(int) (-44 * s), (int) (-44 * s), (int) (52 * s), (int) (52 * s)}, 4);
                g2.setColor(Gfx.rgb(255, 255, 255));
                g2.fillRect((int) (-2 * s), (int) (-42 * s), (int) (4 * s), (int) (86 * s));
                g2.setColor(Gfx.rgb(235, 45, 60));
                g2.fillOval((int) (-26 * s), (int) (2 * s), (int) (52 * s), (int) (24 * s));
                g2.setColor(Gfx.rgb(255, 195, 45));
                g2.fillOval((int) (-34 * s), (int) (-34 * s), (int) (68 * s), (int) (12 * s));
            }
            g2.dispose();
        }

        private int cardAt(float x, float y) {
            double s = Math.min(w, h) / 720.0;
            double cw = Math.min(300 * s, w / 3.6), gap = 20 * s;
            double total = cw * games.size() + gap * (games.size() - 1);
            double x0 = (w - total) / 2, cy = h * 0.28;
            double ch = Math.min(290 * s, h * 0.50);
            for (int i = 0; i < games.size(); i++) {
                double cx = x0 + i * (cw + gap);
                if (x >= cx && x <= cx + cw && y >= cy && y <= cy + ch) return i;
            }
            return -1;
        }

        private long hitOverlay(float x, float y) {
            float padB = padBottom();
            float cy = padB + (h - padB) * 0.54f;
            float s = Math.min(w / 900f, (h - padB) / 240f);
            float dSize = Math.min(58 * s, (h - padB) * 0.28f);
            float dx = w * 0.16f;
            if (Math.abs(x - dx) < dSize * 1.12f && Math.abs(y - cy) < dSize * 1.12f) {
                if (Math.abs(x - dx) > Math.abs(y - cy)) return x < dx ? Buttons.BTN_LEFT : Buttons.BTN_RIGHT;
                return y < cy ? Buttons.BTN_UP : Buttons.BTN_DOWN;
            }
            float br = Math.min(46 * s, (h - padB) * 0.24f);
            if (Math.hypot(x - w * 0.74f, y - (cy + br * 0.35f)) < br * 1.25f) return Buttons.BTN_A;
            if (Math.hypot(x - w * 0.88f, y - (cy - br * 0.35f)) < br * 1.25f) return Buttons.BTN_B;
            float hr = Math.min(28 * s, (h - padB) * 0.14f);
            if (Math.hypot(x - w * 0.50f, y - cy) < hr * 1.25f) return Buttons.BTN_HOME;
            float sr = Math.min(20 * s, (h - padB) * 0.10f);
            if (Math.hypot(x - w * 0.50f, y - (cy - hr * 2.3f)) < sr * 1.5f) return Buttons.BTN_PLUS;
            return 0;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            try { return handleTouch(e); } catch (Exception ignored) { return true; }
        }

        private boolean handleTouch(MotionEvent e) {
            int action = e.getActionMasked(), idx = e.getActionIndex(), pid = e.getPointerId(idx);
            float x = e.getX(idx), y = e.getY(idx);
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                if (activeGame == null) {
                    int c = cardAt(x, y);
                    if (c >= 0) launch(c);
                    return true;
                }
                if (y < padBottom()) {
                    Swipe sw = new Swipe();
                    sw.sx = sw.lx = x; sw.sy = sw.ly = y; sw.st = System.currentTimeMillis(); sw.pad = true;
                    swipes.put(pid, sw);
                    blade.add(new BladePt(x, y));
                } else {
                    long bit = hitOverlay(x, y);
                    if (bit == Buttons.BTN_PLUS) {
                        ctx.setSoundEnabled(!ctx.isSoundEnabled());
                        ctx.sound("menu");
                        return true;
                    }
                    if (bit == Buttons.BTN_HOME) { goHome(); return true; }
                    if (bit == 0) bit = Buttons.BTN_A;
                    heldButtons.put(pid, bit);
                    if (!pressed.contains(bit)) pressed.add(bit);
                    ControllerInput in = ctx.input();
                    in.buttons = buttonMask();
                    if (bit == Buttons.BTN_A) in.addEvent(new String[]{"A", ""});
                    else if (bit == Buttons.BTN_B) in.addEvent(new String[]{"B", ""});
                    else if (bit == Buttons.BTN_UP) in.addEvent(new String[]{"UP", ""});
                    else if (bit == Buttons.BTN_DOWN) in.addEvent(new String[]{"DOWN", ""});
                    else if (bit == Buttons.BTN_LEFT) in.addEvent(new String[]{"LEFT", ""});
                    else if (bit == Buttons.BTN_RIGHT) in.addEvent(new String[]{"RIGHT", ""});
                    if (bit == Buttons.BTN_A || bit == Buttons.BTN_B) {
                        String id = activeGame.id();
                        double nx = x / w, ny = (y - padBottom()) / Math.max(1, h - padBottom());
                        if ("fruit".equals(id)) in.addMotion("TAP", 0.9, nx, ny);
                        else if ("sports".equals(id)) in.addMotion("SWING", 0.9, nx, ny);
                    }
                    ctx.buzzAll(18);
                }
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                for (int i = 0; i < e.getPointerCount(); i++) {
                    int id = e.getPointerId(i);
                    float px = e.getX(i), py = e.getY(i);
                    Swipe sw = swipes.get(id);
                    if (sw != null) {
                        blade.add(new BladePt(px, py));
                        ctx.input().addSlice(sw.lx / w, sw.ly / padBottom(), px / w, py / padBottom());
                        sw.lx = px; sw.ly = py;
                    } else if (heldButtons.containsKey(id)) {
                        long bit = hitOverlay(px, py);
                        long old = heldButtons.get(id);
                        if (bit != old) {
                            heldButtons.put(id, bit);
                            pressed.remove(old);
                            if (bit != 0 && !pressed.contains(bit)) pressed.add(bit);
                            ctx.input().buttons = buttonMask();
                        }
                    }
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                Swipe sw = swipes.remove(pid);
                if (sw != null) {
                    float dx = x - sw.sx, dy = y - sw.sy;
                    double dist = Math.hypot(dx, dy) / Math.max(1, w);
                    long now = System.currentTimeMillis();
                    if (dist > 0.09 && now - lastMotion > 110) {
                        lastMotion = now;
                        double power = Math.min(1.5, dist * 2.2);
                        double nx = dx / Math.max(1, w), ny = dy / Math.max(1, padBottom());
                        String type = motionForSwipe(dx, dy);
                        ctx.input().addMotion(type, power, nx, ny);
                        ctx.buzzAll(22);
                    }
                }
                Long bit = heldButtons.remove(pid);
                if (bit != null) {
                    pressed.remove(bit);
                    ctx.input().buttons = buttonMask();
                }
                return true;
            }
            return super.onTouchEvent(e);
        }

        private long buttonMask() {
            long m = 0;
            for (Long b : pressed) m |= b;
            return m;
        }

        private String motionForSwipe(float dx, float dy) {
            if (activeGame == null) return "TAP";
            String id = activeGame.id();
            if ("fruit".equals(id)) return "SWING";
            if ("kart".equals(id)) return "SHAKE";
            if ("sports".equals(id)) {
                String sport = ctx.hudLine();
                if (sport.startsWith("BOWLING")) return dy < 0 ? "THROW" : "SWING";
                if (sport.startsWith("BOXING")) return dx < 0 ? "PUNCH_L" : "PUNCH_R";
                return "SWING";
            }
            return "SWING";
        }

        @Override public void onAccuracyChanged(Sensor s, int a) {}
        @Override public void onSensorChanged(SensorEvent e) {
            try { handleSensor(e); } catch (Exception ignored) {}
        }

        private void handleSensor(SensorEvent e) {
            if (e == null || e.values == null || e.values.length < 3 || activeGame == null) return;
            ControllerInput in = ctx.input();
            if (e.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
                for (int i = 0; i < 3; i++) grav[i] = grav[i] * 0.85 + e.values[i] * 0.15;
                in.tiltX = Gfx.clamp(grav[0] / 9.81, -1, 1);
                in.tiltY = Gfx.clamp(grav[1] / 9.81, -1, 1);
                in.ax = (float) e.values[0]; in.ay = (float) e.values[1]; in.az = (float) e.values[2];
                double jerk = Math.hypot(e.values[0] - prevAcc[0],
                        Math.hypot(e.values[1] - prevAcc[1], e.values[2] - prevAcc[2]));
                prevAcc[0] = e.values[0]; prevAcc[1] = e.values[1]; prevAcc[2] = e.values[2];
                long now = System.currentTimeMillis();
                if (jerk > 12 && now - lastShake > 280) {
                    lastShake = now;
                    String id = activeGame.id();
                    String type = "SWING";
                    if ("kart".equals(id)) type = "SHAKE";
                    else if ("sports".equals(id)) {
                        String hud = ctx.hudLine();
                        if (hud.startsWith("BOWLING")) type = "THROW";
                        else if (hud.startsWith("BOXING")) type = in.tiltX < 0 ? "PUNCH_L" : "PUNCH_R";
                    }
                    in.addMotion(type, Math.min(1.5, jerk / 20.0), in.tiltX, in.tiltY);
                    ctx.buzzAll(28);
                }
            } else if (e.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
                in.gx = (float) e.values[0]; in.gy = (float) e.values[1]; in.gz = (float) e.values[2];
            }
        }
    }
}
