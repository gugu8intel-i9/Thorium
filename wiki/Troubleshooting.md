## Is Thorium drawing the world?

Press **F3** and find the line that starts with `Terrain:`.

| It says | Meaning |
|---|---|
| `Thorium ... renderer` | Thorium is drawing the world |
| `Sodium renderer` | Sodium is installed, so it draws the world instead. Remove Sodium to use Thorium's |
| `vanilla renderer` | Minecraft is drawing the world. See below |

If it says vanilla, check that **Fast world drawing** is on in the Speed tab, that Minecraft uses its OpenGL backend, and restart the game.

## Low FPS

The `Limit:` line in F3 says what is holding you back:

- **Graphics card:** lower the render distance, and set Clouds to Fast or Off.
- **Processor:** lower the simulation and entity distance.
- **Frame limit or vsync:** turn VSync off and raise Max Framerate.

Then see [[Speed settings|Speed-settings]]. On a Mac, F3 also shows whether macOS really turned VSync off.

## The installer says it can't find the Minecraft launcher

Open the Minecraft launcher once, close it, and double-click the jar again.

## Double-clicking the jar does nothing

Java isn't installed on the computer, or you have the CurseForge jar. Install Java, or use Thorium [[as a mod|Install]].

## Redstone acts differently

Turn off **Fast Redstone** in all speed settings. Rare builds that depend on exact update order can behave differently with it.

## Start fresh

Close the game and delete these from the `config` folder:

- `thorium.json`: speed settings
- `thorium-client`: menu settings, HUD places and profiles
- `thorium-cache`: saved sounds; made again by itself

## Not working on 26.4 yet

- Skipping mob faces that point away from you
- Skipping particles you can't see
- Skipping sounds out of earshot

## Report a problem

[Open an issue](https://github.com/gugu8intel-i9/Thorium/issues) with your computer, graphics card, a screenshot of F3, and `logs/latest.log` from the game folder.
