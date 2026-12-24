package com.linconsole.desktop;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.util.concurrent.atomic.AtomicBoolean;

/** Tiny synthesized sound effects (no external assets required). */
public final class Sound {
    private final AtomicBoolean enabled = new AtomicBoolean(true);
    private final AudioFormat fmt = new AudioFormat(22050f, 8, 1, true, false);

    public boolean isEnabled() { return enabled.get(); }
    public void setEnabled(boolean v) { enabled.set(v); }
    public void toggle() { enabled.set(!enabled.get()); }

    public void tone(double freqStart, double freqEnd, int ms, double volume, String shape) {
        if (!enabled.get() || ms <= 0) return;
        try {
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
            if (!AudioSystem.isLineSupported(info)) return;
            SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(fmt);
            line.start();
            int n = (int) (22050.0 * ms / 1000.0);
            byte[] buf = new byte[n];
            double phase = 0;
            for (int i = 0; i < n; i++) {
                double t = (double) i / Math.max(1, n);
                double f = freqStart + (freqEnd - freqStart) * t;
                phase += 2.0 * Math.PI * f / 22050.0;
                double env = Math.sin(Math.PI * Math.min(1.0, t * 1.03));
                double s;
                if ("noise".equals(shape)) {
                    s = (Math.random() * 2 - 1) * env;
                } else if ("square".equals(shape)) {
                    s = (Math.sin(phase) >= 0 ? 1 : -1) * env;
                } else {
                    s = Math.sin(phase) * env;
                }
                buf[i] = (byte) (Math.max(-1, Math.min(1, s * volume)) * 120);
            }
            line.write(buf, 0, buf.length);
            line.drain();
            line.stop();
            line.close();
        } catch (Exception ignored) {
            // Audio device optional
        }
    }

    public void slice() { tone(1100, 380, 90, 0.35, "noise"); }
    public void splat() { tone(420, 130, 130, 0.35, "sine"); }
    public void bomb() { tone(160, 35, 420, 0.55, "noise"); }
    public void score() { tone(660, 990, 130, 0.3, "sine"); }
    public void hit() { tone(260, 70, 140, 0.45, "noise"); }
    public void swing() { tone(700, 220, 110, 0.25, "noise"); }
    public void boost() { tone(200, 880, 320, 0.3, "saw"); }
    public void bump() { tone(180, 60, 180, 0.4, "square"); }
    public void countdown(boolean go) {
        if (go) tone(880, 1320, 280, 0.4, "sine");
        else tone(440, 440, 140, 0.3, "sine");
    }
    public void menu() { tone(520, 780, 70, 0.22, "sine"); }
    public void connect() { tone(440, 880, 180, 0.28, "sine"); }
}
