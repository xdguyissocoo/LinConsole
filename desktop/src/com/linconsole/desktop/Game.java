package com.linconsole.desktop;

import java.awt.Color;
import java.awt.Graphics2D;

public interface Game {
    String id();
    String title();
    String subtitle();
    Color accent();
    /** Short control hint displayed on the phone remote. */
    String controlHint();

    void init(ConsoleContext ctx);
    void update(double dt, ConsoleContext ctx);
    void render(Graphics2D g, int w, int h, ConsoleContext ctx);

    /** Discrete controller message: MOTION(type, power, x, y), EVENT(name, value), TAP. */
    void onControllerEvent(int slot, String type, String[] args, ConsoleContext ctx);
    void onKeyDown(int keyCode, ConsoleContext ctx);
    void onKeyUp(int keyCode, ConsoleContext ctx);
    void onMousePressed(int x, int y, ConsoleContext ctx);
    void onMouseDragged(int x, int y, ConsoleContext ctx);
    void onMouseReleased(int x, int y, ConsoleContext ctx);
    void dispose();
}
