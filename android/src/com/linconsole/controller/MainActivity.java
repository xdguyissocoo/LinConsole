package com.linconsole.controller;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Portrait vertical Wii Remote for 3D LinSports with live 3D motion / IR pointer tracking. */
public final class MainActivity extends Activity implements SensorEventListener {
    private ControllerClient client;
    private RemoteView remote;
    private TextView statusText, hudText, ipText;
    private EditText pinEdit, ipEdit;
    private Button connectBtn, motionBtn, vibBtn, fullBtn;
    private LinearLayout consoleList;
    private SensorManager sensorManager;
    private WifiManager.MulticastLock multicastLock;
    private android.os.Vibrator vibrator;
    private final Handler handler = new Handler();

    private boolean motionEnabled = true, vibEnabled = true, fullscreenEnabled = true;
    private int currentSport = 1;
    private double tiltX, tiltY, yaw, pitch, roll, pointerX, pointerY;
    private double gx, gy, gz;
    private double[] grav = {0, 9.81, 0}, prevAcc = {0, 9.81, 0};
    private boolean calibrated;
    private double yaw0, pitch0;
    private long lastGesture = 0;

    private static final String PREFS = "linconsole_remote";
    private static final String DEVICE_KEY = "device_id";
    private static final String PIN_KEY = "last_pin";
    private static final String IP_KEY = "last_ip";
    private static final String FULL_KEY = "fullscreen";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.rgb(8, 12, 26));
        getWindow().setNavigationBarColor(Color.rgb(8, 12, 26));

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        fullscreenEnabled = prefs.getBoolean(FULL_KEY, true);
        applyFullScreen();
        String deviceId = prefs.getString(DEVICE_KEY, "");
        if (deviceId.isEmpty()) {
            deviceId = "LC-WII-" + Long.toHexString(System.currentTimeMillis() & 0xffffff).toUpperCase();
            prefs.edit().putString(DEVICE_KEY, deviceId).apply();
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(8, 12, 26));
        setContentView(root);
        // Keep the header clear of a display cutout / punch-hole camera in edge-to-edge mode
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = 0;
            if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                top = insets.getDisplayCutout().getSafeInsetTop();
            }
            root.setPadding(0, fullscreenEnabled ? top : 0, 0, 0);
            return insets;
        });

        // Header
        LinearLayout header = row();
        header.setBackgroundColor(Color.rgb(14, 22, 40));
        header.setPadding(14, 10, 14, 8);
        TextView title = new TextView(this);
        title.setText("LinConsole Wii Remote");
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView tag = new TextView(this);
        tag.setText("LINSPORTS 3D");
        tag.setTextColor(Color.rgb(90, 235, 175));
        tag.setTextSize(12);
        tag.setTypeface(null, Typeface.BOLD);
        header.addView(tag);
        root.addView(header);

        statusText = new TextView(this);
        statusText.setBackgroundColor(Color.rgb(18, 30, 52));
        statusText.setTextColor(Color.rgb(140, 230, 255));
        statusText.setTextSize(13);
        statusText.setPadding(14, 8, 14, 8);
        root.addView(statusText);

        ipText = new TextView(this);
        ipText.setTextColor(Color.rgb(120, 150, 185));
        ipText.setTextSize(11);
        ipText.setPadding(14, 3, 14, 3);
        root.addView(ipText);

        consoleList = new LinearLayout(this);
        consoleList.setOrientation(LinearLayout.VERTICAL);
        consoleList.setPadding(10, 2, 10, 2);
        root.addView(consoleList);

        // Connection bar (PIN + Connect, then manual IP)
        LinearLayout conn = row();
        conn.setPadding(12, 4, 12, 4);
        pinEdit = new EditText(this);
        pinEdit.setHint("6-digit PIN from PC");
        pinEdit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        pinEdit.setText(prefs.getString(PIN_KEY, ""));
        pinEdit.setTextColor(Color.WHITE);
        pinEdit.setHintTextColor(Color.rgb(110, 130, 160));
        pinEdit.setBackgroundColor(Color.rgb(24, 36, 58));
        pinEdit.setPadding(10, 8, 10, 8);
        pinEdit.setTextSize(14);
        conn.addView(pinEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        connectBtn = btn("CONNECT", Color.rgb(45, 195, 135));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.leftMargin = 8;
        conn.addView(connectBtn, cLp);
        root.addView(conn);

        LinearLayout ipRow = row();
        ipRow.setPadding(12, 0, 12, 4);
        ipEdit = new EditText(this);
        ipEdit.setHint("PC IP (optional if discovered)");
        ipEdit.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        ipEdit.setText(prefs.getString(IP_KEY, ""));
        ipEdit.setTextColor(Color.WHITE);
        ipEdit.setHintTextColor(Color.rgb(110, 130, 160));
        ipEdit.setBackgroundColor(Color.rgb(24, 36, 58));
        ipEdit.setPadding(10, 7, 10, 7);
        ipEdit.setTextSize(13);
        ipRow.addView(ipEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(ipRow);

        // Temporarily reveal system bars on older Android while typing, so the keyboard never covers inputs
        View.OnFocusChangeListener inputFocus = (v, hasFocus) -> {
            if (Build.VERSION.SDK_INT < 30 && fullscreenEnabled) {
                if (hasFocus) {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
                } else {
                    applyFullScreen();
                }
            }
        };
        pinEdit.setOnFocusChangeListener(inputFocus);
        ipEdit.setOnFocusChangeListener(inputFocus);

        // HUD from console
        hudText = new TextView(this);
        hudText.setBackgroundColor(Color.rgb(12, 20, 36));
        hudText.setTextColor(Color.rgb(255, 225, 120));
        hudText.setTextSize(12);
        hudText.setGravity(Gravity.CENTER);
        hudText.setPadding(8, 6, 8, 6);
        hudText.setText("Pair with the 6-digit PIN shown on your Linux desktop");
        root.addView(hudText);

        // Vertical Wii Remote canvas
        remote = new RemoteView(this);
        remote.setConnection(false, -1);
        remote.setListener(new RemoteView.Listener() {
            @Override public void onButton(long bit, boolean down, String eventName) {
                if (client == null) return;
                if (down && !"BTN".equals(eventName) && !"UP".equals(eventName)
                        && !"DOWN".equals(eventName) && !"LEFT".equals(eventName)
                        && !"RIGHT".equals(eventName) && !"PLUS".equals(eventName)
                        && !"MINUS".equals(eventName)) {
                    client.sendEvent(eventName, "");
                }
                sendStateNow();
            }
            @Override public void onSlice(double x1, double y1, double x2, double y2) {
                if (client != null) client.sendSlice(x1, y1, x2, y2);
            }
            @Override public void onMotion(String type, double power, double x, double y) {
                if (client != null) client.sendMotion(type, power, x, y);
                buzz(25);
            }
            @Override public void onSport(int sport) {
                currentSport = sport;
                remote.setSport(sport);
                if (client != null && client.isConnected()) client.sendEvent(String.valueOf(sport), "");
                buzz(18);
            }
        });
        root.addView(remote, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Bottom toggles
        LinearLayout bottom = row();
        bottom.setBackgroundColor(Color.rgb(14, 22, 40));
        bottom.setPadding(10, 6, 10, 8);
        fullBtn = btn("FULL: " + (fullscreenEnabled ? "ON" : "OFF"), Color.rgb(235, 165, 55));
        motionBtn = btn("MOTION: ON", Color.rgb(60, 175, 235));
        vibBtn = btn("VIBRATE: ON", Color.rgb(175, 110, 235));
        Button discBtn = btn("DISCONNECT", Color.rgb(220, 75, 95));
        for (Button barBtn : new Button[]{fullBtn, motionBtn, vibBtn, discBtn}) {
            barBtn.setTextSize(10.5f);
            barBtn.setPadding(2, 5, 2, 5);
            barBtn.setMinWidth(0);
        }
        bottom.addView(fullBtn, rowParam());
        bottom.addView(motionBtn, rowParam());
        bottom.addView(vibBtn, rowParam());
        bottom.addView(discBtn, rowParam());
        root.addView(bottom);

        fullBtn.setOnClickListener(v -> {
            fullscreenEnabled = !fullscreenEnabled;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(FULL_KEY, fullscreenEnabled).apply();
            fullBtn.setText("FULL: " + (fullscreenEnabled ? "ON" : "OFF"));
            applyFullScreen();
            root.requestApplyInsets();
        });
        connectBtn.setOnClickListener(v -> attemptConnect());
        motionBtn.setOnClickListener(v -> {
            motionEnabled = !motionEnabled;
            motionBtn.setText("MOTION: " + (motionEnabled ? "ON" : "OFF"));
        });
        vibBtn.setOnClickListener(v -> {
            vibEnabled = !vibEnabled;
            vibBtn.setText("VIBRATE: " + (vibEnabled ? "ON" : "OFF"));
        });
        discBtn.setOnClickListener(v -> {
            if (client != null) {
                client.disconnect();
                Toast.makeText(this, "Disconnected - tap CONNECT to pair again", Toast.LENGTH_SHORT).show();
            }
        });

        // Multicast lock MUST be acquired before discovery starts
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                multicastLock = wm.createMulticastLock("LinConsoleWiiDiscovery");
                multicastLock.setReferenceCounted(false);
                try { multicastLock.acquire(); } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        vibrator = (android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE);

        client = new ControllerClient(deviceId, "Wii Remote", new ControllerClient.Listener() {
            @Override public void onDiscovery(List<ControllerClient.ConsoleInfo> list) { renderConsoles(list); }
            @Override public void onStatus(String s, boolean connected) {
                statusText.setText(s + (connected ? "" : "   •   Local Wi-Fi only"));
                statusText.setTextColor(connected ? Color.rgb(90, 240, 160) : Color.rgb(150, 210, 250));
                connectBtn.setText(connected ? "PAIRED" : "CONNECT");
                remote.setConnection(connected, client.getSlot());
            }
            @Override public void onMessage(String type, String[] a) {
                if (Protocol.S_HUD.equals(type) && a.length >= 2) {
                    String first = a[1].toUpperCase();
                    if (first.startsWith("TENNIS")) { currentSport = 1; remote.setSport(1); }
                    else if (first.startsWith("BOWLING")) { currentSport = 2; remote.setSport(2); }
                    else if (first.startsWith("BOXING")) { currentSport = 3; remote.setSport(3); }
                    StringBuilder sb = new StringBuilder();
                    for (int i = 1; i < a.length; i++) {
                        if (!a[i].isEmpty()) { if (sb.length() > 0) sb.append("  •  "); sb.append(a[i]); }
                    }
                    hudText.setText(sb.toString());
                } else if (Protocol.S_LAUNCH.equals(type) && a.length >= 2) {
                    remote.setGame(a[1], "3D LinSports • point, tilt & swing");
                } else if (Protocol.S_BUZZ.equals(type) && a.length > 1) {
                    buzz(Protocol.i(a, 1, 80));
                } else if (Protocol.S_PAIR_FAIL.equals(type)) {
                    String reason = a.length > 1 ? a[1] : "unknown";
                    Toast.makeText(MainActivity.this, "Pair failed: " + reason, Toast.LENGTH_SHORT).show();
                } else if (Protocol.S_KICK.equals(type)) {
                    Toast.makeText(MainActivity.this, "Disconnected by console", Toast.LENGTH_SHORT).show();
                }
            }
        });
        String savedIp = prefs.getString(IP_KEY, "");
        if (!savedIp.isEmpty()) client.addProbeTarget(savedIp);
        client.setMulticastLock(multicastLock);
        client.startDiscovery();
        ipText.setText("Phone IP: " + NetUtil.getLocalIp(this) + "  •  UDP " + Protocol.UDP_PORT + " / TCP " + Protocol.TCP_PORT);
        handler.post(stateLoop);
    }

    /** Immersive edge-to-edge full screen (API 21+), toggleable from the bottom bar. */
    private void applyFullScreen() {
        Window w = getWindow();
        if (w == null) return;
        View decor = w.getDecorView();
        if (fullscreenEnabled) {
            w.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            w.clearFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN);
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController c = w.getInsetsController();
                if (c != null) {
                    c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                    c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } else {
                decor.setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }
        } else {
            w.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            w.addFlags(WindowManager.LayoutParams.FLAG_FORCE_NOT_FULLSCREEN);
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController c = w.getInsetsController();
                if (c != null) c.show(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
            } else {
                decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            }
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && fullscreenEnabled) applyFullScreen();
    }

    private void attemptConnect() {
        String ip = ipEdit.getText().toString().trim();
        String pin = pinEdit.getText().toString().trim();
        if (ip.isEmpty()) {
            Toast.makeText(this, "Tap a discovered console or enter the PC IP", Toast.LENGTH_SHORT).show();
            return;
        }
        if (pin.length() != 6) {
            Toast.makeText(this, "Enter the 6-digit PIN from the PC screen", Toast.LENGTH_SHORT).show();
            return;
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(PIN_KEY, pin).putString(IP_KEY, ip).apply();
        client.connect(ip, Protocol.TCP_PORT, pin, "Wii Remote");
    }

    private void renderConsoles(List<ControllerClient.ConsoleInfo> list) {
        consoleList.removeAllViews();
        for (final ControllerClient.ConsoleInfo info : list) {
            Button b = new Button(this);
            b.setText(info.name + "  •  " + info.ip + "  (P" + info.slotsUsed + "/4)");
            b.setTextColor(Color.WHITE);
            b.setBackgroundColor(Color.rgb(28, 55, 82));
            b.setAllCaps(false);
            b.setTextSize(12);
            b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            b.setPadding(10, 5, 10, 5);
            b.setOnClickListener(v -> {
                ipEdit.setText(info.ip);
                if (info.pin != null && info.pin.length() == 6) pinEdit.setText(info.pin);
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString(PIN_KEY, pinEdit.getText().toString()).putString(IP_KEY, info.ip).apply();
                client.connect(info.ip, info.tcpPort, pinEdit.getText().toString().trim(), "Wii Remote");
            });
            consoleList.addView(b);
        }
    }

    private final Runnable stateLoop = new Runnable() {
        @Override public void run() {
            if (client != null && client.isConnected()) sendStateNow();
            remote.setOrientation(roll, pitch, yaw, pointerX, pointerY);
            handler.postDelayed(this, 33);
        }
    };

    private void sendStateNow() {
        if (client == null) return;
        client.sendState(tiltX, tiltY, yaw,
                grav[0], grav[1], grav[2], gx, gy, gz, 0, 0,
                remote.getHeldButtons(), pointerX, pointerY, roll, pitch);
    }

    @Override protected void onResume() {
        super.onResume();
        applyFullScreen();
        try { if (multicastLock != null && !multicastLock.isHeld()) multicastLock.acquire(); } catch (Exception ignored) {}
        if (sensorManager != null) {
            register(Sensor.TYPE_ROTATION_VECTOR);
            register(Sensor.TYPE_GAME_ROTATION_VECTOR);
            register(Sensor.TYPE_ACCELEROMETER);
            register(Sensor.TYPE_LINEAR_ACCELERATION);
            register(Sensor.TYPE_GYROSCOPE);
        }
        if (client != null && !client.isConnected() && !client.getToken().isEmpty()) client.reconnect();
    }

    private void register(int type) {
        Sensor s = sensorManager.getDefaultSensor(type);
        if (s != null) sensorManager.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
    }

    @Override protected void onPause() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
        try { if (multicastLock != null && multicastLock.isHeld()) multicastLock.release(); } catch (Exception ignored) {}
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (client != null) client.stop();
        handler.removeCallbacks(stateLoop);
        super.onDestroy();
    }

    @Override public void onAccuracyChanged(Sensor s, int a) {}

    @Override public void onSensorChanged(SensorEvent e) {
        try { handleSensor(e); } catch (Exception ignored) {}
    }

    private void handleSensor(SensorEvent e) {
        if (!motionEnabled || e == null || e.values == null || e.values.length < 3) return;
        int type = e.sensor.getType();
        if (type == Sensor.TYPE_ACCELEROMETER) {
            for (int i = 0; i < 3; i++) grav[i] = grav[i] * 0.85 + e.values[i] * 0.15;
            double jerk = Math.hypot(e.values[0] - prevAcc[0],
                    Math.hypot(e.values[1] - prevAcc[1], e.values[2] - prevAcc[2]));
            prevAcc[0] = e.values[0]; prevAcc[1] = e.values[1]; prevAcc[2] = e.values[2];
            tiltX = clamp(grav[0] / 7.0, -1, 1);
            tiltY = clamp(grav[1] / 9.81, -1, 1);
            maybeGesture(jerk / 20.0, e.values[0], e.values[2]);
        } else if (type == Sensor.TYPE_LINEAR_ACCELERATION) {
            double mag = Math.hypot(e.values[0], Math.hypot(e.values[1], e.values[2]));
            maybeGesture(mag / 12.0, e.values[0], e.values[2]);
        } else if (type == Sensor.TYPE_GYROSCOPE) {
            gx = e.values[0]; gy = e.values[1]; gz = e.values[2];
            double spin = Math.hypot(gx, Math.hypot(gy, gz));
            if (spin > 3.2) maybeGesture(spin / 7.0, gx, gz);
        } else if (type == Sensor.TYPE_ROTATION_VECTOR || type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
            float[] m = new float[9];
            SensorManager.getRotationMatrixFromVector(m, e.values);
            float[] o = new float[3];
            SensorManager.getOrientation(m, o);
            yaw = o[0]; pitch = o[1]; roll = o[2];
            if (!calibrated) { calibrated = true; yaw0 = yaw; pitch0 = pitch; }
            // Virtual Wii IR pointer from aiming the vertical remote at the TV
            pointerX = clamp((shortestAngle(yaw - yaw0)) / 0.85, -1, 1);
            pointerY = clamp((pitch0 - pitch) / 0.75, -1, 1);
            // Roll around the vertical remote's long axis drives horizontal aim/steer
            tiltX = clamp(Math.sin(roll) * 1.25 + grav[0] / 14.0, -1, 1);
        }
    }

    private static double shortestAngle(double a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    private void maybeGesture(double power, double dirX, double dirZ) {
        if (power < 0.58 || client == null || !client.isConnected()) return;
        long now = System.currentTimeMillis();
        if (now - lastGesture < 260) return;
        lastGesture = now;
        double p = Math.min(1.5, power);
        String motion;
        if (currentSport == 2) motion = dirZ < -1.5 || p > 0.85 ? "THROW" : "SWING";
        else if (currentSport == 3) motion = dirX < 0 ? "PUNCH_L" : "PUNCH_R";
        else motion = "SWING";
        client.sendMotion(motion, p, clamp(dirX / 8.0, -1, 1), clamp(-dirZ / 8.0, -1, 1));
        buzz(30);
    }

    private static double clamp(double v, double lo, double hi) { return v < lo ? lo : (v > hi ? hi : v); }

    private void buzz(int ms) {
        if (!vibEnabled || vibrator == null) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(ms,
                        android.os.VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(ms);
            }
        } catch (Exception ignored) {}
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private LinearLayout.LayoutParams rowParam() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.leftMargin = 4; p.rightMargin = 4;
        return p;
    }

    private Button btn(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(color);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setPadding(5, 5, 5, 5);
        return b;
    }
}
