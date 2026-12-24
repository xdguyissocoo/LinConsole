package com.linconsole.desktop;

import com.linconsole.core.ControllerInput;
import com.linconsole.core.GameContext;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

/** Services passed to every game by the console shell; bridges LAN remotes to core ControllerInput. */
public final class ConsoleContext implements GameContext {
    public final ConsoleServer server;
    public final Sound sound;
    public final ControllerState[] controllers;
    public final ControllerInput[] inputs;
    public int width, height;
    private final Runnable homeAction;
    private final File prefsFile;

    public ConsoleContext(ConsoleServer server, Sound sound, int width, int height,
                          Runnable homeAction, File prefsFile) {
        this.server = server;
        this.sound = sound;
        this.controllers = server.states;
        this.inputs = new ControllerInput[server.states.length];
        for (int i = 0; i < inputs.length; i++) inputs[i] = new ControllerInput(i);
        this.width = width;
        this.height = height;
        this.homeAction = homeAction;
        this.prefsFile = prefsFile;
    }

    /** Copy the latest remote states and queued motions/slices/events into the shared core inputs. */
    public void syncControllers() {
        for (int i = 0; i < inputs.length; i++) {
            ControllerState c = controllers[i];
            ControllerInput ci = inputs[i];
            ci.connected = c.connected;
            if (!c.connected) {
                if (ci.hasPending()) ci.clear();
                continue;
            }
            ci.updateState(c.tiltX, c.tiltY, c.yaw, c.ax, c.ay, c.az,
                    c.gx, c.gy, c.gz, c.stickX, c.stickY, c.buttons,
                    c.pointerX, c.pointerY, c.roll, c.pitch);
            ControllerState.SliceEvent sl;
            while ((sl = c.pollSlice()) != null) ci.addSlice(sl.x1, sl.y1, sl.x2, sl.y2);
            ControllerState.MotionEvent m;
            while ((m = c.pollMotion()) != null) ci.addMotion(m.type, m.power, m.x, m.y);
            String[] ev;
            while ((ev = c.pollEvent()) != null) ci.addEvent(ev);
        }
    }

    public void resize(int w, int h) { this.width = w; this.height = h; }
    @Override public int width() { return width; }
    @Override public int height() { return height; }
    @Override public ControllerInput[] controllers() { return inputs; }
    @Override public ControllerInput primary() {
        for (ControllerInput s : inputs) if (s.connected) return s;
        return null;
    }
    @Override public void goHome() { homeAction.run(); }
    public void buzz(int slot, int ms) { server.buzz(slot, ms); }
    @Override public void buzzAll(int ms) { server.broadcast(Protocol.S_BUZZ, String.valueOf(ms), "0"); }
    @Override public void hud(String l1, String l2, String l3) { server.sendHud(l1, l2, l3); }

    @Override public void sound(String name) {
        if ("splat".equals(name)) sound.splat();
        else if ("bomb".equals(name)) sound.bomb();
        else if ("score".equals(name)) sound.score();
        else if ("hit".equals(name)) sound.hit();
        else if ("swing".equals(name)) sound.swing();
        else if ("boost".equals(name)) sound.boost();
        else if ("bump".equals(name)) sound.bump();
        else if ("slice".equals(name)) sound.slice();
        else if ("go".equals(name)) sound.countdown(true);
        else if ("countdown".equals(name)) sound.countdown(false);
        else if ("menu".equals(name)) sound.menu();
        else if ("connect".equals(name)) sound.connect();
    }

    @Override public int getBest(String key, int def) {
        try {
            Properties p = new Properties();
            if (prefsFile.exists()) {
                FileInputStream in = new FileInputStream(prefsFile);
                p.load(in);
                in.close();
            }
            return Integer.parseInt(p.getProperty(key, String.valueOf(def)));
        } catch (Exception e) { return def; }
    }

    @Override public void setBest(String key, int value) {
        try {
            Properties p = new Properties();
            if (prefsFile.exists()) {
                FileInputStream in = new FileInputStream(prefsFile);
                p.load(in);
                in.close();
            }
            p.setProperty(key, String.valueOf(value));
            FileOutputStream out = new FileOutputStream(prefsFile);
            p.store(out, "LinConsole scores");
            out.close();
        } catch (Exception ignored) {}
    }
}
