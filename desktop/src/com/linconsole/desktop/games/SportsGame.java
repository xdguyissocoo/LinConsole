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

/** Wii Sports-inspired suite: Tennis, Bowling and Boxing with phone motion controls. */
public final class SportsGame implements Game {
    private int sport = 0; // 0=choose, 1=tennis, 2=bowling, 3=boxing
    private double t, scale = 1, w = 1280, h = 720;
    private boolean paused;

    // ---- Tennis ----
    private double pX, aiX, ballX, ballZ, ballH, ballVX, ballVZ, ballVH;
    private boolean ballLive, playerSwing, aiSwing;
    private double swingAnim;
    private int rally;
    private int pPoints, aiPoints, pGames, aiGames, lastServer;
    private String banner = "";
    private double bannerTime;

    // ---- Bowling ----
    private double bBallX, bBallZ, bBallVX, bBallSpin, bBallSpeed;
    private boolean bRolling;
    private final List<Pin> pins = new ArrayList<Pin>();
    private int frame, rollInFrame, frameScore, totalScore, pinsBeforeRoll;
    private String bowlMsg = "Tilt to aim, SWING phone or swipe UP to roll";

    // ---- Boxing ----
    private double oppHp = 100, playerHp = 100, oppX, oppWeave, oppTelegraph, oppPunchT;
    private double pPunchL, pPunchR, pBlock, shake, hitFlash;
    private int round, roundTimer, pPunchesLanded;
    private boolean oppBlocking, boxingOver;
    private String oppState = "";

    private static final class Pin {
        double x, z, vx, vz, tilt; boolean down;
        Pin(double x, double z) { this.x = x; this.z = z; }
    }

    @Override public String id() { return "sports"; }
    @Override public String title() { return "LINSPORTS"; }
    @Override public String subtitle() { return "Tennis • Bowling • Boxing"; }
    @Override public Color accent() { return new Color(60, 220, 130); }
    @Override public String controlHint() { return "Tilt to aim/steer, SWING phone or A/B to swing, punch and throw"; }

    @Override public void init(ConsoleContext ctx) {
        w = ctx.width; h = ctx.height; scale = Math.min(w, h) / 720.0;
        if (sport == 0) {
            ctx.hud(title(), "Choose a sport: 1 Tennis / 2 Bowling / 3 Boxing", controlHint());
            return;
        }
        if (sport == 1) resetTennis(ctx);
        else if (sport == 2) resetBowling(ctx);
        else resetBoxing(ctx);
    }

    public void selectSport(int s, ConsoleContext ctx) {
        if (s < 0 || s > 3) return;
        sport = s;
        if (s > 0) { paused = false; init(ctx); }
        else ctx.goHome();
    }

    // ==================== TENNIS ====================
    private void resetTennis(ConsoleContext ctx) {
        pX = 0; aiX = 0; ballX = 0; ballZ = 0.15; ballH = 0.1;
        ballVX = 0; ballVZ = 0; ballVH = 0; ballLive = false;
        pPoints = 0; aiPoints = 0; pGames = 0; aiGames = 0; rally = 0;
        banner = "READY?"; bannerTime = 1.4;
        ctx.sound.countdown(false);
        ctx.hud("TENNIS", "You 0 - 0 CPU  |  Games 0-0", "Tilt to move, SWING phone / A to hit the ball");
    }

    private void serveTennis(ConsoleContext ctx) {
        ballLive = true; ballX = pX; ballZ = 0.12; ballH = 0.12;
        double aim = RenderUtils.clamp(ctx.primary() == null ? 0 : ctx.primary().tiltX, -0.7, 0.7);
        ballVX = aim * 0.35 + (Math.random() - 0.5) * 0.12;
        ballVZ = 0.72; ballVH = 3.2;
        banner = ""; rally = 0;
    }

    private void tennisSwing(ConsoleContext ctx, double power) {
        playerSwing = true; swingAnim = 0.32;
        ControllerState c = ctx.primary();
        double aim = c == null ? 0 : RenderUtils.clamp(c.tiltX, -1, 1);
        if (!ballLive || ballZ > 0.28 || ballZ < -0.05) {
            ctx.sound.swing();
            return;
        }
        double reach = 0.42 + power * 0.18;
        if (Math.abs(ballX - pX) > reach) { ctx.sound.swing(); banner = "MISS!"; bannerTime = 0.6; return; }
        double quality = 1.0 - Math.abs(ballX - pX) / reach;
        ballVZ = 0.62 + quality * 0.28 + power * 0.10;
        ballVX = aim * 0.55 + (ballX - pX) * 0.4;
        ballVH = 3.0 + quality * 0.8;
        ballZ = 0.2;
        rally++;
        ctx.sound.hit();
        ctx.buzzAll(60);
        banner = quality > 0.72 ? "GREAT SHOT!" : "NICE!"; bannerTime = 0.55;
    }

    private void tennisPoint(boolean playerWon, String why, ConsoleContext ctx) {
        ballLive = false;
        if (playerWon) pPoints++; else aiPoints++;
        banner = (playerWon ? "POINT YOU! " : "POINT CPU! ") + why;
        bannerTime = 1.4;
        ctx.sound.score();
        if ((pPoints >= 4 && pPoints - aiPoints >= 2) || (aiPoints >= 4 && aiPoints - pPoints >= 2)) {
            if (pPoints > aiPoints) pGames++; else aiGames++;
            pPoints = 0; aiPoints = 0;
            banner = (pGames > aiGames ? "GAME YOU!" : "GAME CPU!") + "  Games " + pGames + "-" + aiGames;
            bannerTime = 2.0;
        }
        if (pGames >= 3 || aiGames >= 3) {
            banner = (pGames >= 3 ? "YOU WIN THE MATCH!" : "CPU WINS THE MATCH") + "  (R to restart)";
            bannerTime = 999;
        }
    }

    private void updateTennis(double dt, ConsoleContext ctx) {
        ControllerState c = ctx.primary();
        double steer = c == null ? 0 : c.steer();
        pX = RenderUtils.clamp(pX + steer * 1.35 * dt, -0.92, 0.92);
        aiX = RenderUtils.clamp(aiX + (ballLive && ballVZ > 0 ? ballX : 0) * 0.0, -0.9, 0.9);

        if (bannerTime > 0) bannerTime -= dt;

        if (!ballLive) {
            aiX += (0 - aiX) * Math.min(1, dt * 2);
            if (bannerTime <= 0 && pGames < 3 && aiGames < 3) serveTennis(ctx);
            return;
        }

        // AI moves toward incoming ball
        double aiTarget = RenderUtils.clamp(ballX + (Math.random() - 0.5) * 0.02, -0.88, 0.88);
        aiX += RenderUtils.clamp(aiTarget - aiX, -0.85 * dt, 0.85 * dt);

        ballX += ballVX * dt;
        ballZ += ballVZ * dt;
        ballH += ballVH * dt;
        ballVH -= 9.0 * dt;
        if (Math.abs(ballX) > 1.02) { tennisPoint(ballZ > 0.5, "OUT", ctx); return; }

        if (ballH <= 0) {
            ballH = 0;
            if (ballVH < -0.5) {
                ballVH = -ballVH * 0.62;
                if (ballZ < 0.18 && pX != 0 && Math.abs(ballX - pX) > 0.42) {
                    // will be caught by net/return logic below
                }
            } else ballVH = 0;
        }

        // Player hit window near baseline
        if (ballVZ < 0 && ballZ <= 0.18 && ballZ >= 0.02 && playerSwing) {
            playerSwing = false;
            double reach = 0.42;
            if (Math.abs(ballX - pX) <= reach) {
                double quality = 1 - Math.abs(ballX - pX) / reach;
                ballVZ = 0.62 + quality * 0.3;
                ballVX = (c == null ? 0 : c.tiltX) * 0.55 + (ballX - pX) * 0.4;
                ballVH = 3.1;
                rally++;
                ctx.sound.hit(); ctx.buzzAll(55);
                banner = "RETURN!"; bannerTime = 0.45;
            }
        }

        // AI return
        if (ballVZ > 0 && ballZ >= 0.86) {
            if (Math.abs(ballX - aiX) < 0.34) {
                aiSwing = true;
                ballVZ = -0.64 - Math.random() * 0.18;
                ballVX = (pX - ballX) * 0.35 + (Math.random() - 0.5) * 0.35;
                ballVH = 2.9;
                rally++;
                ctx.sound.hit();
                banner = "CPU RETURNS"; bannerTime = 0.4;
            } else {
                tennisPoint(true, "WINNER!", ctx);
                return;
            }
        }

        // Ball passed player
        if (ballZ < -0.08) {
            if (ballVZ < 0 && Math.abs(ballX - pX) < 0.44 && playerSwing) {
                tennisPoint(true, "SMASH!", ctx);
            } else tennisPoint(false, "MISSED", ctx);
        }
        if (swingAnim > 0) swingAnim -= dt;
        playerSwing = false;
        ctx.hud("TENNIS", "YOU " + scoreTennis(pPoints) + " - " + scoreTennis(aiPoints) + " CPU   Games " + pGames + "-" + aiGames + "   Rally " + rally,
                "Tilt to run left/right  |  SWING phone or press A at the right moment");
    }

    private static String scoreTennis(int p) {
        switch (p) { case 0: return "0"; case 1: return "15"; case 2: return "30"; case 3: return "40"; default: return "AD"; }
    }

    // ==================== BOWLING ====================
    private static final double[] PIN_X = {0, -0.11, 0.11, -0.22, 0, 0.22, -0.33, -0.11, 0.11, 0.33};
    private static final double[] PIN_Z = {0.90, 0.94, 0.94, 0.98, 0.98, 0.98, 1.02, 1.02, 1.02, 1.02};

    private void resetBowling(ConsoleContext ctx) {
        frame = 1; rollInFrame = 0; totalScore = 0; frameScore = 0; pinsBeforeRoll = 10;
        bowlMsg = "Tilt to aim, SWING phone or swipe UP to roll";
        resetPins();
        ctx.hud("BOWLING", "Frame 1/10  Score 0", bowlMsg);
    }

    private void resetPins() {
        pins.clear();
        for (int i = 0; i < 10; i++) pins.add(new Pin(PIN_X[i], PIN_Z[i]));
        bBallX = 0; bBallZ = 0; bBallVX = 0; bBallSpin = 0; bBallSpeed = 0; bRolling = false;
        pinsBeforeRoll = pinsStanding();
    }

    private int pinsStanding() {
        int n = 0; for (Pin p : pins) if (!p.down) n++; return n;
    }

    private void rollBall(ConsoleContext ctx, double power) {
        if (bRolling) return;
        ControllerState c = ctx.primary();
        bRolling = true;
        bBallZ = 0.02;
        bBallVX = c == null ? 0 : RenderUtils.clamp(c.tiltX * 0.45 + c.yaw * 0.10, -0.55, 0.55);
        bBallSpin = c == null ? 0 : RenderUtils.clamp(c.tiltX, -1, 1);
        bBallSpeed = 0.85 + Math.min(0.6, power * 0.45);
        ctx.sound.swing();
        bowlMsg = "Rolling...";
    }

    private void finishRoll(ConsoleContext ctx) {
        int knocked = pinsBeforeRoll - pinsStanding();
        frameScore += knocked;
        rollInFrame++;
        boolean strike = rollInFrame == 1 && knocked == 10;
        boolean spare = rollInFrame == 2 && frameScore == 10;
        if (strike) {
            totalScore += 10 + pinsStanding();
            bowlMsg = "STRIKE! +" + (10 + knocked);
            ctx.sound.score(); ctx.buzzAll(250);
            frame++;
            frameScore = 0; rollInFrame = 0;
            resetPins();
        } else if (rollInFrame >= 2 || pinsStanding() == 0) {
            totalScore += frameScore;
            bowlMsg = spare ? "SPARE! Frame " + frame + " total " + totalScore
                    : "Frame " + frame + ": " + frameScore + " pins  (Total " + totalScore + ")";
            if (spare) { ctx.sound.score(); ctx.buzzAll(150); }
            frame++;
            frameScore = 0; rollInFrame = 0;
            if (frame > 10) { resetBowling(ctx); bowlMsg = "GAME OVER! Score " + totalScore + " - New game started"; return; }
            resetPins();
        } else {
            bowlMsg = "Knocked " + knocked + "! Roll again for the spare";
            ctx.sound.hit();
            pinsBeforeRoll = pinsStanding();
            for (Pin p : pins) { p.vx = p.vz = 0; }
        }
        ctx.hud("BOWLING", "Frame " + Math.min(10, frame) + "/10   Score " + totalScore + "   Pins " + pinsStanding(), bowlMsg);
    }

    private void updateBowling(double dt, ConsoleContext ctx) {
        ControllerState c = ctx.primary();
        if (!bRolling && c != null) {
            bBallX = RenderUtils.clamp(bBallX + c.steer() * 0.6 * dt, -0.75, 0.75);
        }
        if (bRolling) {
            bBallZ += bBallSpeed * dt;
            bBallX += (bBallVX + bBallSpin * (bBallZ - 0.5) * 0.22) * dt;
            if (bBallX < -1.02 || bBallX > 1.02) {
                bRolling = false;
                bowlMsg = "GUTTER!";
                finishRoll(ctx);
                return;
            }
            for (Pin p : pins) {
                if (p.down) continue;
                double dx = p.x - bBallX, dz = p.z - bBallZ;
                if (dx * dx + dz * dz < 0.036) {
                    p.down = true;
                    p.vx = (dx >= 0 ? 1 : -1) * (0.4 + Math.random() * 0.8);
                    p.vz = 0.2 + Math.random() * 0.4;
                    ctx.sound.hit();
                    ctx.buzzAll(40);
                    // Chain-reaction knockdowns
                    for (Pin q : pins) {
                        if (q.down) continue;
                        double qd = (q.x - p.x) * (q.x - p.x) + (q.z - p.z) * (q.z - p.z);
                        if (qd < 0.028 && Math.random() < 0.85) q.down = true;
                    }
                }
            }
            if (bBallZ > 1.16) {
                bRolling = false;
                finishRoll(ctx);
            }
        }
        for (Pin p : pins) {
            if (p.down) {
                p.x += p.vx * dt; p.z += p.vz * dt;
                p.tilt = Math.min(1.5, p.tilt + dt * 5);
                p.vx *= 0.97;
            }
        }
        ctx.hud("BOWLING", "Frame " + Math.min(10, frame) + "/10   Score " + totalScore
                + "   Pins " + pinsStanding(), bowlMsg);
    }

    // ==================== BOXING ====================
    private void resetBoxing(ConsoleContext ctx) {
        oppHp = 100; playerHp = 100; round = 1; roundTimer = 45;
        oppX = 0; oppWeave = 0; oppTelegraph = 0; oppPunchT = 0;
        pPunchL = pPunchR = pBlock = shake = hitFlash = 0;
        boxingOver = false; pPunchesLanded = 0; oppState = "FIGHT!";
        banner = "ROUND 1 - FIGHT!"; bannerTime = 1.4;
        ctx.hud("BOXING", "Round 1   You 100%  CPU 100%",
                "Punch: SWING / SHAKE / A (left) / B (right)   |   Hold B / steady phone to block");
    }

    private void punch(ConsoleContext ctx, boolean left, double power) {
        if (boxingOver || paused) return;
        if (left) pPunchL = 0.30; else pPunchR = 0.30;
        ctx.sound.swing();
        if (oppBlocking) {
            banner = "BLOCKED!"; bannerTime = 0.35;
            ctx.buzzAll(35);
            return;
        }
        double hitChance = 0.62 + Math.min(0.25, power * 0.18) - Math.abs(oppX) * 0.35;
        if (Math.random() < hitChance) {
            double dmg = (left ? 7 : 10) + Math.random() * 4 + power * 3;
            oppHp -= dmg;
            pPunchesLanded++;
            hitFlash = 0.2;
            ctx.sound.hit(); ctx.buzzAll(90);
            banner = left ? "LEFT HOOK!" : (power > 0.8 ? "POWER CROSS!" : "RIGHT CROSS!");
            bannerTime = 0.45;
            oppX = RenderUtils.clamp(oppX + (left ? 0.18 : -0.18), -0.8, 0.8);
            if (oppHp <= 0) {
                oppHp = 0; boxingOver = true;
                banner = "KNOCKOUT! YOU WIN!"; bannerTime = 999;
                ctx.sound.score(); ctx.buzzAll(450);
            }
        } else {
            banner = "WHIFF"; bannerTime = 0.3;
        }
    }

    private void updateBoxing(double dt, ConsoleContext ctx) {
        ControllerState c = ctx.primary();
        if (bannerTime > 0 && bannerTime < 900) bannerTime -= dt;
        if (pPunchL > 0) pPunchL -= dt;
        if (pPunchR > 0) pPunchR -= dt;
        if (hitFlash > 0) hitFlash -= dt;
        if (shake > 0) shake -= dt;
        pBlock = (c != null && (c.pressed(Protocol.BTN_B) || c.pressed(Protocol.BTN_DOWN)
                || (Math.abs(c.tiltY) < 0.22 && Math.abs(c.ax - 9.81) < 2.2 && c.buttons != 0))) ? 1 : 0;

        if (boxingOver) {
            ctx.hud("BOXING", banner, "Press A / R for a rematch, HOME for menu");
            return;
        }
        roundTimer -= dt;
        if (roundTimer <= 0) {
            if (round >= 3) {
                boxingOver = true;
                boolean won = oppHp > playerHp;
                banner = won ? "DECISION: YOU WIN!" : "DECISION: CPU WINS";
                bannerTime = 999;
                ctx.sound.score();
            } else {
                round++; roundTimer = 45;
                banner = "ROUND " + round + " - FIGHT!"; bannerTime = 1.5;
                playerHp = Math.min(100, playerHp + 15);
            }
        }

        oppWeave += dt * (1.8 + round * 0.35);
        oppX = RenderUtils.clamp(Math.sin(oppWeave) * 0.42 + oppX * 0.92, -0.75, 0.75);
        oppBlocking = Math.sin(oppWeave * 0.6) > 0.72;

        if (oppTelegraph > 0) {
            oppTelegraph -= dt;
            oppState = "INCOMING!";
            if (oppTelegraph <= 0) {
                // Dodge by leaning strongly away, block by holding B/steady
                boolean dodged = c != null && Math.abs(c.tiltX) > 0.62;
                if (!dodged && pBlock > 0.5) {
                    playerHp -= 3;
                    banner = "BLOCKED!"; bannerTime = 0.4;
                    ctx.buzzAll(60);
                } else if (!dodged) {
                    playerHp -= (8 + round * 2 + Math.random() * 4);
                    shake = 0.28; hitFlash = 0.3;
                    banner = "OUCH!"; bannerTime = 0.4;
                    ctx.sound.bomb(); ctx.buzzAll(280);
                } else {
                    banner = "DODGED!"; bannerTime = 0.5;
                    ctx.sound.score();
                }
                oppPunchT = 0.25;
                if (playerHp <= 0) {
                    playerHp = 0; boxingOver = true;
                    banner = "KNOCKED OUT! CPU WINS"; bannerTime = 999;
                    ctx.sound.bomb(); ctx.buzzAll(500);
                }
            }
        } else if (oppPunchT > 0) {
            oppPunchT -= dt; oppState = "RECOVER";
        } else {
            oppState = oppBlocking ? "GUARD" : "READY";
            if (Math.random() < dt * (0.55 + round * 0.18)) {
                oppTelegraph = 0.65;
                ctx.sound.countdown(false);
            }
        }
        ctx.hud("BOXING", "Round " + round + "  " + (int) roundTimer + "s   YOU " + (int) playerHp
                + "%  CPU " + (int) oppHp + "%   Landed " + pPunchesLanded,
                (oppTelegraph > 0 ? "INCOMING! Lean hard or hold B to block   |   " : "")
                        + "SWING / A / B to punch");
    }

    // ==================== SHARED UPDATE / RENDER ====================
    @Override public void update(double dt, ConsoleContext ctx) {
        w = ctx.width; h = ctx.height; scale = Math.min(w, h) / 720.0;
        t += dt;
        for (int s = 0; s < ctx.controllers.length; s++) {
            ControllerState c = ctx.controllers[s];
            if (!c.connected) continue;
            ControllerState.MotionEvent m;
            while ((m = c.pollMotion()) != null) {
                if (sport == 1 && ("SWING".equals(m.type) || "SHAKE".equals(m.type) || "TAP".equals(m.type))) tennisSwing(ctx, m.power);
                else if (sport == 2 && ("SWING".equals(m.type) || "THROW".equals(m.type) || "ROLL".equals(m.type))) rollBall(ctx, m.power);
                else if (sport == 2 && "TAP".equals(m.type)) rollBall(ctx, 0.7);
                else if (sport == 3) {
                    if ("PUNCH_L".equals(m.type) || ("TAP".equals(m.type) && m.x < 0.5)) punch(ctx, true, m.power);
                    else if ("PUNCH_R".equals(m.type) || ("TAP".equals(m.type) && m.x >= 0.5)) punch(ctx, false, m.power);
                    else if ("SWING".equals(m.type) || "SHAKE".equals(m.type)) punch(ctx, Math.random() < 0.5, m.power);
                }
            }
            ControllerState.SliceEvent sl;
            while ((sl = c.pollSlice()) != null) {
                if (sport == 1 && Math.abs(sl.x2 - sl.x1) > 0.08) tennisSwing(ctx, 0.8);
                else if (sport == 2 && sl.y2 < sl.y1 - 0.12) rollBall(ctx, 1.0);
                else if (sport == 3) punch(ctx, sl.x2 < sl.x1, 0.9);
            }
            String[] ev;
            while ((ev = c.pollEvent()) != null) {
                String name = ev[0];
                if ("1".equals(name)) selectSport(1, ctx);
                else if ("2".equals(name)) selectSport(2, ctx);
                else if ("3".equals(name)) selectSport(3, ctx);
                else if ("A".equals(name)) {
                    if (sport == 0) selectSport(1, ctx);
                    else if (sport == 1) tennisSwing(ctx, 0.9);
                    else if (sport == 2) rollBall(ctx, 1.0);
                    else if (sport == 3) punch(ctx, true, 0.9);
                } else if ("B".equals(name)) {
                    if (sport == 3) punch(ctx, false, 1.0);
                    else if (sport == 1) tennisSwing(ctx, 0.7);
                    else if (sport == 2) rollBall(ctx, 0.8);
                } else if ("RESTART".equals(name) || ("HOME".equals(name) && (boxingOver || pGames >= 3 || aiGames >= 3 || frame > 10))) {
                    if (sport == 1) resetTennis(ctx); else if (sport == 2) resetBowling(ctx); else resetBoxing(ctx);
                }
            }
            if (c.justPressed(Protocol.BTN_A)) {
                if (sport == 0) selectSport(1, ctx);
                else if (sport == 1) tennisSwing(ctx, 0.9);
                else if (sport == 2) rollBall(ctx, 1.0);
                else punch(ctx, true, 0.9);
            }
            if (c.justPressed(Protocol.BTN_B)) {
                if (sport == 1) tennisSwing(ctx, 0.7);
                else if (sport == 2) rollBall(ctx, 0.8);
                else punch(ctx, false, 1.0);
            }
        }
        if (paused) return;
        if (sport == 1) updateTennis(dt, ctx);
        else if (sport == 2) updateBowling(dt, ctx);
        else if (sport == 3) updateBoxing(dt, ctx);
    }

    @Override public void render(Graphics2D g, int w, int h, ConsoleContext ctx) {
        this.w = w; this.h = h; scale = Math.min(w, h) / 720.0;
        RenderUtils.aa(g);
        if (sport == 0) { renderSelect(g, w, h); return; }
        if (sport == 1) renderTennis(g, w, h);
        else if (sport == 2) renderBowling(g, w, h);
        else renderBoxing(g, w, h);
        if (bannerTime > 0 && !banner.isEmpty() && bannerTime < 900) {
            double a = Math.min(1, bannerTime * 2);
            g.setColor(RenderUtils.fade(new Color(0, 0, 0, 180), a));
            RenderUtils.roundRect(g, w * 0.5 - 260 * scale, h * 0.13, 520 * scale, 62 * scale, 14 * scale,
                    RenderUtils.fade(new Color(10, 18, 30, 200), a));
            RenderUtils.centerText(g, banner, (int) (w * 0.5), (int) (h * 0.13 + 42 * scale),
                    RenderUtils.font((int) (28 * scale), true), RenderUtils.fade(Color.YELLOW, a));
        }
    }

    private void renderSelect(Graphics2D g, int w, int h) {
        RenderUtils.starfield(g, w, h, (long) (t * 1000), 60);
        RenderUtils.centerGlowText(g, "LINSPORTS", w / 2, (int) (h * 0.18),
                RenderUtils.font((int) (66 * scale), true), Color.WHITE, new Color(40, 230, 140));
        RenderUtils.centerText(g, "Choose a sport on your phone (1/2/3) or press 1, 2, 3", w / 2, (int) (h * 0.25),
                RenderUtils.font((int) (20 * scale), false), new Color(180, 220, 210));
        String[] names = {"TENNIS", "BOWLING", "BOXING"};
        String[] hints = {"Swing your remote to smash", "Tilt & throw a strike", "Dodge, guard and punch!"};
        Color[] cols = {new Color(40, 170, 230), new Color(240, 165, 40), new Color(225, 60, 90)};
        double cw = 280 * scale, gap = 30 * scale;
        double startX = (w - (cw * 3 + gap * 2)) / 2;
        for (int i = 0; i < 3; i++) {
            double x = startX + i * (cw + gap), y = h * 0.36, ch = 250 * scale;
            RenderUtils.roundRectBorder(g, x, y, cw, ch, 22 * scale,
                    new Color(20, 30, 44, 225), cols[i], 2.5f);
            g.setColor(cols[i]);
            g.fillOval((int) (x + cw / 2 - 34 * scale), (int) (y + 28 * scale), (int) (68 * scale), (int) (68 * scale));
            RenderUtils.centerText(g, String.valueOf(i + 1), (int) (x + cw / 2), (int) (y + 76 * scale),
                    RenderUtils.font((int) (40 * scale), true), Color.WHITE);
            RenderUtils.centerText(g, names[i], (int) (x + cw / 2), (int) (y + 155 * scale),
                    RenderUtils.font((int) (30 * scale), true), Color.WHITE);
            RenderUtils.centerText(g, hints[i], (int) (x + cw / 2), (int) (y + 195 * scale),
                    RenderUtils.font((int) (15 * scale), false), new Color(200, 215, 230));
        }
    }

    private void renderTennis(Graphics2D g, int w, int h) {
        RenderUtils.gradient(g, 0, 0, w, (int) (h * 0.35), new Color(80, 175, 245), new Color(185, 230, 255));
        g.setColor(new Color(45, 160, 95));
        g.fillRect(0, (int) (h * 0.33), w, (int) (h * 0.67));
        // Crowd stands
        g.setColor(new Color(35, 48, 70));
        g.fillRect(0, (int) (h * 0.28), w, (int) (h * 0.06));
        for (int i = 0; i < 70; i++) {
            g.setColor(i % 3 == 0 ? new Color(255, 210, 90) : new Color(200, 90, 110));
            g.fillOval((int) ((i * 19.3) % w), (int) (h * 0.285 + (i % 3) * 6 * scale),
                    (int) (7 * scale), (int) (7 * scale));
        }
        double horizon = h * 0.36, near = h * 0.94;
        double farHalf = w * 0.22, nearHalf = w * 0.46;
        double[] ys = {horizon, near};
        double[] hw = {farHalf, nearHalf};
        // Court trapezoid
        g.setColor(new Color(38, 115, 185));
        g.fillPolygon(new int[]{(int) (w / 2 - farHalf), (int) (w / 2 + farHalf),
                (int) (w / 2 + nearHalf), (int) (w / 2 - nearHalf)},
                new int[]{(int) horizon, (int) horizon, (int) near, (int) near}, 4);
        g.setColor(new Color(48, 130, 200));
        g.fillPolygon(new int[]{(int) (w / 2 - farHalf * 0.82), (int) (w / 2 + farHalf * 0.82),
                (int) (w / 2 + nearHalf * 0.82), (int) (w / 2 - nearHalf * 0.82)},
                new int[]{(int) (horizon + (near - horizon) * 0.08), (int) (horizon + (near - horizon) * 0.08),
                    (int) near, (int) near}, 4);
        // White court lines
        g.setColor(Color.WHITE);
        g.setStroke(new java.awt.BasicStroke((float) (3 * scale)));
        for (double z : new double[]{0.0, 0.18, 0.82, 1.0}) {
            double y = courtY(z, horizon, near);
            double half = courtHalf(z, farHalf, nearHalf);
            g.drawLine((int) (w / 2 - half), (int) y, (int) (w / 2 + half), (int) y);
        }
        g.drawLine((int) (w / 2 - farHalf), (int) horizon, (int) (w / 2 - nearHalf), (int) near);
        g.drawLine((int) (w / 2 + farHalf), (int) horizon, (int) (w / 2 + nearHalf), (int) near);
        g.drawLine((int) w / 2, (int) horizon, (int) w / 2, (int) (courtY(0.18, horizon, near)));
        // Net
        double netY = courtY(0.5, horizon, near), netHalf = courtHalf(0.5, farHalf, nearHalf);
        g.setColor(new Color(240, 240, 240, 120));
        g.fillRect((int) (w / 2 - netHalf), (int) (netY - 26 * scale), (int) (netHalf * 2), (int) (26 * scale));
        g.setColor(Color.WHITE);
        g.fillRect((int) (w / 2 - netHalf), (int) (netY - 28 * scale), (int) (netHalf * 2), (int) (4 * scale));
        g.setColor(new Color(40, 40, 50));
        g.fillRect((int) (w / 2 - netHalf), (int) (netY - 28 * scale), (int) (5 * scale), (int) (40 * scale));
        g.fillRect((int) (w / 2 + netHalf), (int) (netY - 28 * scale), (int) (5 * scale), (int) (40 * scale));

        // Opponent
        double aiPx = w / 2 + aiX * courtHalf(0.95, farHalf, nearHalf);
        double aiPy = courtY(0.95, horizon, near);
        drawPlayer(g, aiPx, aiPy, 0.62 * scale, false, aiSwing);
        // Player
        double pPx = w / 2 + pX * courtHalf(0.04, farHalf, nearHalf);
        double pPy = courtY(0.04, horizon, near);
        drawPlayer(g, pPx, pPy, 1.15 * scale, true, swingAnim > 0);

        // Ball with shadow
        if (ballLive) {
            double by = courtY(ballZ, horizon, near);
            double half = courtHalf(ballZ, farHalf, nearHalf);
            double bx = w / 2 + ballX * half;
            double sz = (10 + 24 * (1 - ballZ)) * scale;
            g.setColor(new Color(0, 0, 0, 90));
            g.fillOval((int) (bx - sz * 0.6), (int) (by - sz * 0.25), (int) (sz * 1.2), (int) (sz * 0.5));
            g.setColor(new Color(230, 245, 40));
            g.fillOval((int) (bx - sz / 2), (int) (by - ballH * 130 * scale - sz / 2), (int) sz, (int) sz);
            g.setColor(Color.WHITE);
            g.fillOval((int) (bx - sz * 0.25), (int) (by - ballH * 130 * scale - sz * 0.35), (int) (sz * 0.3), (int) (sz * 0.3));
        }
        // Scoreboard
        RenderUtils.roundRect(g, 20 * scale, 18 * scale, 360 * scale, 62 * scale, 12 * scale, new Color(10, 20, 35, 200));
        g.setColor(Color.WHITE);
        g.setFont(RenderUtils.font((int) (24 * scale), true));
        g.drawString("YOU " + scoreTennis(pPoints) + "   CPU " + scoreTennis(aiPoints) + "   GAMES " + pGames + "-" + aiGames,
                (int) (36 * scale), (int) (56 * scale));
    }

    private static double courtY(double z, double horizon, double near) {
        return horizon + (near - horizon) * (1 - z);
    }
    private static double courtHalf(double z, double farHalf, double nearHalf) {
        return nearHalf + (farHalf - nearHalf) * z;
    }

    private void drawPlayer(Graphics2D g, double x, double y, double s, boolean player, boolean swinging) {
            Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(x, y);
        g2.setColor(player ? new Color(240, 70, 80) : new Color(45, 60, 100));
        g2.fillOval((int) (-16 * s), (int) (-95 * s), (int) (32 * s), (int) (32 * s)); // head
        g2.fillRoundRect((int) (-22 * s), (int) (-62 * s), (int) (44 * s), (int) (52 * s), (int) (10 * s), (int) (10 * s)); // torso
        g2.setColor(new Color(245, 225, 200));
        g2.fillOval((int) (-12 * s), (int) (-92 * s), (int) (24 * s), (int) (24 * s));
        g2.setColor(new Color(30, 40, 60));
        g2.fillRect((int) (-14 * s), (int) (-12 * s), (int) (10 * s), (int) (16 * s));
        g2.fillRect((int) (4 * s), (int) (-12 * s), (int) (10 * s), (int) (16 * s));
        // Racket
        double rx = (swinging ? 34 : 26) * s, ry = (swinging ? -95 : -55) * s;
        g2.setColor(new Color(210, 170, 90));
        g2.setStroke(new java.awt.BasicStroke((float) (4 * s)));
        g2.drawLine((int) (18 * s), (int) (-42 * s), (int) rx, (int) ry);
        g2.setColor(new Color(240, 240, 250, 180));
        g2.fillOval((int) (rx - 12 * s), (int) (ry - 16 * s), (int) (24 * s), (int) (32 * s));
        g2.dispose();
    }

    private void renderBowling(Graphics2D g, int w, int h) {
        RenderUtils.gradient(g, 0, 0, w, h, new Color(18, 22, 48), new Color(55, 30, 62));
        double top = h * 0.16, bot = h * 0.96;
        double topHalf = w * 0.14, botHalf = w * 0.40;
        // Gutters
        g.setColor(new Color(28, 34, 55));
        g.fillPolygon(new int[]{(int) (w / 2 - topHalf - 30 * scale), (int) (w / 2 + topHalf + 30 * scale),
                (int) (w / 2 + botHalf + 60 * scale), (int) (w / 2 - botHalf - 60 * scale)},
                new int[]{(int) top, (int) top, (int) bot, (int) bot}, 4);
        // Wood lane
        g.setColor(new Color(225, 178, 108));
        g.fillPolygon(new int[]{(int) (w / 2 - topHalf), (int) (w / 2 + topHalf),
                (int) (w / 2 + botHalf), (int) (w / 2 - botHalf)},
                new int[]{(int) top, (int) top, (int) bot, (int) bot}, 4);
        for (int i = -4; i <= 4; i++) {
            g.setColor(i % 2 == 0 ? new Color(212, 160, 92, 140) : new Color(240, 200, 140, 110));
            g.drawLine((int) (w / 2 + i * topHalf / 4.5), (int) top, (int) (w / 2 + i * botHalf / 4.5), (int) bot);
        }
        // Arrows
        for (int i = -2; i <= 2; i++) {
            double ay = bot - (bot - top) * 0.30;
            double ax = w / 2 + i * (botHalf * 0.22);
            g.setColor(new Color(140, 80, 40));
            g.fillPolygon(new int[]{(int) ax, (int) (ax - 7 * scale), (int) (ax + 7 * scale)},
                    new int[]{(int) (ay - 14 * scale), (int) (ay + 8 * scale), (int) (ay + 8 * scale)}, 3);
        }
        // Pins (back to front)
        List<Pin> sorted = new ArrayList<Pin>(pins);
        sorted.sort((a, b) -> Double.compare(b.z, a.z));
        for (Pin p : sorted) {
            double py = top + (bot - top) * (1 - (p.z - 0.82) / 0.25);
            double px = w / 2 + p.x * (topHalf * 2.6);
            double ps = (18 + (1 - p.z) * 160) * scale;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(px, py);
            if (p.down) {
                g2.rotate(1.4);
                g2.setColor(new Color(230, 225, 215, 190));
                g2.fillRoundRect((int) (-ps * 0.45), (int) (-ps * 0.85), (int) (ps * 0.9), (int) (ps * 1.7),
                        (int) (ps * 0.35), (int) (ps * 0.35));
            } else {
                g2.setColor(new Color(0, 0, 0, 70));
                g2.fillOval((int) (-ps * 0.5), (int) (-ps * 0.1), (int) ps, (int) (ps * 0.3));
                g2.setColor(Color.WHITE);
                g2.fillRoundRect((int) (-ps * 0.38), (int) (-ps * 1.3), (int) (ps * 0.76), (int) (ps * 1.3),
                        (int) (ps * 0.3), (int) (ps * 0.3));
                g2.setColor(new Color(225, 45, 55));
                g2.fillRect((int) (-ps * 0.38), (int) (-ps * 1.05), (int) (ps * 0.76), (int) (ps * 0.16));
                g2.fillRect((int) (-ps * 0.38), (int) (-ps * 0.78), (int) (ps * 0.76), (int) (ps * 0.14));
            }
            g2.dispose();
        }
        // Ball
        double ballY = bot - (bot - top) * (1 - bBallZ);
        double ballX = w / 2 + bBallX * (botHalf * (1 - bBallZ) + topHalf * bBallZ);
        double bs = (62 - bBallZ * 38) * scale;
        g.setColor(new Color(0, 0, 0, 80));
        g.fillOval((int) (ballX - bs * 0.55), (int) (ballY - bs * 0.15), (int) (bs * 1.1), (int) (bs * 0.35));
        g.setColor(new Color(40, 80, 220));
        g.fillOval((int) (ballX - bs / 2), (int) (ballY - bs), (int) bs, (int) bs);
        g.setColor(new Color(120, 170, 255, 180));
        g.fillOval((int) (ballX - bs * 0.32), (int) (ballY - bs * 0.85), (int) (bs * 0.28), (int) (bs * 0.22));
        g.setColor(new Color(10, 20, 60));
        g.fillOval((int) (ballX - bs * 0.12), (int) (ballY - bs * 0.75), (int) (bs * 0.12), (int) (bs * 0.12));
        g.fillOval((int) (ballX + bs * 0.08), (int) (ballY - bs * 0.75), (int) (bs * 0.12), (int) (bs * 0.12));

        RenderUtils.roundRect(g, 20 * scale, 18 * scale, 430 * scale, 62 * scale, 12 * scale, new Color(10, 20, 35, 200));
        g.setColor(Color.WHITE);
        g.setFont(RenderUtils.font((int) (24 * scale), true));
        g.drawString("FRAME " + Math.min(10, frame) + "/10   SCORE " + totalScore + "   PINS " + pinsStanding(),
                (int) (36 * scale), (int) (56 * scale));
        if (!bRolling) {
            RenderUtils.centerText(g, bowlMsg, (int) (w / 2), (int) (h * 0.90),
                    RenderUtils.font((int) (22 * scale), true), Color.YELLOW);
        }
    }

    private void renderBoxing(Graphics2D g, int w, int h) {
            Graphics2D g2 = (Graphics2D) g.create();
        if (shake > 0) g2.translate((Math.random() - 0.5) * 18 * scale, (Math.random() - 0.5) * 14 * scale);
        // Arena
        RenderUtils.gradient(g, 0, 0, w, h, new Color(22, 12, 30), new Color(8, 8, 18));
        g2.setColor(new Color(255, 235, 180, 22));
        g2.fillPolygon(new int[]{(int) (w * 0.35), (int) (w * 0.65), (int) (w * 0.85), (int) (w * 0.15)},
                new int[]{0, 0, (int) h, (int) h}, 4);
        // Ring ropes
        g2.setColor(new Color(220, 50, 70));
        for (int i = 0; i < 3; i++) {
            g2.setStroke(new java.awt.BasicStroke((float) (4 * scale)));
            g2.drawLine(0, (int) (h * (0.52 + i * 0.11)), w, (int) (h * (0.50 + i * 0.11)));
        }
        // Opponent
        double ox = w * 0.5 + oppX * w * 0.22;
        double oy = h * 0.54 + Math.sin(oppWeave * 2) * 6 * scale;
        double s = Math.min(w, h) / 720.0 * 1.35;
        g2.setColor(new Color(35, 25, 45, 180));
        g2.fillOval((int) (ox - 70 * s), (int) (h * 0.76), (int) (140 * s), (int) (24 * s));
        // Body
        g2.setColor(oppBlocking ? new Color(80, 140, 200) : new Color(185, 60, 75));
        g2.fillRoundRect((int) (ox - 58 * s), (int) (oy - 20 * s), (int) (116 * s), (int) (130 * s),
                (int) (30 * s), (int) (30 * s));
        // Head
        g2.setColor(new Color(190, 140, 110));
        g2.fillOval((int) (ox - 42 * s), (int) (oy - 100 * s), (int) (84 * s), (int) (92 * s));
        g2.setColor(new Color(40, 30, 30));
        g2.fillRect((int) (ox - 40 * s), (int) (oy - 100 * s), (int) (80 * s), (int) (20 * s));
        // Eyes
        g2.setColor(Color.WHITE);
        g2.fillOval((int) (ox - 22 * s), (int) (oy - 66 * s), (int) (14 * s), (int) (10 * s));
        g2.fillOval((int) (ox + 8 * s), (int) (oy - 66 * s), (int) (14 * s), (int) (10 * s));
        g2.setColor(new Color(220, 30, 40));
        int eOff = oppTelegraph > 0 ? (int) (3 * s) : 0;
        g2.fillOval((int) (ox - 17 * s + eOff), (int) (oy - 64 * s), (int) (6 * s), (int) (6 * s));
        g2.fillOval((int) (ox + 13 * s + eOff), (int) (oy - 64 * s), (int) (6 * s), (int) (6 * s));
        // Opponent gloves
        double reach = oppTelegraph > 0 ? 55 * s : (oppPunchT > 0 ? 110 * s : (oppBlocking ? 25 * s : 42 * s));
        g2.setColor(new Color(230, 45, 60));
        g2.fillOval((int) (ox - 88 * s + (oppPunchT > 0 ? reach * 0.5 : 0)), (int) (oy - 20 * s), (int) (46 * s), (int) (42 * s));
        g2.fillOval((int) (ox + 42 * s - (oppPunchT > 0 ? reach * 0.5 : 0)), (int) (oy - 20 * s), (int) (46 * s), (int) (42 * s));
        if (oppTelegraph > 0) {
            g2.setColor(Color.RED);
            g2.setFont(RenderUtils.font((int) (56 * s), true));
            RenderUtils.centerText(g, "!", (int) ox, (int) (oy - 125 * s), RenderUtils.font((int) (56 * s), true), Color.RED);
        }
        // Player gloves
        double lp = Math.max(0, pPunchL) / 0.30, rp = Math.max(0, pPunchR) / 0.30;
        double lx = w * 0.33 - lp * w * 0.14, ly = h * 0.88 - lp * h * 0.26;
        double rx = w * 0.67 + rp * w * 0.14, ry = h * 0.88 - rp * h * 0.26;
        if (pBlock > 0.5) { lx = w * 0.42; ly = h * 0.72; rx = w * 0.58; ry = h * 0.72; }
        g2.setColor(new Color(35, 180, 235));
        g2.fillOval((int) (lx - 58 * s), (int) (ly - 50 * s), (int) (116 * s), (int) (100 * s));
        g2.fillOval((int) (rx - 58 * s), (int) (ry - 50 * s), (int) (116 * s), (int) (100 * s));
        g2.setColor(new Color(180, 240, 255, 150));
        g2.fillOval((int) (lx - 32 * s), (int) (ly - 34 * s), (int) (34 * s), (int) (22 * s));
        g2.fillOval((int) (rx - 32 * s), (int) (ry - 34 * s), (int) (34 * s), (int) (22 * s));
        // Arms
        g2.setColor(new Color(150, 110, 85));
        g2.setStroke(new java.awt.BasicStroke((float) (38 * s)));
        g2.drawLine((int) (w * 0.18), (int) (h * 1.05), (int) lx, (int) ly);
        g2.drawLine((int) (w * 0.82), (int) (h * 1.05), (int) rx, (int) ry);
        g2.dispose();

        // Health bars
        double barW = w * 0.36, barH = 24 * scale;
        RenderUtils.roundRectBorder(g, 24 * scale, 24 * scale, barW, barH, 8 * scale, new Color(40, 45, 60), Color.WHITE, 1);
        RenderUtils.roundRect(g, 26 * scale, 26 * scale, (barW - 4 * scale) * playerHp / 100, barH - 4 * scale, 6 * scale, new Color(50, 200, 120));
        RenderUtils.roundRectBorder(g, w - barW - 24 * scale, 24 * scale, barW, barH, 8 * scale, new Color(40, 45, 60), Color.WHITE, 1);
        RenderUtils.roundRect(g, w - barW - 22 * scale + (barW - 4 * scale) * (1 - oppHp / 100), 26 * scale,
                (barW - 4 * scale) * oppHp / 100, barH - 4 * scale, 6 * scale, new Color(235, 65, 80));
        g.setColor(Color.WHITE);
        g.setFont(RenderUtils.font((int) (18 * scale), true));
        g.drawString("YOU", (int) (28 * scale), (int) (70 * scale));
        String st = "CPU - " + oppState;
        g.drawString(st, (int) (w - barW - 22 * scale), (int) (70 * scale));
        RenderUtils.centerText(g, "ROUND " + round + "   " + (int) Math.max(0, roundTimer) + "s", (int) (w / 2),
                (int) (46 * scale), RenderUtils.font((int) (22 * scale), true), Color.YELLOW);
        if (hitFlash > 0) {
            g.setColor(RenderUtils.fade(Color.RED, hitFlash * 0.9));
            g.fillRect(0, 0, w, h);
        }
        if (boxingOver) {
            g.setColor(new Color(0, 0, 0, 150)); g.fillRect(0, 0, w, h);
            RenderUtils.centerGlowText(g, banner, w / 2, (int) (h * 0.47),
                    RenderUtils.font((int) (52 * scale), true), Color.WHITE, new Color(255, 60, 90));
        }
    }

    @Override public void onControllerEvent(int slot, String type, String[] args, ConsoleContext ctx) {
        if ("EVENT".equals(type) && args.length > 0) {
            String name = args[0];
            if ("1".equals(name)) selectSport(1, ctx);
            else if ("2".equals(name)) selectSport(2, ctx);
            else if ("3".equals(name)) selectSport(3, ctx);
            else if ("A".equals(name)) {
                if (sport == 0) selectSport(1, ctx);
                else if (sport == 1) tennisSwing(ctx, 0.9);
                else if (sport == 2) rollBall(ctx, 1.0);
                else punch(ctx, true, 0.9);
            } else if ("B".equals(name)) {
                if (sport == 1) tennisSwing(ctx, 0.7);
                else if (sport == 2) rollBall(ctx, 0.8);
                else if (sport == 3) punch(ctx, false, 1.0);
            } else if ("RESTART".equals(name)) {
                if (sport == 1) resetTennis(ctx); else if (sport == 2) resetBowling(ctx); else resetBoxing(ctx);
            }
        } else if ("MOTION".equals(type) && args.length > 0) {
            String m = args[0];
            double power = args.length > 1 ? Double.parseDouble(args[1]) : 1.0;
            if (sport == 1 && ("SWING".equals(m) || "SHAKE".equals(m) || "TAP".equals(m))) tennisSwing(ctx, power);
            else if (sport == 2 && ("SWING".equals(m) || "THROW".equals(m) || "ROLL".equals(m) || "TAP".equals(m))) rollBall(ctx, power);
            else if (sport == 3) {
                if ("PUNCH_L".equals(m)) punch(ctx, true, power);
                else if ("PUNCH_R".equals(m)) punch(ctx, false, power);
                else if ("SWING".equals(m) || "SHAKE".equals(m)) punch(ctx, Math.random() < 0.5, power);
                else if ("TAP".equals(m) && args.length > 2) punch(ctx, Double.parseDouble(args[2]) < 0.5, power);
            }
        } else if ("SLICE".equals(type) && args.length >= 4) {
            double x1 = Double.parseDouble(args[0]), y1 = Double.parseDouble(args[1]);
            double x2 = Double.parseDouble(args[2]), y2 = Double.parseDouble(args[3]);
            if (sport == 1 && Math.abs(x2 - x1) > 0.08) tennisSwing(ctx, 0.8);
            else if (sport == 2 && y2 < y1 - 0.12) rollBall(ctx, 1.0);
            else if (sport == 3) punch(ctx, x2 < x1, 0.9);
        }
    }

    @Override public void onKeyDown(int keyCode, ConsoleContext ctx) {
        if (keyCode == KeyEvent.VK_1) selectSport(1, ctx);
        else if (keyCode == KeyEvent.VK_2) selectSport(2, ctx);
        else if (keyCode == KeyEvent.VK_3) selectSport(3, ctx);
        else if (keyCode == KeyEvent.VK_R) {
            if (sport == 1) resetTennis(ctx); else if (sport == 2) resetBowling(ctx); else resetBoxing(ctx);
        } else if (keyCode == KeyEvent.VK_SPACE) {
            if (sport == 0) selectSport(1, ctx);
            else if (sport == 1) tennisSwing(ctx, 0.9);
            else if (sport == 2) rollBall(ctx, 1.0);
            else punch(ctx, true, 1.0);
        } else if (keyCode == KeyEvent.VK_Z) punch(ctx, true, 1.0);
        else if (keyCode == KeyEvent.VK_X) punch(ctx, false, 1.0);
    }
    @Override public void onKeyUp(int keyCode, ConsoleContext ctx) {}
    @Override public void onMousePressed(int x, int y, ConsoleContext ctx) {}
    @Override public void onMouseDragged(int x, int y, ConsoleContext ctx) {}
    @Override public void onMouseReleased(int x, int y, ConsoleContext ctx) {}
    @Override public void dispose() {}
}
