# CC Apotheosis Tables

Turns the Apotheosis tables into ComputerCraft peripherals. A program can see the same choices a player sees, and enchant, reforge, augment and cut gems with them.

It is a server-side add-on: players don't need to install it.

## What it adds

| Table | Peripheral type | What a program can do |
|---|---|---|
| Enchanting table (vanilla look and Apothic) | `apoth_enchanting_table` | read eterna, quanta and arcana, see the three offers, enchant, infuse |
| Reforging and simple reforging table | `apoth_reforging_table` | see the three results before paying, reforge |
| Augmenting table | `apoth_augmenting_table` | list affixes with their rolls, upgrade one, reroll one |
| Gem cutting table | `apoth_gem_cutting_table` | see the result, cut |

- The rules are the game's own: the same costs, the same random seeds, and hidden enchantments stay hidden.
- Actions that cost XP take it from a player you name, who has to be online.
- If something can't be done, you get an error text and nothing is used up.
- Item details include rarity, affixes, sockets, gem and purity.
- Advanced Peripherals bridges can move items straight in and out of the tables.

## Requirements

| | |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1 or newer 21.1.x |
| CC: Tweaked | 1.113 or newer |
| Apotheosis | 8.9 or newer (with Placebo and its other libraries) |
| Apothic Enchanting | 1.6 or newer |
| Where | **server only** (also works in single player) |

## Using it

Connect a table with a wired modem, or put it next to the computer:

```lua
local t = peripheral.find("apoth_reforging_table")
local o = t.getOptions("Steve")
for i, c in ipairs(o.options or {}) do
  print(i, c.result.displayName, c.levelCost .. " levels")
end
t.reforge("Steve", 1)
```

[docs/API.md](docs/API.md) has every function. [examples/apothtest.lua](examples/apothtest.lua) prints the state of all tables on the network.

A finished program with a menu is `apoth` in [cc-control-apps](https://github.com/LakelandCleckner/cc-control-apps).

### With Easy Magic installed

Easy Magic replaces every enchanting table with its own, which turns off the Apothic features and this peripheral. The small datapack in [extras/keep_apothic_tables](extras/keep_apothic_tables) stops that. Install it, restart, then break and place existing tables again.

## Building

You need Java 21 and an internet connection.

```
./gradlew build
```

On Windows use `gradlew.bat build`. The jar ends up in `build/libs/cc_apoth_tables-1.0.0.jar`.

## Status

In use on a modded server for enchanting, reforging and gem cutting. Augmenting was tested on a small test server. The Raven enchanting table isn't supported.

## Credits

Made by [LakelandCleckner](https://github.com/LakelandCleckner).

This add-on stands on the work of:

- [CC: Tweaked](https://modrinth.com/mod/cc-tweaked) by SquidDev and contributors, based on ComputerCraft by dan200
- [Apotheosis](https://modrinth.com/mod/apotheosis), [Apothic Enchanting](https://modrinth.com/mod/apothic-enchanting) and [Placebo](https://modrinth.com/mod/placebo) by Shadows_of_Fire
- [NeoForge](https://neoforged.net) by the NeoForged team

All of them belong to their authors. None of their code or files is included here, and this project is not affiliated with or endorsed by them.

## License

[MIT](LICENSE)
