# LinConsole

**Turn your Linux desktop into a living-room game console and your Android phone into a Wii-style motion remote.**

LinConsole is a local-network (same Wi-Fi/LAN) console system inspired by Nintendo Wii / Wii Sports, Fruit Ninja, and Mario Kart — built with a full-screen Linux console and a native Android controller APK. It uses the same LINKCTRL-style local pairing design: UDP LAN discovery + a 6-digit pairing PIN + a token-gated TCP control channel. No cloud, no internet, no account.

## Downloads

**Latest release:** https://github.com/xdguyissocoo/LinConsole/releases/latest

| File | What it is |
| --- | --- |
| `LinConsole-Linux.zip` | Linux desktop console (JAR + launcher + .desktop entry + APK) |
| `LinConsole-Android.apk` | Native Android phone remote / motion controller (API 21+) |
| `LinConsole-Desktop.jar` | Standalone cross-platform Java console JAR (Java 8+) |
| `run-linconsole.sh` | Linux launcher script |
| `LinConsole-Source.zip` | Complete source archive |

## Games included

- **Fruit Slice** (Fruit Ninja-style): swipe on the phone's motion/slice pad to cut flying fruits, chain combos, and avoid bombs. Three lives, best-score saving, juice splatter and synthesized SFX.
- **LinSports** (Wii Sports-style):
  - **Tennis** — tilt to run left/right, swing the phone (or swipe/A) to return; rallies, points (0/15/30/40) and games against an AI opponent.
  - **Bowling** — tilt to aim, throw/swipe up to roll with curve; 10 pins, chain knockdowns, strikes and spares across 10 frames.
  - **Boxing** — swing to throw left hooks / right crosses, lean away to dodge telegraphed punches, hold B to guard; 3 rounds, health bars and KO.
- **Turbo Kart** (Mario Kart-style): pseudo-3D curving track, tilt/D-pad steering, centrifugal drift, 5 AI racers, item boxes (Turbo Boost, Shell, Banana), coins, lap counter, position, minimap, 3 laps.

## Quick start

### Linux console
```bash
unzip LinConsole-Linux.zip -d linconsole
cd linconsole
chmod +x run-linconsole.sh
./run-linconsole.sh
```
Need Java: `sudo apt install -y openjdk-17-jre` (or https://adoptium.net).
The console launches in true full-screen with a boot splash, game tiles, pairing panel, controller slots, PIN, LAN IP, and status bar. `F11` toggles fullscreen, `Esc` returns to Home / quits, `Ctrl+Q` quits.

### Android phone remote
1. Install `LinConsole-Android.apk` (allow *Install unknown apps* if prompted).
2. Connect phone and PC to the **same Wi-Fi / LAN** (phone must have Wi-Fi enabled).
3. Open **LinConsole Remote**. It auto-discovers your console via UDP broadcast and displays its name, IP, and the live PIN. Tap it (or type the PC IP and the 6-digit PIN shown on the Linux screen) → **CONNECT**.
4. Pick a game from the phone's quick-launch row or with the console remote.
5. Use the top **Motion / Slice pad** for swipes, swings, throws and punches; the bottom **virtual Wii remote** for the D-pad, A/B, +/−/HOME; tilt the phone for analog steering/aiming. Enable/disable **MOTION** and **VIBRATE** in the bottom bar.

### Phone controls by game
| Game | Motion / gesture | Virtual buttons |
| --- | --- | --- |
| Fruit Slice | Swipe fast across the pad to slice; shake/swing for a wildcard slash | A / B = slash |
| Tennis | Tilt left/right to move, swing phone or swipe to hit | D-pad = move, A/B = swing |
| Bowling | Tilt to aim, flick upward / swing forward to roll | D-pad = aim, A/B = roll |
| Boxing | Swing phone to punch (direction = left/right hook), lean hard to dodge | A = left, B = right/guard |
| Turbo Kart | Tilt phone to steer, shake to drift boost | D-pad = steer, A = item, B = brake |

The console also accepts keyboard + mouse input, so you can test or play on the PC alone: arrows/WASD, Space, Enter, Z/X, 1/2/3, R restart.

## How pairing works (like LINKCTRL)

- Linux console broadcasts `BEACON|LINCONSOLE1|name|tcpPort|deviceId|pin|gameId|slotsUsed` on UDP `17910` every 1.2s.
- Phone connects to TCP `17911` on the same private LAN and sends `PAIR|deviceId|nickname|pin`.
- Console verifies the 6-digit PIN, assigns controller slot P1–P4, and issues a random session token (`PAIR_OK`).
- Phone sends `JOIN|deviceId|token` to reclaim its slot on reconnect; `STATE` (tilt, accel, gyro, buttons at ~30 Hz), `MOTION`, `SLICE`, `EVENT` carry gameplay input; `BUZZ` triggers phone vibration and `HUD` shows live scores on the phone.
- Non-LAN IP connections are rejected; sessions expire after 8s of silence.

## Build from source

Requires Java/JDK, `aapt2`, `d8`, `apksigner`, `zip` (all standard in the AntiGem/Termux Linux environment) and `android-33.jar`.

```bash
export ANDROID_JAR=/path/to/android-33.jar
bash build.sh
```
Outputs: `LinConsole-Linux.zip`, `LinConsole-Android.apk`, `release/*`.
To build only the Android APK: `cd android && bash build.sh` (generates a fresh signing keystore if none exists).

## Repo layout

- `desktop/src/com/linconsole/desktop/` — full-screen console shell, LAN server, protocol, sound, rendering
- `desktop/src/com/linconsole/desktop/games/` — FruitNinjaGame, SportsGame (Tennis/Bowling/Boxing), KartRacerGame
- `android/` — native Android Java controller APK (no Gradle required)
- `build.sh` — one-command build of both apps and all release packages
- `release/` — packaged release artifacts

## Security & privacy

Local network only. Pairing requires a 6-digit PIN shown on your own screen, plus a random token for reconnects. No telemetry, analytics, internet servers, or account. Use on your own trusted Wi-Fi.

## License

MIT — see `LICENSE`.
