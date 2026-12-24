LinConsole 1.1.0 - Linux Desktop Console (3D LinSports)
=======================================================

Requirements: Java 8+ (Java 17 recommended), X11 or Wayland desktop, same Wi-Fi/LAN as phone (Remote mode).

Run:
  chmod +x run-linconsole.sh
  ./run-linconsole.sh

Or double-click LinConsole.desktop from your file manager (mark as executable/trusted).
Optional: --name "MY-PC" sets the console name shown on the phone.

Included in this ZIP:
  LinConsole-Desktop.jar   Full-screen 3D LinSports console (Tennis / Bowling / Boxing)
  run-linconsole.sh        Launcher script
  LinConsole.desktop       Desktop menu entry
  LinConsole-Android.apk   LinConsole Remote (vertical Wii motion remote for this PC)
  LinConsole-Mobile.apk    LinConsole Mobile (play 3D LinSports on the phone alone, no PC needed)
  INSTALL.md               Complete installation & connection troubleshooting guide

Controller setup (Linux + vertical Wii Remote):
  1. Start LinConsole on your Linux PC (it opens full-screen automatically).
  2. Note the 6-digit PIN and the PC LAN IP(s) shown on the console home screen.
  3. Install LinConsole-Android.apk on your phone (same Wi-Fi/LAN, portrait mode).
  4. Open LinConsole Remote (portrait full screen; swipe edge or tap FULL to toggle)
     -> tap the discovered console (or type the exact PC IP) and enter the 6-digit PIN.
     Status turns green when paired; tokens auto-rejoin.
  5. Choose TENNIS / BOWLING / BOXING on the remote (or press 1 / 2 / 3) and play
     with tilt, point-to-aim IR pointer and swing/punch/throw motion tracking!

Phone-only setup (Mobile):
  Install LinConsole-Mobile.apk and open it in portrait -> tap PLAY LINSPORTS or a
  sport card -> swipe the upper motion pad, tilt to move/aim/dodge, and use the
  vertical Wii-style D-pad / A / B buttons. No pairing or PC needed.

Desktop keys (also playable without a phone):
  Left/Right = move / aim / dodge
  Enter / A  = play / swing
  Space      = action (hit / roll)
  1 / 2 / 3  = choose sport (Tennis / Bowling / Boxing)
  Z / X      = left / right punch (hold B or X to guard in Boxing)
  Esc        = back to home / quit from home
  F11        = toggle fullscreen
  M          = mute/unmute
  R          = new pairing PIN (on home screen)
  Ctrl+Q     = quit

Network (Remote mode): UDP 17910 (bidirectional LAN discovery), TCP 17911 (paired controller channel).
Allow these ports in your firewall; only private LAN IPs are accepted.
Local network only; pairing requires the 6-digit PIN and a persisted random session token.
See INSTALL.md for detailed setup, controls and troubleshooting.
