You need Java 25.

    ./gradlew build

The jar lands in `build/libs/`. The build also runs the tests, the compiler's warnings, Error Prone, SpotBugs, PMD, Checkstyle and the formatter, and fails on anything they find.

For CurseForge, `./gradlew curseforgeJar` makes the jar without the double-click installer.

## The Rust core

The jar packs the compiled Rust core from `native/prebuilt/`. After changing anything in `native/src/`, run `native/build-all.sh` first. It needs Rust, cargo-zigbuild and zig.

## Where things are

| Folder | What is in it |
|---|---|
| `src/main/` | The mod, in Java. `client/` is the menu, HUD and extras |
| `src/installer/` | What runs when the jar is double-clicked |
| `native/src/` | The Rust core: the land, from building chunks to drawing it, the clouds and the auto-tune |
| `tools/benchbed/` | The test mod used to measure frame rate |
| `wiki/` | These pages. Change them there, not on the wiki itself |

## Releases

Changing `version` in `gradle.properties` on `main` builds the jar, publishes the package and makes a release.
