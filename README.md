# Thorium

A Fabric mod that replaces Minecraft's terrain renderer to raise the frame rate, with its core written in Rust.
It is built for older graphics cards, including Macs limited to OpenGL 4.1.

**Minecraft 26.4 / 26.4.1**, Java 25, Fabric Loader and Fabric API. Needs Minecraft's OpenGL backend.
If Sodium is installed, Sodium draws the terrain instead.

## Build

    ./gradlew build

The jar lands in `build/libs/`. It packs the compiled Rust core from `native/prebuilt/`. After changing anything in
`native/src/`, run `native/build-all.sh` first (needs Rust, cargo-zigbuild and zig).

## Layout

- `src/` - the mod (Java)
- `native/src/` - the Rust core: mesh building, culling, OpenGL drawing, shaders
- `tools/benchbed/` - the test mod used to measure frame rate

## What it does besides terrain

- Clouds: only those near the view go to the graphics card, merged into larger faces
- Animated block textures: those in view update as usual, the rest five times a second
- Skips the dark screen edges (vignette) while they are too faint to see

Not working on 26.4 yet: entity face culling, particle culling and skipping sounds out of earshot.
