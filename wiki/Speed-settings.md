The **Speed** tab has the settings people change most. **All speed settings** opens the full list, which is also in Minecraft's Video Settings under **Thorium...**.

The starting values suit most computers.

## The Speed tab

| Setting | What it does | Starts at |
|---|---|---|
| Fast world drawing | Thorium draws the world. Needs a restart | On |
| Skip what hills hide | Doesn't draw land hidden behind hills and walls | On |
| Skip hidden mobs and chests | Doesn't draw mobs, chests and signs behind blocks | On |
| Steadier ping | On servers, slows chunk downloads only while they clog your connection, so ping stays low | On |
| Simpler far chunks from | Land further than this is built simpler | 48 blocks |
| Grass and flowers up to | Small plants further than this are not drawn | 64 blocks |
| Particles up to | Particles further than this are not drawn | 48 blocks |
| FPS in the background | Frame limit while you use another window | 30 |

**Smooth Frames**, in the full list, puts drawing before chunk loading when the processor is busy, so there are fewer stutters. It starts on, and changing it needs a restart.

**Keep Still Land**, also in the full list, shows the finished land again between game ticks while you stand still, instead of drawing it again. It looks the same. It starts on.

## For more FPS

Try these in order, and check your FPS after each one:

1. Turn VSync off.
2. Lower Minecraft's render distance.
3. Set Clouds to Fast or Off.
4. Lower **Simpler far chunks from** and **Grass and flowers up to**.

`/thorium cost` shows which part of the picture takes the most time on your computer. See [[Commands]].

## Auto-tune

About 20 seconds after you first join a world, Thorium tries a few ways of drawing it and keeps the fastest. It does this once per graphics card. Run it again with `/thorium tune`. The newest graphics cards don't need it.
