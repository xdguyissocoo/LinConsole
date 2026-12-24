package com.linconsole.core;

/** Services the console/mobile shell provides to games. */
public interface GameContext {
    int width();
    int height();
    ControllerInput[] controllers();
    ControllerInput primary();
    void sound(String name);
    default void sound(String name, boolean go) { sound(go ? "go" : name); }
    void buzz(int slot, int ms);
    void buzzAll(int ms);
    void hud(String l1, String l2, String l3);
    int getBest(String key, int def);
    void setBest(String key, int val);
    void goHome();
}
