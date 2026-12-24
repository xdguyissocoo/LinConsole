package com.linconsole.core;

/** Platform-neutral font descriptor. */
public final class Font {
    public final int size;
    public final boolean bold;
    public Font(int size, boolean bold) { this.size = Math.max(6, size); this.bold = bold; }
}
