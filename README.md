# ShrubLandmarks

Named places for [Paper](https://papermc.io) servers. Pin them on your web map and follow an arrow back to them.

[![A player follows the action bar arrow across a map to the market](docs/film.gif)](https://tann2019.github.io/shrub-landmarks/)

**[Try the interactive guide](https://tann2019.github.io/shrub-landmarks/)**, with a map you can walk around on.

## Install

1. Download the jar from [Releases](https://github.com/Tann2019/shrub-landmarks/releases/latest).
2. Put it in your server's `plugins` folder. For pins on a web map, add [squaremap](https://modrinth.com/plugin/squaremap) too. Everything else works without it.
3. Restart.

It needs Paper 26.3 and Java 25. Players don't install anything.

## How it works

- Stand somewhere and type `/landmark add farm Wheat Farm`.
- `/landmark list` shows every landmark, nearest first, with the distance and direction.
- `/landmark go wheat` puts an arrow above your hotbar that points the way and counts down the metres until you arrive.
- With squaremap, each landmark gets a colored pin on the web map. There are seven kinds: base, shop, farm, portal, village, build and spot.
- `/landmark private <name>` hides one from the map and from everyone but you and admins.

## Commands

| Command | Who | What it does |
| --- | --- | --- |
| `/landmark add <type> <name>` | everyone | Adds one where you stand |
| `/landmark list [type, player or mine]` | everyone | Lists landmarks, nearest first |
| `/landmark go <name>`, `/landmark stop` | everyone | Starts or stops the arrow |
| `/landmark private <name>`, `/landmark public <name>` | owner, admins | Hides or shares it |
| `/landmark move <name>`, `/landmark remove <name>` | owner, admins | Moves it to where you stand, or deletes it |
| `/landmark reload` | admins | Reloads `config.yml` |

`/lm`, `/wp` and `/waypoint` work too. Permissions: `shrublandmarks.use` (everyone), `shrublandmarks.admin` (ops).

## Settings

`plugins/ShrubLandmarks/config.yml` has the number of landmarks each player can have, name length, pin size, the map layer's name and how close counts as arrived.

## Build it yourself

With JDK 25:

```sh
./gradlew build
```

The jar ends up in `build/libs`.

## Credits

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.

[MIT licence](LICENSE)
