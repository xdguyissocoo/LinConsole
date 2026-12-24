package com.linconsole.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

import com.linconsole.core.ControllerInput;
import com.linconsole.core.GameContext;

/** Game services for phone-only local play. */
public final class MobileContext implements GameContext {
    private final Context app;
    private final SharedPreferences prefs;
    private final Vibrator vibrator;
    private final ControllerInput[] inputs = { new ControllerInput(0) };
    private final Runnable homeAction;
    private int w = 1280, h = 720;
    private boolean soundEnabled = true, vibrationEnabled = true;
    private String hud1 = "", hud2 = "", hud3 = "";

    public MobileContext(Context ctx, Runnable homeAction) {
        this.app = ctx.getApplicationContext();
        this.prefs = app.getSharedPreferences("linconsole_mobile", Context.MODE_PRIVATE);
        this.vibrator = (Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE);
        this.homeAction = homeAction;
    }

    public void resize(int width, int height) { this.w = width; this.h = height; }
    public ControllerInput input() { return inputs[0]; }
    public void setSoundEnabled(boolean v) { soundEnabled = v; }
    public boolean isSoundEnabled() { return soundEnabled; }
    public void setVibrationEnabled(boolean v) { vibrationEnabled = v; }
    public boolean isVibrationEnabled() { return vibrationEnabled; }
    public String hudLine() {
        StringBuilder sb = new StringBuilder();
        appendHud(sb, hud1);
        appendHud(sb, hud2);
        appendHud(sb, hud3);
        return sb.toString();
    }

    private static void appendHud(StringBuilder sb, String line) {
        if (line == null || line.isEmpty()) return;
        if (sb.length() > 0) sb.append("  •  ");
        sb.append(line);
    }

    @Override public int width() { return w; }
    @Override public int height() { return h; }
    @Override public ControllerInput[] controllers() { return inputs; }
    @Override public ControllerInput primary() { return inputs[0]; }
    @Override public void goHome() { homeAction.run(); }
    @Override public void hud(String l1, String l2, String l3) {
        hud1 = l1 == null ? "" : l1;
        hud2 = l2 == null ? "" : l2;
        hud3 = l3 == null ? "" : l3;
    }

    @Override public void buzz(int slot, int ms) { vibrate(ms); }
    @Override public void buzzAll(int ms) { vibrate(ms); }

    private void vibrate(int ms) {
        if (!vibrationEnabled || vibrator == null || ms <= 0) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(ms);
            }
        } catch (Exception ignored) {}
    }

    @Override public int getBest(String key, int def) {
        return prefs.getInt(key, def);
    }
    @Override public void setBest(String key, int val) {
        prefs.edit().putInt(key, val).apply();
    }

    @Override public void sound(String name) {
        if (!soundEnabled) return;
        double f1 = 440, f2 = 660; int ms = 110; double vol = 0.28; String shape = "sine";
        if ("bomb".equals(name)) { f1 = 160; f2 = 35; ms = 400; vol = 0.5; shape = "noise"; }
        else if ("score".equals(name)) { f1 = 660; f2 = 990; ms = 130; }
        else if ("hit".equals(name)) { f1 = 260; f2 = 70; ms = 140; shape = "noise"; }
        else if ("swing".equals(name) || "slice".equals(name)) { f1 = 900; f2 = 260; ms = 100; shape = "noise"; }
        else if ("bump".equals(name)) { f1 = 180; f2 = 60; ms = 170; shape = "square"; }
        else if ("go".equals(name)) { f1 = 880; f2 = 1320; ms = 250; }
        else if ("countdown".equals(name)) { f1 = f2 = 440; ms = 130; }
        else if ("menu".equals(name)) { f1 = 520; f2 = 780; ms = 70; vol = 0.2; }
        else if ("connect".equals(name)) { f1 = 440; f2 = 880; ms = 180; }
        tone(f1, f2, ms, vol, shape);
    }

    private void tone(double f1, double f2, int ms, double vol, String shape) {
        try {
            final int sr = 22050;
            int n = (int) (sr * ms / 1000.0);
            byte[] buf = new byte[n];
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / Math.max(1, n);
                double f = f1 + (f2 - f1) * t;
                phase += 2.0 * Math.PI * f / sr;
                double env = Math.sin(Math.PI * Math.min(1.0, t * 1.03));
                double s;
                if ("noise".equals(shape)) s = (Math.random() * 2 - 1) * env;
                else if ("square".equals(shape)) s = (Math.sin(phase) >= 0 ? 1 : -1) * env;
                else if ("saw".equals(shape)) s = ((phase / Math.PI) % 2 - 1) * env;
                else s = Math.sin(phase) * env;
                buf[i] = (byte) (Math.max(-1, Math.min(1, s * vol)) * 120);
            }
            AudioTrack track = new AudioTrack(
                    android.media.AudioManager.STREAM_MUSIC, sr,
                    AudioFormat.ENCODING_PCM_8BIT, AudioFormat.CHANNEL_OUT_MONO,
                    buf.length, AudioTrack.MODE_STATIC);
            track.write(buf, 0, buf.length);
            track.play();
            track.release();
        } catch (Exception ignored) {}
    }
}
