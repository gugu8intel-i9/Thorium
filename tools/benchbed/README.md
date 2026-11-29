# Benchbed

A renderer-neutral benchmark mod: pins the camera at one spot, freezes the world (noon, no mobs, no random ticks),
logs the frame rate each second and GPU time per part of the frame, then quits.

`run.sh <label> <mod jar name> <warmup s> <seconds> [mac]` runs it under Xvfb at 1920x1080. `mac` limits OpenGL to 4.1
like Thorium's macOS path. Expects the mod jars in a `dl/` folder and a saved world copy in `world_base/` next to it
(edit the paths at the top).
