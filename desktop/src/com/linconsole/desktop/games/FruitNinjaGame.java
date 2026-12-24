package com.linconsole.desktop.games;

import com.linconsole.desktop.ConsoleContext;
import com.linconsole.desktop.ControllerState;
import com.linconsole.desktop.Game;
import com.linconsole.desktop.Protocol;
import com.linconsole.desktop.RenderUtils;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Fruit Ninja / fruit-slicing arcade game with phone swipe + motion blade controls. */
public final class FruitNinjaGame implements Game {
    private static final class Fruit {
        double x, y, vx, vy, r, rot, vrot;
        int type; // 0..5 fruit, 6 bomb
        boolean dead;
        double born;
    }
    private static final class Particle {
        double x, y, vx, vy, life, maxLife, r;
        Color color;
    }
    private static final class BladePoint {
        double x, y, t;
        BladePoint(double x, double y, double t) { this.x = x; this.y = y; this.t = t; }
    }
    private static final class Pop {
        String text; double x, y, life; Color color;
        Pop(String text, double x, double y, Color color) {
            this.text = text; this.x = x; this.y = y; this.life = 1.0; this.color = color;
        }
    }

    private static final String[] NAMES = {"Watermelon", "Orange", "Apple", "Kiwi", "Pineapple", "Banana", "BOMB"};
    private static final Color[] COLORS = {
            new Color(38, 184, 78), new Color(255, 148, 28), new Color(226, 45, 58),
            new Color(124, 196, 52), new Color(245, 202, 40), new Color(250, 224, 48),
            new Color(40, 42, 52)
    };
    private static final Color[] JUICE = {
            new Color(255, 70, 110), new Color(255, 176, 50), new Color(230, 60, 60),
            new Color(160, 220, 70), new Color(255, 225, 70), new Color(255, 240, 110),
            new Color(255, 90, 20)
    };

    private final List<Fruit> fruits = new ArrayList<Fruit>();
    private final List<Particle> particles = new ArrayList<Particle>();
    private final List<BladePoint> blade = new ArrayList<BladePoint>();
    private final List<Pop> pops = new ArrayList<Pop>();
    private double time, spawnTimer, gravity, scale;
    private int score, best, lives, combo, slicedCount, bombsHit;
    private double comboTimer;
    private boolean gameOver;
    private boolean mouseDown;
    private double lastMouseX, lastMouseY;
    private double swingCooldown;
    private int w = 1280, h = 720;

    @Override public String id() { return "fruit"; }
    @Override public String title() { return "FRUIT SLICE"; }
    @Override public String subtitle() { return "Slice fruits, dodge bombs"; }
    @Override public Color accent() { return new Color(255, 92, 130); }
    @Override public String controlHint() { return "Swipe on touch pad or swing phone to slice. Avoid bombs!"; }

    @Override public void init(ConsoleContext ctx) {
        w = ctx.width; h = ctx.height;
        scale = Math.min(w, h) / 720.0;
        gravity = 880 * scale;
        score = 0; lives = 3; combo = 0; comboTimer = 0; slicedCount = 0; bombsHit = 0;
        best = ctx.getBest("best.fruit", 0);
        time = 0; spawnTimer = 0.6; gameOver = false;
        fruits.clear(); particles.clear(); blade.clear(); pops.clear();
        ctx.hud(title(), "Score " + score + "  Lives " + lives, controlHint());
    }

    @Override public void update(double dt, ConsoleContext ctx) {
        w = ctx.width; h = ctx.height;
        time += dt;
        if (swingCooldown > 0) swingCooldown -= dt;
        if (comboTimer > 0) {
            comboTimer -= dt;
            if (comboTimer <= 0) combo = 0;
        }

        // Consume phone slice segments
        for (int s = 0; s < ctx.controllers.length; s++) {
            ControllerState c = ctx.controllers[s];
            if (!c.connected) continue;
            ControllerState.SliceEvent ev;
            while ((ev = c.pollSlice()) != null) {
                double x1 = ev.x1 * w, y1 = ev.y1 * h, x2 = ev.x2 * w, y2 = ev.y2 * h;
                addBlade(x1, y1); addBlade(x2, y2);
                checkLine(x1, y1, x2, y2, ctx, s);
            }
            ControllerState.MotionEvent m;
            while ((m = c.pollMotion()) != null) {
                if ("TAP".equals(m.type)) {
                    double x = m.x * w, y = m.y * h;
                    checkLine(x - 130 * scale, y + 60 * scale, x + 130 * scale, y - 60 * scale, ctx, s);
                } else if ("SWING".equals(m.type) || "SHAKE".equals(m.type) && swingCooldown <= 0) {
                    swingCooldown = 0.22;
                    double dir = m.x >= 0 ? 1 : -1;
                    double cx = w * (0.25 + 0.5 * Math.abs(m.x));
                    double cy = h * (0.35 + 0.3 * Math.random());
                    checkLine(cx - 330 * scale * dir, cy + 150 * scale,
                            cx + 330 * scale * dir, cy - 150 * scale, ctx, s);
                    addBlade(cx - 330 * scale * dir, cy + 150 * scale);
                    addBlade(cx + 330 * scale * dir, cy - 150 * scale);
                }
            }
        }

        // Keyboard slicing (arrow keys / space) for PC-only play
        ControllerState first = ctx.primary();
        if (first != null && first.justPressed(Protocol.BTN_A | Protocol.BTN_B)) {
            double cx = w * 0.5, cy = h * 0.5;
            checkLine(cx - 400 * scale, cy + 100 * scale, cx + 400 * scale, cy - 100 * scale, ctx, first.slot);
        }

        if (!gameOver) {
            spawnTimer -= dt;
            if (spawnTimer <= 0) {
                spawnWave();
                spawnTimer = Math.max(0.55, 1.35 - time * 0.006) + Math.random() * 0.45;
            }
        }

        for (Iterator<Fruit> it = fruits.iterator(); it.hasNext();) {
            Fruit f = it.next();
            f.x += f.vx * dt;
            f.y += f.vy * dt;
            f.vy += gravity * dt;
            f.rot += f.vrot * dt;
            if (f.y - f.r > h + 40) {
                it.remove();
                if (!f.dead && f.type != 6 && !gameOver) {
                    lives--;
                    ctx.sound.bump();
                    if (lives <= 0) endGame(ctx);
                    else ctx.buzzAll(90);
                }
            }
        }

        for (Iterator<Particle> it = particles.iterator(); it.hasNext();) {
            Particle p = it.next();
            p.x += p.vx * dt; p.y += p.vy * dt; p.vy += gravity * 0.6 * dt;
            p.life -= dt;
            if (p.life <= 0) it.remove();
        }
        for (Iterator<Pop> it = pops.iterator(); it.hasNext();) {
            Pop p = it.next(); p.y -= 45 * scale * dt; p.life -= dt * 0.9;
            if (p.life <= 0) it.remove();
        }
        long now = System.currentTimeMillis();
        while (!blade.isEmpty() && now - blade.get(0).t > 260) blade.remove(0);
        ctx.hud(title(), "Score " + score + "   Best " + best + "   Lives " + lives,
                gameOver ? "GAME OVER - Press HOME / A to restart" : controlHint());
    }

    private void spawnWave() {
        int count = 1 + (int) (Math.random() * (time > 25 ? 4 : 3));
        for (int i = 0; i < count; i++) {
            Fruit f = new Fruit();
            int type = (int) (Math.random() * 100);
            f.type = type < 13 ? 6 : (int) (Math.random() * 6);
            f.r = (f.type == 6 ? 38 : 40 + Math.random() * 16) * scale;
            f.x = w * (0.12 + 0.76 * Math.random());
            f.y = h + f.r + 10;
            double speed = (1080 + Math.random() * 240) * scale;
            double angle = -Math.PI / 2 + (Math.random() - 0.5) * 0.85;
            f.vx = Math.cos(angle) * speed * 0.75 + (w * 0.5 - f.x) * 0.35;
            f.vy = Math.sin(angle) * speed;
            f.rot = Math.random() * Math.PI * 2;
            f.vrot = (Math.random() - 0.5) * 5;
            f.born = time;
            fruits.add(f);
        }
    }

    private void addBlade(double x, double y) {
        blade.add(new BladePoint(x, y, System.currentTimeMillis()));
        if (blade.size() > 48) blade.remove(0);
    }

    private void checkLine(double x1, double y1, double x2, double y2, ConsoleContext ctx, int slot) {
        if (gameOver) return;
        int hits = 0;
        for (Iterator<Fruit> it = fruits.iterator(); it.hasNext();) {
            Fruit f = it.next();
            if (f.dead) continue;
            if (!segmentHitsCircle(x1, y1, x2, y2, f.x, f.y, f.r * 0.95)) continue;
            f.dead = true;
            it.remove();
            if (f.type == 6) {
                bombsHit++;
                lives = 0;
                ctx.sound.bomb();
                ctx.buzz(slot, 600);
                for (int i = 0; i < 45; i++) {
                    double a = Math.random() * Math.PI * 2, sp = (100 + Math.random() * 520) * scale;
                    Particle p = new Particle();
                    p.x = f.x; p.y = f.y; p.vx = Math.cos(a) * sp; p.vy = Math.sin(a) * sp;
                    p.life = 0.45 + Math.random() * 0.5; p.maxLife = p.life;
                    p.r = (4 + Math.random() * 9) * scale;
                    p.color = i % 2 == 0 ? Color.ORANGE : Color.RED;
                    particles.add(p);
                }
                pops.add(new Pop("BOOM!", f.x, f.y, Color.RED));
                endGame(ctx);
                return;
            }
            hits++;
            slicedCount++;
            ctx.sound.splat();
            ctx.buzz(slot, 45);
            for (int i = 0; i < 20; i++) {
                double a = Math.random() * Math.PI * 2, sp = (60 + Math.random() * 340) * scale;
                Particle p = new Particle();
                p.x = f.x; p.y = f.y; p.vx = Math.cos(a) * sp; p.vy = Math.sin(a) * sp;
                p.life = 0.35 + Math.random() * 0.45; p.maxLife = p.life;
                p.r = (3 + Math.random() * 6) * scale; p.color = JUICE[f.type];
                particles.add(p);
            }
            pops.add(new Pop("+" + (10 + f.type), f.x, f.y, JUICE[f.type]));
        }
        if (hits > 0) {
            if (hits >= 2) {
                combo++;
                comboTimer = 1.0;
                int bonus = hits * 10 * combo;
                score += bonus;
                pops.add(new Pop(hits + "x COMBO! +" + bonus, w * 0.5, h * 0.22, Color.YELLOW));
                ctx.sound.score();
            }
            score += hits * 10;
            if (score > best) { best = score; ctx.setBest("best.fruit", best); }
        }
    }

    private void endGame(ConsoleContext ctx) {
        gameOver = true;
        ctx.buzzAll(400);
    }

    private static boolean segmentHitsCircle(double x1, double y1, double x2, double y2,
                                             double cx, double cy, double r) {
        double dx = x2 - x1, dy = y2 - y1;
        double len2 = dx * dx + dy * dy;
        double t = len2 < 1e-6 ? 0 : ((cx - x1) * dx + (cy - y1) * dy) / len2;
        t = RenderUtils.clamp(t, 0, 1);
        double px = x1 + t * dx, py = y1 + t * dy;
        return (px - cx) * (px - cx) + (py - cy) * (py - cy) <= r * r;
    }

    @Override public void render(Graphics2D g, int w, int h, ConsoleContext ctx) {
        this.w = w; this.h = h;
        scale = Math.min(w, h) / 720.0;
        RenderUtils.aa(g);
        // Dojo-like bamboo background
        RenderUtils.gradient(g, 0, 0, w, h, new Color(24, 14, 34), new Color(58, 21, 42));
        g.setColor(RenderUtils.fade(new Color(255, 110, 150), 0.07));
        for (int i = 0; i < 10; i++) {
            int bx = (int) ((i * 0.113 + 0.02) * w);
            g.fillRect(bx, 0, (int) (26 * scale), h);
        }
        g.setColor(RenderUtils.fade(Color.BLACK, 0.35));
        g.fillRect(0, (int) (h * 0.86), w, (int) (h * 0.14));

        // Score HUD
        g.setColor(Color.WHITE);
        g.setFont(RenderUtils.font((int) (44 * scale), true));
        g.drawString(String.valueOf(score), (int) (34 * scale), (int) (62 * scale));
        g.setFont(RenderUtils.font((int) (20 * scale), false));
        g.setColor(new Color(255, 200, 215));
        g.drawString("BEST " + best + "   SLICED " + slicedCount, (int) (34 * scale), (int) (92 * scale));
        for (int i = 0; i < 3; i++) {
            g.setColor(i < lives ? new Color(255, 80, 110) : new Color(90, 60, 75));
            g.fillOval((int) (w - (60 + i * 48) * scale), (int) (34 * scale), (int) (28 * scale), (int) (28 * scale));
        }

        for (Fruit f : fruits) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(f.x, f.y);
            g2.rotate(f.rot);
            if (f.type == 6) {
                g2.setColor(new Color(25, 26, 34));
                g2.fillOval((int) -f.r, (int) -f.r, (int) (f.r * 2), (int) (f.r * 2));
                g2.setColor(Color.RED);
                g2.setFont(RenderUtils.font((int) (f.r * 1.0), true));
                int tw = g2.getFontMetrics().stringWidth("!");
                g2.drawString("!", -tw / 2, (int) (f.r * 0.36));
                g2.setColor(new Color(255, 190, 40));
                g2.setStroke(new java.awt.BasicStroke((int) (4 * scale)));
                g2.drawArc((int) (-f.r * 0.8), (int) (-f.r * 1.1), (int) (f.r * 1.6), (int) (f.r * 0.9), 200, 140);
            } else {
                g2.setColor(COLORS[f.type]);
                g2.fillOval((int) -f.r, (int) -f.r, (int) (f.r * 2), (int) (f.r * 2));
                g2.setColor(RenderUtils.fade(Color.WHITE, 0.25));
                g2.fillOval((int) (-f.r * 0.65), (int) (-f.r * 0.7), (int) (f.r * 0.7), (int) (f.r * 0.5));
                g2.setColor(new Color(50, 110, 40));
                g2.fillRect((int) (-3 * scale), (int) (-f.r - 9 * scale), (int) (6 * scale), (int) (12 * scale));
                if (f.type == 0) { // watermelon stripes
                    g2.setColor(new Color(18, 100, 45));
                    for (int k = -2; k <= 2; k++) {
                        g2.drawArc((int) (-f.r * 0.9), (int) (-f.r * 0.9 + k * f.r * 0.32),
                                (int) (f.r * 1.8), (int) (f.r * 1.4), 180, 160);
                    }
                }
            }
            g2.dispose();
        }

        for (Particle p : particles) {
            g.setColor(RenderUtils.fade(p.color, p.life / p.maxLife));
            g.fillOval((int) (p.x - p.r), (int) (p.y - p.r), (int) (p.r * 2), (int) (p.r * 2));
        }
        for (Pop p : pops) {
            g.setColor(RenderUtils.fade(p.color, p.life));
            g.setFont(RenderUtils.font((int) (28 * scale), true));
            int tw = g.getFontMetrics().stringWidth(p.text);
            g.drawString(p.text, (int) (p.x - tw / 2), (int) p.y);
        }

        // Glowing blade trail
        if (blade.size() > 1) {
            for (int pass = 0; pass < 3; pass++) {
                g.setStroke(new java.awt.BasicStroke((float) ((12 - pass * 4) * scale),
                        java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
                g.setColor(pass == 2 ? Color.WHITE : RenderUtils.fade(new Color(120, 235, 255), 0.45 - pass * 0.1));
                for (int i = 1; i < blade.size(); i++) {
                    BladePoint a = blade.get(i - 1), b = blade.get(i);
                    double alpha = 1 - (System.currentTimeMillis() - b.t) / 260.0;
                    if (alpha <= 0) continue;
                    g.drawLine((int) a.x, (int) a.y, (int) b.x, (int) b.y);
                }
            }
        }

        if (gameOver) {
            g.setColor(new Color(0, 0, 0, 150));
            g.fillRect(0, 0, w, h);
            RenderUtils.centerGlowText(g, "GAME OVER", w / 2, (int) (h * 0.42),
                    RenderUtils.font((int) (72 * scale), true), Color.WHITE, new Color(255, 60, 110));
            RenderUtils.centerText(g, "FINAL SCORE " + score + "   BEST " + best, w / 2, (int) (h * 0.52),
                    RenderUtils.font((int) (30 * scale), true), Color.YELLOW);
            RenderUtils.centerText(g, "Press A / HOME or tap RESTART to play again", w / 2, (int) (h * 0.60),
                    RenderUtils.font((int) (20 * scale), false), new Color(210, 220, 240));
        }
    }

    @Override public void onControllerEvent(int slot, String type, String[] args, ConsoleContext ctx) {
        if ("EVENT".equals(type) && args.length >= 1 && ("RESTART".equals(args[0]) || "A".equals(args[0]) || "HOME".equals(args[0]))) {
            if (gameOver) init(ctx);
        }
    }

    @Override public void onKeyDown(int keyCode, ConsoleContext ctx) {
        if (gameOver && (keyCode == KeyEvent.VK_SPACE || keyCode == KeyEvent.VK_ENTER || keyCode == KeyEvent.VK_ESCAPE)) init(ctx);
        if (keyCode == KeyEvent.VK_SPACE) {
            double cx = w * 0.5, cy = h * 0.5;
            checkLine(cx - 420 * scale, cy + 100 * scale, cx + 420 * scale, cy - 100 * scale, ctx, 0);
        }
    }
    @Override public void onKeyUp(int keyCode, ConsoleContext ctx) {}
    @Override public void onMousePressed(int x, int y, ConsoleContext ctx) {
        mouseDown = true; lastMouseX = x; lastMouseY = y; addBlade(x, y);
    }
    @Override public void onMouseDragged(int x, int y, ConsoleContext ctx) {
        if (mouseDown) { addBlade(x, y); checkLine(lastMouseX, lastMouseY, x, y, ctx, 0); }
        lastMouseX = x; lastMouseY = y;
    }
    @Override public void onMouseReleased(int x, int y, ConsoleContext ctx) { mouseDown = false; }
    @Override public void dispose() {}
}
