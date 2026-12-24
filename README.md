# LinConsole

**Turn your Linux desktop into a living-room game console and your Android phone into a Wii-style motion remote — or play the same games right on your phone.**

LinConsole is a local-network console system inspired by Nintendo Wii / Wii Sports, Fruit Ninja, and Mario Kart. It ships as **three apps**:

| App | Platform | What it does |
| --- | --- | --- |
| **LinConsole Desktop** (`LinConsole-Linux.zip`) | Linux PC | Full-screen console home + all three games, LINKCTRL-style LAN discovery & pairing |
| **LinConsole Remote** (`LinConsole-Android.apk`) | Android phone | Wii-style motion remote / controller for the Linux console over local Wi-Fi (LINKCTRL-style: UDP discovery + 6-digit PIN + token-gated TCP) |
| **LinConsole Mobile** (`LinConsole-Mobile.apk`) | Android phone | **Mobile-only mode** — plays all three games natively on your phone with touch + tilt, no PC or pairing required |

📖 **Full installation & setup guide for all apps:** [INSTALL.md](INSTALL.md)
📦 **Latest release:** https://github.com/xdguyissocoo/LinConsole/releases/latest

## Downloads (release assets)

| File | What it is |
| --- | --- |
| `LinConsole-Linux.zip` | Linux console package (JAR + launcher + `.desktop` + `INSTALL.md` + both APKs) |
| `LinConsole-Android.apk` | Native Android **Remote** controller app (API 21+, signed) |
| `LinConsole-Mobile.apk` | Native Android **Mobile** solo-play game app (API 21+, signed) |
| `LinConsole-Desktop.jar` | Standalone cross-platform Java console (Java 8+) |
| `LinConsole-Source.zip` | Complete source archive (`core/`, `desktop/`, `android/`, `mobile/`) |
| Plus | `run-linconsole.sh`, `LinConsole.desktop`, `README-Linux.txt`, `INSTALL.md`, `README.md`, `LICENSE`, `build.sh` |

## Games included (identical engine on Desktop and Mobile)

- **Fruit Slice** (Fruit Ninja-style): swipe to cut flying fruits, chain combos, avoid bombs. 3 lives, best-score saving, juice splatter, synthesized SFX.
- **LinSports** (Wii Sports-style):
  - **Tennis** — tilt to run left/right, swing phone or swipe/A to return; rallies, points (0/15/30/40) and games against AI.
  - **Bowling** — tilt to aim, flick/swing to roll with curve; 10 pins, strikes, spares, 10 frames.
  - **Boxing** — swing phone to throw left/right punches, lean away to dodge telegraphed punches, hold B to guard; 3 rounds, health bars and KO.
- **Turbo Kart** (Mario Kart-style): pseudo-3D curving track, tilt/D-pad steering, centrifugal drift, 5 AI racers, item boxes (Turbo Boost, Shell, Banana), coins, 3 laps, position and minimap.

## Quick start

### Linux console + phone remote
```bash
unzip LinConsole-Linux.zip -d linconsole
cd linconsole
chmod +x run-linconsole.sh
./run-linconsole.sh
```
Requires Java 8+ (`sudo apt install -y openjdk-17-jre`). It opens full-screen with boot splash, game tiles, PIN panel, controller slots and status bar. Install `LinConsole-Android.apk` on your phone on the same Wi-Fi, open **LinConsole Remote**, tap the discovered console and enter the 6-digit PIN shown on the PC. See [INSTALL.md](INSTALL.md) for step-by-step instructions and troubleshooting.

### Phone-only (LinConsole Mobile)
Install `LinConsole-Mobile.apk`, open it, tap a game card. Swipe the upper motion/slice pad, tilt to steer/aim, use the on-screen D-pad and A/B buttons, tap HOME to return. No Wi-Fi, account or PC needed.

### Controls quick reference
| Game | Motion / gesture | Buttons / keys |
| --- | --- | --- |
| Fruit Slice | Swipe fast to slice; shake/swing for wildcard slash | A / B, `Space` |
| Tennis | Tilt to move; swing or swipe to hit | D-pad, A/B, `Space` / `Z` / `X` |
| Bowling | Tilt to aim; upward flick / swing to roll | D-pad, A/B, `Space` |
| Boxing | Swing to punch (direction = hook), lean to dodge | A = left, B = right/guard, `Z` / `X` |
| Turbo Kart | Tilt to steer; shake to drift boost | D-pad, A = item, B = brake, arrows, `Space` |

The Linux console is also playable with keyboard + mouse alone.

## How pairing works (LINKCTRL-style, local Wi-Fi only)

- Linux console broadcasts `BEACON|LINCONSOLE1|name|tcpPort|deviceId|pin|gameId|slotsUsed` on UDP `17910` every 1.2s.
- Phone connects to TCP `17911` on the same private LAN and sends `PAIR|deviceId|nickname|pin`.
- Console verifies the 6-digit PIN, assigns controller slot P1–P4, and issues a random session token (`PAIR_OK`).
- Phone sends `JOIN|deviceId|token` to reclaim its slot on reconnect; `STATE` (tilt, accel, gyro, buttons at ~30 Hz), `MOTION`, `SLICE`, `EVENT` carry gameplay input; console sends `LAUNCH`, `HUD` and `BUZZ` (vibration).
- Non-LAN IPs are rejected, sessions expire after 8s of silence, up to 4 remotes.

## Build from source

```bash
export ANDROID_JAR=/path/to/android-33.jar
bash build.sh
```
Outputs all JARs, APKs, `LinConsole-Linux.zip`, and `release/*`. Individual builds: `cd android && bash build.sh` (Remote) or `cd mobile && bash build.sh` (Mobile).

## Repo layout

- `core/` — shared platform-neutral game engine (`GCanvas`, `Game`, `GameContext`, `ControllerInput`, `Gfx`) and the three games
- `desktop/` — full-screen Java2D/Swing console shell, LAN server, `Java2DCanvas` adapter, protocol, sound
- `android/` — native Android **Remote** controller app
- `mobile/` — native Android **Mobile** solo-play game app (`AndroidCanvas`, `MobileContext`, `MobileActivity`)
- `build.sh` — one-command build of all apps and release packages
- `INSTALL.md` — full installation & troubleshooting guide
- `release/` — packaged release artifacts

## Security & privacy

Local network only for Remote mode; pairing requires a 6-digit PIN shown on your own screen plus a random reconnect token. **LinConsole Mobile has no network permissions at all.** No telemetry, analytics, internet servers, or accounts.

## License

MIT — see `LICENSE`.
