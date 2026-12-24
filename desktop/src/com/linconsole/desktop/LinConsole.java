package com.linconsole.desktop;

import com.linconsole.desktop.games.FruitNinjaGame;
import com.linconsole.desktop.games.KartRacerGame;
import com.linconsole.desktop.games.SportsGame;

import javax.swing.JFrame;
import java.awt.Canvas;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.DisplayMode;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferStrategy;
import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/** LinConsole - a living-room game console for your Linux desktop with phone motion controllers. */
public final class LinConsole {
    private static final String VERSION = "1.0.0";

    private final JFrame frame;
    private final Canvas canvas;
    private final ConsoleServer server;
    private final Sound sound = new Sound();
    private final List<Game> games = new ArrayList<Game>();
    private final List<String> logs = new ArrayList<String>();
    private final String pcName;
    private final File prefsFile = new File(System.getProperty("user.home"), ".linconsole.properties");

    private Game activeGame;
    private int selected = 0;
    private double bootT, t, flash;
    private boolean booting = true, fullscreen = true;
    private String status = "Ready";
    private String lanIp = "127.0.0.1";
    private int w = 1280, h = 720;
    private ConsoleContext ctx;

    public static void main(String[] args) {
        String name = "LINCONSOLE-PC";
        for (int i = 0; i < args.length - 1; i++) {
            if ("--name".equals(args[i])) name = args[i + 1];
        }
        new LinConsole(name).run();
    }

    public LinConsole(String pcName) {
        this.pcName = pcName;
        this.lanIp = detectLanIp();
        this.server = new ConsoleServer(pcName, ConsoleServer.newPin(), new ConsoleServer.Listener() {
            @Override public void onControllerConnected(int slot, ControllerState state) {
                sound.connect();
                flash = 0.7;
                log("Remote connected: " + state.name + " (P" + (slot + 1) + ")");
                if (activeGame != null) {
                    server.announceGame(activeGame.id(), activeGame.title());
                    ctx.hud(activeGame.title(), activeGame.controlHint(), "P" + (slot + 1) + " " + state.name + " connected");
                }
            }
            @Override public void onControllerDisconnected(int slot) {
                log("Remote P" + (slot + 1) + " disconnected");
            }
            @Override public void onConsoleMessage(int slot, String type, String[] args) {
                handlePhoneEvent(args);
            }
            @Override public void onLog(String message) { log(message); }
        });
        games.add(new FruitNinjaGame());
        games.add(new SportsGame());
        games.add(new KartRacerGame());

        frame = new JFrame("LinConsole " + VERSION);
        canvas = new Canvas();
        canvas.setPreferredSize(new Dimension(1280, 720));
        canvas.setBackground(Color.BLACK);
        canvas.setFocusable(true);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setUndecorated(true);
        frame.setResizable(false);
        frame.add(canvas);
        frame.pack();
        centerWindow();
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { server.stop(); }
        });
        canvas.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_F11) { toggleFullscreen(); return; }
                if (e.getKeyCode() == KeyEvent.VK_M) { sound.toggle(); log("Sound " + (sound.isEnabled() ? "ON" : "OFF")); return; }
                if (e.getKeyCode() == KeyEvent.VK_R && activeGame == null) { server.setPin(ConsoleServer.newPin()); log("New PIN " + server.getPin()); }
                if (e.getKeyCode() == KeyEvent.VK_Q && e.isControlDown()) { server.stop(); System.exit(0); }
                if (e.getKeyCode() == KeyEvent.VK_ESCAPE) {
                    if (booting) booting = false;
                    else if (activeGame != null) goHome();
                    else { server.stop(); System.exit(0); }
                    return;
                }
                if (booting) { booting = false; return; }
                if (activeGame == null) {
                    if (e.getKeyCode() == KeyEvent.VK_LEFT) selected = (selected + games.size() - 1) % games.size();
                    else if (e.getKeyCode() == KeyEvent.VK_RIGHT) selected = (selected + 1) % games.size();
                    else if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE) launch(selected);
                    else if (e.getKeyCode() >= KeyEvent.VK_1 && e.getKeyCode() <= KeyEvent.VK_9) {
                        int idx = e.getKeyCode() - KeyEvent.VK_1;
                        if (idx < games.size()) launch(idx);
                    }
                } else activeGame.onKeyDown(e.getKeyCode(), ctx);
                sound.menu();
            }
            @Override public void keyReleased(KeyEvent e) {
                if (!booting && activeGame != null) activeGame.onKeyUp(e.getKeyCode(), ctx);
            }
        });
        canvas.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) {
                canvas.requestFocusInWindow();
                if (booting) { booting = false; return; }
                if (activeGame == null) {
                    int[] rect = cardRect(selected);
                    if (e.getX() >= rect[0] && e.getX() <= rect[0] + rect[2]
                            && e.getY() >= rect[1] && e.getY() <= rect[1] + rect[3]) {
                        launch(selected);
                    } else {
                        for (int i = 0; i < games.size(); i++) {
                            int[] r = cardRect(i);
                            if (e.getX() >= r[0] && e.getX() <= r[0] + r[2]
                                    && e.getY() >= r[1] && e.getY() <= r[1] + r[3]) {
                                selected = i; launch(i); break;
                            }
                        }
                    }
                } else activeGame.onMousePressed(e.getX(), e.getY(), ctx);
            }
            @Override public void mouseReleased(MouseEvent e) {
                if (!booting && activeGame != null) activeGame.onMouseReleased(e.getX(), e.getY(), ctx);
            }
        });
        canvas.addMouseMotionListener(new MouseAdapter() {
            @Override public void mouseDragged(MouseEvent e) {
                if (!booting && activeGame != null) activeGame.onMouseDragged(e.getX(), e.getY(), ctx);
            }
        });
    }

    private void run() {
        try { enterFullscreen(); } catch (Exception e) { fullscreen = false; }
        frame.setVisible(true);
        canvas.requestFocusInWindow();
        server.start();
        ctx = new ConsoleContext(server, sound, w, h, this::goHome, prefsFile);

        long last = System.nanoTime();
        while (frame.isShowing()) {
            long now = System.nanoTime();
            double dt = Math.min(0.05, (now - last) / 1e9);
            last = now;
            t += dt;
            if (bootT > 0) bootT += dt;
            if (flash > 0) flash -= dt;
            update(dt);
            render();
            try { Thread.sleep(2); } catch (InterruptedException ignored) {}
        }
        server.stop();
    }

    private void enterFullscreen() {
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        GraphicsDevice gd = ge.getDefaultScreenDevice();
        if (gd.isFullScreenSupported()) {
            DisplayMode best = null;
            for (DisplayMode dm : gd.getDisplayModes()) {
                if (dm.getWidth() >= 1024 && dm.getHeight() >= 600
                        && (best == null || dm.getWidth() * dm.getHeight() > best.getWidth() * best.getHeight())) best = dm;
            }
            gd.setFullScreenWindow(frame);
            if (best != null) gd.setDisplayMode(best);
            fullscreen = true;
            log("Full-screen console enabled (" + best + ")");
        } else {
            fullscreen = false;
        }
        Dimension d = canvas.getSize();
        w = Math.max(640, d.width); h = Math.max(360, d.height);
        if (ctx != null) ctx = new ConsoleContext(server, sound, w, h, this::goHome, prefsFile);
    }

    private void toggleFullscreen() {
        GraphicsDevice gd = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        try {
            if (fullscreen) {
                gd.setFullScreenWindow(null);
                frame.setUndecorated(false);
                frame.setBounds(80, 60, 1280, 720);
                fullscreen = false;
            } else {
                frame.dispose();
                frame.setUndecorated(true);
                enterFullscreen();
            }
        } catch (Exception e) { log("Display toggle failed: " + e.getMessage()); }
        canvas.requestFocusInWindow();
    }

    private void centerWindow() {
        Dimension s = java.awt.Toolkit.getDefaultToolkit().getScreenSize();
        frame.setLocation((s.width - frame.getWidth()) / 2, (s.height - frame.getHeight()) / 2);
    }

    private void launch(int index) {
        if (index < 0 || index >= games.size()) return;
        activeGame = games.get(index);
        activeGame.init(ctx);
        server.setActiveGame(activeGame.id());
        server.announceGame(activeGame.id(), activeGame.title());
        status = "Playing " + activeGame.title();
        log("Launched " + activeGame.title());
        sound.menu();
    }

    private void goHome() {
        if (activeGame != null) {
            activeGame.dispose();
            activeGame = null;
            server.setActiveGame("home");
            server.announceGame("home", "LinConsole Home");
            status = "Ready";
            sound.menu();
        }
    }

    private void handlePhoneEvent(String[] args) {
        if (args.length == 0) return;
        String cmd = args[0];
        if ("LAUNCH".equals(cmd) && args.length > 1) {
            String id = args[1];
            for (int i = 0; i < games.size(); i++) {
                if (games.get(i).id().equals(id)) { selected = i; launch(i); return; }
            }
        } else if ("HOME".equals(cmd)) {
            if (activeGame == null || activeGame.id().equals("fruit") || activeGame.id().equals("kart")) goHome();
            else {
                // Sports has sub-menu; HOME exits to console
                goHome();
            }
        } else if ("SELECT_L".equals(cmd) || "LEFT".equals(cmd)) {
            if (activeGame == null) selected = (selected + games.size() - 1) % games.size();
        } else if ("SELECT_R".equals(cmd) || "RIGHT".equals(cmd)) {
            if (activeGame == null) selected = (selected + 1) % games.size();
        } else if ("RESTART".equals(cmd)) {
            if (activeGame != null) activeGame.init(ctx);
        } else if ("1".equals(cmd)) {
            if (activeGame == null) launch(0); else games.get(1).init(ctx);
        } else if ("2".equals(cmd)) {
            if (activeGame == null) launch(1);
        } else if ("3".equals(cmd)) {
            if (activeGame == null) launch(2);
        }
    }

    private void update(double dt) {
        ctx = new ConsoleContext(server, sound, w, h, this::goHome, prefsFile);
        // Phone events for home navigation
        if (activeGame == null) {
            for (ControllerState c : server.states) {
                if (!c.connected) continue;
                if (c.justPressed(Protocol.BTN_LEFT)) selected = (selected + games.size() - 1) % games.size();
                if (c.justPressed(Protocol.BTN_RIGHT)) selected = (selected + 1) % games.size();
                if (c.justPressed(Protocol.BTN_A)) launch(selected);
                if (c.justPressed(Protocol.BTN_HOME)) { server.setPin(ConsoleServer.newPin()); log("New PIN " + server.getPin()); }
                String[] ev;
                while ((ev = c.pollEvent()) != null) {
                    if ("A".equals(ev[0]) || "OK".equals(ev[0])) launch(selected);
                    else if ("LEFT".equals(ev[0])) selected = (selected + games.size() - 1) % games.size();
                    else if ("RIGHT".equals(ev[0])) selected = (selected + 1) % games.size();
                }
                ControllerState.MotionEvent m;
                while ((m = c.pollMotion()) != null) { /* ignore while in menu */ }
                ControllerState.SliceEvent s;
                while ((s = c.pollSlice()) != null) { /* ignore while in menu */ }
            }
            server.sendHud("LinConsole Home", "PIN " + server.getPin() + "  |  " + server.connectedCount() + " remote(s)",
                    "Choose a game: Fruit Slice / LinSports / Turbo Kart");
        } else {
            // Dispatch discrete phone messages before physics so all games see them once.
            for (ControllerState c : server.states) {
                if (!c.connected) continue;
                if (c.justPressed(Protocol.BTN_HOME)) { goHome(); return; }
                String[] ev;
                while ((ev = c.pollEvent()) != null) {
                    if ("HOME".equals(ev[0])) { goHome(); return; }
                    activeGame.onControllerEvent(c.slot, "EVENT", ev, ctx);
                }
                ControllerState.MotionEvent m;
                while ((m = c.pollMotion()) != null) activeGame.onControllerEvent(c.slot, "MOTION",
                        new String[]{m.type, String.valueOf(m.power), String.valueOf(m.x), String.valueOf(m.y)}, ctx);
                ControllerState.SliceEvent sl;
                while ((sl = c.pollSlice()) != null) activeGame.onControllerEvent(c.slot, "SLICE",
                        new String[]{String.valueOf(sl.x1), String.valueOf(sl.y1), String.valueOf(sl.x2), String.valueOf(sl.y2)}, ctx);
            }
            if (activeGame != null) activeGame.update(dt, ctx);
        }
    }

    private void render() {
        BufferStrategy bs = canvas.getBufferStrategy();
        if (bs == null) { canvas.createBufferStrategy(2); return; }
        Graphics2D g = (Graphics2D) bs.getDrawGraphics();
        RenderUtils.aa(g);
        if (w != canvas.getWidth() || h != canvas.getHeight()) {
            w = canvas.getWidth(); h = canvas.getHeight();
            ctx = new ConsoleContext(server, sound, w, h, this::goHome, prefsFile);
        }
        if (booting) renderBoot(g);
        else if (activeGame != null) activeGame.render(g, w, h, ctx);
        else renderHome(g);
        if (flash > 0) {
            g.setColor(RenderUtils.fade(new Color(80, 230, 255), flash * 0.25));
            g.fillRect(0, 0, w, h);
        }
        g.dispose();
        bs.show();
    }

    private void renderBoot(Graphics2D g) {
        RenderUtils.starfield(g, w, h, (long) (t * 1000), 90);
        double s = Math.min(w, h) / 720.0;
        double a = Math.min(1, bootT / 1.2);
        RenderUtils.centerGlowText(g, "LinConsole", w / 2, (int) (h * 0.46),
                RenderUtils.font((int) (88 * s), true),
                RenderUtils.fade(Color.WHITE, a), RenderUtils.fade(new Color(60, 210, 255), a));
        RenderUtils.centerText(g, "VERSION " + VERSION + "  •  PHONE MOTION CONSOLE", w / 2, (int) (h * 0.54),
                RenderUtils.font((int) (20 * s), false), RenderUtils.fade(new Color(160, 215, 255), a));
        RenderUtils.centerText(g, "Starting LAN controller server...", w / 2, (int) (h * 0.64),
                RenderUtils.font((int) (16 * s), false), new Color(130, 160, 190));
        if (bootT > 2.4) booting = false;
    }

    private int[] cardRect(int i) {
        double s = Math.min(w, h) / 720.0;
        double cw = 300 * s, gap = 26 * s;
        double total = cw * games.size() + gap * (games.size() - 1);
        double x0 = (w - total) / 2;
        double y = h * 0.30;
        return new int[]{(int) (x0 + i * (cw + gap)), (int) y, (int) cw, (int) (310 * s)};
    }

    private void renderHome(Graphics2D g) {
        double s = Math.min(w, h) / 720.0;
        RenderUtils.starfield(g, w, h, (long) (t * 1000), 85);
        // Animated horizon grid
        g.setColor(new Color(40, 180, 255, 35));
        for (int i = 0; i < 14; i++) {
            double gy = h * 0.72 + i * i * 2.4 * s + (t * 30 * s) % (22 * s);
            if (gy < h) g.drawLine(0, (int) gy, w, (int) gy);
        }
        for (int i = -10; i <= 10; i++) {
            g.drawLine((int) (w / 2 + i * 30 * s), (int) (h * 0.72),
                    (int) (w / 2 + i * 220 * s), h);
        }

        // Header
        RenderUtils.centerGlowText(g, "LinConsole", w / 2, (int) (66 * s),
                RenderUtils.font((int) (54 * s), true), Color.WHITE, new Color(45, 200, 255));
        g.setFont(RenderUtils.font((int) (15 * s), false));
        g.setColor(new Color(150, 190, 230));
        String clock = new SimpleDateFormat("HH:mm").format(new Date());
        RenderUtils.centerText(g, "HOME  •  " + clock + "  •  " + lanIp + ":" + Protocol.TCP_PORT
                + "  •  " + server.connectedCount() + "/" + Protocol.MAX_SLOTS + " REMOTES  •  "
                + (sound.isEnabled() ? "SOUND ON" : "MUTED"),
                w / 2, (int) (96 * s), RenderUtils.font((int) (15 * s), false), new Color(150, 190, 230));

        // Game cards
        Color[] accents = {new Color(255, 92, 130), new Color(60, 220, 130), new Color(255, 195, 45)};
        for (int i = 0; i < games.size(); i++) {
            int[] r = cardRect(i);
            boolean sel = (i == selected);
            double pulse = sel ? 0.5 + 0.5 * Math.sin(t * 4) : 0;
            RenderUtils.roundRectBorder(g, r[0], r[1], r[2], r[3], 20 * s,
                    new Color(15, 24, 42, 225),
                    sel ? new Color(accents[i].getRed(), accents[i].getGreen(), accents[i].getBlue(),
                            (int) (150 + pulse * 105)) : new Color(70, 90, 120, 140),
                    sel ? (float) (3.5 * s) : (float) (1.5 * s));
            drawCardArt(g, i, r[0] + r[2] / 2.0, r[1] + 95 * s, accents[i], s);
            RenderUtils.centerText(g, games.get(i).title(), r[0] + r[2] / 2, (int) (r[1] + 210 * s),
                    RenderUtils.font((int) (27 * s), true), Color.WHITE);
            RenderUtils.centerText(g, games.get(i).subtitle(), r[0] + r[2] / 2, (int) (r[1] + 240 * s),
                    RenderUtils.font((int) (14 * s), false), new Color(180, 205, 230));
            RenderUtils.roundRect(g, r[0] + r[2] / 2 - 54 * s, r[1] + 262 * s, 108 * s, 32 * s, 10 * s,
                    sel ? accents[i] : new Color(45, 60, 85));
            RenderUtils.centerText(g, sel ? "PLAY  (A)" : "SELECT", r[0] + r[2] / 2, (int) (r[1] + 284 * s),
                    RenderUtils.font((int) (14 * s), true), sel ? Color.BLACK : new Color(200, 215, 235));
        }

        // Pairing panel
        double pw = 330 * s, ph = 210 * s;
        double px = w - pw - 26 * s, py = h * 0.30;
        RenderUtils.roundRectBorder(g, px, py, pw, ph, 18 * s, new Color(10, 18, 34, 230),
                new Color(60, 200, 255, 180), 2f);
        g.setFont(RenderUtils.font((int) (15 * s), true));
        g.setColor(new Color(100, 220, 255));
        g.drawString("PAIR PHONE CONTROLLER", (int) (px + 18 * s), (int) (py + 30 * s));
        g.setFont(RenderUtils.font((int) (46 * s), true));
        g.setColor(Color.WHITE);
        g.drawString(server.getPin(), (int) (px + 20 * s), (int) (py + 92 * s));
        g.setFont(RenderUtils.font((int) (13 * s), false));
        g.setColor(new Color(165, 195, 225));
        g.drawString("1. Same Wi-Fi / LAN as this PC", (int) (px + 18 * s), (int) (py + 122 * s));
        g.drawString("2. Open LinConsole Remote on phone", (int) (px + 18 * s), (int) (py + 142 * s));
        g.drawString("3. Tap this console + enter PIN above", (int) (px + 18 * s), (int) (py + 162 * s));
        g.setColor(new Color(90, 230, 160));
        g.drawString("UDP " + Protocol.UDP_PORT + "  •  TCP " + server.getTcpPort(), (int) (px + 18 * s), (int) (py + 190 * s));

        // Controller slots
        double sy = py + ph + 14 * s;
        RenderUtils.roundRectBorder(g, px, sy, pw, 164 * s, 18 * s, new Color(10, 18, 34, 220),
                new Color(70, 90, 120, 150), 1.5f);
        for (int i = 0; i < Protocol.MAX_SLOTS; i++) {
            ControllerState c = server.states[i];
            double ry = sy + (12 + i * 38) * s;
            g.setColor(c.connected ? new Color(60, 220, 140) : new Color(70, 90, 115));
            g.fillOval((int) (px + 16 * s), (int) ry, (int) (12 * s), (int) (12 * s));
            g.setFont(RenderUtils.font((int) (14 * s), true));
            g.setColor(c.connected ? Color.WHITE : new Color(120, 145, 175));
            String line = "P" + (i + 1) + "  " + (c.connected ? c.name : "Waiting for remote...");
            if (c.connected) line += "  " + c.latencyMs + "ms";
            g.drawString(line, (int) (px + 38 * s), (int) (ry + 11 * s));
        }

        // Bottom status bar
        double by = h - 54 * s;
        RenderUtils.roundRect(g, 0, by, w, 54 * s, 0, new Color(8, 13, 26, 220));
        g.setColor(new Color(90, 210, 255));
        g.setFont(RenderUtils.font((int) (14 * s), false));
        g.drawString("STATUS: " + status + "   |   PIN: " + server.getPin(), (int) (24 * s), (int) (by + 22 * s));
        g.setColor(new Color(140, 165, 195));
        String hint = "← → SELECT   ENTER/A PLAY   F11 FULLSCREEN   M MUTE   R NEW PIN   CTRL+Q EXIT";
        g.drawString(hint, (int) (24 * s), (int) (by + 42 * s));
        String logLine = logs.isEmpty() ? "" : logs.get(logs.size() - 1);
        g.setColor(new Color(100, 190, 160));
        int lw = (int) g.getFontMetrics().stringWidth(logLine);
        g.drawString(logLine, (int) (w - lw - 24 * s), (int) (by + 42 * s));
    }

    private void drawCardArt(Graphics2D g, int idx, double cx, double cy, Color accent, double s) {
            Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(cx, cy);
        if (idx == 0) {
            Color[] fc = {new Color(38, 184, 78), new Color(255, 148, 28), new Color(226, 45, 58), new Color(124, 196, 52)};
            double[] xs = {-58, -18, 24, 62}, ys = {12, -18, 10, -22};
            for (int i = 0; i < 4; i++) {
                g2.setColor(fc[i]);
                g2.fillOval((int) (xs[i] * s - 24 * s), (int) (ys[i] * s - 24 * s), (int) (48 * s), (int) (48 * s));
                g2.setColor(new Color(50, 110, 40));
                g2.fillRect((int) (xs[i] * s - 2 * s), (int) (ys[i] * s - 30 * s), (int) (4 * s), (int) (8 * s));
            }
            g2.setStroke(new java.awt.BasicStroke((float) (5 * s)));
            g2.setColor(Color.WHITE);
            g2.drawLine((int) (-92 * s), (int) (44 * s), (int) (92 * s), (int) (-48 * s));
        } else if (idx == 1) {
            g2.setColor(new Color(40, 130, 200));
            g2.fillOval((int) (-90 * s), (int) (-40 * s), (int) (180 * s), (int) (100 * s));
            g2.setColor(Color.WHITE);
            g2.setStroke(new java.awt.BasicStroke((float) (3 * s)));
            g2.drawOval((int) (-90 * s), (int) (-40 * s), (int) (180 * s), (int) (100 * s));
            g2.drawLine(0, (int) (-40 * s), 0, (int) (60 * s));
            g2.setColor(new Color(230, 245, 40));
            g2.fillOval((int) (20 * s), (int) (-62 * s), (int) (30 * s), (int) (30 * s));
            g2.setColor(Color.WHITE);
            g2.fillRoundRect((int) (-74 * s), (int) (-4 * s), (int) (16 * s), (int) (44 * s), (int) (6 * s), (int) (6 * s));
            g2.setColor(new Color(225, 45, 55));
            g2.fillRect((int) (-74 * s), (int) (8 * s), (int) (16 * s), (int) (5 * s));
        } else {
            g2.setColor(new Color(60, 65, 75));
            g2.fillPolygon(new int[]{(int) (-115 * s), (int) (115 * s), (int) (45 * s), (int) (-45 * s)},
                    new int[]{(int) (-50 * s), (int) (-50 * s), (int) (60 * s), (int) (60 * s)}, 4);
            g2.setColor(Color.WHITE);
            g2.fillRect((int) (-2 * s), (int) (-48 * s), (int) (4 * s), (int) (100 * s));
            g2.setColor(new Color(235, 45, 60));
            g2.fillRoundRect((int) (-30 * s), (int) (6 * s), (int) (60 * s), (int) (28 * s), (int) (8 * s), (int) (8 * s));
            g2.setColor(new Color(245, 210, 175));
            g2.fillOval((int) (-12 * s), (int) (-24 * s), (int) (24 * s), (int) (24 * s));
            g2.setColor(new Color(255, 195, 45));
            g2.fillOval((int) (-40 * s), (int) (-40 * s), (int) (80 * s), (int) (14 * s));
        }
        g2.dispose();
    }

    private void log(String message) {
        logs.add(new SimpleDateFormat("HH:mm:ss").format(new Date()) + "  " + message);
        while (logs.size() > 30) logs.remove(0);
        System.out.println("[LinConsole] " + message);
    }

    private static String detectLanIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (ni.isLoopback() || !ni.isUp()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress() && !a.isLinkLocalAddress()) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {}
        return "127.0.0.1";
    }
}
