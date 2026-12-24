# LinConsole — Installation & Setup Guide

LinConsole ships as **three apps** (plus source and launcher files). Pick the mode you want — you can install both Android apps on the same phone if you like.

| App / file | Runs on | What it does |
| --- | --- | --- |
| `LinConsole-Linux.zip` (contains `LinConsole-Desktop.jar`, `run-linconsole.sh`, `LinConsole.desktop`, both APKs) | Linux desktop / laptop / mini-PC | Full-screen console with **Fruit Slice**, **LinSports** (Tennis, Bowling, Boxing) and **Turbo Kart** |
| `LinConsole-Android.apk` (**LinConsole Remote**) | Android phone (API 21+) | Turns your phone into a Wii-style motion remote for the Linux console over local Wi-Fi/LAN |
| `LinConsole-Mobile.apk` (**LinConsole Mobile**) | Android phone (API 21+) | **Phone-only mode**: plays all three games entirely on your phone, no PC or pairing required |

Download everything from the latest release: https://github.com/xdguyissocoo/LinConsole/releases/latest

---

## 1. Requirements

### For the Linux console
- Linux with a graphical desktop (X11 or Wayland), any modern x86-64 / ARM64 PC
- **Java 8 or newer** (Java 17 recommended):
  - Debian/Ubuntu: `sudo apt update && sudo apt install -y openjdk-17-jre`
  - Fedora: `sudo dnf install -y java-17-openjdk`
  - Arch: `sudo pacman -S jre-openjdk`
  - Or install a JRE from https://adoptium.net
  - Check with: `java -version`
- Same Wi-Fi / Ethernet LAN as the phone (for Remote mode). UDP `17910` and TCP `17911` must be allowed by your local firewall if you use one.

### For the Android apps
- Android **5.0 (API 21) or newer**
- For **LinConsole Remote**: Wi-Fi enabled and connected to the **same network** as the Linux PC
- For **LinConsole Mobile**: no network or pairing needed (accelerometer + touch; vibration optional)
- Both APKs are signed with a self-signed release key so Android will ask you to allow *Install unknown apps*.

---

## 2. Quick install — Console + Phone Remote (recommended TV/living-room setup)

### Step 1: Start the Linux console
```bash
unzip LinConsole-Linux.zip -d ~/linconsole
cd ~/linconsole
chmod +x run-linconsole.sh
./run-linconsole.sh
```
The console opens in **true full-screen** (no window borders) with a boot splash, three game cards, a pairing panel showing a **6-digit PIN**, the LAN IP, and four controller slots (P1–P4).

Useful launcher flags/keys:
- `./run-linconsole.sh --name "MY-PC"` — custom console name shown on the phone
- `F11` toggle fullscreen · `M` mute · `R` new PIN (on Home) · `Ctrl+Q` quit · `Esc` back/exit

Tip: you can also double-click `LinConsole.desktop` from a file manager (mark it executable/trusted if prompted).

### Step 2: Install **LinConsole Remote** on the phone
**From the ZIP or release page**, copy `LinConsole-Android.apk` to your phone (USB, file share, browser download, etc.), then:
1. Open the file in your file manager.
2. If Android blocks it, tap **Settings → Allow from this source** for your file manager/browser and retry.
3. Tap **Install** → **Open**.

**Optional via ADB** (phone connected with USB debugging enabled):
```bash
adb install -r LinConsole-Android.apk
```

App permissions it needs: *Wi-Fi information* (LAN check), *Vibrate*, *Keep screen on*. All traffic stays on your local network.

### Step 3: Pair the phone
1. Keep the Linux console on the **Home screen** and note the 6-digit PIN in the **PAIR PHONE CONTROLLER** box.
2. Make sure phone and PC are on the **same Wi-Fi / LAN** (not a guest Wi-Fi with client isolation, and not mobile data).
3. Open **LinConsole Remote**. Within ~1–2 seconds the discovered console appears in the list as `LINCONSOLE-PC • <PC-IP> (P0/4 connected)`.
4. **Tap the console row** — it fills in the IP and PIN — then tap **CONNECT**. (Or type the PC IP and 6-digit PIN manually.)
5. Status turns green: `Paired as P1!`, P1 LED lights up on the virtual remote, and the console logs the connection with a sound.
6. The phone reconnects automatically using a saved pairing token if the app is reopened. To pair again, press `R` on the Linux console for a fresh PIN.

### Step 4: Play
Pick a game on the Linux screen with arrows/Enter or click a card — or tap **FRUIT SLICE / LINSPORTS / TURBO KART** on the phone's quick-launch row. Up to **4 phones** can pair at once (P1–P4). The phone shows live HUD text and buzzes on hits.

---

## 3. Phone-only install — **LinConsole Mobile** (no PC required)

1. Copy `LinConsole-Mobile.apk` from `LinConsole-Linux.zip` or the release page to your phone.
2. Open it and allow **Install unknown apps** if prompted → **Install** → **Open**.
   - Or via ADB: `adb install -r LinConsole-Mobile.apk`
3. The app opens full-screen in landscape with three game cards: **FRUIT SLICE**, **LINSPORTS**, **TURBO KART**.
4. **Tap any card to play.**
5. Controls (same games, same physics, same sounds as the console version):
   - **Upper 62% of screen** = motion / slice pad — swipe fast to slice fruits, swing to hit/throw/punch, shake (or swipe) to drift-boost in Turbo Kart.
   - **Lower bar** = virtual Wii remote — D-pad (move/aim/steer), **A** and **B** (action/items/sports), **HOME** (back to game menu), **♪** (mute/unmute sound).
   - **Tilt the phone** for analog steering and aiming (accelerometer; gyro adds shake detection).
   - Hardware **Back** returns to the Home screen; Back again exits.
   - Best scores are saved locally on the phone.

No login, no internet permission, no pairing, no PC needed.

### Installing both Android apps
`LinConsole Remote` (`com.linconsole.controller`) and `LinConsole Mobile` (`com.linconsole.mobile`) are separate apps with separate icons, so both can be installed side by side. Use **Mobile** for solo play anywhere and **Remote** when you want to play on your Linux TV/PC screen.

---

## 4. Controls reference

### Fruit Slice (Fruit Ninja-style)
| Action | Linux + Remote | LinConsole Mobile |
| --- | --- | --- |
| Slice fruits | Fast swipe on phone pad, or drag mouse on PC | Fast swipe on upper pad |
| Wildcard slash | Shake / swing phone, `Space` or `A` on PC | Shake phone or tap `A`/`B` |
| Restart after Game Over | `A` / `HOME` / `Space` | Swipe or tap `A` |

Slice 2+ fruits in one swipe for a combo bonus. **Avoid bombs** (one bomb ends the game) and don't let fruits fall (3 lives).

### LinSports
Pick a sport with `1` Tennis, `2` Bowling, `3` Boxing (on the phone: D-pad/Event or swipe; on PC: number keys `1`/`2`/`3`).

| Sport | Tilt / D-pad | Motion / swipe | Buttons |
| --- | --- | --- | --- |
| **Tennis** | Move left/right | Swing phone or swipe to hit | `A` / `B` swing (PC: `Space`, `Z`, `X`) |
| **Bowling** | Aim left/right | Flick upward / swing forward to roll | `A` / `B` roll (PC: `Space`) |
| **Boxing** | Lean hard to dodge | Swing left/right to punch | `A` left punch, `B` right/guard (PC: `Z` / `X`) |

### Turbo Kart (Mario Kart-style)
| Action | Linux + Remote | LinConsole Mobile |
| --- | --- | --- |
| Steer | Tilt phone, D-pad, or PC arrow keys / `A` `D` | Tilt phone or D-pad |
| Use item | `A` / tap, or `Space` / `Enter` on PC | `A` / tap |
| Drift boost | Shake / swing phone when steering | Shake or swipe on upper pad |
| Brake | `B` / Down | `B` / Down |

3 laps, 6 racers, item boxes (Turbo Boost, Shell, Banana), coins, minimap. Auto-throttle keeps the kart moving.

### Remote app virtual remote (bottom panel)
D-pad = directions · **A** / **B** = action · **+** = + · **−** = − · **H** = HOME (back to console Home). Tilt bubble level shows phone roll/pitch in real time.

---

## 5. Troubleshooting

**LinConsole Remote crashes immediately on open (fixed in v1.0.1):**
- Update to the latest APK — v1.0.0 was missing the `CHANGE_WIFI_MULTICAST_STATE` permission required for Wi-Fi multicast discovery. v1.0.1 declares it and guards all sensor/multicast calls.
- If it still fails, install with `adb logcat -d | grep -i linconsole` and check for a `SecurityException` or `ClassNotFoundException`.

**Phone doesn't see the console in the discovery list:**
- Verify both devices are on the **same Wi-Fi network**; disable VPN, mobile data, and "Private/DNS" filtering on the phone.
- Many hotels, cafés and guest networks block device-to-device traffic (AP isolation). Use a home router or a phone hotspot shared by both devices.
- Check Linux firewall: `sudo ufw allow 17910/udp && sudo ufw allow 17911/tcp` (or equivalent on your distro).
- You can bypass discovery by typing the PC's LAN IP shown on the Linux Home screen into the **PC IP** field and tapping **CONNECT**.
- On Android, Wi-Fi multicast requires Wi-Fi to be on; the app acquires a MulticastLock automatically.

**"Pair failed" / wrong PIN:**
- The PIN changes every time you press `R` on the Linux Home screen, and on every console restart. Use the PIN currently displayed on the TV/PC.
- Only 4 controllers can pair at once. Disconnect one or restart the console to free a slot.
- If a stale token exists, tap **DISCONNECT** in the Remote app and re-pair with the PIN.

**"Rejected non-LAN connection" in the Linux log:**
- The console intentionally only accepts connections from private LAN IPs (192.168.x.x, 10.x.x.x, 172.16–31.x.x). VPNs, loopback and public IPs are refused.

**No sound:**
- Press `M` on the Linux console (or the **♪** button in LinConsole Mobile) to mute/unmute. On Linux, check that your audio output isn't muted in the OS mixer.

**Phone tilt / motion not responding:**
- In **LinConsole Remote**, make sure **MOTION: ON** is shown in the bottom bar; tap it to toggle.
- In **LinConsole Mobile**, shake/swipe also triggers every motion action, so all games remain playable even on devices without a gyroscope.
- Swiping the pad always works regardless of sensors.

**Console won't go full-screen / wrong resolution:**
- Press `F11` to toggle fullscreen. On Wayland some desktop environments restrict exclusive fullscreen; windowed mode still works. Use `run-linconsole.sh` from a real graphical session (not SSH without X forwarding).

**Java not found on Linux:**
- Install a JRE (see Requirements) and re-run `./run-linconsole.sh`.

---

## 6. Build from source

Requires JDK 8+, `aapt2`, `d8`, `apksigner`, `keytool`, `zip`, and `android-33.jar`.

```bash
export ANDROID_JAR=/path/to/android-33.jar
bash build.sh
```

This builds:
- `LinConsole-Desktop.jar` (shared `core` + `desktop` sources)
- `LinConsole-Android.apk` (Remote: `core` not needed, `android/` sources)
- `LinConsole-Mobile.apk` (Mobile: `core` + `mobile/` sources)
- `LinConsole-Linux.zip`, `release/LinConsole-Source.zip`, and copies to `release/`

Individual builds: `cd android && bash build.sh` or `cd mobile && bash build.sh`.
Both Android build scripts generate a release keystore in their `keystore/` folder if one doesn't exist — back it up if you plan to sign future updates with the same key (Android requires matching signatures for in-place upgrades).

---

## 7. Network & privacy

- **UDP 17910**: console broadcasts `BEACON` (name, port, device ID, PIN, active game, used slots) ~every 1.2 s.
- **TCP 17911**: `PAIR` with 6-digit PIN → random session token → `JOIN` / `STATE` / `MOTION` / `SLICE` / `EVENT` / `PING`; console replies `HUD`, `LAUNCH`, `BUZZ`.
- **LinConsole Mobile** requires **no network permissions at all** — it is 100% offline.
- No cloud services, telemetry, ads, or accounts. Use on your own trusted local network.
