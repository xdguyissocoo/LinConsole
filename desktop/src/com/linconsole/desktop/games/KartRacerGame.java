package com.linconsole.desktop.games;

import com.linconsole.desktop.ConsoleContext;
import com.linconsole.desktop.ControllerState;
import com.linconsole.desktop.Game;
import com.linconsole.desktop.Protocol;
import com.linconsole.desktop.RenderUtils;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

/** Mario Kart-inspired pseudo-3D kart racer: tilt to steer, drift, items, boost, 3 laps. */
public final class KartRacerGame implements Game {
    private static final int SEG_LEN = 200;
    private static final int ROAD_W = 2000;
    private static final int DRAW_DIST = 140;
    private static final int TRACK_SEGMENTS = 640;
    private static final double MAX_SPEED = 11000;
    private static final double ACCEL = 4200;
    private static final double BRAKE = 9000;
    private static final double OFFROAD_DECEL = 6500;

    private static final class Segment {
        int index;
        double curve, hill, y1, y2;
        boolean finish;
        final List<Prop> props = new ArrayList<Prop>();
    }
    private static final class Prop {
        int kind; // 0=tree,1=itembox,2=coin,3=sign
        double x; // -1.5..1.5 relative to road half-width
        boolean taken;
        double bob;
    }
    private static final class Racer {
        double pos, x, speed, targetSpeed;
        Color color;
        String name;
        double boost, spin;
        int lap;
        int item; // 0 none, 1 boost, 2 shell, 3 banana
        boolean hit;
    }

    private final Segment[] segs = new Segment[TRACK_SEGMENTS];
    private final List<Racer> ai = new ArrayList<Racer>();
    private final List<Projectile> projectiles = new ArrayList<Projectile>();
    private final List<Banana> bananas = new ArrayList<Banana>();
    private static final class Projectile {
        double pos, x, speed; boolean fromPlayer;
    }
    private static final class Banana {
        double pos, x; boolean hit;
    }

    private Racer player;
    private double time, countdown = 3.6, scale = 1;
    private double steerSmooth, cameraShake, flash;
    private int finishPlace = 0, bestLap = 0;
    private boolean finished, keyLeft, keyRight, keyBrake;
    private int w = 1280, h = 720;
    private String banner = "";
    private double bannerTimer;

    @Override public String id() { return "kart"; }
    @Override public String title() { return "TURBO KART"; }
    @Override public String subtitle() { return "Tilt to steer • Drift • Boost • Items"; }
    @Override public Color accent() { return new Color(255, 195, 45); }
    @Override public String controlHint() { return "Tilt phone / D-pad to steer, A = use item, B = brake, SHAKE = drift boost"; }

    private void buildTrack() {
        for (int i = 0; i < TRACK_SEGMENTS; i++) {
            Segment s = new Segment();
            s.index = i;
            double phase = i / (double) TRACK_SEGMENTS * Math.PI * 2;
            s.curve = Math.sin(phase * 2) * 2.6 + Math.sin(phase * 5) * 1.1;
            s.hill = Math.sin(phase * 3) * 900;
            s.finish = (i < 3);
            s.y1 = Math.sin(phase * 3) * 900;
            s.y2 = Math.sin((i + 1) / (double) TRACK_SEGMENTS * Math.PI * 2 * 3) * 900;
            if (i % 70 == 35 && i > 20) {
                for (int k = -1; k <= 1; k++) {
                    Prop p = new Prop(); p.kind = 1; p.x = k * 0.60; s.props.add(p);
                }
            }
            if (i % 12 == 0 && i > 10) {
                Prop p = new Prop(); p.kind = 0; p.x = (i % 24 == 0 ? -1.55 : 1.55); s.props.add(p);
            }
            if (i % 18 == 6) {
                for (int k = -1; k <= 1; k++) {
                    Prop p = new Prop(); p.kind = 2; p.x = k * 0.45; s.props.add(p);
                }
            }
            segs[i] = s;
        }
    }

    @Override public void init(ConsoleContext ctx) {
        w = ctx.width; h = ctx.height; scale = Math.min(w, h) / 720.0;
        buildTrack();
        countdown = 3.6; time = 0; finished = false; finishPlace = 0;
        steerSmooth = 0; cameraShake = 0; flash = 0;
        projectiles.clear(); bananas.clear();
        player = new Racer();
        player.pos = 10 * SEG_LEN; player.x = 0; player.speed = 0;
        player.color = new Color(235, 45, 60); player.name = "YOU";
        Color[] cols = {new Color(50, 130, 240), new Color(245, 190, 35), new Color(80, 210, 110),
                new Color(180, 80, 230), new Color(250, 120, 40)};
        String[] names = {"LUIGI", "PEACH", "TOAD", "YOSHI", "BOWSER"};
        ai.clear();
        for (int i = 0; i < 5; i++) {
            Racer r = new Racer();
            r.pos = (10 - i * 3) * SEG_LEN;
            r.x = (i - 2) * 0.34;
            r.speed = 0;
            r.color = cols[i]; r.name = names[i];
            r.targetSpeed = MAX_SPEED * (0.78 + i * 0.035);
            r.lap = 0;
            ai.add(r);
        }
        ctx.hud(title(), "3 LAPS - Get ready!", controlHint());
    }

    private void useItem(ConsoleContext ctx) {
        if (player.item == 0 || finished || countdown > 0) return;
        int it = player.item; player.item = 0;
        if (it == 1) {
            player.boost = 2.2;
            ctx.sound.boost(); ctx.buzzAll(180);
            banner = "TURBO BOOST!"; bannerTimer = 0.8;
        } else if (it == 2) {
            Projectile p = new Projectile();
            p.pos = player.pos + 400; p.x = player.x; p.speed = MAX_SPEED * 1.9; p.fromPlayer = true;
            projectiles.add(p);
            ctx.sound.boost();
            banner = "SHELL FIRED!"; bannerTimer = 0.6;
        } else {
            Banana b = new Banana(); b.pos = player.pos - 300; b.x = player.x;
            bananas.add(b);
            ctx.sound.menu();
            banner = "BANANA DROPPED!"; bannerTimer = 0.6;
        }
    }

    @Override public void update(double dt, ConsoleContext ctx) {
        w = ctx.width; h = ctx.height; scale = Math.min(w, h) / 720.0;
        time += dt;
        if (bannerTimer > 0) bannerTimer -= dt;
        if (cameraShake > 0) cameraShake -= dt;
        if (flash > 0) flash -= dt;

        // Controller / keyboard input
        double steer = 0;
        boolean brake = keyBrake, useItem = false, drift = false;
        for (ControllerState c : ctx.controllers) {
            if (!c.connected) continue;
            steer += c.steer();
            if (c.pressed(Protocol.BTN_B | Protocol.BTN_DOWN)) brake = true;
            if (c.justPressed(Protocol.BTN_A)) useItem = true;
            ControllerState.MotionEvent m;
            while ((m = c.pollMotion()) != null) {
                if ("SHAKE".equals(m.type) || "SWING".equals(m.type)) drift = true;
                else if ("TAP".equals(m.type)) useItem = true;
            }
            String[] ev;
            while ((ev = c.pollEvent()) != null) {
                if ("A".equals(ev[0]) || "ITEM".equals(ev[0])) useItem = true;
                else if ("RESTART".equals(ev[0])) init(ctx);
            }
            if (c.justPressed(Protocol.BTN_HOME)) { ctx.goHome(); return; }
        }
        if (keyLeft) steer -= 1;
        if (keyRight) steer += 1;
        steer = RenderUtils.clamp(steer, -1, 1);
        steerSmooth += (steer - steerSmooth) * Math.min(1, dt * 9);
        if (useItem) useItem(ctx);

        if (countdown > 0) {
            double before = Math.ceil(countdown);
            countdown -= dt;
            double after = Math.ceil(countdown);
            if (after != before && after > 0) ctx.sound.countdown(false);
            if (countdown <= 0) { ctx.sound.countdown(true); banner = "GO!"; bannerTimer = 0.9; }
            ctx.hud(title(), "Lap 1/3   Position 3/6", "Countdown... " + Math.max(0, Math.ceil(countdown)));
            return;
        }
        if (finished) {
            ctx.hud(title(), "FINISHED! Position " + finishPlace + "/6", "Press A / R to race again, HOME for menu");
            return;
        }

        Segment cur = segAt(player.pos);
        double grip = 1.0;
        if (player.boost > 0) { player.boost -= dt; grip = 1.2; }
        if (drift && Math.abs(steerSmooth) > 0.3) {
            player.boost = Math.max(player.boost, 0.12);
        }
        double maxSp = player.boost > 0 ? MAX_SPEED * 1.38 : MAX_SPEED;
        if (brake) player.speed -= BRAKE * dt;
        else player.speed += ACCEL * dt * (player.boost > 0 ? 1.6 : 1.0);
        if (Math.abs(player.x) > 1.0) player.speed -= OFFROAD_DECEL * dt;
        player.speed = RenderUtils.clamp(player.speed, 0, maxSp);
        // Centrifugal drift on curves
        player.x -= cur.curve * (player.speed / MAX_SPEED) * (player.speed / MAX_SPEED) * dt * 0.62;
        player.x += steerSmooth * dt * 1.75 * grip;
        if (player.speed < 1500) player.x += steerSmooth * dt * 0.55;
        player.x = RenderUtils.clamp(player.x, -2.1, 2.1);

        double prevPos = player.pos;
        player.pos += player.speed * dt;
        if ((int) (player.pos / (TRACK_SEGMENTS * SEG_LEN)) > (int) (prevPos / (TRACK_SEGMENTS * SEG_LEN))) {
            player.lap++;
            if (player.lap >= 3) {
                finished = true;
                finishPlace = 1;
                for (Racer r : ai) if (r.lap >= 3 && r.pos > player.pos) finishPlace++;
                banner = "FINISH! POSITION " + finishPlace; bannerTimer = 999;
                ctx.sound.score(); ctx.buzzAll(350);
                if (bestLap == 0 || time < bestLap) bestLap = (int) time;
                ctx.setBest("best.kart", Math.min(finishPlace, ctx.getBest("best.kart", 99)));
            } else {
                banner = "LAP " + (player.lap + 1) + "/3"; bannerTimer = 1.4;
                ctx.sound.score();
            }
        }

        // Pick up props on current segment
        int si = segAt(player.pos).index;
        for (int k = Math.max(0, si - 1); k <= Math.min(TRACK_SEGMENTS - 1, si + 1); k++) {
            for (Prop p : segs[k].props) {
                if (p.taken) continue;
                if (p.kind == 1 && Math.abs(p.x - player.x) < 0.36 && player.item == 0) {
                    p.taken = true;
                    player.item = 1 + (int) (Math.random() * 3);
                    ctx.sound.score(); ctx.buzzAll(60);
                    banner = "ITEM: " + (player.item == 1 ? "TURBO" : player.item == 2 ? "SHELL" : "BANANA");
                    bannerTimer = 0.8;
                } else if (p.kind == 2 && Math.abs(p.x - player.x) < 0.28) {
                    p.taken = true;
                    player.speed = Math.min(maxSp, player.speed + 350);
                    ctx.sound.menu();
                }
            }
        }

        // AI
        for (int i = 0; i < ai.size(); i++) {
            Racer r = ai.get(i);
            double aiCurve = segAt(r.pos).curve;
            double rubber = (player.pos - r.pos) / (TRACK_SEGMENTS * SEG_LEN) * 0.12;
            double sp = r.targetSpeed * (1 + rubber) * (r.hit ? 0.45 : 1.0);
            r.speed += (sp - r.speed) * Math.min(1, dt * 1.6);
            r.x += (-aiCurve * 0.16 + Math.sin(time * 0.8 + i * 1.9) * 0.28 - r.x * 0.6) * dt;
            r.x = RenderUtils.clamp(r.x, -0.85, 0.85);
            r.pos += r.speed * dt;
            if (r.hit) { r.hit = false; }
            if (r.boost > 0) r.boost -= dt;
            int oldLap = r.lap;
            r.lap = (int) (r.pos / (TRACK_SEGMENTS * SEG_LEN));
            if (r.lap > oldLap && r.lap >= 3 && !finished) {
                finished = true;
                finishPlace = 2;
                for (Racer o : ai) if (o.lap >= 3 && o.pos > player.pos) finishPlace++;
                banner = "FINISH! POSITION " + finishPlace; bannerTimer = 999;
                ctx.sound.bomb();
            }
            // Collision with player
            if (Math.abs(r.pos - player.pos) < 320 && Math.abs(r.x - player.x) < 0.32) {
                player.speed *= 0.86; r.speed *= 0.92;
                player.x += (player.x >= r.x ? 0.18 : -0.18);
                cameraShake = 0.18; ctx.sound.bump(); ctx.buzzAll(80);
            }
        }

        // Shells
        for (int i = projectiles.size() - 1; i >= 0; i--) {
            Projectile p = projectiles.get(i);
            p.pos += p.speed * dt;
            boolean gone = false;
            for (Racer r : ai) {
                if (Math.abs(r.pos - p.pos) < 350 && Math.abs(r.x - p.x) < 0.4) {
                    r.hit = true; r.speed *= 0.35;
                    ctx.sound.hit(); ctx.buzzAll(60);
                    banner = "HIT " + r.name + "!"; bannerTimer = 0.7;
                    gone = true; break;
                }
            }
            if (gone || p.pos > player.pos + TRACK_SEGMENTS * SEG_LEN) projectiles.remove(i);
        }
        // Bananas
        for (Banana b : bananas) {
            for (Racer r : ai) {
                if (!b.hit && Math.abs(r.pos - b.pos) < 300 && Math.abs(r.x - b.x) < 0.32) {
                    b.hit = true; r.hit = true; r.speed *= 0.4;
                    ctx.sound.hit();
                }
            }
        }

        int place = 1;
        for (Racer r : ai) if (r.pos > player.pos) place++;
        ctx.hud(title(), "Lap " + Math.min(3, player.lap + 1) + "/3   Position " + place + "/6   Item "
                + (player.item == 0 ? "NONE" : player.item == 1 ? "TURBO" : player.item == 2 ? "SHELL" : "BANANA"),
                controlHint());
    }

    private Segment segAt(double pos) {
        int i = (int) Math.floor(pos / SEG_LEN) % TRACK_SEGMENTS;
        if (i < 0) i += TRACK_SEGMENTS;
        return segs[i];
    }

    @Override public void render(Graphics2D g, int w, int h, ConsoleContext ctx) {
        this.w = w; this.h = h; scale = Math.min(w, h) / 720.0;
        RenderUtils.aa(g);
            Graphics2D g2 = (Graphics2D) g.create();
        if (cameraShake > 0) g2.translate((Math.random() - 0.5) * 10 * scale, (Math.random() - 0.5) * 8 * scale);
        int hh = h / 2;
        // Sky + hills
        RenderUtils.gradient(g, 0, 0, w, hh + 40, new Color(55, 160, 245), new Color(180, 230, 255));
        g2.setColor(new Color(95, 190, 115));
        g2.fillRect(0, hh - 30, w, 60);
        g2.setColor(new Color(235, 245, 255, 180));
        for (int i = 0; i < 5; i++) {
            int cx = (int) (((i * 317 + time * 8) % (w + 300)) - 150);
            int cy = (int) (hh * (0.32 + (i % 3) * 0.12));
            g2.fillOval(cx, cy, (int) (110 * scale), (int) (36 * scale));
            g2.fillOval(cx + (int) (35 * scale), cy - (int) (18 * scale), (int) (70 * scale), (int) (40 * scale));
        }

        double cameraH = 1050;
        double cameraDepth = 1 / Math.tan((100 / 2) * Math.PI / 180); // FOV 100
        double playerSeg = player.pos / SEG_LEN;
        int baseIndex = (int) Math.floor(playerSeg) % TRACK_SEGMENTS;
        double basePercent = playerSeg - Math.floor(playerSeg);
        Segment base = segs[baseIndex];
        double playerY = base.y1 + (base.y2 - base.y1) * basePercent;
        double x = 0, dx = -(base.curve * basePercent);
        double maxY = h;

        // Build projected segments back-to-front
        List<Proj> projected = new ArrayList<Proj>();
        for (int n = 0; n < DRAW_DIST; n++) {
            int idx = (baseIndex + n) % TRACK_SEGMENTS;
            Segment s = segs[idx];
            double z1 = (n - basePercent) * SEG_LEN + 1;
            double z2 = (n + 1 - basePercent) * SEG_LEN;
            double scale1 = cameraDepth / z1;
            double scale2 = cameraDepth / z2;
            double sx1 = w / 2 + scale1 * (-player.x * ROAD_W - x) * w / 2;
            double sy1 = hh - scale1 * (s.y1 - playerY - cameraH) * h / 2;
            double sw1 = scale1 * ROAD_W * w / 2;
            double sx2 = w / 2 + scale2 * (-player.x * ROAD_W - x - dx) * w / 2;
            double sy2 = hh - scale2 * (s.y2 - playerY - cameraH) * h / 2;
            double sw2 = scale2 * ROAD_W * w / 2;
            x += dx;
            dx += s.curve;
            if (sy2 >= maxY || sy2 >= sy1) continue;
            maxY = sy2;
            Proj pr = new Proj();
            pr.s = s; pr.x1 = sx1; pr.y1 = sy1; pr.w1 = sw1; pr.x2 = sx2; pr.y2 = sy2; pr.w2 = sw2;
            projected.add(pr);
        }
        // Draw far to near
        for (int i = projected.size() - 1; i >= 0; i--) {
            Proj p = projected.get(i);
            boolean alt = (p.s.index / 3) % 2 == 0;
            g2.setColor(alt ? new Color(65, 175, 90) : new Color(55, 160, 82));
            g2.fillRect(0, (int) p.y2, w, (int) Math.ceil(p.y1 - p.y2) + 1);
            // Rumble strips
            drawQuad(g, p.x1 - p.w1 * 1.18, p.y1, p.w1 * 0.18, p.x2 - p.w2 * 1.18, p.y2, p.w2 * 0.18,
                    alt ? Color.WHITE : new Color(225, 45, 55));
            drawQuad(g, p.x1 + p.w1 * 1.00, p.y1, p.w1 * 0.18, p.x2 + p.w2 * 1.00, p.y2, p.w2 * 0.18,
                    alt ? Color.WHITE : new Color(225, 45, 55));
            // Road
            drawQuad(g, p.x1 - p.w1, p.y1, p.w1 * 2, p.x2 - p.w2, p.y2, p.w2 * 2,
                    alt ? new Color(92, 96, 108) : new Color(82, 86, 98));
            if (alt) {
                drawQuad(g, p.x1 - p.w1 * 0.02, p.y1, p.w1 * 0.04, p.x2 - p.w2 * 0.02, p.y2, p.w2 * 0.04,
                        new Color(240, 240, 240, 170));
            }
            if (p.s.finish) {
                int cells = 12;
                for (int c = 0; c < cells; c++) {
                    double a = -1 + 2.0 * c / cells, b = -1 + 2.0 * (c + 1) / cells;
                    drawQuad(g, p.x1 + p.w1 * a, p.y1, p.w1 * (b - a),
                            p.x2 + p.w2 * a, p.y2, p.w2 * (b - a),
                            (c + p.s.index) % 2 == 0 ? Color.WHITE : Color.BLACK);
                }
            }
        }
        // Draw props & racers near-to-far (over the road)
        for (int i = projected.size() - 1; i >= 0; i--) {
            Proj p = projected.get(i);
            double depthScale = p.w2 / (w * 0.15);
            for (Prop prop : p.s.props) {
                if (prop.taken) continue;
                double px = p.x2 + p.w2 * prop.x;
                double py = p.y2;
                double ps = Math.max(2, p.w2 * 0.28);
                if (prop.kind == 0) {
                    g2.setColor(new Color(90, 58, 35));
                    g2.fillRect((int) (px - ps * 0.10), (int) (py - ps * 0.8), (int) (ps * 0.20), (int) (ps * 0.8));
                    g2.setColor(new Color(40, 140, 65));
                    g2.fillOval((int) (px - ps * 0.55), (int) (py - ps * 1.8), (int) (ps * 1.1), (int) (ps * 1.2));
                } else if (prop.kind == 1) {
                    double bob = Math.sin(time * 4 + prop.bob) * ps * 0.12;
                    g2.setColor(new Color(255, 210, 40));
                    g2.fillRect((int) (px - ps * 0.38), (int) (py - ps * 1.1 + bob), (int) (ps * 0.76), (int) (ps * 0.76));
                    g2.setColor(Color.WHITE);
                    g2.setFont(RenderUtils.font(Math.max(8, (int) (ps * 0.5)), true));
                    RenderUtils.centerText(g, "?", (int) px, (int) (py - ps * 0.52 + bob),
                            RenderUtils.font(Math.max(8, (int) (ps * 0.5)), true), Color.WHITE);
                } else if (prop.kind == 2) {
                    g2.setColor(new Color(255, 215, 40));
                    g2.fillOval((int) (px - ps * 0.2), (int) (py - ps * 0.75 + Math.sin(time * 5 + prop.bob) * ps * 0.15),
                            (int) (ps * 0.4), (int) (ps * 0.4));
                }
            }
            // Racers in this segment
            for (Racer r : ai) {
                if (segAt(r.pos).index != p.s.index) continue;
                double px = p.x2 + p.w2 * r.x;
                double py = p.y2;
                double ps = Math.max(6, p.w2 * 0.45);
                drawKart(g, px, py, ps, r.color, r.name, false);
            }
            for (Banana b : bananas) {
                if (!b.hit && segAt(b.pos).index == p.s.index) {
                    double px = p.x2 + p.w2 * b.x;
                    double ps = Math.max(5, p.w2 * 0.25);
                    g2.setColor(new Color(245, 220, 40));
                    g2.fillOval((int) (px - ps * 0.3), (int) (p.y2 - ps * 0.6), (int) (ps * 0.6), (int) (ps * 0.6));
                }
            }
        }

        // Player kart (bottom center)
        double playerScale = 1.05 * scale;
        drawKart(g, w / 2 + steerSmooth * 16 * scale, h * 0.84 + (player.boost > 0 ? Math.sin(time * 30) * 2 * scale : 0),
                118 * playerScale, player.color, "YOU", player.boost > 0);

        // Boost flame
        if (player.boost > 0) {
            g2.setColor(new Color(255, 140, 30, 180));
            g2.fillOval((int) (w / 2 - 26 * scale), (int) (h * 0.94), (int) (18 * scale), (int) (36 * scale));
            g2.fillOval((int) (w / 2 + 8 * scale), (int) (h * 0.94), (int) (18 * scale), (int) (36 * scale));
            g2.setColor(new Color(255, 240, 80, 220));
            g2.fillOval((int) (w / 2 - 22 * scale), (int) (h * 0.94), (int) (10 * scale), (int) (24 * scale));
            g2.fillOval((int) (w / 2 + 12 * scale), (int) (h * 0.94), (int) (10 * scale), (int) (24 * scale));
        }
        g2.dispose();

        // HUD
        int place = 1;
        for (Racer r : ai) if (r.pos > player.pos) place++;
        RenderUtils.roundRect(g, 18 * scale, 16 * scale, 240 * scale, 96 * scale, 14 * scale, new Color(10, 18, 32, 205));
        g.setColor(Color.WHITE);
        g.setFont(RenderUtils.font((int) (42 * scale), true));
        g.drawString(ordinal(place), (int) (32 * scale), (int) (66 * scale));
        g.setFont(RenderUtils.font((int) (20 * scale), true));
        g.drawString("LAP " + Math.min(3, player.lap + 1) + "/3", (int) (150 * scale), (int) (48 * scale));
        g.setFont(RenderUtils.font((int) (15 * scale), false));
        g.setColor(new Color(190, 215, 240));
        g.drawString((int) (player.speed / 28) + " km/h", (int) (150 * scale), (int) (76 * scale));

        // Item slot
        RenderUtils.roundRectBorder(g, w - 120 * scale, 16 * scale, 100 * scale, 100 * scale, 14 * scale,
                new Color(10, 18, 32, 200), Color.YELLOW, 2f);
        String itemName = player.item == 0 ? "-" : player.item == 1 ? "BOOST" : player.item == 2 ? "SHELL" : "BANANA";
        RenderUtils.centerText(g, itemName, (int) (w - 70 * scale), (int) (74 * scale),
                RenderUtils.font((int) (16 * scale), true), Color.YELLOW);
        if (player.item != 0) {
            RenderUtils.centerText(g, "A", (int) (w - 70 * scale), (int) (102 * scale),
                    RenderUtils.font((int) (14 * scale), false), new Color(200, 215, 235));
        }

        // Minimap
        drawMinimap(g, w - 120 * scale, h - 120 * scale, 96 * scale, place);

        if (countdown > 0) {
            RenderUtils.centerGlowText(g, String.valueOf(Math.max(1, (int) Math.ceil(countdown))), w / 2, (int) (h * 0.38),
                    RenderUtils.font((int) (140 * scale), true), Color.WHITE, new Color(255, 190, 40));
        } else if (bannerTimer > 0 && !banner.isEmpty() && bannerTimer < 900) {
            RenderUtils.centerGlowText(g, banner, w / 2, (int) (h * 0.28),
                    RenderUtils.font((int) (54 * scale), true), Color.YELLOW, new Color(255, 100, 20));
        }
        if (finished) {
            g.setColor(new Color(0, 0, 0, 150)); g.fillRect(0, 0, w, h);
            RenderUtils.centerGlowText(g, "FINISH! " + ordinal(finishPlace), w / 2, (int) (h * 0.42),
                    RenderUtils.font((int) (68 * scale), true), Color.WHITE, new Color(255, 195, 45));
            RenderUtils.centerText(g, "Press A / R to race again  |  HOME for console menu", w / 2, (int) (h * 0.52),
                    RenderUtils.font((int) (22 * scale), false), new Color(210, 225, 240));
        }
        if (flash > 0) {
            g.setColor(RenderUtils.fade(Color.WHITE, flash)); g.fillRect(0, 0, w, h);
        }
    }

    private static final class Proj {
        Segment s; double x1, y1, w1, x2, y2, w2;
    }

    private static void drawQuad(Graphics2D g, double x1, double y1, double w1, double x2, double y2, double w2, Color c) {
        g.setColor(c);
        g.fillPolygon(new int[]{(int) (x1 - w1 / 2), (int) (x1 + w1 / 2), (int) (x2 + w2 / 2), (int) (x2 - w2 / 2)},
                new int[]{(int) y1, (int) y1, (int) y2, (int) y2}, 4);
    }

    private void drawKart(Graphics2D g, double x, double y, double s, Color body, String label, boolean boosting) {
            Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(x, y);
        // wheels
        g2.setColor(new Color(25, 25, 32));
        g2.fillRoundRect((int) (-s * 0.55), (int) (-s * 0.20), (int) (s * 0.24), (int) (s * 0.34), (int) (s * 0.06), (int) (s * 0.06));
        g2.fillRoundRect((int) (s * 0.31), (int) (-s * 0.20), (int) (s * 0.24), (int) (s * 0.34), (int) (s * 0.06), (int) (s * 0.06));
        // body
        g2.setColor(body);
        g2.fillRoundRect((int) (-s * 0.46), (int) (-s * 0.34), (int) (s * 0.92), (int) (s * 0.36), (int) (s * 0.12), (int) (s * 0.12));
        // seat / driver
        g2.setColor(new Color(30, 35, 50));
        g2.fillRoundRect((int) (-s * 0.26), (int) (-s * 0.60), (int) (s * 0.52), (int) (s * 0.32), (int) (s * 0.10), (int) (s * 0.10));
        g2.setColor(new Color(245, 210, 175));
        g2.fillOval((int) (-s * 0.18), (int) (-s * 0.76), (int) (s * 0.36), (int) (s * 0.34));
        g2.setColor(new Color(245, 245, 250));
        g2.fillOval((int) (-s * 0.19), (int) (-s * 0.80), (int) (s * 0.38), (int) (s * 0.14));
        if (boosting) {
            g2.setColor(new Color(255, 150, 40, 160));
            g2.fillOval((int) (-s * 0.30), (int) (s * 0.02), (int) (s * 0.22), (int) (s * 0.32));
            g2.fillOval((int) (s * 0.08), (int) (s * 0.02), (int) (s * 0.22), (int) (s * 0.32));
        }
        if (s > 45) {
            RenderUtils.centerText(g, label, 0, (int) (-s * 0.88),
                    RenderUtils.font(Math.max(9, (int) (s * 0.16)), true), Color.WHITE);
        }
        g2.dispose();
    }

    private void drawMinimap(Graphics2D g, double x, double y, double s, int place) {
        RenderUtils.roundRectBorder(g, x, y, s, s, 12 * scale, new Color(10, 18, 32, 190), new Color(90, 190, 255), 1.5f);
        double cx = x + s / 2, cy = y + s / 2, rx = s * 0.33, ry = s * 0.26;
        g.setColor(new Color(150, 175, 200));
        g.setStroke(new java.awt.BasicStroke((float) (4 * scale)));
        g.drawOval((int) (cx - rx), (int) (cy - ry), (int) (rx * 2), (int) (ry * 2));
        for (Racer r : ai) {
            double a = (r.pos % (TRACK_SEGMENTS * SEG_LEN)) / (TRACK_SEGMENTS * SEG_LEN) * Math.PI * 2 - Math.PI / 2;
            g.setColor(r.color);
            g.fillOval((int) (cx + Math.cos(a) * rx - 3 * scale), (int) (cy + Math.sin(a) * ry - 3 * scale),
                    (int) (6 * scale), (int) (6 * scale));
        }
        double a = (player.pos % (TRACK_SEGMENTS * SEG_LEN)) / (TRACK_SEGMENTS * SEG_LEN) * Math.PI * 2 - Math.PI / 2;
        g.setColor(Color.WHITE);
        g.fillOval((int) (cx + Math.cos(a) * rx - 5 * scale), (int) (cy + Math.sin(a) * ry - 5 * scale),
                (int) (10 * scale), (int) (10 * scale));
    }

    private static String ordinal(int n) {
        if (n == 1) return "1st";
        if (n == 2) return "2nd";
        if (n == 3) return "3rd";
        return n + "th";
    }

    @Override public void onControllerEvent(int slot, String type, String[] args, ConsoleContext ctx) {
        if ("EVENT".equals(type) && args.length > 0) {
            if ("A".equals(args[0]) || "ITEM".equals(args[0])) useItem(ctx);
            else if ("RESTART".equals(args[0])) init(ctx);
        } else if ("MOTION".equals(type) && args.length > 0) {
            if ("SHAKE".equals(args[0]) || "SWING".equals(args[0])) {
                if (Math.abs(steerSmooth) > 0.25) player.boost = Math.max(player.boost, 0.35);
                else useItem(ctx);
            }
        }
    }
    @Override public void onKeyDown(int keyCode, ConsoleContext ctx) {
        if (keyCode == KeyEvent.VK_LEFT || keyCode == KeyEvent.VK_A) keyLeft = true;
        if (keyCode == KeyEvent.VK_RIGHT || keyCode == KeyEvent.VK_D) keyRight = true;
        if (keyCode == KeyEvent.VK_DOWN || keyCode == KeyEvent.VK_S) keyBrake = true;
        if (keyCode == KeyEvent.VK_SPACE || keyCode == KeyEvent.VK_ENTER) useItem(ctx);
        if (keyCode == KeyEvent.VK_R) init(ctx);
    }
    @Override public void onKeyUp(int keyCode, ConsoleContext ctx) {
        if (keyCode == KeyEvent.VK_LEFT || keyCode == KeyEvent.VK_A) keyLeft = false;
        if (keyCode == KeyEvent.VK_RIGHT || keyCode == KeyEvent.VK_D) keyRight = false;
        if (keyCode == KeyEvent.VK_DOWN || keyCode == KeyEvent.VK_S) keyBrake = false;
    }
    @Override public void onMousePressed(int x, int y, ConsoleContext ctx) {}
    @Override public void onMouseDragged(int x, int y, ConsoleContext ctx) {}
    @Override public void onMouseReleased(int x, int y, ConsoleContext ctx) {}
    @Override public void dispose() {}
}
