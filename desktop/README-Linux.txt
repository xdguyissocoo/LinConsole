LinConsole 1.0.1 - Linux Desktop Console
========================================

Requirements: Java 8+ (Java 17 recommended), X11 or Wayland desktop, same Wi-Fi/LAN as phone (Remote mode).

Run:
  chmod +x run-linconsole.sh
  ./run-linconsole.sh

Or double-click LinConsole.desktop from your file manager (mark as executable/trusted).
Optional: --name "MY-PC" sets the console name shown on the phone.

Included in this ZIP:
  LinConsole-Desktop.jar   Full-screen Linux console + all 3 games
  run-linconsole.sh        Launcher script
  LinConsole.desktop       Desktop menu entry
  LinConsole-Android.apk   LinConsole Remote (phone as Wii-style controller for this PC)
  LinConsole-Mobile.apk    LinConsole Mobile (play all games on the phone alone, no PC needed)
  INSTALL.md               Complete installation & troubleshooting guide for all apps

Controller setup (Linux + Remote):
  1. Start LinConsole on your Linux PC (it opens full-screen automatically).
  2. Note the 6-digit PIN shown on the console home screen.
  3. Install LinConsole-Android.apk on your phone (same Wi-Fi/LAN).
  4. Open LinConsole Remote -> tap the discovered LINCONSOLE-PC console (or enter the PC IP)
     and enter the 6-digit PIN.
  5. Pick Fruit Slice, LinSports (Tennis/Bowling/Boxing) or Turbo Kart!

Phone-only setup (Mobile):
  Install LinConsole-Mobile.apk and open it -> tap any game card -> swipe the upper pad,
  tilt to steer/aim, and use the on-screen D-pad / A / B buttons. No pairing or PC needed.

Desktop keys (also playable without a phone):
  Left/Right = select game / steer / move
  Enter / A  = play / use item / swing
  Space      = action
  1 / 2 / 3  = launch game or choose sport
  Esc        = back to home / quit from home
  F11        = toggle fullscreen
  M          = mute/unmute
  R          = new pairing PIN (on home screen)
  Ctrl+Q     = quit

Network (Remote mode): UDP 17910 (LAN discovery), TCP 17911 (paired controller channel).
Local network only; pairing requires the 6-digit PIN and a random session token.
See INSTALL.md for detailed setup, controls and troubleshooting.
