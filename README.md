# LinConsole — 3D LinSports + Vertical Wii Motion Remote

**Turn your Linux desktop into a 3D living-room sports console and your Android phone into a vertical Wii Remote — or play the same 3D sports right on your phone.**

LinConsole v1.1.0 is **LinSports 3D only** (Tennis, Bowling, Boxing) powered by a shared software 3D perspective renderer, shipped as **three apps**:

| App | Platform | What it does |
| --- | --- | --- |
| **LinConsole Desktop** (`LinConsole-Linux.zip`) | Linux PC | Full-screen **3D LinSports** console (Tennis / Bowling / Boxing), fixed bidirectional LAN discovery & pairing |
| **LinConsole Remote** (`LinConsole-Android.apk`) | Android phone (portrait, full screen) | **Vertical Wii Remote** for the Linux console: 3D orientation wireframe, virtual IR pointer, tilt + swing/punch/throw motion tracking over local Wi-Fi |
| **LinConsole Mobile** (`LinConsole-Mobile.apk`) | Android phone (portrait) | **Mobile-only mode** — plays the same 3D LinSports natively on your phone with touch + tilt + motion, no PC or pairing required |

📖 **Full installation, pairing & troubleshooting guide:** [INSTALL.md](INSTALL.md)
📦 **Latest release:** https://github.com/xdguyissocoo/LinConsole/releases/latest

## Downloads (release assets)

| File | What it is |
| --- | --- |
| `LinConsole-Linux.zip` | Linux console package (JAR + launcher + `.desktop` + `INSTALL.md` + both APKs) |
| `LinConsole-Android.apk` | Native Android **Remote** (vertical Wii Remote) app, API 21+, signed |
| `LinConsole-Mobile.apk` | Native Android **Mobile** solo-play 3D sports app, API 21+, signed |
| `LinConsole-Desktop.jar` | Standalone cross-platform Java console (Java 8+) |
| `LinConsole-Source.zip` | Complete source archive (`core/`, `desktop/`, `android/`, `mobile/`) |
| Plus | `run-linconsole.sh`, `LinConsole.desktop`, `README-Linux.txt`, `INSTALL.md`, `README.md`, `LICENSE`, `build.sh` |

## 3D LinSports (identical engine on Desktop and Mobile)

A true 3D software renderer (`core/render3d`) draws perspective polygons, Lambert shading, depth fog, spheres and billboards to the shared `GCanvas`, so Linux and Android render identically without OpenGL.

- **3D Tennis** — tilt or D-pad to run left/right, swing the remote (or swipe / A) to return; point the remote to aim, rallies, points (0/15/30/40) and games to 3 against AI.
- **3D Bowling** — tilt to aim, flick forward / swing to roll with curve; 10 pins with physics, strikes, spares, 10 frames.
- **3D Boxing** — swing left/right to throw hooks, lean away to dodge telegraphed punches, hold B to guard; 3 × 45s rounds, health bars and KO.

## Quick start

### Linux console + vertical Wii Remote
```bash
unzip LinConsole-Linux.zip -d linconsole
cd linconsole
chmod +x run-linconsole.sh
./run-linconsole.sh
```
Requires Java 8+ (`sudo apt install -y openjdk-17-jre`). It opens full-screen with the 3D LinSports card, 6-digit PIN, your PC's LAN IP(s), and 4 controller slots (P1–P4). Install `LinConsole-Android.apk` on your phone on the same Wi-Fi, open **LinConsole Remote** in portrait, tap the discovered console (or type its IP) with the PIN shown on the PC. See [INSTALL.md](INSTALL.md) for step-by-step setup, motion controls and connection troubleshooting.

### Phone-only (LinConsole Mobile)
Install `LinConsole-Mobile.apk`, open it in portrait, tap **PLAY LINSPORTS** or pick Tennis / Bowling / Boxing. Swipe the upper motion pad, tilt to move/aim/dodge, use the vertical Wii-style D-pad and A/B buttons, tap HOME to return. No Wi-Fi, account or PC needed (no network permissions at all).

### Controls quick reference
| Sport | Remote tilt / D-pad | Motion tracking / swipe | Buttons / keys |
| --- | --- | --- | --- |
| Tennis | Tilt / D-pad to run; point remote to aim | Swing phone / swipe to hit | A / B, `Space` / `Z` / `X` |
| Bowling | Tilt to aim | Flick forward / throw to roll with curve | A / B, `Space` |
| Boxing | Lean left/right to dodge | Swing left/right to punch | A = left punch, B = right/guard, `Z` / `X` |

`1` Tennis · `2` Bowling · `3` Boxing · `Enter` / `A` play · `HOME` / `Esc` back · `F11` fullscreen · `M` mute · `R` new PIN · `Ctrl+Q` quit. The Linux console is also playable with keyboard + mouse alone.

## How pairing works (bidirectional local Wi-Fi discovery)

- Linux console broadcasts `BEACON|LINCONSOLE1|name|tcpPort|deviceId|pin|gameId|slotsUsed` on UDP `17910` across **all LAN interfaces** every 1.2s **and** answers phone `DISCOVER` probes with an immediate unicast `BEACON` from the interface IP that received the probe.
- Phone connects to TCP `17911` on the same private LAN and sends `PAIR|deviceId|nickname|pin`; the result IP is taken directly from the beacon source so multi-NIC PCs cannot mislead the app.
- Console verifies the 6-digit PIN, assigns slot P1–P4, and issues a random **persisted** reconnect token (`PAIR_OK`, valid 30 minutes). Brief Wi-Fi drops auto-rejoin with `JOIN|deviceId|token` without re-entering the PIN; `setSoTimeout(0)` after the handshake prevents idle disconnects.
- `STATE` carries tilt, roll/pitch/yaw, virtual IR pointer, accel, gyro, buttons; `MOTION`, `SLICE`, `EVENT`, `PING` carry gestures and heartbeats; console replies `HUD`, `LAUNCH`, `BUZZ`, `PAIR_FAIL`, `JOIN_FAIL`, `KICK`.
- Only private LAN IPs are accepted (`10.x`, `192.168.x`, `172.16–31.x`, `169.254.x`, `127.x`), up to 4 remotes, 8s heartbeat watchdog.

## Build from source

```bash
export ANDROID_JAR=/path/to/android-33.jar
bash build.sh
```
Outputs all JARs, APKs, `LinConsole-Linux.zip`, and `release/*`. Individual builds: `cd android && bash build.sh` (Remote) or `cd mobile && bash build.sh` (Mobile).

## Repo layout

- `core/` — shared platform-neutral engine (`GCanvas`, `render3d/`, `Game`, `GameContext`, `ControllerInput`, `Gfx`) and `games/SportsGame.java`
- `desktop/` — full-screen Java2D/Swing console shell, LAN server, `Java2DCanvas`, protocol, sound
- `android/` — native Android **vertical Wii Remote** app
- `mobile/` — native Android **Mobile** solo-play 3D sports app
- `build.sh` — one-command build of all apps and release packages
- `INSTALL.md` — full installation & troubleshooting guide
- `release/` — packaged release artifacts

## Security & privacy

Local network only for Remote mode; pairing requires a 6-digit PIN shown on your own screen plus a random reconnect token. **LinConsole Mobile has no network permissions at all.** No telemetry, analytics, internet servers, or accounts.

## License

MIT — see `LICENSE`.
