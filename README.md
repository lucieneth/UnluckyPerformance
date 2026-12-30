<div align="center">

<h1><img src=".github/assets/logo.png" alt="Unlucky Performance" width="600" /></h1>

**More FPS for Minecraft, set up right in Video Settings.**

[![Release](https://img.shields.io/github/v/release/lucieneth/UnluckyPerformance?style=for-the-badge&color=8b5cf6&label=download)](https://github.com/lucieneth/UnluckyPerformance/releases/latest)
[![Minecraft](https://img.shields.io/badge/minecraft-26.4.1-62b47a?style=for-the-badge)](https://www.minecraft.net/)
[![Fabric](https://img.shields.io/badge/fabric-0.20.1%2B-dbd0b4?style=for-the-badge)](https://fabricmc.net/use/)
[![License](https://img.shields.io/badge/license-CC0--1.0-3b82f6?style=for-the-badge)](LICENSE)

</div>

---

## What is this?

The performance modules of [Unlucky Client](https://github.com/lucieneth/UnluckyUtilityMod) as a small
mod of their own. It only changes how your game draws the world. There is no Mod Menu to install and
nothing to edit by hand.

It is built to run next to [Sodium](https://modrinth.com/mod/sodium), and most of the gain needs it.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft 26.4.1.
2. Put [Fabric API](https://modrinth.com/mod/fabric-api), Sodium (recommended) and the
   [Unlucky Performance jar](https://github.com/lucieneth/UnluckyPerformance/releases/latest) in your `mods` folder.
3. Start the game and open **Options → Video Settings**.
   - With Sodium, look for **Unlucky Performance** in the list on the left.
   - Without Sodium, press **Unlucky Performance...** at the top.

> [!IMPORTANT]
> **Everything is off until you turn it on.** For the most FPS, turn on **Fast terrain**, **Frame saver**
> and **Whole frames**, turn VSync off, and restart the game once.

## What's in it

| Feature | What it does | Good to know |
| --- | --- | --- |
| **Fast terrain** | Doesn't draw terrain, mobs and chests that are behind hills, trees and walls, and uses a cheaper shader for blocks | Needs Sodium. Colours can differ very slightly |
| **Frame saver** | Skips and reuses work between frames, such as the HUD, distant checks and light | |
| **Whole frames** | Hands finished frames to the monitor in a cheaper way, without tearing when VSync is off | Needs Vulkan and a restart. Depends on your graphics card |
| **Geometry cache** | Reuses the shape of item frames, chests, signs and beds until they change | Helps in storage rooms |
| **Multi-threading** | Prepares mobs, items and particles on several CPU cores | Helps with crowds |
| **Item frames** | Leaves out item frames that are far away | You choose the distance |
| **Auto render distance** | Changes the render distance to hold an FPS target | |
| **Unfocused FPS** | Limits FPS while you're in another window | |

Fast terrain, Frame saver, Geometry cache and Multi-threading have **Only when it helps**, on by default. They measure
your frame times with themselves on and off now and then, and rest while they make nothing faster.

## How much does it help?

Measured on one PC: Ryzen 7 7800X3D, RTX 2070 SUPER, 2560x1440, Vulkan, with Sodium, standing still.
Your numbers will differ, and slower or newer graphics cards may gain less.

| Scene | Render distance | Sodium | + Fast terrain, Frame saver, Whole frames | Gain |
| --- | --- | --- | --- | --- |
| Dark forest | 32 | 569 FPS | 1636 FPS | +188% |
| Plains | 32 | 764 FPS | 1556 FPS | +104% |
| Dark forest | 16 | 874 FPS | 1614 FPS | +85% |
| Plains | 16 | 913 FPS | 1627 FPS | +78% |
| Mountains | 16 | 904 FPS | 1442 FPS | +60% |
| Jungle | 16 | 1090 FPS | 1688 FPS | +55% |
| Cave | 16 | 1424 FPS | 1954 FPS | +37% |

These were measured with the same code inside Unlucky Client. Fast terrain gains less while you move
fast, and next to nothing on an elytra with rockets.

### Measure it on your PC

Open **Video Settings → Unlucky Performance → Run benchmark...** from the title screen. With Sodium, it's
on the mod's *World and frames* page.

The benchmark is the same for everybody: it makes a temporary world from a fixed seed, visits the same five
places with the same video settings, and measures your FPS without and with the mod, standing still and looking
around.

1. Close everything else: browser, Discord, launchers, videos, recording and overlays. Plug in a laptop.
2. If the page asks for a restart, press **Close the game** and start it again yourself. The page opens by itself.
3. Press **Start** and leave the mouse and keyboard alone for about 10 minutes. Esc stops it.

At the end you get a table with a **Copy result** button that also copies your hardware, resolution and game version.
Only compare results with the same resolution. Your settings come back and the world is deleted, even if the
game closes in the middle. Nothing is uploaded.

## Works with

- **Iris:** Fast terrain, Geometry cache and Multi-threading are meant to switch themselves off while a shader
  pack is on. This hasn't been tested with real shader packs yet.
- **Unlucky Client:** it already has all of this, so this mod does nothing while the client is installed.
- **Servers:** it is client-side only and sends nothing to the server.

Found a problem? [Open an issue](https://github.com/lucieneth/UnluckyPerformance/issues) and say which
features were on, your graphics card and your other mods.

## Build it yourself

Needs Java 25.

```sh
./gradlew build                              # the jar ends up in build/libs
./gradlew runClientGameTest                  # starts the game and tests every feature
./gradlew runClientGameTest -PwithSodium     # the same with Sodium
```

## License

[CC0-1.0](LICENSE). Do what you like with it.
