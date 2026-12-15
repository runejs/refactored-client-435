# What the 435 client reads about an item

This document maps what the RuneJS 435 client knows about an item id and where that knowledge comes from:
- what it decodes from the item definition in the cache, and where it uses each field;
- what the server tells it instead;
- how long a decoded definition and anything drawn from it lives;
- what it would take to give one stack of an item its own name, look or text.

Read against client master 864909a3. File paths are relative to `src/main/java/org/runejs/client/`.

## 1. The definition: every opcode the decoder reads

`cache/def/loading/rs435/ItemDefinitionLoader.java` reads an opcode stream (archive 2, group 10, file = item id) until opcode 0. `ItemDefinition` holds the result. Defaults are set in the constructor.

| Op | Field (our code) | Type on the wire | Default | Read by anything? |
|---|---|---|---|---|
| 1 | `inventoryModelId` | u16 | 0 | yes: the model for icons, ground and interface models (`asGroundStack`) |
| 2 | `name` | string | `"null"` | yes: menus, names in text widgets, "Use" prompt, chat item search |
| 4 | `zoom2d` | u16 | 2000 | yes: icon and interface-model zoom |
| 5 | `xan2d` | u16 | 0 | yes: icon and interface-model pitch |
| 6 | `yan2d` | u16 | 0 | yes: icon and interface-model yaw |
| 7 | `xOffset2d` | u16, signed (>32767 => -65536) | 0 | yes: icon and interface-model offset |
| 8 | `yOffset2d` | u16, signed | 0 | yes: icon and interface-model offset |
| 10 | (discarded) | u16 | n/a | **no**: read and dropped ("Dummy") |
| 11 | `stackable = 1` | flag | 0 | yes: amount text, ground-pile order, "name x amount" text |
| 12 | `cost` | i32 | 1 | yes, **only** to pick which item of a ground pile is drawn on top. Not shown anywhere. |
| 16 | `members = true` | flag | false | yes: on a free server the definition is blanked (see below); client scripts' `inv_count` skips members items there |
| 23 | `maleModel0`, `maleOffset` | u16, u8 | -1, 0 | yes: worn look (`asEquipment`) |
| 24 | `maleModel1` | u16 | -1 | yes: worn look |
| 25 | `femaleModel0`, `femaleOffset` | u16, u8 | -1, 0 | yes: worn look |
| 26 | `femaleModel1` | u16 | -1 | yes: worn look |
| 30-34 | `groundOptions[0..4]` | string; `"Hidden"` => null | `[null,null,"Take",null,null]` | yes: ground-item right-click menu |
| 35-39 | `interfaceOptions[0..4]` | string | `[null,null,null,null,"Drop"]` | yes: inventory-item right-click menu |
| 40 | `originalColours[]`, `destColors[]` | u8 count, then u16 pairs | none | yes: recolour on icons, ground, worn and head models |
| 78 | `maleModel2` | u16 | -1 | yes: worn look (third model) |
| 79 | `femaleModel2` | u16 | -1 | yes: worn look |
| 90 | `primaryMaleHeadPiece` | u16 | -1 | yes: chathead (`asHeadPiece`) |
| 91 | `primaryFemaleHeadPiece` | u16 | -1 | yes: chathead |
| 92 | `secondaryMaleHeadPiece` | u16 | -1 | yes: chathead |
| 93 | `secondaryFemaleHeadPiece` | u16 | -1 | yes: chathead |
| 95 | `zan2d` | u16 | 0 | yes: icon and interface-model roll |
| 97 | `notedId` | u16 | -1 | yes: a note's "real" item (name, cost, members are copied from it) |
| 98 | `noteTemplateId` | u16 | -1 | yes: marks the item as a note; the template gives model, angles, zoom and colours; chat item search skips notes |
| 100-109 | `stackIds[i]`, `stackableAmounts[i]` | u16, u16 | none | yes: stack variants (see below) |
| 110 | `groundScaleX` | u16 | 128 | yes: scales the model in `asGroundStack` |
| 111 | `groundScaleY` | u16 | 128 | yes |
| 112 | `groundScaleZ` | u16 | 128 | yes |
| 113 | `ambient` | i8 | 0 | yes: lighting of the icon/ground model (+64), and of item models in widgets |
| 114 | `contrast` | i8 x 5 | 0 | yes: lighting (+768) |
| 115 | `teamIndex` | u8 | 0 | yes: a worn item with a team gives the player that team (minimap team dots, attack-option rules) |

**Not in the 435 format at all:**
- **No examine text.** Examine is answered by the server (section 3).
- **No texture replacement.** Only colours (op 40). Textures come from the models themselves.
- **No weight, no equipment slot, no stats.** All of these are server data.

**Derived rules in `ItemDefinition.forId(id, 10)`:**
- **Notes.** If `noteTemplateId != -1`, `itemToNote(template, real)` copies `name`, `cost` and `members` from the real item (`notedId`). It copies `inventoryModelId`, `zoom2d`, all angles and offsets, and the colours from the template, and sets `stackable = 1`. The icon is the template's paper with the real item's icon drawn over it (`sprite`).
- **Free servers.** If `!MovedStatics.membersServer && members`, it sets `name = "Members object"`, `interfaceOptions = null`, `groundOptions = null` and `teamIndex = 0`.
- **Stack variants.** `stackIds`/`stackableAmounts` give up to 10 thresholds. For an amount >= threshold i (and threshold != 0) the item is drawn as `stackIds[i]`; the last matching threshold wins. This applies to the icon (`sprite`), the ground model (`asGroundStack`) and interface item models (`method743`). The variant is a whole other item definition, but only its **model** is used. Name and options stay the base item's.

## 2. Where each field is used

| Place | Code | Fields read | Per-slot data used |
|---|---|---|---|
| Inventory, bank, equipment tab, trade, shop: icons (IF1 `INVENTORY` widgets) | `Game.drawInterface` -> `ItemDefinition.sprite(count, id, outline)` | model, zoom/angles/offsets, colours, scale, lighting, stack variants, note template | `invSlotObjId` (id+1), `invSlotObjCount` |
| Amount text on icons | same, `GameInterface.getShortenedAmountText` | `stackable` (the sprite's `maxWidth == 33` marks stackable) | amount: yellow under 100 000, white `NK` under 10 M, green `NM` above |
| Item icon in an IF3 graphic | `Game.drawInterface` (`GRAPHIC`, `itemId != -1`) | as icons | `itemId`, `itemAmount` |
| "Name x amount" text (IF3 text with an item, IF1 `TEXT_INVENTORY`) | `Game.drawInterface` | `name`, `stackable` | amount |
| Item models in widgets (IF3 model with `itemId`) | `Game.drawInterface` (`MODEL`) | stack variant via `method743`, model, angles, offsets, `zoom2d` | `itemAmount` |
| Item models in widgets (IF1 `modelType ITEM`) | `SetWidgetItemModelMessageHandler` (packet sets `xan2d`, `yan2d`, zoom = `100 * zoom2d / packetZoom`); `ClientScriptRunner` op 1200 `setobject` copies all angles, offsets and zoom; drawn via `GameInterface` `ITEM` -> `asGroundStack(false, 10)` + `ambient/contrast` | as listed | none |
| Inventory right-click menu | `MovedStatics` (IF1 inventories ~l.1040; IF3 item components ~l.1125) | `name`, `interfaceOptions[0..4]` (slot 4 is the drop slot, defaulting to "Drop") | widget, slot, id go into the action row |
| "Use" | `GameInterface.processMenuActions` `SELECT_ITEM_ON_WIDGET` | `name` -> `Native.selectedItemName`, copied **once** when selected | id, slot, widget are remembered |
| Use on item/object/NPC/player/ground item, spell on item | `message/outbound/useitem/*`, `magic/*` | none | item id + widget + container + **slot** (the server can tell which stack) |
| Inventory option click, drop | `WidgetV1/V2ItemInteraction`, `DropWidgetItem` | none | id + widget + container + **slot** |
| Examine (ground, IF1, IF3) | packet **151**, `ExamineItemOutboundMessage` | none | **item id only**: no slot, no widget, no tile |
| Examine of a stack >= 100 000 | `GameInterface.processMenuActions` (`EXAMINE_ITEM_ON_V1/V2_WIDGET`) | `name` | prints "amount x name" locally, no packet |
| Ground items: model | `media/renderable/Item.getRotatedModel` -> `asGroundStack(true, count)` every frame | model, colours, scale, lighting, stack variants | id, amount (u16 on the wire) |
| Ground items: which of a pile is on top | `MovedStatics.spawnGroundItem` | `cost`, x (amount+1) if `stackable` | id, amount |
| Ground items: menu | `MovedStatics` (~l.788) | `name`, `groundOptions[0..4]` ("Take" fills slot 2 when empty), "Examine" | **id + tile** only (`WorldItemInteraction` sends option, id, x, y) |
| Minimap ground-item dots | `frame/Minimap.java` | none: a dot wherever a pile exists | none |
| Worn look on players | `PlayerAppearance` (`asEquipment`, `equipmentReady`) from the appearance block (slot value >= 512 => item id + 512) | male/female models 0-2, offsets, colours | the item id per body slot. Which body parts a worn item hides is decided by the server (it sends 0 for those slots). |
| Player team | `Player` appearance decode | `teamIndex` of each worn item | none |
| Chatheads (local player head in dialogues) | `PlayerAppearance.getStaticModel` -> `asHeadPiece` | head pieces, colours | worn item ids |
| Client scripts | `cache/cs/ClientScript` `inv_count` (op 4) | `members` | counts by id |
| | `ClientScriptRunner` op 1200 `setobject` | angles, offsets, zoom | id |
| Chat-box item search (`ChatBox`, `SearchCommand`) | loops ids `0 .. ItemDefinition.count` | `name`, `noteTemplateId` | none; **ids >= count (new pushed items) are never found** |
| Harness | `harness/Perception` | `name` | none |

## 3. What does not come from the cache

- **Stats and bonuses.** The equipment screen's text is plain widget text. `equipment-stats.plugin.ts` calls `player.syncBonuses()`, which sends `modifyWidget(widgets.equipmentStats, childId 108-120, "Stab: +n")` for each bonus. The client never computes a bonus.
- **Weight.** Packet `UPDATE_CARRY_WEIGHT` (signed short), sent by `Player.updateCarryWeight()` from the server's item config. The client only displays it.
- **Examine text.** Packet 151 carries the item id. The server answers with a chat message (`examine.packet.ts` -> `activeWorld.examine.getItem(id)`). The only client-side "examine" is the "amount x name" line for stacks of 100 000 or more.
- **Prices.** A shop's "Value" option is an inventory option click handled by the server (`item-value.plugin.ts` and the buy/sell plugins), answered with chat text from the server's shop and item config. The definition's `cost` (op 12) is never shown. It only sorts ground piles.
- **Inventory contents.** `UPDATE_ALL_WIDGET_ITEMS` and `UPDATE_SPECIFIC_WIDGET_ITEMS` give per slot only **id+1** (u16) and **amount** (u8, or u8 255 + i32).
- **Ground items.** `ADD_GROUND_ITEM` gives id (u16) and amount (u16) at a tile.
- **Item models in widgets.** `SET_WIDGET_ITEM_MODEL` gives id and zoom.
- **What a worn item hides, and render animations.** The appearance block, from the server.

## 4. Caching and lifetime

**Loading.**
- `GameStartup` calls `ItemDefinition.initializeItemDefinitionCache` once at startup, which records the archives and `count = fileLength(10)`.
- Definitions are decoded lazily, on the first `forId`.

**In-memory caches.** All are LRU `NodeCache`s: a `get` refreshes the entry, and a `put` into a full cache evicts the least recently used one.

| Cache | Size | Key | Holds |
|---|---|---|---|
| `ItemDefinition.definitionCache` | 64 | item id | decoded definitions |
| `ItemDefinition.modelCache` | 50 | item id (the variant's id for stack variants) | lit ground/icon models |
| `ItemDefinition.imageCache` | 100 | item id | 32x32 icons drawn with outline 0. An icon is redrawn when the amount differs from the one it was drawn for (`maxHeight` holds the stack size) |
| `GameInterface.interfaceModelCache` | 50 | `(modelType << 16) + id` | IF1 item models, and chatheads (player model) |
| `PlayerAppearance.playerModelCache` | 260 | appearance hash | built worn-look player models |

**When they are cleared.**
- `Game.clearCaches()` clears the definition, model and icon caches. It runs on logout and on every region (re)load (`Landscape.loadRegion`).
- `ItemDefinition.clearImageCache()` runs when brightness changes.

**Packet 86 `RECEIVE_DEFINITION` (feature bit 1, de537e15).** Type 0 = item, then the id, then the item's opcode stream. `ItemDefinition.override(id, data)` does the following:
- It stores the bytes in `overrides`, which `forId` reads before the archive. Overrides survive `clearCaches`, logout and region changes, and last as long as the client.
- It removes that id from the definition, model and icon caches.
- It clears `GameInterface`'s item-image, model and font caches.
- It clears `playerModelCache`.

**What still shows the old definition after packet 86:**

| Holder | Why | Until |
|---|---|---|
| The **noted** version of the item (another id) | its definition copied the real item's `name`/`cost`/`members` when decoded, and its icon drew the real item's icon onto the paper; `override` drops only the overridden id | it is evicted, a region change, or packet 86 for the note's id too |
| **Stack-variant** items whose definitions are separate ids | `override(base)` does not touch them | override them too if their model should change |
| IF1 item models placed earlier | `SET_WIDGET_ITEM_MODEL` / client script `setobject` **copied** `xan2d`, `yan2d`, zoom (and offsets) into the widget; the model is refetched but the angles and zoom are old | the server re-sends the item model |
| The "Use" prompt | `Native.selectedItemName` was copied when selected | the next selection |
| Ground-pile order | `cost` is read only when the pile changes | the pile changes |
| `teamIndex` on players | read when the appearance block arrives | the next appearance update of that player |
| Worn models while new models download | `PlayerAppearance` falls back to the last good model by its key, but that cache was just cleared: the player can **disappear briefly** until the new item's models are loaded | the models are loaded |

Live correctly after packet 86, because they are read on every use: names in menus and text, options, icons (cache dropped), ground models (rebuilt each frame), worn models (cache dropped), and chatheads.

Ids beyond the cache (`id >= ItemDefinition.count`) work everywhere through `overrides`, except the chat-box item search and the console's `SearchCommand`, which stop at `count`.

**Latent bug found while mapping:** for IF3 components with listener options and an item, `MovedStatics` (~l.1151) calls `ItemDefinition.forId(gameInterface.itemId, 0)`, archive group **0**, not 10. If that item is not cached yet, it decodes a file from the wrong group and **caches it under the item's id**, poisoning name, options and model for every other use until the cache is cleared. It should be 10. Fixed in 805fa47a.

The bug was latent: the path is **unreachable with the 435 cache**. A logged-in client decoded all 469 interfaces in the cache and found 0 IF3 components, so none with listener options, and the menu block runs only for `if3 && hasListeners && options && itemId != -1`. It matters once interfaces become data (IF3 interfaces added to the cache or sent by a server, which rune-js-cache-data's plan reaches later). From then on, any item lookup must use group 10.

## 5. Per-stack data: what it would take

The protocol gives each inventory slot an id and an amount, each ground pile an id, amount and tile, and each worn slot an id. Anything that should differ between two stacks of the same id needs one of two things: a different id, or client support at each place below.

**Places that would need per-stack support:**

| # | Place | Reads from the definition |
|---|---|---|
| 1 | Inventory, bank, equipment, trade and shop icons (`ItemDefinition.sprite`; the icon cache is keyed by id) | model, colours, angles |
| 2 | Amount text | `stackable` |
| 3 | Right-click menu name and options (`MovedStatics` inventory blocks) | `name`, `interfaceOptions` |
| 4 | "Name x amount" text widgets (IF3 text, IF1 `TEXT_INVENTORY`) | `name` |
| 5 | IF3 item graphics and models | as icons |
| 6 | IF1 item models (packet / `setobject`) | as icons |
| 7 | "Use" prompt (`Native.selectedItemName`) | `name` |
| 8 | Examine: packet 151 sends the id only, so the server cannot know which stack was examined | n/a |
| 9 | Local "amount x name" examine for stacks >= 100 000 | `name` |
| 10 | Ground piles: model, menu name and options, top-of-pile order | as above |
| 11 | Ground actions: the server sees id + tile only, so two piles of one id on one tile are indistinguishable | n/a |
| 12 | Worn look on players and chatheads (appearance block carries ids) | worn and head models |
| 13 | Team | `teamIndex` |

Tooltips do not exist for items in 435; the menu's first row is the tooltip.

**Cheapest route: display ids. No further client change is needed.** Give each variant its own item id: a quest grail with its own stats, a renamed or recoloured stack, a "live change" of one item. Push its definition with packet 86 (feature bit 1) and send that id in the containers, ground packets and appearance.
- **Coverage:** all 13 places above just work, including worn models and examine, because the server knows which variant the id means.
- **The server's job:**
  - Map display ids back to its own item instances.
  - Push definitions before the id is first shown. Push again on login, because overrides live per client process, and a fresh client has none.
  - Allocate ids above the cache's `count`. Ids are u16 everywhere, but the appearance block sends id + 512 in a u16, so worn display ids must stay below 65024. Inventory packets send id + 1, so keep them below 65535.
- **Costs:**
  - The chat item search won't list pushed ids beyond `count`.
  - Notes of a display id need their own noted display id, pushed too.
  - Each pushed definition stays in the client's `overrides` map for the session (a few dozen bytes each).
  - A live change to an existing item should also push its noted id (stale-note issue in section 4).

**If per-stack data on the same id is ever needed instead.** For example, thousands of unique stacks where display ids would run out.
- **Per-slot override packet.** A packet (widget, slot) -> name and/or recolour/model id. Places 1-7 would read the override before the definition. The icon cache key would become (id, override).
- **Ground and worn items.** These would need their own variant: tile + pile index, or appearance slot. That's a substantially bigger change than display ids, for less coverage.
- **Examine, the smallest client change if only per-stack examine is wanted.** Send widget, container and slot with examine for inventory items (a new opcode beside 151). The server could then answer per stack without display ids. Ground examine would still be id-only.

**Recommendation:** use display ids for every per-item and per-stack need that has a visible effect. Reserve a client change for when the id space is genuinely too small. The client side of display ids already exists (packet 86).
