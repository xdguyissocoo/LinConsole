package com.linconsole.mobile;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;

import com.linconsole.core.Buttons;
import com.linconsole.core.ControllerInput;
import com.linconsole.core.GCanvas;
import com.linconsole.core.Gfx;
import com.linconsole.core.games.SportsGame;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Phone-only, portrait LinConsole Mobile: 3D LinSports with touch, tilt and Wii-style motion controls. */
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
        if (surface == null || !surface.playing) super.onBackPressed();
        else surface.goHome();
    }

    private static final class BladePt {
        float x, y; long t;
        BladePt(float x, float y) { this.x = x; this.y = y; this.t = System.currentTimeMillis(); }
    }

    private static final class Swipe {
        float sx, sy, lx, ly; long st;
    }

    private static final class HomeButton {
        float x, y, w, h;
        int sport;
        String label, sub;
        com.linconsole.core.Color accent;
        HomeButton(float x, float y, float w, float h, int sport, String label, String sub,
                   com.linconsole.core.Color accent) {
            this.x = x; this.y = y; this.w = w; this.h = h;
            this.sport = sport; this.label = label; this.sub = sub; this.accent = accent;
        }
        boolean contains(float px, float py) {
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }

    /** Hit region geometry shared by the overlay renderer and touch hit tester. */
    private static final class Hit {
        static final int DPAD = 1, BUTTON = 2, SOUND = 3, HOME = 4, SPORT = 5, RESTART = 6;
        final int kind;
        final boolean circle;
        final float x, y, w, h, cx, cy, r;
        final long bit;
        final String event;
        final int sport;
        Hit(int kind, float x, float y, float w, float h, long bit, String event, int sport) {
            this.kind = kind; this.circle = false;
            this.x = x; this.y = y; this.w = w; this.h = h;
            this.cx = 0; this.cy = 0; this.r = 0;
            this.bit = bit; this.event = event; this.sport = sport;
        }
        Hit(int kind, float cx, float cy, float r, long bit, String event, int sport) {
            this.kind = kind; this.circle = true;
            this.x = cx - r; this.y = cy - r; this.w = r * 2; this.h = r * 2;
            this.cx = cx; this.cy = cy; this.r = r;
            this.bit = bit; this.event = event; this.sport = sport;
        }
        boolean contains(float px, float py) {
            if (circle) return Math.hypot(px - cx, py - cy) <= r * 1.18f;
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }

    private static final class GameSurface extends SurfaceView
            implements SurfaceHolder.Callback, Runnable, SensorEventListener {
        private static final int TENNIS = 1, BOWLING = 2, BOXING = 3;

        private final MobileContext ctx;
        private final SensorManager sensorManager;
        private final SportsGame sports = new SportsGame();
        private final List<BladePt> blade = new ArrayList<BladePt>();
        private final Map<Integer, Swipe> swipes = new HashMap<Integer, Swipe>();
        private final Map<Integer, Hit> heldButtons = new HashMap<Integer, Hit>();
        private final List<Long> pressed = new ArrayList<Long>();
        private final List<HomeButton> homeButtons = new ArrayList<HomeButton>();
        private final List<Hit> hits = new ArrayList<Hit>();

        private volatile boolean running;
        private volatile Thread thread;
        private boolean playing;
        private boolean homeGuard;
        private boolean sensorsRegistered;
        private int currentSport = 0;
        private int w = 1080, h = 1920;
        private double t = 0;
        private long lastMotion = 0, lastShake = 0, lastSensorSample = 0;

        // Low-pass filtered orientation (radians) and inertial state.
        private final double[] grav = {0, 9.81, 0};
        private final double[] prevAcc = {0, 9.81, 0};
        private final double[] gyr = {0, 0, 0};
        private double filtRoll = 0, filtPitch = 0, filtYaw = 0;
        private double angularSpeed = 0;

        // Vertical remote layout, recomputed by layoutOverlay().
        private float remoteX, remoteY, remoteW, remoteH;
        private float dCy, dR, aCx, aCy, bCx, bCy, abR, homeCy, homeR, soundCy, soundR;

        GameSurface(Activity a) {
            super(a);
            getHolder().addCallback(this);
            setFocusable(true);
            ctx = new MobileContext(a, this::goHome);
            sensorManager = (SensorManager) a.getSystemService(Context.SENSOR_SERVICE);
            ctx.resize(w, h);
            try {
                sports.selectSport(0, ctx);
                sports.init(ctx);
                ctx.hud("LINSPORTS 3D", "Tennis • Bowling • Boxing",
                        "Tilt to move / aim / dodge  •  Swipe to swing / throw / punch");
            } catch (Exception ignored) {}
        }

        void pause() {
            running = false;
            unregisterSensors();
            try { if (thread != null) thread.join(500); } catch (Exception ignored) {}
            thread = null;
            ctx.input().clear();
        }

        void resume() {
            registerSensors();
            if (!running && getHolder().getSurface() != null && getHolder().getSurface().isValid()) {
                running = true;
                thread = new Thread(this, "LinConsole-Mobile");
                thread.start();
            }
        }

        private void registerSensors() {
            if (sensorsRegistered || sensorManager == null) return;
            try {
                Sensor acc = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (acc != null) sensorManager.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
                Sensor gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
                if (gyro != null) sensorManager.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
                Sensor rot = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
                if (rot != null) sensorManager.registerListener(this, rot, SensorManager.SENSOR_DELAY_GAME);
                sensorsRegistered = true;
            } catch (Exception ignored) {}
        }

        private void unregisterSensors() {
            if (sensorManager == null) return;
            try {
                sensorManager.unregisterListener(this);
                sensorsRegistered = false;
            } catch (Exception ignored) {}
        }

        void stop() {
            pause();
            try { sports.dispose(); } catch (Exception ignored) {}
        }

        @Override public void surfaceCreated(SurfaceHolder holder) { resume(); }
        @Override public void surfaceChanged(SurfaceHolder holder, int fmt, int width, int height) {
            w = Math.max(320, width); h = Math.max(480, height);
            ctx.resize(w, h);
            homeButtons.clear();
            hits.clear();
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

        private void startSport(int s) {
            if (s < TENNIS || s > BOXING) return;
            goHome();
            ctx.resize(w, h);
            playing = true;
            currentSport = s;
            try { sports.selectSport(s, ctx); } catch (Exception ignored) {}
            ctx.input().clear();
            blade.clear();
            ctx.sound("menu");
            ctx.buzzAll(20);
        }

        void goHome() {
            if (homeGuard) return;
            homeGuard = true;
            try {
                sports.selectSport(0, ctx);
            } catch (Exception ignored) {}
            homeGuard = false;
            playing = false;
            currentSport = 0;
            ctx.input().clear();
            pressed.clear();
            heldButtons.clear();
            swipes.clear();
            blade.clear();
            ctx.hud("LINSPORTS 3D", "Tennis • Bowling • Boxing",
                    "Tilt to move / aim / dodge  •  Swipe to swing / throw / punch");
        }

        private void update(double dt) {
            long now = System.currentTimeMillis();
            while (!blade.isEmpty() && now - blade.get(0).t > 260) blade.remove(0);
            ctx.resize(w, h);
            ControllerInput in = ctx.input();
            String[] ev;
            while ((ev = in.pollEvent()) != null) {
                if (playing) {
                    if ("1".equals(ev[0])) { startSport(TENNIS); break; }
                    if ("2".equals(ev[0])) { startSport(BOWLING); break; }
                    if ("3".equals(ev[0])) { startSport(BOXING); break; }
                    try { sports.onControllerEvent(0, "EVENT", ev, ctx); } catch (Exception ignored) {}
                }
            }
            try { sports.update(dt, ctx); } catch (Exception ignored) {}
        }

        private void render(GCanvas g) {
            try { sports.render(g, w, h, ctx); } catch (Exception ignored) {}
            if (!playing) {
                renderHome(g);
            } else {
                drawMotionPad(g);
                drawRemotePanel(g);
                drawBlade(g);
            }
        }

        /** Upper ~55% of the portrait screen: swing/swipe pad with live tilt crosshair. */
        private void drawMotionPad(GCanvas g) {
            float padB = padBottom();
            float s = Math.min(w, h) / 1080f;
            g.setColor(Gfx.argb(60, 8, 14, 30));
            g.fillRect(0, (int) (padB - 18 * s), w, (int) (18 * s));
            g.setColor(Gfx.argb(230, 70, 190, 255));
            g.fillRect(0, (int) (padB - 3 * s), w, (int) (3 * s));

            // Subtle motion-pad guide rings
            float cx = w * 0.5f, cy = padB * 0.52f;
            g.setColor(Gfx.argb(70, 110, 200, 255));
            g.setStrokeWidth(Math.max(1.5f, 2f * s));
            float r = Math.min(w, padB) * 0.36f;
            g.drawOval((int) (cx - r), (int) (cy - r), (int) (r * 2), (int) (r * 2));
            g.setColor(Gfx.argb(45, 110, 200, 255));
            g.drawLine((int) (cx - r * 1.25f), (int) cy, (int) (cx + r * 1.25f), (int) cy);
            g.drawLine((int) cx, (int) (cy - r * 1.25f), (int) cx, (int) (cy + r * 1.25f));

            // Live tilt crosshair (from low-pass filtered roll/pitch)
            float tx = cx + (float) Gfx.clamp(filtRoll / 0.65, -1, 1) * (w * 0.38f);
            float ty = cy + (float) Gfx.clamp(filtPitch / 0.65, -1, 1) * (padB * 0.36f);
            float cr = Math.max(10, 18 * s);
            g.setColor(Gfx.argb(210, 90, 235, 255));
            g.setStrokeWidth(Math.max(2f, 3f * s));
            g.drawOval((int) (tx - cr), (int) (ty - cr), (int) (cr * 2), (int) (cr * 2));
            g.drawLine((int) (tx - cr * 1.8f), (int) ty, (int) (tx - cr * 0.55f), (int) ty);
            g.drawLine((int) (tx + cr * 0.55f), (int) ty, (int) (tx + cr * 1.8f), (int) ty);
            g.drawLine((int) tx, (int) (ty - cr * 1.8f), (int) tx, (int) (ty - cr * 0.55f));
            g.drawLine((int) tx, (int) (ty + cr * 0.55f), (int) tx, (int) (ty + cr * 1.8f));
            g.setColor(Gfx.rgb(180, 245, 255));
            g.fillOval((int) (tx - cr * 0.22f), (int) (ty - cr * 0.22f),
                    (int) (cr * 0.44f), (int) (cr * 0.44f));

            // HUD (all non-empty lines) + action hint
            Gfx.centerText(g, ctx.hudLine(), w / 2, (int) (30 * s),
                    fitFont(g, ctx.hudLine(), w - 28 * s, (int) (20 * s), true),
                    Gfx.rgb(150, 235, 255));
            String action = currentSport == BOWLING ? "SWIPE UP / SHAKE TO THROW"
                    : (currentSport == BOXING ? "SWIPE LEFT / RIGHT OR SHAKE TO PUNCH"
                    : "SWIPE FAST OR SHAKE TO SWING");
            Gfx.centerText(g, action, w / 2, (int) (padB - 34 * s),
                    fitFont(g, action, w - 28 * s, (int) (17 * s), true), Gfx.rgb(255, 225, 120));
        }

        /** Lower ~45%: vertical Wii-Remote-styled vertical controller panel. */
        private void drawRemotePanel(GCanvas g) {
            layoutOverlay();
            float padB = padBottom();
            float panelH = h - padB;
            float s = Math.min(w, h) / 1080f;

            g.setColor(Gfx.argb(215, 8, 12, 26));
            g.fillRect(0, (int) padB, w, (int) panelH);
            Gfx.centerText(g, "MOTION REMOTE", (int) (w * 0.5f), (int) (padB + 26 * s),
                    Gfx.font((int) (16 * s), true), Gfx.rgb(140, 190, 235));

            // Tall slim remote silhouette
            float rad = remoteW * 0.16f;
            Gfx.roundRectBorder(g, remoteX, remoteY, remoteW, remoteH, rad,
                    Gfx.argb(255, 26, 32, 52), Gfx.argb(240, 105, 145, 195), Math.max(2f, 3f * s));
            Gfx.roundRect(g, remoteX + remoteW * 0.06f, remoteY + remoteH * 0.02f,
                    remoteW * 0.10f, remoteH * 0.94f, remoteW * 0.05f, Gfx.argb(75, 255, 255, 255));
            Gfx.roundRect(g, remoteX + remoteW * 0.10f, remoteY + remoteH * 0.94f,
                    remoteW * 0.80f, remoteH * 0.035f, remoteW * 0.03f, Gfx.argb(110, 90, 105, 130));
            // Speaker grille
            g.setColor(Gfx.argb(160, 12, 16, 28));
            for (int i = -1; i <= 1; i++) {
                g.fillOval((int) (w * 0.5f + i * 12 * s - 3 * s), (int) (remoteY + remoteH * 0.045f),
                        (int) (6 * s), (int) (6 * s));
            }

            // Sound toggle near the top of the remote
            g.setColor(ctx.isSoundEnabled() ? Gfx.rgb(65, 190, 245) : Gfx.rgb(95, 100, 118));
            g.fillOval((int) (w * 0.5f - soundR), (int) (soundCy - soundR),
                    (int) (soundR * 2), (int) (soundR * 2));
            Gfx.centerText(g, ctx.isSoundEnabled() ? "♪" : "×", (int) (w * 0.5f),
                    (int) (soundCy + soundR * 0.36f), Gfx.font((int) (soundR * 1.2f), true),
                    Gfx.rgb(255, 255, 255));
            Gfx.centerText(g, "SOUND", (int) (w * 0.5f), (int) (soundCy + soundR + 14 * s),
                    Gfx.font((int) Math.max(11, 11 * s), true), Gfx.rgb(165, 185, 210));

            // Circular D-pad
            g.setColor(Gfx.rgb(40, 48, 70));
            g.fillOval((int) (w * 0.5f - dR), (int) (dCy - dR), (int) (dR * 2), (int) (dR * 2));
            g.setColor(Gfx.rgb(95, 118, 155));
            g.setStrokeWidth(Math.max(2f, 3f * s));
            g.drawOval((int) (w * 0.5f - dR), (int) (dCy - dR), (int) (dR * 2), (int) (dR * 2));
            boolean up = pressed.contains(Buttons.BTN_UP), down = pressed.contains(Buttons.BTN_DOWN);
            boolean left = pressed.contains(Buttons.BTN_LEFT), right = pressed.contains(Buttons.BTN_RIGHT);
            float ax = w * 0.5f;
            g.setColor(up ? Gfx.rgb(75, 225, 255) : Gfx.rgb(75, 92, 124));
            g.fillPolygon(new int[]{(int) ax, (int) (ax - dR * 0.34f), (int) (ax + dR * 0.34f)},
                    new int[]{(int) (dCy - dR * 0.86f), (int) (dCy - dR * 0.22f), (int) (dCy - dR * 0.22f)}, 3);
            g.setColor(down ? Gfx.rgb(75, 225, 255) : Gfx.rgb(75, 92, 124));
            g.fillPolygon(new int[]{(int) ax, (int) (ax - dR * 0.34f), (int) (ax + dR * 0.34f)},
                    new int[]{(int) (dCy + dR * 0.86f), (int) (dCy + dR * 0.22f), (int) (dCy + dR * 0.22f)}, 3);
            g.setColor(left ? Gfx.rgb(75, 225, 255) : Gfx.rgb(75, 92, 124));
            g.fillPolygon(new int[]{(int) (ax - dR * 0.86f), (int) (ax - dR * 0.22f), (int) (ax - dR * 0.22f)},
                    new int[]{(int) dCy, (int) (dCy - dR * 0.34f), (int) (dCy + dR * 0.34f)}, 3);
            g.setColor(right ? Gfx.rgb(75, 225, 255) : Gfx.rgb(75, 92, 124));
            g.fillPolygon(new int[]{(int) (ax + dR * 0.86f), (int) (ax + dR * 0.22f), (int) (ax + dR * 0.22f)},
                    new int[]{(int) dCy, (int) (dCy - dR * 0.34f), (int) (dCy + dR * 0.34f)}, 3);
            g.setColor(Gfx.rgb(55, 65, 90));
            g.fillOval((int) (ax - dR * 0.20f), (int) (dCy - dR * 0.20f),
                    (int) (dR * 0.40f), (int) (dR * 0.40f));

            // A and B action buttons
            g.setColor(pressed.contains(Buttons.BTN_A) ? Gfx.rgb(130, 255, 175) : Gfx.rgb(45, 175, 105));
            g.fillOval((int) (aCx - abR), (int) (aCy - abR), (int) (abR * 2), (int) (abR * 2));
            g.setColor(pressed.contains(Buttons.BTN_B) ? Gfx.rgb(255, 145, 165) : Gfx.rgb(210, 55, 85));
            g.fillOval((int) (bCx - abR), (int) (bCy - abR), (int) (abR * 2), (int) (abR * 2));
            Gfx.centerText(g, "A", (int) aCx, (int) (aCy + abR * 0.34f),
                    Gfx.font((int) (abR), true), Gfx.rgb(255, 255, 255));
            Gfx.centerText(g, "B", (int) bCx, (int) (bCy + abR * 0.34f),
                    Gfx.font((int) (abR), true), Gfx.rgb(255, 255, 255));

            // HOME button
            g.setColor(pressed.contains(Buttons.BTN_HOME) ? Gfx.rgb(120, 190, 255) : Gfx.rgb(70, 88, 116));
            g.fillOval((int) (w * 0.5f - homeR), (int) (homeCy - homeR),
                    (int) (homeR * 2), (int) (homeR * 2));
            Gfx.centerText(g, "HOME", (int) (w * 0.5f), (int) (homeCy + homeR * 0.30f),
                    Gfx.font((int) Math.max(11, homeR * 0.52f), true), Gfx.rgb(255, 255, 255));

            // Flanking quick buttons: sport select 1/2/3 on the left, RESTART on the right
            for (Hit hit : hits) {
                if (hit.kind != Hit.SPORT && hit.kind != Hit.RESTART) continue;
                boolean isSel = hit.kind == Hit.SPORT && hit.sport == currentSport;
                Gfx.roundRectBorder(g, hit.x, hit.y, hit.w, hit.h, Math.max(6, 10 * s),
                        isSel ? Gfx.argb(225, 35, 115, 95) : Gfx.argb(225, 20, 28, 46),
                        isSel ? Gfx.rgb(95, 235, 175) : Gfx.argb(180, 90, 120, 160),
                        Math.max(1.5f, 2f * s));
                String label = hit.kind == Hit.RESTART ? "R" : String.valueOf(hit.sport);
                Gfx.centerText(g, label, (int) (hit.x + hit.w * 0.5f),
                        (int) (hit.y + hit.h * 0.70f),
                        Gfx.font((int) Math.max(16, 20 * s), true), Gfx.rgb(235, 245, 255));
            }
            Gfx.centerText(g, "1 TENNIS   2 BOWLING   3 BOXING   •   R RESTART",
                    (int) (w * 0.5f), (int) (h - 16 * s),
                    fitFont(g, "1 TENNIS   2 BOWLING   3 BOXING   •   R RESTART", w - 20 * s,
                            (int) (13 * s), false), Gfx.rgb(135, 170, 205));
        }

        private void layoutOverlay() {
            hits.clear();
            float padB = padBottom();
            float panelH = h - padB;
            float cx = w * 0.5f;
            remoteW = Math.min(w * 0.34f, panelH * 0.44f);
            remoteH = panelH * 0.88f;
            remoteX = cx - remoteW * 0.5f;
            remoteY = padB + panelH * 0.055f;

            soundR = remoteW * 0.09f;
            soundCy = remoteY + remoteH * 0.095f;
            dR = remoteW * 0.34f;
            dCy = remoteY + remoteH * 0.29f;
            abR = remoteW * 0.175f;
            aCx = cx + remoteW * 0.19f;
            bCx = cx - remoteW * 0.19f;
            aCy = bCy = remoteY + remoteH * 0.58f;
            homeR = remoteW * 0.11f;
            homeCy = remoteY + remoteH * 0.80f;

            hits.add(new Hit(Hit.SOUND, cx, soundCy, soundR, Buttons.BTN_PLUS, null, 0));
            hits.add(new Hit(Hit.DPAD, cx, dCy, dR, 0, null, 0));
            hits.add(new Hit(Hit.BUTTON, aCx, aCy, abR, Buttons.BTN_A, "A", 0));
            hits.add(new Hit(Hit.BUTTON, bCx, bCy, abR, Buttons.BTN_B, "B", 0));
            hits.add(new Hit(Hit.HOME, cx, homeCy, homeR, Buttons.BTN_HOME, null, 0));

            float gap = Math.max(8f, w * 0.018f);
            float chipW = Math.min(w * 0.135f, remoteW * 0.46f);
            float chipH = panelH * 0.085f;
            float leftX = remoteX - gap - chipW;
            for (int i = 0; i < 3; i++) {
                float cy = remoteY + remoteH * (0.16f + i * 0.20f);
                hits.add(new Hit(Hit.SPORT, leftX, cy - chipH * 0.5f, chipW, chipH,
                        0, String.valueOf(i + 1), i + 1));
            }
            float rightX = remoteX + remoteW + gap;
            float restartCy = remoteY + remoteH * 0.26f;
            hits.add(new Hit(Hit.RESTART, rightX, restartCy - chipH * 0.5f, chipW, chipH,
                    0, "RESTART", 0));
        }

        private void drawBlade(GCanvas g) {
            if (blade.size() < 2) return;
            for (int pass = 0; pass < 2; pass++) {
                g.setStrokeWidth(pass == 0 ? 16 : 5);
                g.setStrokeCapRound();
                g.setColor(pass == 0 ? Gfx.argb(110, 90, 230, 255) : Gfx.rgb(255, 255, 255));
                for (int i = 1; i < blade.size(); i++) {
                    BladePt a = blade.get(i - 1), b = blade.get(i);
                    if (a.y > padBottom() || b.y > padBottom()) continue;
                    g.drawLine((int) a.x, (int) a.y, (int) b.x, (int) b.y);
                }
            }
        }

        /** 3D LinSports launch screen: 3D background from SportsGame + portrait home overlay. */
        private void renderHome(GCanvas g) {
            layoutHome();
            float s = w / 1080f;
            g.setColor(Gfx.argb(145, 6, 10, 24));
            g.fillRect(0, 0, w, h);
            Gfx.centerGlowText(g, "LINSPORTS 3D", w / 2, (int) (h * 0.095f),
                    Gfx.font((int) (58 * s), true), Gfx.rgb(255, 255, 255), Gfx.rgb(50, 220, 140));
            Gfx.centerText(g, "TENNIS  •  BOWLING  •  BOXING", w / 2, (int) (h * 0.145f),
                    Gfx.font((int) (20 * s), true), Gfx.rgb(160, 235, 205));
            Gfx.centerText(g, "Swipe + Tilt + Wii-style Motion Remote", w / 2, (int) (h * 0.185f),
                    Gfx.font((int) (16 * s), false), Gfx.rgb(165, 200, 235));

            for (HomeButton b : homeButtons) {
                com.linconsole.core.Color border = b.sport == 0 ? Gfx.rgb(65, 225, 150) : b.accent;
                Gfx.roundRectBorder(g, b.x, b.y, b.w, b.h, 20 * s,
                        b.sport == 0 ? Gfx.argb(240, 22, 95, 72) : Gfx.argb(220, 16, 24, 42),
                        border, b.sport == 0 ? 4f * s : 2.5f * s);
                if (b.sport == 0) {
                    Gfx.centerText(g, b.label, (int) (b.x + b.w / 2), (int) (b.y + b.h * 0.56f),
                            Gfx.font((int) (36 * s), true), Gfx.rgb(255, 255, 255));
                    Gfx.centerText(g, b.sub, (int) (b.x + b.w / 2), (int) (b.y + b.h * 0.82f),
                            Gfx.font((int) (14 * s), false), Gfx.rgb(220, 255, 235));
                } else {
                    float ir = b.h * 0.30f;
                    float icx = b.x + b.h * 0.62f;
                    float icy = b.y + b.h * 0.5f;
                    g.setColor(b.accent);
                    g.fillOval((int) (icx - ir), (int) (icy - ir), (int) (ir * 2), (int) (ir * 2));
                    Gfx.centerText(g, String.valueOf(b.sport), (int) icx, (int) (icy + ir * 0.35f),
                            Gfx.font((int) (ir * 1.1f), true), Gfx.rgb(10, 14, 26));
                    g.setColor(Gfx.rgb(255, 255, 255));
                    g.setFont(Gfx.font((int) (26 * s), true));
                    g.drawString(b.label, (int) (b.x + b.h * 1.25f), (int) (b.y + b.h * 0.50f));
                    g.setColor(Gfx.rgb(170, 200, 225));
                    g.setFont(Gfx.font((int) (15 * s), false));
                    g.drawString(b.sub, (int) (b.x + b.h * 1.25f), (int) (b.y + b.h * 0.78f));
                }
            }
            Gfx.centerText(g, "Tilt to move / aim / dodge  •  Swipe the upper pad to swing",
                    w / 2, (int) (h * 0.90f),
                    fitFont(g, "Tilt to move / aim / dodge  •  Swipe the upper pad to swing",
                            w - 24 * s, (int) (16 * s), false), Gfx.rgb(150, 195, 230));
            Gfx.centerText(g, "A / B buttons, D-pad and HOME on the remote below",
                    w / 2, (int) (h * 0.935f),
                    fitFont(g, "A / B buttons, D-pad and HOME on the remote below",
                            w - 24 * s, (int) (15 * s), false), Gfx.rgb(130, 175, 215));
        }

        private void layoutHome() {
            homeButtons.clear();
            float s = w / 1080f;
            float bw = w * 0.80f, bx = w * 0.10f;
            float playY = h * 0.30f, playH = h * 0.095f;
            homeButtons.add(new HomeButton(bx, playY, bw, playH, 0,
                    "PLAY LINSPORTS", "Start with Tennis  •  or choose a sport below", Gfx.rgb(65, 225, 150)));

            String[] names = {"TENNIS", "BOWLING", "BOXING"};
            String[] subs = {"Tilt to run, swipe to smash", "Tilt to aim, swipe to throw", "Dodge, guard, punch left/right"};
            com.linconsole.core.Color[] cols = {
                    Gfx.rgb(60, 190, 245), Gfx.rgb(255, 190, 60), Gfx.rgb(240, 85, 110)
            };
            float cardH = h * 0.095f, gap = h * 0.022f;
            float y0 = h * 0.455f;
            for (int i = 0; i < 3; i++) {
                homeButtons.add(new HomeButton(bx, y0 + i * (cardH + gap), bw, cardH,
                        i + 1, names[i], subs[i], cols[i]));
            }
        }

        private static com.linconsole.core.Font fitFont(GCanvas g, String text, float maxW,
                                                        int base, boolean bold) {
            int size = Math.max(10, base);
            while (size > 10) {
                com.linconsole.core.Font f = Gfx.font(size, bold);
                g.setFont(f);
                if (g.stringWidth(text) <= maxW) return f;
                size -= 1;
            }
            return Gfx.font(10, bold);
        }

        private float padBottom() { return h * 0.55f; }

        private int homeAt(float x, float y) {
            if (homeButtons.isEmpty()) layoutHome();
            for (HomeButton b : homeButtons) {
                if (b.contains(x, y)) return b.sport;
            }
            return -1;
        }

        private Hit hitOverlay(float x, float y) {
            if (hits.isEmpty()) layoutOverlay();
            for (Hit hit : hits) {
                if (!hit.contains(x, y)) continue;
                if (hit.kind == Hit.DPAD) {
                    float dx = x - hit.cx, dy = y - hit.cy;
                    long bit = Math.abs(dx) > Math.abs(dy)
                            ? (dx < 0 ? Buttons.BTN_LEFT : Buttons.BTN_RIGHT)
                            : (dy < 0 ? Buttons.BTN_UP : Buttons.BTN_DOWN);
                    return new Hit(Hit.BUTTON, hit.cx, hit.cy, hit.r, bit,
                            bit == Buttons.BTN_UP ? "UP" : (bit == Buttons.BTN_DOWN ? "DOWN"
                            : (bit == Buttons.BTN_LEFT ? "LEFT" : "RIGHT")), 0);
                }
                return hit;
            }
            return null;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            try { return handleTouch(e); } catch (Exception ignored) { return true; }
        }

        private boolean handleTouch(MotionEvent e) {
            int action = e.getActionMasked(), idx = e.getActionIndex(), pid = e.getPointerId(idx);
            float x = e.getX(idx), y = e.getY(idx);
            if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                if (!playing) {
                    int sp = homeAt(x, y);
                    if (sp >= 0) startSport(sp == 0 ? TENNIS : sp);
                    return true;
                }
                if (y < padBottom()) {
                    Swipe sw = new Swipe();
                    sw.sx = sw.lx = x; sw.sy = sw.ly = y; sw.st = System.currentTimeMillis();
                    swipes.put(pid, sw);
                    blade.add(new BladePt(x, y));
                } else {
                    Hit hit = hitOverlay(x, y);
                    if (hit == null) return true;
                    if (hit.kind == Hit.SOUND) {
                        ctx.setSoundEnabled(!ctx.isSoundEnabled());
                        ctx.sound("menu");
                        return true;
                    }
                    if (hit.kind == Hit.HOME) { goHome(); return true; }
                    if (hit.kind == Hit.SPORT) { startSport(hit.sport); return true; }
                    if (hit.kind == Hit.RESTART) {
                        ctx.input().addEvent(new String[]{"RESTART", ""});
                        ctx.buzzAll(18);
                        return true;
                    }
                    heldButtons.put(pid, hit);
                    if (hit.bit != 0 && !pressed.contains(hit.bit)) pressed.add(hit.bit);
                    ControllerInput in = ctx.input();
                    in.buttons = buttonMask();
                    if (hit.event != null) in.addEvent(new String[]{hit.event, ""});
                    if (hit.bit == Buttons.BTN_A || hit.bit == Buttons.BTN_B) {
                        String motion = currentSport == BOWLING ? "THROW"
                                : (currentSport == BOXING
                                ? (hit.bit == Buttons.BTN_A ? "PUNCH_L" : "PUNCH_R") : "SWING");
                        double nx = (x / w) * 2.0 - 1.0;
                        double ny = ((y - padBottom()) / Math.max(1, h - padBottom())) * 2.0 - 1.0;
                        in.addMotion(motion, 0.9, nx, ny);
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
                        float padB = padBottom();
                        ctx.input().addSlice(sw.lx / w, sw.ly / padB, px / w, py / padB);
                        sw.lx = px; sw.ly = py;
                        trySwipe(sw, px, py, false);
                    } else if (heldButtons.containsKey(id)) {
                        Hit hit = hitOverlay(px, py);
                        Hit old = heldButtons.get(id);
                        if (hit == null || hit.bit != old.bit) {
                            heldButtons.put(id, hit);
                            if (old.bit != 0) pressed.remove(old.bit);
                            if (hit != null && hit.bit != 0 && !pressed.contains(hit.bit)) pressed.add(hit.bit);
                            ctx.input().buttons = buttonMask();
                        }
                    }
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                Swipe sw = swipes.remove(pid);
                if (sw != null) trySwipe(sw, x, y, true);
                Hit old = heldButtons.remove(pid);
                if (old != null && old.bit != 0) {
                    pressed.remove(old.bit);
                    ctx.input().buttons = buttonMask();
                }
                return true;
            }
            return super.onTouchEvent(e);
        }

        /** Emit a Wii-style motion when a fast swipe is detected (also fires mid-swipe for responsiveness). */
        private void trySwipe(Swipe sw, float x, float y, boolean released) {
            long now = System.currentTimeMillis();
            if (now - lastMotion < 150 || now - sw.st > 900) return;
            float dx = x - sw.sx, dy = y - sw.sy;
            float padB = padBottom();
            double dist = Math.hypot(dx / Math.max(1, w), dy / Math.max(1, padB));
            double speed = Math.hypot(dx, dy) / Math.max(40, now - sw.st); // px per ms
            boolean fast = speed > 0.45 && dist > 0.08;
            if ((!fast && !(released && dist > 0.12)) || dist < 0.07) return;
            lastMotion = now;
            double power = Gfx.clamp(dist * 2.4 + speed * 0.35, 0.65, 1.5);
            double nx = Gfx.clamp(dx / Math.max(1, padB), -1, 1);
            double ny = Gfx.clamp(dy / Math.max(1, padB), -1, 1);
            String type = motionForSwipe(dx, dy);
            ctx.input().addMotion(type, power, nx, ny);
            ctx.sound("swing");
            ctx.buzzAll(22);
        }

        private String motionForSwipe(float dx, float dy) {
            if (currentSport == BOWLING) return "THROW";
            if (currentSport == BOXING) return dx < 0 ? "PUNCH_L" : "PUNCH_R";
            return "SWING";
        }

        private String motionForShake() {
            if (currentSport == BOWLING) return "THROW";
            if (currentSport == BOXING) return filtRoll < 0 ? "PUNCH_L" : "PUNCH_R";
            return "SWING";
        }

        private long buttonMask() {
            long m = 0;
            for (Long b : pressed) m |= b;
            return m;
        }

        @Override public void onAccuracyChanged(Sensor s, int a) {}
        @Override public void onSensorChanged(SensorEvent e) {
            try { handleSensor(e); } catch (Exception ignored) {}
        }

        private void handleSensor(SensorEvent e) {
            if (e == null || e.values == null || e.values.length < 3 || e.sensor == null) return;
            int type = e.sensor.getType();
            long now = System.currentTimeMillis();
            double dt = Math.max(0.008, Math.min(0.1, (now - lastSensorSample) / 1000.0));
            lastSensorSample = now;
            ControllerInput in = ctx.input();

            if (type == Sensor.TYPE_ACCELEROMETER) {
                for (int i = 0; i < 3; i++) grav[i] = grav[i] * 0.84 + e.values[i] * 0.16;
                double gx = grav[0], gy = grav[1], gz = grav[2];
                // Portrait phone: roll about screen vertical axis, pitch about horizontal axis.
                double roll = Math.atan2(gx, Math.sqrt(gy * gy + gz * gz));
                double pitch = Math.atan2(gz, Math.sqrt(gx * gx + gy * gy));
                filtRoll = filtRoll * 0.82 + roll * 0.18;
                filtPitch = filtPitch * 0.82 + pitch * 0.18;
                in.tiltX = Gfx.clamp(filtRoll / 0.65, -1, 1);
                in.tiltY = Gfx.clamp(filtPitch / 0.65, -1, 1);
                in.stickX = in.tiltX;
                in.stickY = in.tiltY;
                in.ax = e.values[0]; in.ay = e.values[1]; in.az = e.values[2];

                double jerk = Math.hypot(e.values[0] - prevAcc[0],
                        Math.hypot(e.values[1] - prevAcc[1], e.values[2] - prevAcc[2]));
                prevAcc[0] = e.values[0]; prevAcc[1] = e.values[1]; prevAcc[2] = e.values[2];
                if (playing && now - lastShake > 280
                        && (jerk > 12 || (jerk > 6.5 && angularSpeed > 3.0))) {
                    emitShake(jerk, in, now);
                }
            } else if (type == Sensor.TYPE_GYROSCOPE) {
                gyr[0] = e.values[0]; gyr[1] = e.values[1]; gyr[2] = e.values[2];
                in.gx = e.values[0]; in.gy = e.values[1]; in.gz = e.values[2];
                angularSpeed = Math.hypot(gyr[0], Math.hypot(gyr[1], gyr[2]));
                // Integrate yaw about the phone's vertical axis, low-pass filtered.
                double dyaw = gyr[1] * dt;
                filtYaw += dyaw * 0.35;
                if (filtYaw > Math.PI) filtYaw -= 2 * Math.PI;
                if (filtYaw < -Math.PI) filtYaw += 2 * Math.PI;
                if (playing && now - lastShake > 280 && angularSpeed > 7.0) {
                    emitShake(angularSpeed * 2.0, in, now);
                }
            } else if (type == Sensor.TYPE_ROTATION_VECTOR && e.values.length >= 4) {
                double qw = e.values[0], qx = e.values[1], qy = e.values[2], qz = e.values[3];
                double yaw = Math.atan2(2 * (qw * qy + qx * qz), 1 - 2 * (qy * qy + qz * qz));
                // Shortest-arc low-pass filter for yaw
                double diff = yaw - filtYaw;
                while (diff > Math.PI) diff -= 2 * Math.PI;
                while (diff < -Math.PI) diff += 2 * Math.PI;
                filtYaw += diff * 0.12;
            }
            in.yaw = filtYaw;
            setOptional(in, "roll", filtRoll);
            setOptional(in, "pitch", filtPitch);
            setOptional(in, "pointerX", Gfx.clamp(filtRoll / 0.55, -1, 1));
            setOptional(in, "pointerY", Gfx.clamp(-filtPitch / 0.55, -1, 1));
        }

        /** Feed optional orientation fields when core provides them, with no compile-time dependency. */
        private static void setOptional(ControllerInput in, String name, double value) {
            try {
                java.lang.reflect.Field f = ControllerInput.class.getField(name);
                if (f.getType() == double.class) f.setDouble(in, value);
            } catch (Exception ignored) {}
        }

        private void emitShake(double intensity, ControllerInput in, long now) {
            lastShake = now;
            double power = Gfx.clamp(intensity / 20.0 + angularSpeed * 0.04, 0.75, 1.5);
            in.addMotion(motionForShake(), power, in.tiltX, in.tiltY);
            ctx.sound("swing");
            ctx.buzzAll(28);
        }
    }
}
