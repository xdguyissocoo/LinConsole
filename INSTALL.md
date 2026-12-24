# LinConsole 3D LinSports — Installation & Setup Guide

LinConsole is now **LinSports 3D only**: a full 3D Tennis, Bowling and Boxing console for your Linux desktop, controlled by a **vertical Wii-Remote-style Android motion controller**, plus a **phone-only app** that plays the same 3D sports natively on your phone.

| App / file | Runs on | What it does |
| --- | --- | --- |
| `LinConsole-Linux.zip` (contains `LinConsole-Desktop.jar`, `run-linconsole.sh`, `LinConsole.desktop`, `INSTALL.md`, both APKs) | Linux desktop / laptop / mini-PC | Full-screen **3D LinSports** console (Tennis, Bowling, Boxing) |
| `LinConsole-Android.apk` (**LinConsole Remote / Wii Remote**) | Android phone (API 21+, portrait) | Vertical Wii Remote for the Linux console: 3D orientation, IR pointer, tilt, swing/punch/throw motion tracking over local Wi-Fi |
| `LinConsole-Mobile.apk` (**LinConsole Mobile**) | Android phone (API 21+, portrait) | **Mobile-only mode**: plays the same 3D LinSports natively on your phone, no PC or pairing required |

📦 Download everything from https://github.com/xdguyissocoo/LinConsole/releases/latest

---

## 1. Requirements

### Linux console
- Linux with a graphical desktop (X11 or Wayland), x86-64 / ARM64
- **Java 8 or newer** (Java 17 recommended):
  - Debian/Ubuntu: `sudo apt update && sudo apt install -y openjdk-17-jre`
  - Fedora: `sudo dnf install -y java-17-openjdk`
  - Arch: `sudo pacman -S jre-openjdk`
  - Check: `java -version`
- Same Wi-Fi / Ethernet LAN as the phone for Remote mode. If you use a firewall, allow **UDP 17910** and **TCP 17911**:
  - `sudo ufw allow 17910/udp && sudo ufw allow 17911/tcp`

### Android apps
- Android **5.0 (API 21) or newer**
- **LinConsole Remote**: Wi-Fi enabled, connected to the **same network** as the Linux PC (not mobile data, not an isolated guest Wi-Fi)
- **LinConsole Mobile**: no network or pairing needed (touch + accelerometer/gyro; vibration optional)
- Both APKs are signed with a self-signed release key, so Android asks you to allow *Install unknown apps*.

---

## 2. Console + vertical Wii Remote (living-room setup)

### Step 1: Start the Linux console
```bash
unzip LinConsole-Linux.zip -d ~/linconsole
cd ~/linconsole
chmod +x run-linconsole.sh
./run-linconsole.sh
```
The console opens in **true full-screen** showing the 3D LinSports card, a **6-digit PIN**, your PC's LAN IP(s), and 4 controller slots (P1–P4).

Useful keys/flags:
- `./run-linconsole.sh --name "MY-PC"` — custom console name shown on the phone
- `1` Tennis · `2` Bowling · `3` Boxing · `Enter` / `A` play · `F11` fullscreen · `M` mute · `R` new PIN (on Home) · `Esc` back/exit · `Ctrl+Q` quit

> The console logs all detected LAN IPs at startup and displays them in the pairing panel. If the phone can't find the console automatically, type the IP shown there.

### Step 2: Install **LinConsole Remote** (vertical Wii Remote)
Copy `LinConsole-Android.apk` to your phone, open it in your file manager, allow *Install from this source* if prompted, then **Install → Open**.
Or via ADB: `adb install -r LinConsole-Android.apk`

Permissions: *Internet / Wi-Fi info*, *Change Wi-Fi multicast state*, *Vibrate*, *Keep screen on*. All communication stays on your local network.

The app is **locked to portrait and runs in true full screen (immersive edge-to-edge, status/navigation bars hidden)** by default. Swipe from a screen edge to briefly reveal the Android bars, or tap **FULL: ON/OFF** in the bottom bar to toggle full screen (your choice is remembered). A display cutout / punch-hole is avoided automatically. It displays a tall **vertical Wii Remote** with:
- **IR sensor bar** at the top tip (glowing red LEDs)
- **Live 3D motion-tracking panel**: rotating wireframe of the remote showing roll/pitch/yaw, plus a virtual **IR pointer crosshair** on a mini TV screen
- **Live swing arc trail** when you swing the phone
- **Circular Wii D-pad**, **+ / − / HOME**, large **A** button and lower **B** trigger
- **TENNIS / BOWLING / BOXING** selector — the remote is **only for LinSports 3D**

### Step 3: Pair (connection troubleshooting built in)
1. Keep the Linux console on the Home screen and note the **6-digit PIN**.
2. Ensure phone and PC are on the **same Wi-Fi / LAN** (no VPN, no mobile data, no guest Wi-Fi with AP isolation).
3. Open **LinConsole Remote**. Discovery now works **both ways**: the console broadcasts beacons on every LAN interface *and* answers `DISCOVER` probes from the phone with a direct unicast reply, so the console should appear within 1–2 seconds as `LINCONSOLE-PC • <PC-IP> (P0/4)`.
4. **Tap the console row** — it auto-fills the exact IP and PIN — then tap **CONNECT** (or type the IP and PIN manually).
5. Status turns green: `Paired as P1 • <IP>`, P1 LED lights up on the remote. Pairing tokens are **persisted**, so a brief Wi-Fi drop reconnects automatically without re-entering the PIN.

**If connect fails:**
- Status shows the exact reason (e.g. `Wrong PIN`, `All 4 controller slots are in use`, `Timed out connecting to ...`, `Pair failed: ...`).
- Press `R` on the Linux Home screen for a fresh PIN, then tap **CONNECT** again.
- Verify the PC IP shown in the pairing panel — a PC with Docker/VPN can have multiple IPs; use a `192.168.x.x` / `10.x.x.x` / `172.16-31.x.x` address that is on the same subnet as the phone's Wi-Fi (`Phone IP:` is shown in the app).
- Open firewall ports UDP 17910 + TCP 17911.
- Avoid router AP/client isolation; a phone hotspot shared with the PC also works.

### Step 4: Play 3D LinSports
Choose **TENNIS / BOWLING / BOXING** on the remote (or press `1`/`2`/`3` on the PC/remote). Up to 4 remotes can pair simultaneously (P1–P4).

| Sport | Tilt / D-pad | Motion tracking / swipe | Buttons |
| --- | --- | --- | --- |
| **Tennis** | Tilt / D-pad to run left & right | Swing phone (or swipe) to hit; point remote to aim | `A` / `B` swing (PC: `Space` / `Z` / `X`) |
| **Bowling** | Tilt to aim left & right | Flick forward / swing phone to roll with curve | `A` / `B` roll (PC: `Space`) |
| **Boxing** | Lean hard left/right to dodge | Swing left/right (or swipe) to punch | `A` left punch, `B` right/guard (PC: `Z` / `X`, hold `B` to block) |

`HOME` on the remote returns to the console Home screen. The phone vibrates on hits and displays live HUD text from the console.

---

## 3. Phone-only mode — **LinConsole Mobile** (no PC required)

1. Copy `LinConsole-Mobile.apk` from the release or ZIP to your phone.
2. Open it, allow *Install unknown apps* if prompted → **Install → Open**.
   - Or via ADB: `adb install -r LinConsole-Mobile.apk`
3. The app opens in **portrait** with a 3D LinSports backdrop, a **PLAY LINSPORTS** button and three sport cards: **Tennis / Bowling / Boxing**.
4. **Tap a sport to play** — the exact same 3D engine, physics, scoring and sounds as the Linux console.
5. Controls:
   - **Upper 55%** = motion/swing pad with blade trail + live tilt crosshair: swipe fast to hit/throw/punch.
   - **Lower 45%** = vertical Wii-Remote-styled panel: circular D-pad, **A** / **B**, **HOME**, sound toggle, plus 1/2/3 sport chips and RESTART.
   - **Tilt the phone** to move/aim/dodge; accelerometer + gyro + rotation vector drive low-latency motion gestures.
   - Hardware **Back** returns to the Home screen; Back again exits.
   - Best scores are saved locally; **LinConsole Mobile has no network permissions at all** (100% offline).

Both Android apps (`com.linconsole.controller` and `com.linconsole.mobile`) have separate icons and can be installed side by side.

---

## 4. Troubleshooting

**Remote app crashes on open:** fixed in v1.0.1+ — `CHANGE_WIFI_MULTICAST_STATE` declared and all multicast/sensor calls guarded. Update to v1.1.0. For diagnostics: `adb logcat -d | grep -i linconsole`.

**Connect isn't working / console not discovered:**
- Same Wi-Fi and same subnet; disable VPN / mobile data / private DNS on the phone.
- Type the exact LAN IP shown in the Linux pairing panel into **PC IP** and the 6-digit **PIN**, then tap **CONNECT** — discovery is optional.
- Allow UDP 17910 + TCP 17911 in the Linux firewall.
- If the PC has several network IPs (Docker, VPN, bridge), pick the IP on the same subnet as the phone (`Phone IP: 192.168.x.x` → PC must be `192.168.x.x`).
- Hotels/cafés often enable AP isolation; use a home router or share the phone's hotspot with the PC.
- Press `R` on the Linux Home screen to generate a new PIN and retry.

**"Rejected non-LAN connection" in the Linux log:** only private LAN IPs (`10.x`, `192.168.x`, `172.16–31.x`, `169.254.x`, `127.x`) are accepted; a VPN or public IP is refused.

**Motion / pointer not responding:**
- Ensure **MOTION: ON** in the bottom bar of the Remote app.
- Grant the app normal Wi-Fi permission so the MulticastLock works.
- Swiping the motion panel always works even on devices without a gyroscope.
- Point the phone at the TV to move the IR crosshair; hold it steady and tap the circular D-pad / A / B as needed.

**No sound:** press `M` on Linux or the sound toggle on Mobile; check the OS mixer.

**Fullscreen / resolution:** the Remote app starts in full screen; use **FULL: ON/OFF** in its bottom bar (or swipe from the screen edge) to show/hide Android system bars. On Linux press `F11`; on Wayland, exclusive fullscreen may be restricted by the desktop environment, but windowed mode works.

---

## 5. Build from source

Requires JDK 8+, `aapt2`, `d8`, `apksigner`, `keytool`, `zip`, and `android-33.jar`.

```bash
export ANDROID_JAR=/path/to/android-33.jar
bash build.sh
```
Builds `LinConsole-Desktop.jar` (`core/` + `desktop/`), `LinConsole-Android.apk` (`android/`), `LinConsole-Mobile.apk` (`core/` + `mobile/`), `LinConsole-Linux.zip`, and `release/*`.
Individual builds: `cd android && bash build.sh` or `cd mobile && bash build.sh`.
Both Android build scripts create a release keystore in `keystore/` if missing — back it up for signed upgrades.

---

## 6. Network & privacy

- **UDP 17910**: console broadcasts `BEACON` on all LAN interfaces every 1.2s and answers phone `DISCOVER` probes with a unicast `BEACON`.
- **TCP 17911**: `PAIR|deviceId|nickname|pin` → random reconnect token → `JOIN` / `STATE` (tilt, orientation, virtual IR pointer, accel, gyro, buttons) / `MOTION` / `SLICE` / `EVENT` / `PING`; console replies `HUD`, `LAUNCH`, `BUZZ`.
- Pairing tokens are kept for up to 30 minutes for automatic reconnect; PIN can be rotated anytime with `R`.
- **LinConsole Mobile requires no network permissions** — fully offline.
- No cloud, telemetry, ads, or accounts. Local network only.
