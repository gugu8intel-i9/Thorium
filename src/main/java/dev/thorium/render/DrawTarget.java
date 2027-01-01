package dev.thorium.render;

/** What to draw into: GL names of the textures, and of the sky picture terrain fades into or 0. */
public record DrawTarget(int color, int depth, int width, int height, int sky) {}
