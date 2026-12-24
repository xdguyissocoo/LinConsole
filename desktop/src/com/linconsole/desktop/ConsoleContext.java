package com.linconsole.desktop;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Properties;

/** Services passed to every game by the console shell. */
public final class ConsoleContext {
    public final ConsoleServer server;
    public final Sound sound;
    public final ControllerState[] controllers;
    public final int width, height;
    private final Runnable homeAction;
    private final File prefsFile;

    public ConsoleContext(ConsoleServer server, Sound sound, int width, int height,
                          Runnable homeAction, File prefsFile) {
        this.server = server;
        this.sound = sound;
        this.controllers = server.states;
        this.width = width;
        this.height = height;
        this.homeAction = homeAction;
        this.prefsFile = prefsFile;
    }

    public void goHome() { homeAction.run(); }
    public void buzz(int slot, int ms) { server.buzz(slot, ms); }
    public void buzzAll(int ms) { server.broadcast(Protocol.S_BUZZ, String.valueOf(ms), "0"); }
    public void hud(String l1, String l2, String l3) { server.sendHud(l1, l2, l3); }

    public ControllerState primary() {
        for (ControllerState s : controllers) if (s.connected) return s;
        return null;
    }

    public int getBest(String key, int def) {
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

    public void setBest(String key, int value) {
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
