# Virtual Ores

Seed-based virtual geology for **Minecraft 1.21.1**, **NeoForge 21.1.264**, and **Java 21**.

Virtual Ores replaces normal generation for selected ores with a deterministic underground network. Hidden deposits remain ordinary host rock until you expose a neighboring block. The ore then becomes a real Minecraft or modded block, ready to mine normally.

## Features

- **Visible exposed deposits.** In newly initialized chunks, ore next to natural air or fluid appears immediately, including cave walls, cliffs, and underwater surfaces.
- **Filament-based geology.** Deposits follow a network of underground filaments, with gaps between individual ore blocks rather than solid veins.
- **Deterministic placement.** The world seed and coordinates determine potential deposits. Mining order does not move them, and replacing rock does not regenerate exhausted ore.
- **Normal mining behavior.** Materialized ore uses its block's normal drops, Fortune, and Silk Touch behavior.
- **No duplicate generation for selected ores.** Their standard ore features are suppressed and remaining selected resources are cleaned up when new chunks are initialized. Unselected ores retain their normal generation.
- **Per-world settings and a 3D preview.** Choose dimensions, depth ranges, host blocks, probability, and filament radii before creating a world. Rotate, zoom, and filter the geology preview.
- **Modpack defaults in a JSON file.** Ship a starting profile with your pack, including rules for modded ores.

The built-in profile enables coal, iron, copper, gold, redstone, lapis lazuli, diamond, and emerald in new Overworld worlds. Other ores and dimensions can be configured separately.

## Installation

1. Install Minecraft **1.21.1**, NeoForge **21.1.264**, and Java **21**.
2. Download a compatible JAR from [Releases](https://github.com/Steam2208/Virtual-Ores/releases), or build the current source.
3. With the game or server stopped, put the JAR in `mods`. Keep only one version of Virtual Ores installed.
4. Start the game or server once to create the default configuration file.
5. If you want custom defaults, stop the game or server, edit the file, and restart before creating a world.

Release downloads contain the features available when that release was published; the current source may include newer changes.

## World settings

In singleplayer, open the mod's settings button on the **Game** tab of the **Create New World** screen. You can change the starting profile for that world or disable Virtual Ores before creating it. No activation command is required.

Each ore rule controls:

- its dimension and host blocks;
- a surface-relative depth range or an absolute Y range;
- its probability within a filament;
- its minimum and maximum filament radius.

In surface-relative mode, **0% is the local natural surface and 100% is the bottom of the dimension**. This accounts for the selected world's terrain and build height rather than assuming vanilla world boundaries. In ceiling dimensions such as the Nether, the reference is the floor beneath the roof.

The 3D preview shows **potential deposits**, not an exact map of future mineable blocks. Actual materialization also requires suitable host rock.

## Modpack configuration

### File location and behavior

The mod reads **`config/virtualores-defaults.json`** in the game or server directory at startup. If the file does not exist, it creates a complete, editable profile containing the eight built-in ore rules.

[View the complete default configuration](examples/virtualores-defaults.json).

- Edit the file while the game or server is stopped, then restart. There is no hot reload.
- In singleplayer, the file supplies the initial world-creation settings. Players can adjust them for an individual world.
- On a dedicated server, it supplies the profile when a new world is created.
- **Existing worlds keep their saved profiles.** Changing this file does not change their rules, even in newly generated chunks.
- An existing world without Virtual Ores settings remains disabled after installing the mod.

### Configuration format

The root object contains:

| Field | Meaning |
|---|---|
| `format_version` | Configuration format version. Currently `1`. |
| `enabled` | Whether Virtual Ores starts enabled in new worlds. |
| `rules` | The complete, ordered list of ore rules, up to 128 entries. It replaces the built-in list rather than extending it. Earlier rules have priority where deposits overlap. |

The following example defines a single modded ore. Replace the `example:` block IDs with IDs from installed mods. To keep the default ores too, add this rule to the complete default configuration instead of replacing its entire `rules` list.

```json
{
  "format_version": 1,
  "enabled": true,
  "rules": [
    {
      "id": "tin",
      "label": "Tin",
      "block": "example:tin_ore",
      "deep_block": "example:deepslate_tin_ore",
      "dimension": "minecraft:overworld",
      "host": "#minecraft:base_stone_overworld",
      "active": true,
      "height_mode": "surface_depth",
      "min_depth": 20.0,
      "max_depth": 85.0,
      "chance": 0.7,
      "min_radius": 3.0,
      "max_radius": 6.0,
      "salt": 123456789,
      "color": "#B8C5C8"
    }
  ]
}
```

### Ore rule fields

| Field | Meaning |
|---|---|
| `id` | A nonempty rule identifier, unique within its dimension. |
| `label` | Optional display name. Defaults to `id`. |
| `block` | The normal ore block ID. |
| `deep_block` | Optional deep ore block ID. Defaults to `block`. |
| `dimension` | Optional dimension ID. Defaults to `minecraft:overworld`. |
| `host` | The block in which the ore can appear: a block ID, comma-separated targets, or a supported host group. |
| `active` | Whether this rule is enabled. Defaults to `true`. |
| `height_mode` | `surface_depth` for percentage depth, or `absolute_y` for absolute height. |
| `min_depth`, `max_depth` | Required only for `surface_depth`: a range from 0 to 100, measured from surface to bottom. Fractional values are supported. |
| `min_y`, `max_y` | Required only for `absolute_y`: integer Y coordinates within -2032 to 2031. Do not include percentage-depth fields in this mode. |
| `chance` | Probability within a filament, from 0 to 1. This is not the fraction of all terrain occupied by ore. |
| `min_radius`, `max_radius` | Filament radii from 0.5 to 12. The minimum must not exceed the maximum. |
| `salt` | Optional signed 64-bit integer used for deterministic placement. Matching built-in rules retain their original salt; other rules derive it from the block ID. |
| `color` | Optional preview color in `#RRGGBB` format. Defaults to the matching built-in template color or a fallback blue. |

For absolute heights, replace `height_mode`, `min_depth`, and `max_depth` with, for example:

```json
"height_mode": "absolute_y",
"min_y": -48,
"max_y": 32
```

Supported host groups are `#minecraft:base_stone_overworld` and `#minecraft:base_stone_nether`. You can combine targets with commas, for example `minecraft:netherrack,minecraft:soul_soil`. Arbitrary tags are not supported.

Ore blocks and explicit host blocks must exist in the installed pack and be valid ore/host blocks, without fluid or a block entity. The selected dimension must exist in the created world. JSON parsing checks ID syntax; block availability is checked when the mod resolves the world's registries.

### Validation and recovery

Use strict **UTF-8 JSON**, without comments or trailing commas. Unknown or duplicate fields, unsupported format versions, duplicate active output blocks within a dimension, and invalid numeric ranges are rejected. The file is limited to 1 MiB.

If reading or validating the file fails, loading stops with an explanation. **The file is not overwritten, and a partial profile is not applied.** Correct the file and restart.

To restore built-in defaults for future worlds, move the configuration file to a backup location while the game or server is stopped. A new default file will be generated on the next startup. Existing worlds remain unchanged.

## Modded ores

The in-game catalog discovers ores through tags and standard world-generation settings. You can select a discovered ore or add a suitable block by ID, then choose its host blocks and dimension. Rules can also be supplied through the configuration file.

Support does not mean an exact import of another mod's generation. Native frequencies, height distributions, and biome restrictions are not automatically copied. Unknown host blocks need manual configuration. Custom generators and large-scale mining machines require compatibility testing in the target pack.

## Save compatibility and limitations

- Virtual generation applies **only to newly initialized chunks in configured dimensions**. Existing terrain is not converted.
- Installing the mod does not automatically enable it in an existing world without a saved Virtual Ores profile.
- Saved profiles and exhausted positions are preserved across updates. New defaults do not rebalance existing worlds.
- Chunks initialized by older versions are not automatically rescanned for natural exposure.
- Removing the mod does not restore hidden resources as ordinary ore blocks. Back up important saves and test your pack in a separate world first.

Virtual Ores uses its own geology. It is **not an exact reproduction of vanilla ore distribution**, a guaranteed world-generation speedup, or an anti-X-ray replacement.

## Building from source

From a cloned repository with Java 21 installed:

```powershell
.\gradlew.bat build
```

The output is `build/libs/virtual-ores-0.4.1.jar`. Building does not install or publish the mod automatically.

See [test results and known limitations](TEST_RESULTS.md) and [the depth model notes](ORE_HEIGHTS.md) for implementation and verification details. These supplementary documents are currently in Russian.

## License

[MIT](LICENSE).
