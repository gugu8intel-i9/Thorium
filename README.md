# Thorium

A fast Minecraft client. It replaces Minecraft's world drawing to raise the frame rate, with its core written in Rust,
and adds a menu full of HUD items and extras. It is built for older graphics cards, including Macs limited to OpenGL 4.1.

How to use everything: the [wiki](https://github.com/gugu8intel-i9/thorium/wiki).

## Install

Download the jar from the [latest release](https://github.com/gugu8intel-i9/thorium/releases/latest).

- **As a client:** double-click the jar (needs Java on the computer). It adds a "Thorium" entry to the normal Minecraft
  launcher, with Fabric and Fabric API set up in a folder of its own.
- **As a mod:** put the jar in the `mods` folder with Fabric Loader and Fabric API.

**Minecraft 26.4 / 26.4.1**, Java 25 (the launcher brings its own). Needs Minecraft's OpenGL backend.
If Sodium is installed, Sodium draws the world instead.

## The menu: Right Shift

| | |
|---|---|
| HUD | FPS, clicks, ping, coordinates, keystrokes, armour, potion effects, frame graph, clock, day, speed, arrows, combo, hit distance, server, memory, play time |
| Game | Zoom (hold C, scroll to change), always sprint |
| Looks | Fullbright, time of day, weather, crosshair, block outline, low fire, hide parts of the screen, your own name |
| Chat | Times, joined repeats, click to copy |
| Speed | The settings that decide the frame rate |
| Profiles, Colours | Named sets of settings; light or dark menu and its main colour |

The menu and HUD are drawn as glass: the world behind them is blurred, only where there is glass. "Blur behind glass"
in the Colours tab turns that off. Minecraft's hotbar and chat are glass too; "Glass hotbar and chat" under
Looks gives back the normal ones. "Glass Minecraft menus" does the same for Minecraft's own buttons,
inventories, tooltips and pop-ups. All text, Minecraft's included ("Rounded text" turns that part off), uses [Comfortaa](https://github.com/googlefonts/comfortaa) (SIL Open Font License).

"Move HUD" drags, snaps and resizes everything on screen. Anything switched off costs nothing.
Some servers have rules about fullbright; check before using it there.

## Build

    ./gradlew build

The jar lands in `build/libs/`. It packs the compiled Rust core from `native/prebuilt/`. After changing anything in
`native/src/`, run `native/build-all.sh` first (needs Rust, cargo-zigbuild and zig).

## Layout

- `src/main/` - the mod (Java); `client/` in it is the menu, HUD and extras
- `src/installer/` - what runs when the jar is double-clicked
- `native/src/` - the Rust core: everything about the land (chunks, meshes, what is hidden, graphics memory, drawing),
  clouds, finding the fastest settings, smaller copies of textures
- `tools/benchbed/` - the test mod used to measure frame rate

## What it does besides terrain

- Starts faster: block shapes are worked out on all cores, classes are loaded ahead of time, updates for old worlds are
  prepared only when an old world is opened, and the loading screen doesn't fade
- Clouds: only those near the view go to the graphics card, merged into larger faces
- Animated block textures: those in view update as usual, the rest five times a second
- Skips the dark screen edges (vignette) while they are too faint to see

## Building

`./gradlew build` with Java 25. It also runs the tests, the compiler's warnings, Error Prone, SpotBugs, PMD, Checkstyle
and the formatter, and fails on anything they find.

Each new version is published to [GitHub Packages](https://github.com/gugu8intel-i9/thorium/packages) as `dev.thorium:thorium`.

For CurseForge, `./gradlew curseforgeJar` makes the jar without the double-click installer, which its rules don't allow.
