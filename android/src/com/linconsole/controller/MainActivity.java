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
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public final class MainActivity extends Activity implements SensorEventListener {
    private ControllerClient client;
    private RemoteView remote;
    private TextView statusText, hudText, gameText, ipText;
    private EditText pinEdit, ipEdit;
    private Button connectBtn, motionBtn, vibBtn;
    private LinearLayout consoleList;
    private SensorManager sensorManager;
    private WifiManager.MulticastLock multicastLock;
    private android.os.Vibrator vibrator;
    private final Handler handler = new Handler();

    private boolean motionEnabled = true, vibEnabled = true;
    private String gameId = "home", currentSport = "";
    private double tiltX, tiltY, yaw, gx, gy, gz;
    private double[] grav = {0, 9.81, 0};
    private double[] prevAccel = {0, 9.81, 0};
    private long lastShake = 0;
    private float[] rotVector;

    private static final String PREFS = "linconsole_remote";
    private static final String DEVICE_KEY = "device_id";
    private static final String PIN_KEY = "last_pin";
    private static final String IP_KEY = "last_ip";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.rgb(8, 12, 26));
        getWindow().setNavigationBarColor(Color.rgb(8, 12, 26));

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String deviceId = prefs.getString(DEVICE_KEY, "");
        if (deviceId.isEmpty()) {
            deviceId = "LC-PHONE-" + Long.toHexString(System.currentTimeMillis() & 0xffffff).toUpperCase();
            prefs.edit().putString(DEVICE_KEY, deviceId).apply();
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(8, 12, 26));
        setContentView(root);

        // Header
        LinearLayout header = row();
        header.setBackgroundColor(Color.rgb(14, 22, 40));
        header.setPadding(18, 14, 18, 12);
        TextView title = new TextView(this);
        title.setText("LinConsole Remote");
        title.setTextColor(Color.WHITE);
        title.setTextSize(21);
        title.setTypeface(null, Typeface.BOLD);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        gameText = new TextView(this);
        gameText.setText("HOME");
        gameText.setTextColor(Color.rgb(80, 220, 255));
        gameText.setTextSize(13);
        gameText.setTypeface(null, Typeface.BOLD);
        header.addView(gameText);
        root.addView(header);

        statusText = new TextView(this);
        statusText.setBackgroundColor(Color.rgb(18, 30, 52));
        statusText.setTextColor(Color.rgb(140, 230, 255));
        statusText.setTextSize(14);
        statusText.setPadding(18, 10, 18, 10);
        root.addView(statusText);

        ipText = new TextView(this);
        ipText.setTextColor(Color.rgb(120, 150, 185));
        ipText.setTextSize(12);
        ipText.setPadding(18, 4, 18, 4);
        root.addView(ipText);

        // Discovered consoles
        consoleList = new LinearLayout(this);
        consoleList.setOrientation(LinearLayout.VERTICAL);
        consoleList.setPadding(14, 4, 14, 4);
        root.addView(consoleList);

        // Connection bar: PIN + manual IP + Connect
        LinearLayout conn = row();
        conn.setPadding(14, 6, 14, 8);
        pinEdit = new EditText(this);
        pinEdit.setHint("6-digit PIN");
        pinEdit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        pinEdit.setText(prefs.getString(PIN_KEY, ""));
        pinEdit.setTextColor(Color.WHITE);
        pinEdit.setHintTextColor(Color.rgb(110, 130, 160));
        pinEdit.setBackgroundColor(Color.rgb(24, 36, 58));
        pinEdit.setPadding(12, 10, 12, 10);
        conn.addView(pinEdit, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ipEdit = new EditText(this);
        ipEdit.setHint("PC IP (optional)");
        ipEdit.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        ipEdit.setText(prefs.getString(IP_KEY, ""));
        ipEdit.setTextColor(Color.WHITE);
        ipEdit.setHintTextColor(Color.rgb(110, 130, 160));
        ipEdit.setBackgroundColor(Color.rgb(24, 36, 58));
        ipEdit.setPadding(12, 10, 12, 10);
        LinearLayout.LayoutParams ipLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f);
        ipLp.leftMargin = 8;
        conn.addView(ipEdit, ipLp);

        connectBtn = btn("CONNECT", Color.rgb(45, 195, 135));
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.leftMargin = 8;
        conn.addView(connectBtn, cLp);
        root.addView(conn);

        // Game launch buttons
        LinearLayout games = row();
        games.setPadding(14, 0, 14, 8);
        games.addView(btn("FRUIT SLICE", Color.rgb(220, 65, 105)), rowParam());
        games.addView(btn("LINSPORTS", Color.rgb(40, 175, 105)), rowParam());
        games.addView(btn("TURBO KART", Color.rgb(215, 160, 30)), rowParam());
        root.addView(games);

        // HUD line from console
        hudText = new TextView(this);
        hudText.setBackgroundColor(Color.rgb(12, 20, 36));
        hudText.setTextColor(Color.rgb(255, 225, 120));
        hudText.setTextSize(13);
        hudText.setGravity(Gravity.CENTER);
        hudText.setPadding(10, 8, 10, 8);
        hudText.setText("Pair with the 6-digit PIN shown on your Linux desktop");
        root.addView(hudText);

        // Remote canvas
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
        });
        root.addView(remote, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                0, 1f));

        // Bottom toggles
        LinearLayout bottom = row();
        bottom.setBackgroundColor(Color.rgb(14, 22, 40));
        bottom.setPadding(14, 8, 14, 10);
        motionBtn = btn("MOTION: ON", Color.rgb(60, 175, 235));
        vibBtn = btn("VIBRATE: ON", Color.rgb(175, 110, 235));
        Button discBtn = btn("DISCONNECT", Color.rgb(220, 75, 95));
        bottom.addView(motionBtn, rowParam());
        bottom.addView(vibBtn, rowParam());
        bottom.addView(discBtn, rowParam());
        root.addView(bottom);

        games.getChildAt(0).setOnClickListener(v -> launchGame("fruit"));
        games.getChildAt(1).setOnClickListener(v -> launchGame("sports"));
        games.getChildAt(2).setOnClickListener(v -> launchGame("kart"));
        connectBtn.setOnClickListener(v -> {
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
            prefs.edit().putString(PIN_KEY, pin).putString(IP_KEY, ip).apply();
            client.connect(ip, Protocol.TCP_PORT, pin, "Phone Remote");
        });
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
                client.stop();
                client.startDiscovery();
                Toast.makeText(this, "Disconnected", Toast.LENGTH_SHORT).show();
            }
        });

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        vibrator = (android.os.Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) { multicastLock = wm.createMulticastLock("LinConsoleDiscovery"); multicastLock.setReferenceCounted(false); }
        } catch (Exception ignored) {}

        client = new ControllerClient(deviceId, "Phone Remote", new ControllerClient.Listener() {
            @Override public void onDiscovery(List<ControllerClient.ConsoleInfo> list) { renderConsoles(list); }
            @Override public void onStatus(String s, boolean connected) {
                statusText.setText(s + (connected ? "" : "   •   Local Wi-Fi only"));
                statusText.setTextColor(connected ? Color.rgb(90, 240, 160) : Color.rgb(150, 210, 250));
                connectBtn.setText(connected ? "PAIRED" : "CONNECT");
                remote.setConnection(connected, client.getSlot());
            }
            @Override public void onMessage(String type, String[] a) {
                if (Protocol.S_HUD.equals(type) && a.length >= 2) {
                    if ("TENNIS".equals(a[1]) || "BOWLING".equals(a[1]) || "BOXING".equals(a[1])) {
                        currentSport = a[1].toLowerCase();
                        remote.setSport(currentSport);
                    }
                    StringBuilder sb = new StringBuilder();
                    for (int i = 1; i < a.length; i++) {
                        if (!a[i].isEmpty()) { if (sb.length() > 0) sb.append("   •   "); sb.append(a[i]); }
                    }
                    hudText.setText(sb.toString());
                } else if (Protocol.S_LAUNCH.equals(type) && a.length >= 2) {
                    setGame(a[1], a.length > 2 ? a[2] : "");
                } else if (Protocol.S_BUZZ.equals(type) && a.length > 1) {
                    buzz(Protocol.i(a, 1, 80));
                } else if (Protocol.S_PAIR_FAIL.equals(type)) {
                    Toast.makeText(MainActivity.this, "Wrong PIN or console full", Toast.LENGTH_SHORT).show();
                } else if (Protocol.S_KICK.equals(type)) {
                    Toast.makeText(MainActivity.this, "Disconnected by console", Toast.LENGTH_SHORT).show();
                    setGame("home", "");
                }
            }
        });
        client.startDiscovery();
        ipText.setText("Phone IP: " + NetUtil.getLocalIp(this) + "   •   UDP " + Protocol.UDP_PORT + " / TCP " + Protocol.TCP_PORT);
        handler.post(stateLoop);
    }

    private void launchGame(String id) {
        if (client == null) return;
        if (!client.isConnected()) {
            Toast.makeText(this, "Connect to your PC console first", Toast.LENGTH_SHORT).show();
            return;
        }
        client.sendEvent("LAUNCH", id);
        setGame(id, "");
    }

    private void setGame(String id, String title) {
        this.gameId = id;
        gameText.setText(title.isEmpty() ? id.toUpperCase() : title.toUpperCase());
        String hint = "Swipe to slice / swing";
        if ("fruit".equals(id)) hint = "Swipe fast to slice fruits • avoid bombs";
        else if ("sports".equals(id)) hint = "Tilt to aim • Swipe / SWING to hit, throw or punch";
        else if ("kart".equals(id)) hint = "Tilt to steer • A = item • Shake = drift boost";
        else hint = "Pick a game on your TV / PC screen";
        remote.setGame(id, hint);
    }

    private void renderConsoles(List<ControllerClient.ConsoleInfo> list) {
        consoleList.removeAllViews();
        for (final ControllerClient.ConsoleInfo info : list) {
            Button b = new Button(this);
            b.setText(info.name + "  •  " + info.ip + "  (P" + info.slotsUsed + "/4 connected)");
            b.setTextColor(Color.WHITE);
            b.setBackgroundColor(Color.rgb(28, 55, 82));
            b.setAllCaps(false);
            b.setTextSize(13);
            b.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
            b.setPadding(14, 8, 14, 8);
            b.setOnClickListener(v -> {
                ipEdit.setText(info.ip);
                if (info.pin != null && info.pin.length() == 6) pinEdit.setText(info.pin);
                SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
                prefs.edit().putString(PIN_KEY, pinEdit.getText().toString())
                        .putString(IP_KEY, info.ip).apply();
                client.connect(info.ip, info.tcpPort, pinEdit.getText().toString().trim(), "Phone Remote");
            });
            consoleList.addView(b);
        }
    }

    private final Runnable stateLoop = new Runnable() {
        @Override public void run() {
            if (client != null && client.isConnected()) {
                sendStateNow();
            }
            remote.setTilt(tiltX, tiltY);
            handler.postDelayed(this, 33);
        }
    };

    private void sendStateNow() {
        if (client == null) return;
        client.sendState(tiltX, tiltY, yaw,
                grav[0], grav[1], grav[2], gx, gy, gz, 0, 0,
                remote.getHeldButtons());
    }

    @Override protected void onResume() {
        super.onResume();
        try { if (multicastLock != null) multicastLock.acquire(); } catch (Exception ignored) {}
        if (sensorManager != null) {
            Sensor acc = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (acc != null) sensorManager.registerListener(this, acc, SensorManager.SENSOR_DELAY_GAME);
            Sensor gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
            if (gyro != null) sensorManager.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
            Sensor rot = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
            if (rot != null) sensorManager.registerListener(this, rot, SensorManager.SENSOR_DELAY_GAME);
        }
        if (client != null && !client.isConnected() && !client.getToken().isEmpty()) client.reconnect();
    }

    @Override protected void onPause() {
        if (sensorManager != null) sensorManager.unregisterListener(this);
        try { if (multicastLock != null) multicastLock.release(); } catch (Exception ignored) {}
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
            double ax = e.values[0], ay = e.values[1], az = e.values[2];
            for (int i = 0; i < 3; i++) grav[i] = grav[i] * 0.85 + e.values[i] * 0.15;
            tiltX = Math.max(-1, Math.min(1, grav[0] / 9.81));
            tiltY = Math.max(-1, Math.min(1, grav[1] / 9.81));
            double jerk = Math.hypot(ax - prevAccel[0], Math.hypot(ay - prevAccel[1], az - prevAccel[2]));
            prevAccel[0] = ax; prevAccel[1] = ay; prevAccel[2] = az;
            long now = System.currentTimeMillis();
            if (jerk > 11.5 && now - lastShake > 260 && client != null && client.isConnected()) {
                lastShake = now;
                double power = Math.min(1.5, jerk / 20.0);
                String motion = "SWING";
                if ("sports".equals(gameId)) {
                    if ("bowling".equals(currentSport)) motion = "THROW";
                    else if ("boxing".equals(currentSport)) motion = tiltX < 0 ? "PUNCH_L" : "PUNCH_R";
                } else if ("kart".equals(gameId)) motion = "SHAKE";
                else if ("fruit".equals(gameId)) motion = "SWING";
                if (!"home".equals(gameId)) {
                    client.sendMotion(motion, power, tiltX, tiltY);
                    buzz(30);
                }
            }
        } else if (type == Sensor.TYPE_GYROSCOPE) {
            gx = e.values[0]; gy = e.values[1]; gz = e.values[2];
        } else if (type == Sensor.TYPE_ROTATION_VECTOR) {
            rotVector = e.values;
            float[] m = new float[9];
            SensorManager.getRotationMatrixFromVector(m, e.values);
            float[] o = new float[3];
            SensorManager.getOrientation(m, o);
            yaw = o[0];
        }
    }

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
        p.leftMargin = 5; p.rightMargin = 5;
        return p;
    }

    private Button btn(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(color);
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setPadding(8, 6, 8, 6);
        return b;
    }
}
