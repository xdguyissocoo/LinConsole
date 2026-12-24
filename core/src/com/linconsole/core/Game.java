package com.linconsole.core;

public interface Game {
    String id();
    String title();
    String subtitle();
    Color accent();
    String controlHint();

    void init(GameContext ctx);
    void update(double dt, GameContext ctx);
    void render(GCanvas g, int w, int h, GameContext ctx);
    void onControllerEvent(int slot, String type, String[] args, GameContext ctx);
    void onKeyDown(int keyCode, GameContext ctx);
    void onKeyUp(int keyCode, GameContext ctx);
    void onPointer(int type, float x, float y, GameContext ctx);
    void dispose();
}
