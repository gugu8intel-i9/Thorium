For Minecraft 26.4 and 26.4.1.

**Install:** download the jar below, then either
- double-click it (needs Java) to add a "Thorium" entry to the Minecraft launcher, or
- put it in your `mods` folder, with Fabric Loader and Fabric API.

**New in 8.8.0**
- Minecraft starts faster with Thorium: 10.6 seconds to the title screen on the test machine, against 15.6 without the mod and 15.6 with 8.7.0 (average of three starts each).
- Everything about the land now runs in the Rust core: chunks, meshes, what is hidden, graphics memory and drawing. The clouds and the auto-tune moved there too. It looks the same, and the frame rate is the same or slightly better.
- Auto-tune no longer waits 40 seconds after rebuilding the world on newer graphics cards.
- "GPU Culling" and "Native Core" are gone from the settings: the Rust core is always used.
- Not tested on a Mac.
