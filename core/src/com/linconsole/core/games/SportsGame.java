package com.linconsole.core.games;

import com.linconsole.core.GameContext;
import com.linconsole.core.ControllerInput;
import com.linconsole.core.Buttons;
import com.linconsole.core.Keys;
import com.linconsole.core.Game;
import com.linconsole.core.GCanvas;
import com.linconsole.core.Color;
import com.linconsole.core.Gfx;
import com.linconsole.core.Font;
import com.linconsole.core.render3d.Camera;
import com.linconsole.core.render3d.Scene3D;
import com.linconsole.core.render3d.Vec3;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Wii Sports-inspired 3D suite: Tennis, Bowling and Boxing on the shared 3D software renderer. */
public final class SportsGame implements Game {
    private int sport = 0; // 0=choose, 1=tennis, 2=bowling, 3=boxing
    private double t, scale = 1, w = 1280, h = 720;
    private boolean paused;
    private final boolean[] keys = new boolean[256];
    private String banner = "";
    private double bannerTime;
    private final Scene3D scene = new Scene3D();
    private final double[][] cardRects = new double[3][4];
    private double lastPointerX, lastPointerY;

    // Optional ControllerInput.pointerX / pointerY / roll fields (read by reflection when present).
    private static Field fPointerX, fPointerY, fRoll;
    private static boolean fieldsChecked;

    // ---- Tennis ----
    private double pX, aiX, ballX, ballZ, ballH, ballVX, ballVZ, ballVH;
    private boolean ballLive, playerSwing, aiSwing;
    private double swingAnim, aiSwingAnim, runPhase, swingWindow;
    private int rally;
    private int pPoints, aiPoints, pGames, aiGames;
    private final double[] trailX = new double[16];
    private final double[] trailY = new double[16];
    private final double[] trailZ = new double[16];
    private int trailHead, trailCount;

    // ---- Bowling ----
    private double bBallX, bBallZ, bBallVX, bBallSpin, bBallSpeed;
    private boolean bRolling;
    private final List<Pin> pins = new ArrayList<Pin>();
    private int frame, rollInFrame, frameScore, totalScore, pinsBeforeRoll;
    private String bowlMsg = "Tilt to aim, SWING phone or swipe UP to roll";

    // ---- Boxing ----
    private double oppHp = 100, playerHp = 100, oppX, oppWeave, oppTelegraph, oppPunchT;
    private double pPunchL, pPunchR, pBlock, dodgeLean, shake, hitFlash;
    private int round, roundTimer, pPunchesLanded;
    private boolean oppBlocking, boxingOver;
    private String oppState = "";

    private static final class Pin {
        double x, z, vx, vz, tilt;
        boolean down;
        Pin(double x, double z) { this.x = x; this.z = z; }
    }

    @Override public String id() { return "sports"; }
    @Override public String title() { return "LINSPORTS"; }
    @Override public String subtitle() { return "Tennis • Bowling • Boxing"; }
    @Override public Color accent() { return new Color(60, 220, 130); }
    @Override public String controlHint() { return "Tilt to aim/steer, SWING phone or A/B to swing, punch and throw"; }

    private static void checkMotionFields() {
        if (fieldsChecked) return;
        fieldsChecked = true;
        try { fPointerX = ControllerInput.class.getField("pointerX"); } catch (Exception ignored) {}
        try { fPointerY = ControllerInput.class.getField("pointerY"); } catch (Exception ignored) {}
        try { fRoll = ControllerInput.class.getField("roll"); } catch (Exception ignored) {}
    }

    private static double field(Field f, ControllerInput c) {
        if (f == null || c == null) return 0;
        try { return f.getDouble(c); } catch (Exception e) { return 0; }
    }

    @Override public void init(GameContext ctx) {
        w = ctx.width(); h = ctx.height(); scale = Math.max(0.52, Math.min(w, h) / 720.0);
        checkMotionFields();
        if (sport == 0) {
            ctx.hud(title(), "Choose a sport: 1 Tennis / 2 Bowling / 3 Boxing", controlHint());
            return;
        }
        if (sport == 1) resetTennis(ctx);
        else if (sport == 2) resetBowling(ctx);
        else resetBoxing(ctx);
    }

    public void selectSport(int s, GameContext ctx) {
        if (s < 0 || s > 3) return;
        sport = s;
        if (s > 0) { paused = false; init(ctx); }
        else ctx.goHome();
    }

    private double steer(ControllerInput c) {
        double s = c == null ? 0 : c.steer();
        if (keys[Keys.VK_LEFT] || keys[Keys.VK_A]) s -= 1.0;
        if (keys[Keys.VK_RIGHT] || keys[Keys.VK_D]) s += 1.0;
        s += field(fPointerX, c) * 0.85 + field(fRoll, c) * 0.30;
        return Gfx.clamp(s, -1.0, 1.0);
    }

    private double aim(ControllerInput c) {
        double a = 0;
        if (c != null) a = c.tiltX * 0.85 + c.yaw * 0.25 + c.stickX * 0.6;
        a += field(fPointerX, c) * 0.7 + field(fRoll, c) * 0.35;
        if (keys[Keys.VK_LEFT] || keys[Keys.VK_A]) a -= 0.7;
        if (keys[Keys.VK_RIGHT] || keys[Keys.VK_D]) a += 0.7;
        return Gfx.clamp(a, -1, 1);
    }

    private void setBanner(String msg, double dur) { banner = msg; bannerTime = dur; }

    // ==================== TENNIS ====================
    private void resetTennis(GameContext ctx) {
        pX = 0; aiX = 0; ballX = 0; ballZ = 0.15; ballH = 0.1;
        ballVX = 0; ballVZ = 0; ballVH = 0; ballLive = false;
        playerSwing = false; aiSwing = false; swingAnim = 0; aiSwingAnim = 0; swingWindow = 0;
        trailCount = 0; trailHead = 0;
        pPoints = 0; aiPoints = 0; pGames = 0; aiGames = 0; rally = 0;
        setBanner("READY?", 1.4);
        ctx.sound("countdown", false);
        ctx.hud("TENNIS", "You 0 - 0 CPU  |  Games 0-0", "Tilt to move, SWING phone / A to hit the ball");
    }

    private void serveTennis(GameContext ctx) {
        ballLive = true; ballX = pX; ballZ = 0.12; ballH = 0.12;
        double a = aim(ctx.primary());
        ballVX = a * 0.35 + (Math.random() - 0.5) * 0.12;
        ballVZ = 0.72; ballVH = 3.2;
        banner = ""; bannerTime = 0; rally = 0;
        trailCount = 0; trailHead = 0;
    }

    private void tennisSwing(GameContext ctx, double power) {
        swingAnim = 0.32;
        swingWindow = 0.20;
        playerSwing = true;
        ControllerInput c = ctx.primary();
        double a = aim(c);
        if (!ballLive || ballZ > 0.28 || ballZ < -0.05) {
            ctx.sound("swing");
            return;
        }
        double reach = 0.42 + power * 0.18;
        if (Math.abs(ballX - pX) > reach) {
            ctx.sound("swing");
            setBanner("MISS!", 0.6);
            return;
        }
        double quality = 1.0 - Math.abs(ballX - pX) / reach;
        ballVZ = 0.62 + quality * 0.28 + power * 0.10;
        ballVX = a * 0.55 + (ballX - pX) * 0.4;
        ballVH = 3.0 + quality * 0.8;
        ballZ = 0.2;
        rally++;
        ctx.sound("hit");
        ctx.buzzAll(60);
        setBanner(quality > 0.72 ? "GREAT SHOT!" : "NICE!", 0.55);
    }

    private void tennisPoint(boolean playerWon, String why, GameContext ctx) {
        ballLive = false;
        if (playerWon) pPoints++; else aiPoints++;
        setBanner((playerWon ? "POINT YOU! " : "POINT CPU! ") + why, 1.4);
        ctx.sound("score");
        if ((pPoints >= 4 && pPoints - aiPoints >= 2) || (aiPoints >= 4 && aiPoints - pPoints >= 2)) {
            if (pPoints > aiPoints) pGames++; else aiGames++;
            pPoints = 0; aiPoints = 0;
            setBanner((pGames > aiGames ? "GAME YOU!" : "GAME CPU!") + "  Games " + pGames + "-" + aiGames, 2.0);
        }
        if (pGames >= 3 || aiGames >= 3) {
            setBanner((pGames >= 3 ? "YOU WIN THE MATCH!" : "CPU WINS THE MATCH") + "  (R to restart)", 999);
        }
    }

    private void updateTennis(double dt, GameContext ctx) {
        ControllerInput c = ctx.primary();
        double steer = steer(c);
        pX = Gfx.clamp(pX + steer * 1.35 * dt, -0.92, 0.92);
        runPhase += dt * (3 + Math.abs(steer) * 9);
        if (bannerTime > 0 && bannerTime < 900) bannerTime -= dt;
        if (swingAnim > 0) swingAnim = Math.max(0, swingAnim - dt);
        if (aiSwingAnim > 0) aiSwingAnim = Math.max(0, aiSwingAnim - dt);
        if (swingWindow > 0) swingWindow = Math.max(0, swingWindow - dt);
        playerSwing = swingWindow > 0;

        if (!ballLive) {
            aiX += (0 - aiX) * Math.min(1, dt * 2);
            if (bannerTime <= 0 && pGames < 3 && aiGames < 3) serveTennis(ctx);
        } else {
            double aiTarget = Gfx.clamp(ballX, -0.88, 0.88);
            aiX += Gfx.clamp(aiTarget - aiX, -0.85 * dt, 0.85 * dt);

            ballX += ballVX * dt;
            ballZ += ballVZ * dt;
            ballH += ballVH * dt;
            ballVH -= 9.0 * dt;
            if (Math.abs(ballX) > 1.02) { tennisPoint(ballZ > 0.5, "OUT", ctx); }
            if (ballH <= 0) {
                ballH = 0;
                ballVH = ballVH < -0.5 ? -ballVH * 0.62 : 0;
            }
            // Player hit window near baseline (with a short swing window).
            if (ballVZ < 0 && ballZ <= 0.18 && ballZ >= 0.02 && playerSwing) {
                playerSwing = false;
                double reach = 0.42;
                if (Math.abs(ballX - pX) <= reach) {
                    double quality = 1 - Math.abs(ballX - pX) / reach;
                    ballVZ = 0.62 + quality * 0.3;
                    ballVX = aim(c) * 0.55 + (ballX - pX) * 0.4;
                    ballVH = 3.1;
                    rally++;
                    ctx.sound("hit"); ctx.buzzAll(55);
                    setBanner("RETURN!", 0.45);
                }
            }
            // AI return
            if (ballVZ > 0 && ballZ >= 0.86) {
                if (Math.abs(ballX - aiX) < 0.34) {
                    aiSwing = true; aiSwingAnim = 0.32;
                    ballVZ = -0.64 - Math.random() * 0.18;
                    ballVX = (pX - ballX) * 0.35 + (Math.random() - 0.5) * 0.35;
                    ballVH = 2.9;
                    rally++;
                    ctx.sound("hit");
                    setBanner("CPU RETURNS", 0.4);
                } else {
                    tennisPoint(true, "WINNER!", ctx);
                }
            }
            // Ball passed player
            if (ballZ < -0.08) {
                if (ballVZ < 0 && Math.abs(ballX - pX) < 0.44 && playerSwing) tennisPoint(true, "SMASH!", ctx);
                else tennisPoint(false, "MISSED", ctx);
            }
            // Trail history
            trailX[trailHead] = ballX;
            trailY[trailHead] = 0.12 + ballH * 3.0;
            trailZ[trailHead] = (ballZ - 0.5) * 10;
            trailHead = (trailHead + 1) % trailX.length;
            if (trailCount < trailX.length) trailCount++;
            playerSwing = swingWindow > 0;
            aiSwing = false;
        }
        ctx.hud("TENNIS", "YOU " + scoreTennis(pPoints) + " - " + scoreTennis(aiPoints) + " CPU   Games " + pGames + "-" + aiGames + "   Rally " + rally,
                "Tilt to run left/right  |  SWING phone or press A at the right moment");
    }

    private static String scoreTennis(int p) {
        switch (p) { case 0: return "0"; case 1: return "15"; case 2: return "30"; case 3: return "40"; default: return "AD"; }
    }

    // ==================== BOWLING ====================
    private static final double[] PIN_X = {0, -0.11, 0.11, -0.22, 0, 0.22, -0.33, -0.11, 0.11, 0.33};
    private static final double[] PIN_Z = {0.90, 0.94, 0.94, 0.98, 0.98, 0.98, 1.02, 1.02, 1.02, 1.02};

    private void resetBowling(GameContext ctx) {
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

    private void rollBall(GameContext ctx, double power) {
        if (bRolling) return;
        ControllerInput c = ctx.primary();
        bRolling = true;
        bBallZ = 0.02;
        double a = aim(c);
        bBallVX = Gfx.clamp(a * 0.45 + field(fPointerX, c) * 0.25, -0.55, 0.55);
        bBallSpin = Gfx.clamp(a, -1, 1);
        bBallSpeed = 0.85 + Math.min(0.6, power * 0.45);
        ctx.sound("swing");
        bowlMsg = "Rolling...";
    }

    private void finishRoll(GameContext ctx) {
        int knocked = pinsBeforeRoll - pinsStanding();
        frameScore += knocked;
        rollInFrame++;
        boolean strike = rollInFrame == 1 && knocked == 10;
        boolean spare = rollInFrame == 2 && frameScore == 10;
        if (strike) {
            totalScore += 10 + pinsStanding();
            bowlMsg = "STRIKE! +" + (10 + knocked);
            ctx.sound("score"); ctx.buzzAll(250);
            frame++;
            frameScore = 0; rollInFrame = 0;
            resetPins();
        } else if (rollInFrame >= 2 || pinsStanding() == 0) {
            totalScore += frameScore;
            bowlMsg = spare ? "SPARE! Frame " + frame + " total " + totalScore
                    : "Frame " + frame + ": " + frameScore + " pins  (Total " + totalScore + ")";
            if (spare) { ctx.sound("score"); ctx.buzzAll(150); }
            frame++;
            frameScore = 0; rollInFrame = 0;
            if (frame > 10) { resetBowling(ctx); bowlMsg = "GAME OVER! Score " + totalScore + " - New game started"; return; }
            resetPins();
        } else {
            bowlMsg = "Knocked " + knocked + "! Roll again for the spare";
            ctx.sound("hit");
            pinsBeforeRoll = pinsStanding();
            for (Pin p : pins) { p.vx = p.vz = 0; }
        }
        ctx.hud("BOWLING", "Frame " + Math.min(10, frame) + "/10   Score " + totalScore + "   Pins " + pinsStanding(), bowlMsg);
    }

    private void updateBowling(double dt, GameContext ctx) {
        ControllerInput c = ctx.primary();
        if (!bRolling && c != null) {
            bBallX = Gfx.clamp(bBallX + steer(c) * 0.6 * dt, -0.75, 0.75);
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
                    ctx.sound("hit");
                    ctx.buzzAll(40);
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
    private void resetBoxing(GameContext ctx) {
        oppHp = 100; playerHp = 100; round = 1; roundTimer = 45;
        oppX = 0; oppWeave = 0; oppTelegraph = 0; oppPunchT = 0;
        pPunchL = pPunchR = pBlock = dodgeLean = shake = hitFlash = 0;
        boxingOver = false; pPunchesLanded = 0; oppState = "FIGHT!";
        setBanner("ROUND 1 - FIGHT!", 1.4);
        ctx.hud("BOXING", "Round 1   You 100%  CPU 100%",
                "Punch: SWING / SHAKE / A (left) / B (right)   |   Hold B / steady phone to block");
    }

    private void punch(GameContext ctx, boolean left, double power) {
        if (boxingOver || paused) return;
        if (left) pPunchL = 0.30; else pPunchR = 0.30;
        ctx.sound("swing");
        if (oppBlocking) {
            setBanner("BLOCKED!", 0.35);
            ctx.buzzAll(35);
            return;
        }
        double hitChance = 0.62 + Math.min(0.25, power * 0.18) - Math.abs(oppX) * 0.35;
        if (Math.random() < hitChance) {
            double dmg = (left ? 7 : 10) + Math.random() * 4 + power * 3;
            oppHp -= dmg;
            pPunchesLanded++;
            hitFlash = 0.2;
            ctx.sound("hit"); ctx.buzzAll(90);
            setBanner(left ? "LEFT HOOK!" : (power > 0.8 ? "POWER CROSS!" : "RIGHT CROSS!"), 0.45);
            oppX = Gfx.clamp(oppX + (left ? 0.18 : -0.18), -0.8, 0.8);
            if (oppHp <= 0) {
                oppHp = 0; boxingOver = true;
                setBanner("KNOCKOUT! YOU WIN!", 999);
                ctx.sound("score"); ctx.buzzAll(450);
            }
        } else {
            setBanner("WHIFF", 0.3);
        }
    }

    private void updateBoxing(double dt, GameContext ctx) {
        ControllerInput c = ctx.primary();
        if (bannerTime > 0 && bannerTime < 900) bannerTime -= dt;
        if (pPunchL > 0) pPunchL -= dt;
        if (pPunchR > 0) pPunchR -= dt;
        if (hitFlash > 0) hitFlash -= dt;
        if (shake > 0) shake -= dt;
        double roll = field(fRoll, c);
        boolean leanLeft = keys[Keys.VK_LEFT] || keys[Keys.VK_A] || (c != null && c.tiltX < -0.22) || roll < -0.35;
        boolean leanRight = keys[Keys.VK_RIGHT] || keys[Keys.VK_D] || (c != null && c.tiltX > 0.22) || roll > 0.35;
        double targetLean = leanLeft ? -1 : (leanRight ? 1 : 0);
        dodgeLean += (targetLean - dodgeLean) * Math.min(1, dt * 9);
        pBlock = (c != null && (c.pressed(Buttons.BTN_B) || c.pressed(Buttons.BTN_DOWN)
                || (Math.abs(c.tiltY) < 0.22 && Math.abs(c.ax - 9.81) < 2.2 && c.buttons != 0)))
                || keys[Keys.VK_S] ? 1 : 0;

        if (boxingOver) {
            ctx.hud("BOXING", banner, "Press A / R for a rematch, HOME for menu");
            return;
        }
        roundTimer -= dt;
        if (roundTimer <= 0) {
            if (round >= 3) {
                boxingOver = true;
                boolean won = oppHp > playerHp;
                setBanner(won ? "DECISION: YOU WIN!" : "DECISION: CPU WINS", 999);
                ctx.sound("score");
            } else {
                round++; roundTimer = 45;
                setBanner("ROUND " + round + " - FIGHT!", 1.5);
                playerHp = Math.min(100, playerHp + 15);
            }
        }

        oppWeave += dt * (1.8 + round * 0.35);
        oppX = Gfx.clamp(Math.sin(oppWeave) * 0.42 + oppX * 0.92, -0.75, 0.75);
        oppBlocking = Math.sin(oppWeave * 0.6) > 0.72;

        if (oppTelegraph > 0) {
            oppTelegraph -= dt;
            oppState = "INCOMING!";
            if (oppTelegraph <= 0) {
                boolean dodged = Math.abs(dodgeLean) > 0.65 || (c != null && Math.abs(c.tiltX) > 0.62);
                if (!dodged && pBlock > 0.5) {
                    playerHp -= 3;
                    setBanner("BLOCKED!", 0.4);
                    ctx.buzzAll(60);
                } else if (!dodged) {
                    playerHp -= (8 + round * 2 + Math.random() * 4);
                    shake = 0.28; hitFlash = 0.3;
                    setBanner("OUCH!", 0.4);
                    ctx.sound("bomb"); ctx.buzzAll(280);
                } else {
                    setBanner("DODGED!", 0.5);
                    ctx.sound("score");
                }
                oppPunchT = 0.25;
                if (playerHp <= 0) {
                    playerHp = 0; boxingOver = true;
                    setBanner("KNOCKED OUT! CPU WINS", 999);
                    ctx.sound("bomb"); ctx.buzzAll(500);
                }
            }
        } else if (oppPunchT > 0) {
            oppPunchT -= dt; oppState = "RECOVER";
        } else {
            oppState = oppBlocking ? "GUARD" : "READY";
            if (Math.random() < dt * (0.55 + round * 0.18)) {
                oppTelegraph = 0.65;
                ctx.sound("countdown", false);
            }
        }
        ctx.hud("BOXING", "Round " + round + "  " + (int) roundTimer + "s   YOU " + (int) playerHp
                + "%  CPU " + (int) oppHp + "%   Landed " + pPunchesLanded,
                (oppTelegraph > 0 ? "INCOMING! Lean hard or hold B to block   |   " : "")
                        + "SWING / A / B to punch");
    }

    // ==================== SHARED UPDATE ====================
    @Override public void update(double dt, GameContext ctx) {
        w = ctx.width(); h = ctx.height(); scale = Math.max(0.52, Math.min(w, h) / 720.0);
        checkMotionFields();
        t += dt;
        if (ctx.controllers() != null) {
            for (int s = 0; s < ctx.controllers().length; s++) {
                ControllerInput c = ctx.controllers()[s];
                if (!c.connected) continue;
                ControllerInput.MotionEvent m;
                while ((m = c.pollMotion()) != null) {
                    if (sport == 1 && ("SWING".equals(m.type) || "SHAKE".equals(m.type) || "TAP".equals(m.type))) tennisSwing(ctx, m.power);
                    else if (sport == 2 && ("SWING".equals(m.type) || "THROW".equals(m.type) || "ROLL".equals(m.type))) rollBall(ctx, m.power);
                    else if (sport == 2 && "TAP".equals(m.type)) rollBall(ctx, 0.7);
                    else if (sport == 3) {
                        if ("PUNCH_L".equals(m.type) || ("TAP".equals(m.type) && m.x < 0.5)) punch(ctx, true, m.power);
                        else if ("PUNCH_R".equals(m.type) || ("TAP".equals(m.type) && m.x >= 0.5)) punch(ctx, false, m.power);
                        else if ("SWING".equals(m.type) || "SHAKE".equals(m.type)) punch(ctx, Math.random() < 0.5, m.power);
                        else if ("DODGE".equals(m.type)) dodgeLean = m.x < 0.5 ? -1 : 1;
                    }
                }
                ControllerInput.SliceEvent sl;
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
                        else punch(ctx, true, 0.9);
                    } else if ("B".equals(name)) {
                        if (sport == 3) punch(ctx, false, 1.0);
                        else if (sport == 1) tennisSwing(ctx, 0.7);
                        else if (sport == 2) rollBall(ctx, 0.8);
                    } else if ("RESTART".equals(name) || ("HOME".equals(name) && (boxingOver || pGames >= 3 || aiGames >= 3 || frame > 10))) {
                        restart(ctx);
                    } else if ("HOME".equals(name)) {
                        selectSport(0, ctx);
                    }
                }
                if (c.justPressed(Buttons.HOME)) {
                    selectSport(0, ctx);
                }
                if (c.justPressed(Buttons.BTN_A)) {
                    if (sport == 0) selectSport(1, ctx);
                    else if (sport == 1) tennisSwing(ctx, 0.9);
                    else if (sport == 2) rollBall(ctx, 1.0);
                    else punch(ctx, true, 0.9);
                }
                if (c.justPressed(Buttons.BTN_B)) {
                    if (sport == 1) tennisSwing(ctx, 0.7);
                    else if (sport == 2) rollBall(ctx, 0.8);
                    else punch(ctx, false, 1.0);
                }
            }
        }
        if (paused) return;
        if (sport == 1) updateTennis(dt, ctx);
        else if (sport == 2) updateBowling(dt, ctx);
        else if (sport == 3) updateBoxing(dt, ctx);
    }

    private void restart(GameContext ctx) {
        if (sport == 1) resetTennis(ctx);
        else if (sport == 2) resetBowling(ctx);
        else resetBoxing(ctx);
    }

    // ==================== 3D RENDERING ====================
    @Override public void render(GCanvas g, int w, int h, GameContext ctx) {
        this.w = w; this.h = h; scale = Math.max(0.52, Math.min(w, h) / 720.0);
        Gfx.aa(g);
        if (sport == 0) renderSelect(g, w, h);
        else if (sport == 1) renderTennis3D(g, w, h);
        else if (sport == 2) renderBowling3D(g, w, h);
        else renderBoxing3D(g, w, h);
        if (bannerTime > 0 && !banner.isEmpty() && bannerTime < 900) {
            double a = Math.min(1, bannerTime * 2);
            double bw = Math.min(w * 0.86, 540 * scale), bh = 62 * scale;
            Gfx.roundRect(g, w * 0.5 - bw / 2, h * 0.13, bw, bh, 14 * scale,
                    Gfx.fade(new Color(10, 18, 30, 205), a));
            Gfx.centerText(g, banner, (int) (w * 0.5), (int) (h * 0.13 + 42 * scale),
                    Gfx.font(fs(28), true), Gfx.fade(Color.YELLOW, a));
        }
    }

    private int fs(double v) { return Math.max(11, (int) (v * scale)); }

    private static Color rgb(int r, int g, int b) { return new Color(r, g, b); }
    private static Color rgba(int r, int g, int b, int a) { return new Color(r, g, b, a); }

    private static double hash(int i) {
        double x = Math.sin(i * 127.1 + 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    private void shadow(double x, double z, double rx, double rz, Color color) {
        boolean prev = scene.backgroundFaces;
        scene.backgroundFaces = true;
        scene.groundShadow(x, z, rx, rz, color);
        scene.backgroundFaces = prev;
    }

    // ---------- MENU: rotating 3D arena showcase + readable 2D cards ----------
    private void renderSelect(GCanvas g, int w, int h) {
        double ang = t * 0.26;
        Camera cam = new Camera(new Vec3(Math.sin(ang) * 12.5, 4.8 + Math.sin(t * 0.5) * 0.4, -Math.cos(ang) * 12.5),
                new Vec3(0, 1.4, 0), 56);
        scene.reset(cam, w, h);
        scene.skyTop = rgb(16, 26, 54);
        scene.skyBottom = rgb(52, 86, 122);
        scene.fogColor = rgb(42, 70, 104);
        scene.fogStart = 10; scene.fogEnd = 34; scene.fogAmount = 0.55;
        scene.lightDir = new Vec3(-0.45, 0.85, -0.3).normalize();
        scene.backgroundFaces = true;

        // Perspective grid floor + stadium ring
        scene.quad(new Vec3(-14, -0.02, -14), new Vec3(14, -0.02, -14),
                   new Vec3(14, -0.02, 14), new Vec3(-14, -0.02, 14), rgb(22, 46, 62));
        Color grid = rgba(70, 210, 160, 95);
        for (int i = -7; i <= 7; i++) {
            scene.line3(new Vec3(i * 2, 0.01, -14), new Vec3(i * 2, 0.01, 14), grid, 1f);
            scene.line3(new Vec3(-14, 0.01, i * 2), new Vec3(14, 0.01, i * 2), grid, 1f);
        }
        for (int i = 0; i < 16; i++) {
            double a0 = i * Math.PI / 8, a1 = (i + 1) * Math.PI / 8;
            double r0 = 11.5, r1 = 14;
            scene.quad(new Vec3(Math.cos(a0) * r0, 0.05, Math.sin(a0) * r0),
                       new Vec3(Math.cos(a1) * r0, 0.05, Math.sin(a1) * r0),
                       new Vec3(Math.cos(a1) * r1, 3.2, Math.sin(a1) * r1),
                       new Vec3(Math.cos(a0) * r1, 3.2, Math.sin(a0) * r1), rgb(30, 44, 68));
        }
        scene.backgroundFaces = false;
        for (int i = 0; i < 36; i++) {
            double a = hash(i * 3) * Math.PI * 2;
            double r = 11.8 + hash(i * 5 + 1) * 1.8;
            int c = i % 3;
            Color shirt = c == 0 ? rgb(240, 180, 70) : (c == 1 ? rgb(220, 85, 105) : rgb(80, 180, 230));
            scene.discBillboard(new Vec3(Math.cos(a) * r, 1.5 + hash(i * 7) * 1.2, Math.sin(a) * r), 0.26, shirt);
        }
        // Three floating 3D sports objects
        double[] ox = {-3.3, 0, 3.3};
        for (int i = 0; i < 3; i++) {
            double bob = Math.sin(t * 1.6 + i * 2.1) * 0.22;
            double spin = t * (0.8 + i * 0.25);
            Vec3 c = new Vec3(ox[i], 2.1 + bob, 0);
            shadow(ox[i], 0, 0.85, 0.6, rgba(0, 0, 0, 85));
            if (i == 0) { // tennis ball
                scene.sphereBillboard(c, 0.68, rgb(220, 240, 45));
                scene.line3(c.add(new Vec3(-0.62, 0.15, 0)), c.add(new Vec3(0.62, -0.15, 0)), Color.WHITE, 2f);
                scene.line3(c.add(new Vec3(-0.1, -0.64, 0)), c.add(new Vec3(0.12, 0.64, 0)), Color.WHITE, 1.6f);
            } else if (i == 1) { // bowling ball
                scene.sphereBillboard(c, 0.75, rgb(40, 78, 215));
                for (int k = 0; k < 3; k++) {
                    double ha = spin + k * 2.1;
                    scene.discBillboard(c.add(new Vec3(Math.cos(ha) * 0.16, Math.sin(ha) * 0.16, -0.70)), 0.08, rgb(10, 18, 55));
                }
            } else { // boxing glove
                scene.sphereBillboard(c, 0.78, rgb(228, 48, 68));
                scene.sphereBillboard(c.add(new Vec3(0.45, -0.30, 0)), 0.30, rgb(205, 35, 55));
                scene.boxRotY(c.add(new Vec3(0.15, -0.68, 0)), new Vec3(0.36, 0.16, 0.36), spin * 0.2, rgb(245, 240, 230));
            }
        }
        scene.render(g, w, h);

        // Readable 2D overlay
        Gfx.centerText(g, "LINSPORTS", w / 2 + 3, fs(72) + 3, Gfx.font(fs(62), true), new Color(40, 230, 140));
        Gfx.centerText(g, "LINSPORTS", w / 2, fs(72), Gfx.font(fs(62), true), Color.WHITE);
        Gfx.centerText(g, "Choose a sport (1 / 2 / 3) or tap a card", w / 2, fs(112),
                Gfx.font(fs(18), false), new Color(195, 230, 220));
        String[] names = {"TENNIS", "BOWLING", "BOXING"};
        String[] hints = {"Swing to smash", "Tilt & throw a strike", "Dodge, guard & punch!"};
        Color[] cols = {rgb(40, 170, 230), rgb(240, 165, 40), rgb(225, 60, 90)};
        boolean portrait = w < h * 0.9;
        for (int i = 0; i < 3; i++) {
            double cw = portrait ? Math.min(w * 0.84, 420 * scale) : 270 * scale;
            double ch = portrait ? 108 * scale : 228 * scale;
            double gap = portrait ? 16 * scale : 26 * scale;
            double total = portrait ? (ch * 3 + gap * 2) : (cw * 3 + gap * 2);
            double x = portrait ? (w - cw) / 2 : (w - total) / 2 + i * (cw + gap);
            double y = portrait ? h * 0.30 + i * (ch + gap) : h * 0.40;
            cardRects[i][0] = x; cardRects[i][1] = y; cardRects[i][2] = cw; cardRects[i][3] = ch;
            Gfx.roundRectBorder(g, x, y, cw, ch, 18 * scale, rgba(12, 22, 38, 225), cols[i], 2.5f);
            if (portrait) {
                g.setColor(cols[i]);
                g.fillOval((int) (x + 18 * scale), (int) (y + 18 * scale), (int) (66 * scale), (int) (66 * scale));
                Gfx.centerText(g, String.valueOf(i + 1), (int) (x + 51 * scale), (int) (y + 64 * scale),
                        Gfx.font(fs(34), true), Color.WHITE);
                g.setFont(Gfx.font(fs(26), true)); g.setColor(Color.WHITE);
                g.drawString(names[i], (int) (x + 100 * scale), (int) (y + 48 * scale));
                g.setFont(Gfx.font(fs(14), false)); g.setColor(new Color(205, 220, 235));
                g.drawString(hints[i], (int) (x + 100 * scale), (int) (y + 78 * scale));
            } else {
                g.setColor(cols[i]);
                g.fillOval((int) (x + cw / 2 - 32 * scale), (int) (y + 22 * scale), (int) (64 * scale), (int) (64 * scale));
                Gfx.centerText(g, String.valueOf(i + 1), (int) (x + cw / 2), (int) (y + 68 * scale),
                        Gfx.font(fs(36), true), Color.WHITE);
                Gfx.centerText(g, names[i], (int) (x + cw / 2), (int) (y + 145 * scale),
                        Gfx.font(fs(28), true), Color.WHITE);
                Gfx.centerText(g, hints[i], (int) (x + cw / 2), (int) (y + 185 * scale),
                        Gfx.font(fs(14), false), new Color(205, 220, 235));
            }
        }
    }

    // ---------- TENNIS 3D ----------
    private void renderTennis3D(GCanvas g, int w, int h) {
        Camera cam = new Camera(new Vec3(pX * 1.7 + ballX * 0.45, 3.6, -8.9),
                new Vec3(pX * 0.5 + ballX * 0.75, 1.0, 2.4), 58);
        scene.reset(cam, w, h);
        scene.skyTop = rgb(70, 158, 235);
        scene.skyBottom = rgb(192, 230, 252);
        scene.fogColor = rgb(165, 210, 238);
        scene.fogStart = 12; scene.fogEnd = 38; scene.fogAmount = 0.45;
        scene.lightDir = new Vec3(-0.42, 0.86, -0.28).normalize();
        scene.backgroundFaces = true;

        // Ground surround with mowing stripes
        for (int i = 0; i < 6; i++) {
            double z0 = -12 + i * 4.4, z1 = z0 + 4.4;
            scene.quad(new Vec3(-12, 0, z0), new Vec3(12, 0, z0), new Vec3(12, 0, z1), new Vec3(-12, 0, z1),
                    i % 2 == 0 ? rgb(38, 136, 80) : rgb(44, 148, 88));
        }
        scene.quad(new Vec3(-4.4, 0.004, -5.8), new Vec3(4.4, 0.004, -5.8),
                   new Vec3(4.4, 0.004, 5.8), new Vec3(-4.4, 0.004, 5.8), rgb(34, 100, 172));
        scene.quad(new Vec3(-3.15, 0.008, -5), new Vec3(3.15, 0.008, -5),
                   new Vec3(3.15, 0.008, 5), new Vec3(-3.15, 0.008, 5), rgb(48, 128, 202));
        Color line = rgb(248, 250, 252);
        for (double z : new double[]{-5, -3.2, 3.2, 5})
            scene.line3(new Vec3(-3.15, 0.02, z), new Vec3(3.15, 0.02, z), line, 2.3f);
        for (double x : new double[]{-3.15, 3.15})
            scene.line3(new Vec3(x, 0.02, -5), new Vec3(x, 0.02, 5), line, 2.3f);
        scene.line3(new Vec3(0, 0.02, -3.2), new Vec3(0, 0.02, 3.2), line, 2.0f);
        scene.line3(new Vec3(0, 0.02, -5), new Vec3(0, 0.02, -4.7), line, 2.0f);
        scene.line3(new Vec3(0, 0.02, 4.7), new Vec3(0, 0.02, 5), line, 2.0f);
        drawStands(false);
        scene.backgroundFaces = false;

        // Net, posts, mesh
        scene.cylinder(new Vec3(-3.48, 0, 0), 0.06, 0.07, 1.16, 6, rgb(48, 52, 62));
        scene.cylinder(new Vec3(3.48, 0, 0), 0.06, 0.07, 1.16, 6, rgb(48, 52, 62));
        scene.quadShaded(new Vec3(-3.45, 0.08, 0), new Vec3(3.45, 0.08, 0),
                         new Vec3(3.45, 0.92, 0), new Vec3(-3.45, 0.92, 0), rgba(235, 242, 248, 105), 1, true, null);
        scene.box(new Vec3(0, 0.98, 0), new Vec3(3.45, 0.055, 0.035), rgb(246, 248, 250));
        for (int i = -6; i <= 6; i++)
            scene.line3(new Vec3(i * 0.55, 0.08, 0.01), new Vec3(i * 0.55, 0.92, 0.01), rgba(245, 248, 255, 100), 0.8f);
        for (double y : new double[]{0.35, 0.65})
            scene.line3(new Vec3(-3.45, y, 0.01), new Vec3(3.45, y, 0.01), rgba(245, 248, 255, 100), 0.8f);

        // Floodlights
        for (int i = 0; i < 4; i++) {
            double x = (i < 2 ? -8.2 : 8.2), z = (i % 2 == 0 ? -8.5 : 8.5);
            scene.cylinder(new Vec3(x, 0, z), 0.11, 0.16, 8.2, 6, rgb(85, 95, 110));
            scene.discBillboard(new Vec3(x, 8.4, z), 0.62, rgba(255, 252, 225, 235));
            scene.discBillboard(new Vec3(x, 8.4, z), 1.15, rgba(255, 250, 210, 55));
        }

        // Players
        drawTennisFigure(pX * 3.15, -4.55, true, swingAnim > 0, runPhase);
        drawTennisFigure(aiX * 3.15, 4.55, false, aiSwingAnim > 0, runPhase * 0.6 + 1);

        // Ball trail, shadow and shaded ball
        if (trailCount > 2) {
            for (int i = 1; i < trailCount; i++) {
                int a = (trailHead - trailCount + i - 1 + trailX.length * 2) % trailX.length;
                int b = (trailHead - trailCount + i + trailX.length * 2) % trailX.length;
                int alpha = (int) (25 + 130.0 * i / trailCount);
                scene.line3(new Vec3(trailX[a], trailY[a], trailZ[a]),
                            new Vec3(trailX[b], trailY[b], trailZ[b]), rgba(240, 250, 70, alpha), 1.5f);
            }
        }
        if (ballLive) {
            double bx = ballX * 3.15, bz = (ballZ - 0.5) * 10, by = 0.12 + ballH * 3.0;
            shadow(bx, bz, 0.16 + ballH * 0.2, 0.13 + ballH * 0.16, rgba(0, 0, 0, (int) Math.max(25, 105 - ballH * 90)));
            scene.sphereBillboard(new Vec3(bx, by, bz), 0.135, rgb(228, 244, 42));
        }
        scene.render(g, w, h);

        // 2D scoreboard HUD
        double bw = Math.min(w * 0.9, 420 * scale);
        Gfx.roundRect(g, 18 * scale, 16 * scale, bw, 58 * scale, 12 * scale, rgba(10, 22, 38, 205));
        g.setFont(Gfx.font(fs(22), true)); g.setColor(Color.WHITE);
        g.drawString("YOU " + scoreTennis(pPoints) + "  CPU " + scoreTennis(aiPoints)
                + "  GAMES " + pGames + "-" + aiGames, (int) (32 * scale), (int) (52 * scale));
        if (pGames >= 3 || aiGames >= 3) {
            Gfx.centerText(g, "MATCH OVER  •  Press R to restart", w / 2, (int) (h * 0.83),
                    Gfx.font(fs(22), true), Color.YELLOW);
        }
    }

    private void drawStands(boolean dark) {
        Color base = dark ? rgb(34, 28, 48) : rgb(40, 56, 82);
        Color step = dark ? rgb(50, 40, 68) : rgb(56, 76, 106);
        for (int tier = 0; tier < 3; tier++) {
            double z0 = 9.5 + tier * 2.0, y0 = tier * 1.15;
            scene.quad(new Vec3(-13, y0, z0), new Vec3(13, y0, z0),
                       new Vec3(13, y0, z0 + 2.0), new Vec3(-13, y0, z0 + 2.0), step);
            scene.quad(new Vec3(-13, y0, z0), new Vec3(13, y0, z0),
                       new Vec3(13, y0 + 1.15, z0), new Vec3(-13, y0 + 1.15, z0), base);
            for (int i = 0; i < 15; i++) {
                double cx = -12 + i * 1.7 + hash(tier * 31 + i) * 0.5;
                int k = (i + tier * 3) % 4;
                Color shirt = k == 0 ? rgb(245, 195, 80) : (k == 1 ? rgb(220, 85, 105)
                        : (k == 2 ? rgb(80, 175, 235) : rgb(240, 235, 225)));
                scene.discBillboard(new Vec3(cx, y0 + 0.75, z0 - 0.18), 0.24, shirt);
            }
        }
        scene.box(new Vec3(0, 2.6, 16.2), new Vec3(13, 2.6, 0.3), dark ? rgb(24, 20, 36) : rgb(28, 42, 66));
        // Side stands
        for (int side = -1; side <= 1; side += 2) {
            for (int tier = 0; tier < 2; tier++) {
                double x0 = side * (7.2 + tier * 1.8), y0 = tier * 1.1;
                scene.quad(new Vec3(x0, y0, -11), new Vec3(x0, y0, 11),
                           new Vec3(x0 + side * 1.8, y0 + 1.1, 11), new Vec3(x0 + side * 1.8, y0 + 1.1, -11), step);
                for (int i = 0; i < 7; i++) {
                    Color shirt = i % 2 == 0 ? rgb(235, 190, 85) : rgb(80, 170, 225);
                    scene.discBillboard(new Vec3(x0 + side * 0.7, y0 + 0.8, -9 + i * 3), 0.24, shirt);
                }
            }
        }
    }

    private void drawTennisFigure(double x, double z, boolean player, boolean swinging, double phase) {
        Color shirt = player ? rgb(235, 70, 86) : rgb(42, 60, 108);
        Color shorts = player ? rgb(245, 245, 250) : rgb(28, 38, 66);
        Color skin = player ? rgb(236, 192, 156) : rgb(210, 162, 128);
        double stride = Math.sin(phase) * 0.16;
        shadow(x, z, 0.52, 0.34, rgba(0, 0, 0, 85));
        // Legs
        scene.beam(new Vec3(x - 0.15, 0.92, z), new Vec3(x - 0.18, 0.06, z + stride), 0.10, skin);
        scene.beam(new Vec3(x + 0.15, 0.92, z), new Vec3(x + 0.18, 0.06, z - stride), 0.10, skin);
        scene.box(new Vec3(x, 0.96, z), new Vec3(0.26, 0.16, 0.18), shorts);
        // Torso and head
        scene.boxRotY(new Vec3(x, 1.40, z), new Vec3(0.28, 0.32, 0.18), player ? 0.1 : -0.1, shirt);
        scene.sphereBillboard(new Vec3(x, 1.88, z), 0.20, skin);
        scene.box(new Vec3(x, 2.02, z + 0.03), new Vec3(0.20, 0.055, 0.21), player ? rgb(240, 225, 60) : rgb(30, 42, 70));
        // Arms + racket
        double sw = swinging ? Math.sin((0.32 - swingAnim) / 0.32 * Math.PI) : 0;
        if (player) {
            scene.beam(new Vec3(x - 0.30, 1.58, z), new Vec3(x - 0.44, 1.15, z + 0.18), 0.075, skin);
            Vec3 hand = new Vec3(x + 0.42 - sw * 0.90, 1.22 + sw * 0.72, z + 0.22 + sw * 0.45);
            scene.beam(new Vec3(x + 0.30, 1.58, z), hand, 0.075, skin);
            drawRacket(hand, sw);
        } else {
            scene.beam(new Vec3(x - 0.30, 1.58, z), new Vec3(x - 0.42, 1.20, z - 0.18), 0.075, skin);
            double asw = swinging ? Math.sin((0.32 - aiSwingAnim) / 0.32 * Math.PI) : 0;
            Vec3 hand = new Vec3(x + 0.40 - asw * 0.75, 1.20 + asw * 0.65, z - 0.18 - asw * 0.40);
            scene.beam(new Vec3(x + 0.30, 1.58, z), hand, 0.075, skin);
            drawRacket(hand, -asw);
        }
    }

    private void drawRacket(Vec3 hand, double sw) {
        Vec3 head = hand.add(new Vec3(0.10 - sw * 0.25, 0.44 + sw * 0.22, 0.22));
        scene.beam(hand, head, 0.032, rgb(205, 155, 85));
        scene.discBillboard(head.add(new Vec3(0, 0.18, 0)), 0.26, rgba(225, 235, 245, 65));
        int n = 8;
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            Vec3 p0 = head.add(new Vec3(Math.cos(a0) * 0.20, 0.18 + Math.sin(a0) * 0.27, 0));
            Vec3 p1 = head.add(new Vec3(Math.cos(a1) * 0.20, 0.18 + Math.sin(a1) * 0.27, 0));
            scene.line3(p0, p1, rgb(235, 240, 248), 2.2f);
        }
    }

    // ---------- BOWLING 3D ----------
    private void renderBowling3D(GCanvas g, int w, int h) {
        double bx = bBallX * 2.6, bz = bBallZ * 18;
        double follow = Math.min(12, bBallZ * 11);
        Camera cam = new Camera(new Vec3(bBallX * 1.4, 2.35, -3.4 + follow),
                new Vec3(bBallX * 0.8, 0.55, 5.5 + follow), 58);
        scene.reset(cam, w, h);
        scene.skyTop = rgb(20, 22, 50);
        scene.skyBottom = rgb(64, 38, 74);
        scene.fogColor = rgb(55, 38, 72);
        scene.fogStart = 10; scene.fogEnd = 36; scene.fogAmount = 0.45;
        scene.lightDir = new Vec3(-0.32, 0.90, -0.24).normalize();
        scene.backgroundFaces = true;

        // Dark hall floor
        scene.quad(new Vec3(-13, -0.26, -7), new Vec3(13, -0.26, -7),
                   new Vec3(13, -0.26, 27), new Vec3(-13, -0.26, 27), rgb(24, 22, 42));
        // Gutters and rails
        scene.quad(new Vec3(-2.9, -0.18, -2), new Vec3(-2.3, -0.18, -2),
                   new Vec3(-2.3, -0.18, 19.5), new Vec3(-2.9, -0.18, 19.5), rgb(28, 34, 54));
        scene.quad(new Vec3(2.3, -0.18, -2), new Vec3(2.9, -0.18, -2),
                   new Vec3(2.9, -0.18, 19.5), new Vec3(2.3, -0.18, 19.5), rgb(28, 34, 54));
        scene.box(new Vec3(-3.05, -0.05, 8.5), new Vec3(0.16, 0.14, 11), rgb(44, 42, 68));
        scene.box(new Vec3(3.05, -0.05, 8.5), new Vec3(0.16, 0.14, 11), rgb(44, 42, 68));
        // Approach and lane planks
        scene.quad(new Vec3(-2.9, 0, -3.2), new Vec3(2.9, 0, -3.2),
                   new Vec3(2.9, 0, 0), new Vec3(-2.9, 0, 0), rgb(186, 140, 86));
        int planks = 9;
        for (int i = 0; i < planks; i++) {
            double x0 = -2.3 + i * (4.6 / planks), x1 = -2.3 + (i + 1) * (4.6 / planks);
            scene.quad(new Vec3(x0, 0.008, 0), new Vec3(x1, 0.008, 0),
                       new Vec3(x1, 0.008, 19), new Vec3(x0, 0.008, 19),
                       i % 2 == 0 ? rgb(222, 176, 108) : rgb(232, 188, 122));
            if (i > 0) scene.line3(new Vec3(x0, 0.015, 0), new Vec3(x0, 0.015, 19), rgba(135, 88, 45, 110), 0.9f);
        }
        scene.quad(new Vec3(-2.3, 0.01, 15.6), new Vec3(2.3, 0.01, 15.6),
                   new Vec3(2.3, 0.01, 19), new Vec3(-2.3, 0.01, 19), rgb(206, 158, 96));
        scene.line3(new Vec3(-2.3, 0.025, 0), new Vec3(2.3, 0.025, 0), rgb(215, 45, 60), 3.5f);
        for (int i = -2; i <= 2; i++) {
            double ax = i * 0.75;
            scene.quad(new Vec3(ax, 0.02, 6.6), new Vec3(ax - 0.11, 0.02, 6.0),
                       new Vec3(ax + 0.11, 0.02, 6.0), new Vec3(ax, 0.02, 6.6), rgb(135, 78, 38));
        }
        for (int i = -3; i <= 3; i++)
            scene.discBillboard(new Vec3(i * 0.55, 0.02, -1.6), 0.055, rgb(90, 55, 35));

        // Back wall, scoreboard and crowd
        scene.box(new Vec3(0, 2.2, 20.8), new Vec3(7, 2.2, 0.25), rgb(26, 24, 48));
        scene.box(new Vec3(0, 2.9, 20.45), new Vec3(2.7, 0.85, 0.10), rgb(12, 18, 38));
        for (int i = 0; i < 24; i++) {
            double cx = -6 + hash(i * 11) * 12;
            double cy = 1.1 + hash(i * 13 + 2) * 1.8;
            Color shirt = i % 2 == 0 ? rgb(235, 170, 70) : rgb(190, 85, 125);
            scene.discBillboard(new Vec3(cx, cy, 20.3), 0.22, shirt);
        }
        scene.backgroundFaces = false;

        // Pins (standing tapered cylinders with red neck stripes, tumbling beams when knocked)
        for (Pin p : pins) {
            double px = p.x * 3.2, pz = 16 + (p.z - 0.90) * 20;
            if (!p.down) {
                Vec3 base = new Vec3(px, 0.02, pz);
                shadow(px, pz, 0.16, 0.16, rgba(0, 0, 0, 85));
                scene.cylinderBand(base, 0, 0.25, 0.105, 0.092, 6, rgb(242, 240, 234), false);
                scene.cylinderBand(base, 0.25, 0.44, 0.075, 0.052, 6, rgb(248, 246, 240), true);
                scene.depthBias = -0.03;
                scene.cylinderBand(base, 0.28, 0.35, 0.071, 0.062, 6, rgb(225, 45, 58), false);
                scene.depthBias = 0;
            } else {
                double vx = p.vx, vz = p.vz;
                double len = Math.sqrt(vx * vx + vz * vz);
                double dx = len > 0.01 ? vx / len : 0.3, dz = len > 0.01 ? vz / len : 0.95;
                Vec3 base = new Vec3(px, 0.05, pz);
                Vec3 tip = base.add(new Vec3(dx * Math.sin(p.tilt) * 0.44, Math.cos(p.tilt) * 0.44, dz * Math.sin(p.tilt) * 0.44));
                shadow(px, pz, 0.30, 0.22, rgba(0, 0, 0, 70));
                scene.beam(base, tip, 0.075, rgb(240, 238, 232));
                Vec3 r0 = base.add(tip.sub(base).scale(0.62));
                Vec3 r1 = base.add(tip.sub(base).scale(0.78));
                scene.depthBias = -0.03;
                scene.beam(r0, r1, 0.068, rgb(225, 45, 58));
                scene.depthBias = 0;
            }
        }

        // Bowling ball with rolling finger holes
        double spinA = bBallZ * 10;
        shadow(bx, bz, 0.30, 0.26, rgba(0, 0, 0, 100));
        Vec3 bc = new Vec3(bx, 0.24, bz);
        scene.sphereBillboard(bc, 0.24, rgb(38, 78, 215));
        for (int k = 0; k < 3; k++) {
            double a = spinA + k * 2.1;
            scene.discBillboard(bc.add(new Vec3(Math.cos(a) * 0.085, Math.sin(a) * 0.085, -0.22)), 0.032, rgb(10, 18, 55));
        }
        scene.render(g, w, h);

        double bw = Math.min(w * 0.9, 460 * scale);
        Gfx.roundRect(g, 18 * scale, 16 * scale, bw, 58 * scale, 12 * scale, rgba(10, 16, 34, 210));
        g.setFont(Gfx.font(fs(22), true)); g.setColor(Color.WHITE);
        g.drawString("FRAME " + Math.min(10, frame) + "/10   SCORE " + totalScore
                + "   PINS " + pinsStanding(), (int) (32 * scale), (int) (52 * scale));
        if (!bRolling) {
            Gfx.centerText(g, bowlMsg, w / 2, (int) (h * 0.90), Gfx.font(fs(20), true), Color.YELLOW);
        }
    }

    // ---------- BOXING 3D ----------
    private void renderBoxing3D(GCanvas g, int w, int h) {
        double orbit = Math.sin(t * 0.24) * 1.5;
        double px = -dodgeLean * 0.75;
        Camera cam = new Camera(new Vec3(orbit + px * 0.25, 2.75 + shake * 4, -4.75),
                new Vec3(oppX * 0.9, 1.75, 0.95), 52);
        scene.reset(cam, w, h);
        scene.skyTop = rgb(24, 13, 36);
        scene.skyBottom = rgb(8, 8, 18);
        scene.fogColor = rgb(26, 16, 38);
        scene.fogStart = 8; scene.fogEnd = 30; scene.fogAmount = 0.6;
        scene.lightDir = new Vec3(-0.35, 0.9, -0.25).normalize();
        scene.backgroundFaces = true;

        // Dark arena floor + raised ring canvas
        scene.quad(new Vec3(-16, 0, -10), new Vec3(16, 0, -10),
                   new Vec3(16, 0, 16), new Vec3(-16, 0, 16), rgb(18, 15, 28));
        scene.box(new Vec3(0, 0.38, 0), new Vec3(3.75, 0.38, 3.75), rgb(95, 28, 42));
        scene.quad(new Vec3(-3.4, 0.8, -3.4), new Vec3(3.4, 0.8, -3.4),
                   new Vec3(3.4, 0.8, 3.4), new Vec3(-3.4, 0.8, 3.4), rgb(235, 232, 224));
        Color border = rgb(45, 85, 175);
        for (double[] e : new double[][]{{-3.25, -3.25, 3.25, -3.25}, {3.25, -3.25, 3.25, 3.25},
                                         {3.25, 3.25, -3.25, 3.25}, {-3.25, 3.25, -3.25, -3.25}}) {
            scene.line3(new Vec3(e[0], 0.82, e[1]), new Vec3(e[2], 0.82, e[3]), border, 3f);
        }
        scene.backgroundFaces = false;

        // Tiered crowd
        for (int tier = 0; tier < 3; tier++) {
            double r = 6.5 + tier * 2.2, y = tier * 1.25;
            scene.quad(new Vec3(-r, y, 6.5 + tier * 1.6), new Vec3(r, y, 6.5 + tier * 1.6),
                       new Vec3(r, y + 1.25, 8.1 + tier * 1.6), new Vec3(-r, y + 1.25, 8.1 + tier * 1.6),
                       tier % 2 == 0 ? rgb(34, 26, 50) : rgb(44, 32, 62));
            for (int i = 0; i < 14; i++) {
                double cx = -r + 1.0 + i * ((2 * r - 2) / 13);
                int k = (i + tier) % 3;
                Color shirt = k == 0 ? rgb(215, 95, 110) : (k == 1 ? rgb(90, 145, 210) : rgb(220, 185, 120));
                scene.discBillboard(new Vec3(cx, y + 0.8, 7.0 + tier * 1.6), 0.27, shirt);
            }
        }
        // Spotlight cones
        for (int i = 0; i < 4; i++) {
            double lx = (i < 2 ? -7.5 : 7.5), lz = (i % 2 == 0 ? -5.5 : 7.5);
            scene.discBillboard(new Vec3(lx, 8.0, lz), 0.55, rgba(255, 250, 220, 230));
            scene.discBillboard(new Vec3(lx, 8.0, lz), 1.1, rgba(255, 245, 200, 45));
            if (i == 0 || i == 3) {
                scene.quadShaded(new Vec3(lx, 8.0, lz), new Vec3(lx + 0.4, 8.0, lz),
                                 new Vec3(lx * 0.18 + 1.1, 0.85, 0), new Vec3(lx * 0.18 - 1.1, 0.85, 0),
                                 rgba(255, 245, 205, 14), 1, true, null);
            }
        }

        // Corner posts, turnbuckles and 3-tier ropes
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                Color post = sx * sz > 0 ? rgb(215, 45, 62) : rgb(40, 95, 210);
                scene.cylinder(new Vec3(sx * 3.3, 0.8, sz * 3.3), 0.09, 0.10, 2.25, 6, post);
            }
        }
        Color[] ropeCols = {rgb(225, 55, 70), rgb(245, 245, 245), rgb(45, 100, 215)};
        for (int r = 0; r < 3; r++) {
            double ry = 1.38 + r * 0.48;
            Color rc = ropeCols[r];
            scene.line3(new Vec3(-3.3, ry, -3.3), new Vec3(3.3, ry, -3.3), rc, 3.2f);
            scene.line3(new Vec3(3.3, ry, -3.3), new Vec3(3.3, ry, 3.3), rc, 3.2f);
            scene.line3(new Vec3(3.3, ry, 3.3), new Vec3(-3.3, ry, 3.3), rc, 3.2f);
            scene.line3(new Vec3(-3.3, ry, 3.3), new Vec3(-3.3, ry, -3.3), rc, 3.2f);
            for (int sx = -1; sx <= 1; sx += 2)
                for (int sz = -1; sz <= 1; sz += 2)
                    scene.box(new Vec3(sx * 3.3, ry, sz * 3.3), new Vec3(0.14, 0.10, 0.14), rgb(240, 235, 225));
        }

        // Boxers
        drawBoxer(px, -1.45, true);
        drawBoxer(oppX * 2.0, 1.45, false);
        if (hitFlash > 0) {
            Vec3 impact = new Vec3(oppX * 2.0, 2.45, 1.1);
            int a = (int) (230 * Math.min(1, hitFlash * 5));
            for (int i = 0; i < 8; i++) {
                double ang = i * Math.PI / 4 + t * 3;
                scene.line3(impact, impact.add(new Vec3(Math.cos(ang) * 0.55, Math.sin(ang) * 0.55, -0.15)),
                        rgba(255, 225, 90, a), 2.6f);
            }
            scene.discBillboard(impact, 0.32, rgba(255, 245, 160, a));
        }
        scene.render(g, w, h);

        // Health bars and round clock
        double barW = Math.min(w * 0.36, 360 * scale), barH = 22 * scale;
        Gfx.roundRectBorder(g, 20 * scale, 20 * scale, barW, barH, 8 * scale, rgb(40, 45, 60), Color.WHITE, 1f);
        Gfx.roundRect(g, 22 * scale, 22 * scale, Math.max(2, (barW - 4 * scale) * playerHp / 100),
                barH - 4 * scale, 6 * scale, rgb(50, 200, 120));
        Gfx.roundRectBorder(g, w - barW - 20 * scale, 20 * scale, barW, barH, 8 * scale, rgb(40, 45, 60), Color.WHITE, 1f);
        Gfx.roundRect(g, w - barW - 18 * scale + (barW - 4 * scale) * (1 - oppHp / 100), 22 * scale,
                Math.max(2, (barW - 4 * scale) * oppHp / 100), barH - 4 * scale, 6 * scale, rgb(235, 65, 80));
        g.setFont(Gfx.font(fs(17), true)); g.setColor(Color.WHITE);
        g.drawString("YOU " + (int) playerHp + "%", (int) (24 * scale), (int) (66 * scale));
        String st = "CPU " + (int) oppHp + "%  -  " + oppState;
        g.drawString(st, (int) (w - barW - 18 * scale), (int) (66 * scale));
        Gfx.centerText(g, "ROUND " + round + "   " + (int) Math.max(0, roundTimer) + "s",
                w / 2, (int) (46 * scale), Gfx.font(fs(21), true), Color.YELLOW);
        if (oppTelegraph > 0) {
            Gfx.centerText(g, "INCOMING!", w / 2, (int) (h * 0.24), Gfx.font(fs(32), true), rgb(255, 80, 90));
        }
        if (hitFlash > 0) {
            g.setColor(Gfx.fade(Color.RED, hitFlash * 0.7));
            g.fillRect(0, 0, w, h);
        }
        if (boxingOver) {
            g.setColor(rgba(0, 0, 0, 150)); g.fillRect(0, 0, w, h);
            Gfx.centerGlowText(g, banner, w / 2, (int) (h * 0.47),
                    Gfx.font(fs(46), true), Color.WHITE, new Color(255, 60, 90));
        }
    }

    private void drawBoxer(double x, double z, boolean player) {
        Color skin = player ? rgb(236, 190, 155) : rgb(196, 144, 112);
        Color trunks = player ? rgb(38, 92, 205) : rgb(190, 45, 65);
        Color glove = player ? rgb(35, 180, 235) : rgb(230, 45, 62);
        double bounce = Math.sin(t * 5 + (player ? 0 : 1.5)) * 0.04;
        double lean = player ? -dodgeLean * 0.22 : Math.sin(oppWeave * 2) * 0.08;
        double bx = x + lean;
        shadow(x, z, 0.65, 0.42, rgba(0, 0, 0, 100));
        // Legs and stance
        scene.beam(new Vec3(bx - 0.18, 1.45, z), new Vec3(x - 0.34, 0.83, z - 0.18), 0.12, skin);
        scene.beam(new Vec3(bx + 0.18, 1.45, z), new Vec3(x + 0.34, 0.83, z + 0.18), 0.12, skin);
        scene.box(new Vec3(bx, 1.58 + bounce, z), new Vec3(0.34, 0.22, 0.24), trunks);
        // Torso and head
        scene.box(new Vec3(bx, 2.08 + bounce, z), new Vec3(0.38, 0.36, 0.24), skin);
        scene.sphereBillboard(new Vec3(bx, 2.68 + bounce, z + (player ? -0.04 : 0.04)), 0.24, skin);
        scene.box(new Vec3(bx, 2.86 + bounce, z), new Vec3(0.23, 0.065, 0.23),
                player ? rgb(35, 30, 38) : rgb(28, 22, 24));

        double lp = Math.max(0, pPunchL) / 0.30, rp = Math.max(0, pPunchR) / 0.30;
        Vec3 lGlove, rGlove;
        if (player) {
            if (pBlock > 0.5) {
                lGlove = new Vec3(bx - 0.24, 2.58 + bounce, z - 0.36);
                rGlove = new Vec3(bx + 0.24, 2.58 + bounce, z - 0.36);
            } else {
                lGlove = new Vec3(bx - 0.40 + lp * 0.28, 2.36 + lp * 0.10 + bounce, z - 0.45 - lp * 1.15);
                rGlove = new Vec3(bx + 0.40 - rp * 0.28, 2.36 + rp * 0.10 + bounce, z - 0.45 - rp * 1.15);
            }
        } else {
            double tp = oppTelegraph > 0 ? 1 - oppTelegraph / 0.65 : 0;
            double op = oppPunchT > 0 ? Math.sin(oppPunchT / 0.25 * Math.PI) : 0;
            if (oppBlocking) {
                lGlove = new Vec3(bx - 0.25, 2.56 + bounce, z + 0.36);
                rGlove = new Vec3(bx + 0.25, 2.56 + bounce, z + 0.36);
            } else {
                lGlove = new Vec3(bx - 0.38, 2.38 + bounce, z + 0.44 + tp * 0.45 - op * 1.55);
                rGlove = new Vec3(bx + 0.38, 2.38 + bounce, z + 0.44 + tp * 0.25 - op * 0.55);
            }
        }
        Vec3 lShoulder = new Vec3(bx - 0.40, 2.30 + bounce, z);
        Vec3 rShoulder = new Vec3(bx + 0.40, 2.30 + bounce, z);
        scene.beam(lShoulder, lGlove, 0.09, skin);
        scene.beam(rShoulder, rGlove, 0.09, skin);
        scene.sphereBillboard(lGlove, 0.20, glove);
        scene.sphereBillboard(rGlove, 0.20, glove);
    }

    // ==================== INPUT EVENTS ====================
    @Override public void onControllerEvent(int slot, String type, String[] args, GameContext ctx) {
        if (args == null || args.length == 0) return;
        if ("EVENT".equals(type)) {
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
                if (sport == 3) punch(ctx, false, 1.0);
                else if (sport == 1) tennisSwing(ctx, 0.7);
                else if (sport == 2) rollBall(ctx, 0.8);
            } else if ("RESTART".equals(name)) restart(ctx);
        } else if ("MOTION".equals(type)) {
            String m = args[0];
            double power = args.length > 1 ? safeDouble(args[1], 1.0) : 1.0;
            if (sport == 1 && ("SWING".equals(m) || "SHAKE".equals(m) || "TAP".equals(m))) tennisSwing(ctx, power);
            else if (sport == 2 && ("SWING".equals(m) || "THROW".equals(m) || "ROLL".equals(m) || "TAP".equals(m))) rollBall(ctx, power);
            else if (sport == 3) {
                if ("PUNCH_L".equals(m)) punch(ctx, true, power);
                else if ("PUNCH_R".equals(m)) punch(ctx, false, power);
                else if ("DODGE".equals(m)) dodgeLean = args.length > 2 ? (safeDouble(args[2], 0.5) < 0.5 ? -1 : 1) : -dodgeLean;
                else if ("SWING".equals(m) || "SHAKE".equals(m)) punch(ctx, Math.random() < 0.5, power);
                else if ("TAP".equals(m) && args.length > 2) punch(ctx, safeDouble(args[2], 0.5) < 0.5, power);
            }
        } else if ("SLICE".equals(type) && args.length >= 4) {
            double x1 = safeDouble(args[0], 0), y1 = safeDouble(args[1], 0);
            double x2 = safeDouble(args[2], 0), y2 = safeDouble(args[3], 0);
            if (sport == 1 && Math.abs(x2 - x1) > 0.08) tennisSwing(ctx, 0.8);
            else if (sport == 2 && y2 < y1 - 0.12) rollBall(ctx, 1.0);
            else if (sport == 3) punch(ctx, x2 < x1, 0.9);
        }
    }

    private static double safeDouble(String s, double def) {
        try { return Double.parseDouble(s); } catch (Exception e) { return def; }
    }

    @Override public void onKeyDown(int keyCode, GameContext ctx) {
        if (keyCode >= 0 && keyCode < keys.length) keys[keyCode] = true;
        if (keyCode == Keys.VK_1) selectSport(1, ctx);
        else if (keyCode == Keys.VK_2) selectSport(2, ctx);
        else if (keyCode == Keys.VK_3) selectSport(3, ctx);
        else if (keyCode == Keys.VK_ESCAPE) selectSport(0, ctx);
        else if (keyCode == Keys.VK_R) restart(ctx);
        else if (keyCode == Keys.VK_SPACE) {
            if (sport == 0) selectSport(1, ctx);
            else if (sport == 1) tennisSwing(ctx, 0.9);
            else if (sport == 2) rollBall(ctx, 1.0);
            else punch(ctx, true, 1.0);
        } else if (keyCode == Keys.VK_Z) {
            if (sport == 1) tennisSwing(ctx, 0.9);
            else if (sport == 2) rollBall(ctx, 1.0);
            else punch(ctx, true, 1.0);
        } else if (keyCode == Keys.VK_X) {
            if (sport == 1) tennisSwing(ctx, 0.8);
            else if (sport == 2) rollBall(ctx, 0.9);
            else punch(ctx, false, 1.0);
        } else if (keyCode == Keys.VK_A && sport == 3) punch(ctx, true, 0.9);
        else if (keyCode == Keys.VK_D && sport == 3) punch(ctx, false, 0.9);
    }

    @Override public void onKeyUp(int keyCode, GameContext ctx) {
        if (keyCode >= 0 && keyCode < keys.length) keys[keyCode] = false;
    }

    @Override public void onPointer(int type, float x, float y, GameContext ctx) {
        lastPointerX = x; lastPointerY = y;
        if (type != 0) return; // press
        if (sport == 0) {
            for (int i = 0; i < 3; i++) {
                double[] r = cardRects[i];
                if (x >= r[0] && x <= r[0] + r[2] && y >= r[1] && y <= r[1] + r[3]) {
                    selectSport(i + 1, ctx);
                    return;
                }
            }
            return;
        }
        double nx = x / Math.max(1, w) * 2 - 1;
        if (sport == 1) tennisSwing(ctx, 0.9);
        else if (sport == 2) rollBall(ctx, 1.0);
        else punch(ctx, nx < 0, 0.9);
    }

    @Override public void dispose() {}
}
