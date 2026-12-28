# Hud Compass Mob Faces

[한국어](README.ko.md)

See who is around you at a glance. This add-on for **Hud Compass** puts the face of every nearby mob on the compass bar, in the direction it is standing.

![Compass bar with mob faces](https://raw.githubusercontent.com/neighborsbear/HudCompassMobFaces/main/docs/images/compass-bar.png)

## Features

- **Faces, not dots.** Each icon is made in game from the mob's own model and texture, so it matches what you see, including resource packs.
- **Works with mobs from other mods.** Icons are made automatically, for ordinary models and for GeckoLib models. Mobs with a very unusual shape may need a small hint file (see below).
- **Looks that differ get their own icon.** Tropical fish patterns, sheep colours, horse coats, villager professions and more.
- **Crisp pixel art.** Icons are never smoothed or blurred.
- **Real proportions.** Every mob uses the same pixel size, so a chicken looks small and a warden looks big.
- **Curios support (optional).** Adds a compass slot. A compass worn there turns the HUD on, just like one in your inventory or hand.

![Icons of the vanilla mobs](https://raw.githubusercontent.com/neighborsbear/HudCompassMobFaces/main/docs/images/all-icons.png)

## Settings

Open *Mods > Hud Compass Mob Faces > Config* to change:

- which mobs are shown (hostile, other, players) and a list of hidden mobs
- range, maximum number of icons, face size
- border thickness and colour
- face only, or the whole mob

## Requirements

- Minecraft 1.21.1 with NeoForge
- Hud Compass 0.6.1 (required)
- Curios API 9 or newer (optional)

The faces only need the mod on the client. Install it on the server as well to get the Curios compass slot.

## Changing an icon with a resource pack

Your own picture is always used first:

    assets/<mod id>/textures/hudcompassfaces/<mob id>.png

To adjust the automatic icon instead, add a hint file. Every entry is optional:

    assets/<mod id>/hudcompassfaces/<mob id>.json

```json
{
  "parts": ["head", "jaw"],
  "view": "side",
  "rotate": { "jaw": [30, 0, 0] },
  "keep": 0.8
}
```

- `parts`: model parts (GeckoLib: bones) to draw. `["*"]` is the whole mob
- `hide`: parts to leave out, with everything attached to them
- `view`: `auto`, `front` or `side`
- `rotate`: extra rotation per part in degrees (x, y, z). Not applied to GeckoLib mobs yet
- `move`: extra offset per part in texture pixels (x, down, back). Not applied to GeckoLib mobs yet
- `keep`: share of the height to keep, from the top
- `length`: share of the length to keep in a side view, from the front

## Building

Run `gradle build` with Java 21 and Gradle 8.14.

## Credits

Hud Compass is made by gigaherz. This is an unofficial add-on. Its logo is based on the Hud Compass logo (BSD license, see [THIRD-PARTY-NOTICES.txt](THIRD-PARTY-NOTICES.txt)).

## License

MIT
