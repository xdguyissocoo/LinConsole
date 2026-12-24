LinConsole 1.0.0 - Linux Desktop Console
========================================

Requirements: Java 8+ (Java 17 recommended), X11 or Wayland desktop, same Wi-Fi/LAN as phone.

Run:
  chmod +x run-linconsole.sh
  ./run-linconsole.sh

Or double-click LinConsole.desktop from your file manager (mark as executable/trusted).
Optional: --name "MY-PC" sets the console name shown on the phone.

Controller setup:
  1. Start LinConsole on your Linux PC (it opens full-screen automatically).
  2. Note the 6-digit PIN shown on the console home screen.
  3. Install LinConsole-Android.apk on your phone (same Wi-Fi/LAN).
  4. Open LinConsole Remote -> tap the discovered LINCONSOLE-PC console (or enter the PC IP)
     and enter the 6-digit PIN.
  5. Pick Fruit Slice, LinSports (Tennis/Bowling/Boxing) or Turbo Kart!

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

Network: UDP 17910 (LAN discovery), TCP 17911 (paired controller channel).
Local network only; pairing requires the 6-digit PIN and a random session token.
