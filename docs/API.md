# cc_apoth_tables 1.0.0: ComputerCraft API

Server-only mod. Adds a peripheral to each Apotheosis table so a CC computer can drive it.
Connect a table to the computer with a wired modem (or place it next to the computer), the same way as a chest.

| Table | Peripheral type | Slots (1-based) |
|---|---|---|
| Enchanting table (vanilla look and Apothic table; not the Raven table) | `apoth_enchanting_table` | 1 `item`, 2 `lapis` |
| Reforging table and Simple reforging table | `apoth_reforging_table` | 1 `gear`, 2 `material`, 3 `sigils` (Sigil of Rebirth) |
| Augmenting table | `apoth_augmenting_table` | 1 `gear`, 2 `sigils` (Sigil of Enhancement) |
| Gem cutting table | `apoth_gem_cutting_table` | 1 `base`, 2 `top`, 3 `left`, 4 `right` |

The item being worked on (`item` / `gear` / the gem-cutting slots) is held by the mod and saved with the world.
Materials, sigils and lapis go in the table's own slots, so they are the same ones a player sees in the GUI.
When a player breaks a table, its held items drop on the ground.
If something else removes the table (a Create drill, for example), the items drop the next time a table at that spot is used.

**Results stay in slot 1.** Enchanting, reforging, augmenting and cutting all put the finished item back into slot 1, as the GUI does.
Pull it out with `pushItems` or a bridge `importItem`.

## Common inventory methods (all four tables)

These work like CC's normal inventory methods:

```lua
t.size()                                   -- number of slots
t.list()                                   -- { [slot] = {name, count, nbt?} }
t.getSlotNames()                           -- e.g. {"gear","material","sigils"}
t.getItemDetail(slot)                      -- CC item detail + Apotheosis fields (see "Item tables")
t.pushItems(toName, fromSlot [, limit [, toSlot]])   -- returns count moved
t.pullItems(fromName, fromSlot [, limit [, toSlot]])
```

Each slot only accepts valid items, the same as the GUI: enchantable items, affixed gear, the table's rarity materials, the correct sigil, lapis, and gem cutting inputs.
`pushItems` and `pullItems` into a slot that doesn't accept the item move 0.

The peripheral's target is its inventory, so **Advanced Peripherals bridges can move items in and out directly**:

```lua
rs.exportItem({name="minecraft:diamond_sword", count=1}, "apoth_reforging_table_0")  -- into the first slot that accepts it
rs.importItem({name="minecraft:diamond_sword", count=1}, "apoth_reforging_table_0")  -- result back to storage
```

The tables do **not** say they are type `"inventory"`. That keeps storage programs from treating them as chests.
Use `peripheral.find("apoth_reforging_table")` and so on.

## Player argument

Anything that costs XP, or depends on a player's hidden seed, needs `playerName`: the Minecraft name of a player who is **online** (any distance, any dimension).
XP is taken from that player. The choices shown are the same ones that player would see in the GUI right now, because they come from the same per-player seeds.
Errors: `"Player 'X' is not online"`, `"Player name required"`.

Actions return `{ok=true, item=<item table>, ...}` on success.
If the action can't be done, they return `{ok=false, error="Not enough levels (needs 30)"}` and nothing is used up.
Bad arguments, such as an option out of range, raise a Lua error.

## Enchanting table: `apoth_enchanting_table`

```lua
t.getStats()
-- { eterna, quanta, arcana, clues, stable, treasure }   (from the bookshelves; eterna = table max)

t.getOptions(playerName)
-- {
--   stats = {eterna, playerEterna, quanta, arcana, clues, stable, treasure},
--   item = <item table or nil>, lapis = 12, playerLevel = 47, creative = false,
--   error = "No item in the table" | "Item can't be enchanted" | nil,
--   options = {
--     [1] = { option=1, level=10, lapisCost=1, xpCost=<xp points>, canAfford=true,
--             enchantments = { {name="minecraft:sharpness", level=3, displayName="Sharpness III"}, ... },
--             allShown = false },   -- false = more enchantments are hidden (as in the GUI)
--     [2] = ..., [3] = ...
--   }
-- }

t.enchant(playerName, option)        -- option 1..3
-- { ok=true, item=<enchanted item>, enchantments={...the full list applied...} }
```

`enchantments` only lists what the GUI would reveal: the table's **clues** count (more with clue shelves).
`allShown=true` means nothing is hidden. After `enchant` the result shows everything that was applied.
Option 3 can be an Infusion recipe. It then shows `apothic_enchanting:infusion` and the result is the infused item.
After enchanting, the player's seed changes, the same as in the GUI, so call `getOptions` again.

## Reforging table: `apoth_reforging_table`

```lua
t.getOptions(playerName)
-- {
--   item = <gear>, materials = 8, sigils = 3, playerLevel = 40, creative = false,
--   rarity = "apotheosis:epic",            -- from the material in slot 2
--   error = "No gear in the table" | "No rarity material in the table" | nil,
--   options = {
--     [1] = { option=1, sigilCost=1, materialCost=2, levelCost=5, xpCost=<points>, canAfford=true,
--             result = <item table of the reforged gear> },
--     [2] = ..., [3] = ...          -- costs x2, x3
--   }
-- }

t.reforge(playerName, option)        -- option 1..3 -> { ok=true, item=<new gear> }
```

The `result` items are the exact items the player would get. After a reforge the player's seed changes, so new choices appear.

## Augmenting table: `apoth_augmenting_table`

```lua
t.getAffixes(playerName)
-- {
--   item = <gear>, sigils = 5, playerLevel = 30, creative = false,
--   costs = {upgradeSigils, upgradeLevels, rerollSigils, rerollLevels},   -- from Apotheosis config
--   canAffordUpgrade = true, canAffordReroll = false,
--   affixes = {
--     [1] = { index=1, id="apotheosis:sword/attribute/violent", roll=0.42,
--             name="Violent", description="+12% Attack Damage", canUpgrade=true, alternatives=6 },
--     ...
--   },
--   error = "No gear in the table" | nil
-- }

t.upgrade(playerName, index)   -- roll +0.25 (max 1.0)      -> { ok=true, item=... }
t.reroll(playerName, index)    -- swap for a random other affix -> { ok=true, newAffix="<id>", item=... }
```

`index` is the position in `affixes`, which is sorted by affix id like the GUI list.

## Gem cutting table: `apoth_gem_cutting_table`

```lua
t.getRecipe()
-- { slots = {base=<item>, top=<item>, left=<item>, right=<item>}, canCut=true, result=<item table> }

t.cut([playerName])    -- player optional (only for the advancement) -> { ok=true, item=<cut gem> }
```

Normal purity upgrade: base = gem, top = a second gem of the same type and purity, left = gem dust (amount depends on purity), right = the purity material.
Inputs are used up as the recipe says. The new gem replaces the base in slot 1.

## Item tables

`getItemDetail`, `item` and `result` all return CC's normal detail (`name, count, displayName, maxCount, damage, maxDamage, enchantments, tags, ...`) plus:

| field | example |
|---|---|
| `rarity` | `"apotheosis:mythic"` |
| `affixes` | `{ {id=..., roll=0.0-1.0, name="Violent", description="+12% Attack Damage"}, ... }` |
| `sockets` | `2` |
| `gem` | `"apotheosis:core/brawlers"` |
| `purity` | `"flawless"` |

`name` and `description` for affixes are the real tooltip text worked out on the server (English).

## Quick test

[`apothtest.lua`](../examples/apothtest.lua) finds every table on the network and prints its status:

```
apothtest Steve
```
