# AE Singularity: Plan

AE2 addon for **NeoForge, Minecraft 1.21.1** (AE2 19.2.x).
A rebuild of the teleporter pad from [mc-ae-quantum](https://github.com/myrddraall/mc-ae-quantum).
The old code is used as a reference for what the pad does, not for how it is built.

## Goals

1. **Teleporter pad, keyed by an entangled singularity.** Each pad holds one of an AE2 Quantum Entangled Singularity pair. The two pads holding the same pair (same `freq`) are linked. It sends entities from one pad's area to another pad. Area size, energy and cooldown work as they did in mc-ae-quantum.
2. **Same-network requirement.** An entangled pair only works while both pads are on the **same ME grid**. That includes grids joined by **Quantum Network Bridges**, which AE2 merges into one `IGrid`.
3. **Singularity location tracking.** The mod keeps track of where each singularity of a pair is: which pad, and that pad's world-space position. Teleports still line up when Create contraptions or Create Aeronautics (Sable) move the pad. **Nothing is ever rotated:** not entities, not blocks.

## Platform decision

| | Decision | Why |
|---|---|---|
| Minecraft | 1.21.1 | Most common modding version. AE2 stable, Create and Aeronautics all target it. |
| Loader | NeoForge only | AE2 has no Fabric build past 1.20.1, so a Fabric side would have no AE2 to hook into. |
| Hedge | `core` package with no loader or AE2 imports | Unit-testable. Makes a later port cheaper if AE2 ever returns to Fabric. Minecraft's own value types (`Vec3`, `AABB`, `Direction`, `BlockPos`) are allowed: the unit tests have them without starting the game. |
| Java | 21 (Gradle toolchain) | Required by MC 1.21.1. |

## Feature reference (from mc-ae-quantum)

Behaviour to keep:

- **Pad form.** An AE2 cable-bus part (`UpgradeablePart`) that requires a channel. **Decided: it stays a part; no full-block pad.** Collision box is 2-14 / 4-12.
- **Slots:**
  - Quantum Entangled Singularity (the link key; the slot only accepts singularities that have a `freq`)
  - mode component (sets mode and range)
  - energy cell (external buffer)
  - 5 upgrade slots: Acceleration (max 4), Energy (4), Redstone (1), Capacity (3) and Equal Distribution (3) Cards, and Wireless Boosters (3)
- **Mode from the component in the mode slot:**
  - empty: receive only
  - 1k–256k entity component (ours): entity mode, sends everything (players, mobs, items), range 1/3/5/7/9 (1k gives 1)
  - 1k–256k AE2 cell component: items mode, sends only dropped items and XP orbs, same ranges (Phase 9)
  - spatial components: spatial mode, range 1/3/5
  - Any pad receives anything. A bare component stands for a direct connection; cells (housing + component) are kept for a possible future drive block.
- **Area of effect.** A cube of side `range`, centred `range/2` blocks out from the pad face.
- **Position mapping.** An entity's position is mapped proportionally from the source box to the destination box: the sender's own area to the receiver's own area, so arrivals from a bigger pad are squeezed in and from a smaller one spread out. A receive-only pad has no area, so its arrivals land in a cube the sender's size.
- **Link modes:**
  - `ENTITY_ONEWAY_TO_A` / `TO_B`
  - `ENTITY_TWOWAY` (swap)
  - `SPATIAL_TWOWAY` (stub in the old code; **in scope for v1**, see Phase 5)
- **Energy.**
  - The internal buffer is one more cell of the inserted kind: same size (200k Energy Cell, 1.6M Dense) and rate (AE2's: 800, 1600). With no cells it holds `internalBuffer` (50k) and charges at `chargeRate` (200). A Creative Energy Cell makes the pad infinite.
  - The energy slot takes `baseEnergyCells` (1) cells plus `cellsPerCapacityCard` (1) per Capacity Card (max 3). Removing a card drops the cells that no longer fit.
  - The buffer and cells charge as one pool at one cell's rate × cells charging (1, +1 per Equal Distribution Card, max 3). Charge goes to each in proportion to its room and costs come from each in proportion to what it holds, so they fill and drain evenly.
  - Upgrade slots (5) take a stack of one card type each, up to `upgradeCardStack` (4); per-card maximums still apply.
  - Each cost is `perBlock × volume^costExponent` (default 1.35, AE2 spatial's no-pylon exponent).
  - Scan cost: every scan, paid by the scanning pad on its own area; no energy for a scan, no scan.
  - Send cost: the pad whose scan found something, on its own area. Receive cost: the pad that gets arrivals, on the sender's area.
  - Acceleration Cards (max 4) shorten cooldowns and raise the pad's scan and send costs (`speedCardCostIncrease`, 25% per card).
  - Energy Cards (max 4) cut everything the pad pays (`energyCardDiscount`, 15% per card).
  - On scan and send the changes add up: 4 Acceleration (+100%) and 2 Energy (-30%) cost 170%.
  - Wireless Boosters (max 3) push the pad's area one block further from its face each.
  - A two-way swap where both scans find something: both pads pay scan, send and receive.
  - Both ends must be able to pay before anything moves; if not, only the scans are paid.
- **Cooldowns.** When the cooldown is over the pad scans. A scan that finds nothing, or whose teleport is refused for any reason (partner not receiving, can't pay, immune), pays only the scan and adds `scanCooldown` (20 t). A scan that finds entities teleports at once and adds `sendCooldown` (40 t). A cooldown only holds back the pad's own scans; receiving never has one. Acceleration Cards reduce both (`cooldownReductionPerCard`, 20% per card). Existing cooldowns rescale when the max changes. Spatial uses `spatialCooldown`.
- **Redstone** (only with a Redstone Card; without one the pad always runs).
  - Send: always, high signal, low signal, send on pulse (one pulse, one scan), scan on pulse (one pulse starts scanning until something is sent), never.
  - Receive: always, high signal, low signal, receive on pulse (one arrival per pulse), never.
  - A pulse is a rising edge; a send pulse during the cooldown is dropped (decided 2026-12-11: a remembered pulse fired after a moving ship had swung away).
- **Teleport mechanics.**
  - Passengers are handled: the vehicle is teleported first and riders remount.
  - Entity chunks at both ends are loaded for the duration of the transfer.
  - Cross-dimension teleport is supported.
- **Memory Card.** Copies settings and pulls matching items from the player's inventory.
- Config defaults are already in `Config.java`.

Problems in the old code to avoid:

- Link state lived in a static instance tied to the overworld. The 2-pads-per-frequency rule itself is correct and stays: a third pad with the same `freq` (only possible through NBT copying) gets `ERROR_FULL`.
- IDs came from `Date().getTime()*100+seed`, so they were not stable and could collide. Use `UUID`.
- `deserializeNBT` read `cooldownMax` into `_cooldown`.
- Custom AE2 `Setting`s were injected by reflecting into `Settings.SETTINGS`. Check for a supported path in 19.x.
- It reached into `level.entityManager` internals without an access transformer. Use an AT or a vanilla ticket instead.
- `TeleporterState` was a 26-field mutable object mixing sync, persistence and logic. Split it into persisted config, runtime state and a sync packet.

## Architecture

```
src/main/java/io/github/myrddraall/aesingularity   # the published mod
├── AESingularity, Config
├── core/                  # no NeoForge or AE2 imports (Minecraft's Vec3, AABB, Direction are fine); unit tested
│   ├── LinkRules          # link-mode resolution, costs, cooldowns
│   ├── LinkMode, PadMode, PadStatus, PadActivity, SendMode, ReceiveMode
│   ├── PadArea, PadSpace  # areas (AABB) in a pad's own grid; PadSpace converts to world
│   └── TransferMath, SwayMath
├── ae/                    # AE2 integration
│   ├── TeleporterPadPart  # the part: slots, settings, redstone, cooldowns, NBT
│   ├── PadEnergy          # the pad's energy: internal buffer, energy cells, charging
│   ├── PadGridService     # one per grid: pairs pads, runs teleports and swaps
│   ├── SingularityRegistry # SavedData: where each end of each pair was last seen
│   ├── PadUpgradeInventory, PadUpgradeSlot, ModeComponents, PadSettings (Memory Card)
│   ├── TeleporterPadMenu, PadStats, PadText, PadInWorldTooltip (Jade / TOP)
│   └── AreaOutlines, SingularityCommand
├── transfer/
│   ├── EntityTransfer     # scan an area, move entities (dimensions, passengers, safe landing)
│   ├── SpatialSwap        # swap two cubes of blocks
│   ├── ShipReach          # which grid a spatial cell's block is in (Sable ships)
│   ├── Protection         # claims, spawn protection
│   └── TeleportSickness
├── client/                # screen, renderers, client config
├── compat/jei/, datagen/, effect/, registry/
src/dev/java/...           # dev runs only, never in the jar
├── dev/                   # DevMod (second @Mod entry point), Testbed rigs, RigRun
└── gametest/              # GameTests; Rig builds their networks and pads
```

### 1. Linking: singularity pair + same grid (`PadGridService`)

- **The link key is the singularity.** A pad reads `freq` from the Quantum Entangled Singularity in its singularity slot, as the old `frequencyFromSingularity` did. The two pads holding the same pair are partners.
- **The grid is the gate.** Register `PadGridService` with `GridServices.register(PadGridService.class, PadGridService.class)`. AE2 creates one instance per `IGrid` and calls `addNode` and `removeNode` as parts join and leave.
  - The service holds `Map<freq, pads>` for the pads on that grid. A pair is **linked** only when both of its pads are in the same service.
  - It also runs the per-grid tick (`onServerEndTick`), replacing the old global `ServerTickEvent`.
- **Merges and splits.** When grids merge or split (including a QNB link forming or breaking), AE2 rebuilds membership. The link drops or comes back on its own.
- **Status shown on the pad:**
  - `NO_SINGULARITY`
  - `PARTNER_MISSING`: the partner is not registered anywhere
  - `PARTNER_OFF_NETWORK`: the partner exists, from `SingularityRegistry`, but is on another grid; show its location
  - `LINKED`
  - `ERROR_FULL`
- **Free guarantee.** A QNB link only exists while both bridge chunks are loaded. So if the partner pad is on the grid, its chunk is loaded too. No force-loading is needed in the common case.

### 2. Moving-pad tracking

Tracking where each singularity is breaks into three parts.

**a) Identity is the singularity.**
- The singularity item sits in the pad's inventory, so its `freq` is saved in the part NBT. It survives these events:
  - chunk unload
  - Create assembly and disassembly (the block entity NBT is kept)
  - Sable assembly (the block entity moves into the plot)
- `SingularityRegistry` records which end of the pair (A or B) is at which location. When a pad with a known `freq` reappears somewhere new, its entry moves instead of a new one being created.
- **Duplicates.** Schematics, Schematicannon, creative pick-block and `/clone` can copy the NBT. A third live pad with the same `freq` gets `ERROR_FULL`. A copy also gets an end id of its own: when a pad turns up holding an end the registry has as placed elsewhere, and the original is still there (loaded, or in an unloaded chunk), it is a copy. Otherwise it moved. This is settled at the end of the tick, so a move that removes the old block after placing the new one is not taken for a copy.

**b) World-space pose.**
- `PoseResolver.resolve(level, blockPos, face)` returns the pad's actual pose:
  - **Vanilla:** identity transform; the pose is the block position plus the face direction.
  - **Sable / Aeronautics:** blocks live in "plot" chunks about 20M blocks away, in the same level. The resolver detects plot positions and applies the sub-level transform to get the **world position** of the pad and its area. This is the only place the ship's transform is used: Sable needs it to answer "where is this pad right now". It is never used to turn entities or blocks.
- The resolver is queried at teleport time, never cached across ticks, because ships move.
- The Waystones Sable addon is the reference for doing this.

**c) Transfer: position only, no rotation.**
- Same mapping as the old mod. Each area is a box in its pad's own block grid: the world grid normally, the ship's grid on a ship. An entity's offset in the source box maps proportionally into the destination box.
- **No rotation anywhere.** Entities keep their own yaw and pitch; neither the pad faces nor the ship's orientation changes them.
- For pads not on a ship, the two grids are the same, so there is nothing to convert.
- **Ships (Sable):** a ship keeps its blocks on its own straight block grid (plot chunks); the tilt only exists in rendering and collision. Pads and areas are always defined in their own grid, so blocks never need a transform.
  - Entities on or near a ship are in world coordinates. To scan a ship pad's area, convert each entity's **position** into the ship's grid and test it against the area there. To land at a ship pad, compute the landing point in the ship's grid and convert that point back to world coordinates.
  - These convert a single point between coordinate systems. No entity or block is ever rotated.
  - To verify against Sable's API in Phase 3: that entities really stay in world coordinates, and how to convert points between the two (the Waystones: Sable addon is the reference).

**Create contraptions (non-Sable).**
- While assembled, the block entity does not exist, so the pad has no grid node and goes offline.
- On disassembly, the same singularity comes back at the new position. The pad re-registers with its grid, and the registry entry moves.
- `SingularityRegistry` keeps the last-known pose, so the GUI can show "in transit" instead of losing the entry.
- Stretch: a `MovementBehaviour` that updates the pose while moving. Teleporting *to* a moving contraption is out of scope.

### 3. Singularity location tracking (`SingularityRegistry`, SavedData)

- Stores `freq → {end A, end B}`, where each end is `{dimension, block pos, face, last world pose, state (placed / in transit / removed), lastSeenTick}`.
- Updated when:
  - a singularity is inserted into or removed from a pad
  - a pad loads or unloads
  - a pad moves (Create disassembly, Sable plot or pose)
- Used for:
  - showing where the partner is when it is not linked
  - catching a third pad with the same `freq`
  - a debug command `/ae_singularity singularities [near|all|<freq>]`
- It is **not** the source of truth for links. The live grid membership is.

## Phases

**Phase 0: Scaffold** ✅
- pnpm workspace on cpdevtools/git-flow; the mod is in `packages/ae-singularity`
- NeoForge 1.21.1 MDK with ModDevGradle and Java 21
- AE2 19.2.20 dependency, mod metadata, server config
- Builds with `./gradlew build`

**Phase 1: Pad on a single grid, same dimension, static**
- `core`: `PadArea`, `TransferMath` (translation only), `LinkRules`, `EnergyBuffer`, with JUnit tests
- `TeleporterPadPart`:
  - slots and filters
  - upgrades
  - grid charging (`IGridTickable`)
  - NBT and memory card
- `PadGridService` registration and pad membership
- Menu and screen: singularity slot, other slots, energy bar, cooldown, link status with partner location, redstone mode buttons
- Entity send, receive and two-way swap
- Placeholder model; lang
- Done when: two pads on one cable network teleport a player and mobs in survival with correct costs

Phase 1 status (branch `feature/phase-1-pad`): **done**, merged in #3.
- [x] `core` rules with JUnit tests: area (with booster offset), transfer mapping, link modes, costs, card factors, cell parallelism, cooldowns, redstone modes
- [x] `TeleporterPadPart`:
  - singularity, mode-component and energy-cell slots
  - 5 upgrade slots that stack one card type each, up to `upgradeCardStack` (4)
  - grid charging (internal buffer as one more cell, one charging pool)
  - NBT
- [x] `PadGridService`: pairs by singularity frequency per grid; statuses; one-way, two-way swap and receive-only; the scan / send cooldown model above
- [x] Energy: scan, send and receive costs on `volume^1.35`; card changes add up; both ends must be able to pay
- [x] Redstone: all send and receive modes above, gated by the Redstone Card
- [x] Menu and screen:
  - layout: this pad left, partner view-only right, singularity centre
  - energy and cooldown bars
  - mode line, plus effective send / receive state lines for both pads
  - link status
  - redstone mode buttons, shown only with a Redstone Card
  - own energy-slot icon
  - tooltips with fixed lines:
    - cooldown: remaining, scan, send
    - energy: stored, charging, max input, cells, cells in parallel, scan / send / receive cost
    - area: size, booster offset
    - link: status, singularity ID
  - card effects in tooltips are shown as equations, e.g. `(120 AE + 100% - 30% = 170%)`
- [x] Teleportation sickness (one custom effect, no vanilla nausea):
  - each teleport sets it to full length (200 t), with teleport immunity for the first 100 t
  - +1 level per teleport while sick, up to V; it wears off a level at a time without new immunity
  - slows from level III (-15%/level)
  - blocks pearls, chorus fruit and endermen while immune (portals optional, commands never)
  - items get the immunity via entity data
  - client: camera sway and FOV warp per level, blindness flashes from IV, icon with the level that turns green when immunity ends
  - all configurable
- [x] Memory Card: copies redstone modes, upgrade cards, mode component and energy cell (taken from the player's inventory in survival). Never copies the singularity.
- [x] GameTests (29, also run in CI):
  - linking, statuses, separate networks
  - one-way, receive-only, swap and bounce-back
  - every redstone mode
  - scan and send cooldowns; receiving ignores the cooldown
  - cards stacking; Capacity, Equal Distribution, Acceleration and Wireless Boosters
  - buffer sizing and even charging
  - Memory Card
  - menu slots
  - sickness
- [x] Dev:
  - `./gradlew runClient -PquickPlay="New World"` joins a world on launch
  - `dev/Testbed` builds versioned test rigs into the dev world (lanes from 16, 16; `/aesdev testbed tp | rebuild [name]`)
- [x] Hand tested in the dev client
- Changes from the old mod:
  - the cooldown applies the per-card reduction once (the old formula multiplied it by range³)
  - a one-way move on a two-way link is charged the one-way price
- Left for later phases: real model and textures (Phase 6), area preview (Phase 3), passengers and cross-dimension (Phase 2).

**Phase 2: Cross-dimension and quantum bridges**
- Cross-dimension transfer through `Entity.changeDimension(DimensionTransition)` (the 1.21 API)
- Passengers and riders
- Entity-section loading with a proper AT or ticket
- GameTests:
  - pads joined by a QNB pair in two dimensions
  - breaking the bridge drops the link
- Done when: Overworld↔Nether teleport works through a quantum ring pair

Phase 2 status (branch `feature/phase-2-cross-dimension`): **done**.
- [x] Pads pair across dimensions whenever their grid spans them (Quantum Network Bridge); each pad scans its own level and arrivals land in the partner's. The "different dimension" status is gone.
- [x] Cross-dimension moves use `Entity.changeDimension(DimensionTransition)`. It carries riders and remounts them, keeps speed and facing, and places a portal ticket at the arrival spot. Same-dimension moves still use `teleportTo`, which moves riders too.
- [x] Riders: the vehicle is scanned and its riders go with it, staying mounted; all of them get the sickness. A vehicle with an immune rider is not sent.
- [x] GameTests:
  - a pig with a chicken rider goes Overworld → Nether through a bridge, still mounted, both sick
  - taking the bridge's singularity out drops the link
  - riders stay mounted in the same dimension
- [x] Testbed rig "nether": an Overworld pad bridged to a pad in a glass room in the Nether. The Nether chunk is force-loaded, both pads send.
- [x] Hand tested in the dev client: player through the bridge to the Nether and back

**Phase 3: Pose tracking and Sable / Aeronautics**
- `PoseResolver` SPI; world-position `TransferMath` (no rotation)
- Optional `compat/sable`:
  - `compileOnly` dependency
  - the mod loads it only if Sable is present (`ModList.isLoaded`)
- Area-of-effect preview rendered in world space (follows the ship)
- Done when:
  - ship pad ↔ ground pad (QNB on ship) lands players in the right place, facing the way they were already facing, while the ship is turned and moving
  - the reverse direction works too

Phase 3 status (branch `feature/phase-3-ships`):
- [x] `PadSpace` (core): converts single points between a pad's grid and world coordinates. The world's own grid changes nothing.
- [x] Instead of a `compileOnly` Sable dependency plus a `ModList` check, Sable Companion (MIT, about 20 classes) is bundled with jarJar. It is Sable's own recommended route for optional compatibility. Without Sable it reports no ship; with Sable, Sable takes it over and gives the ship's live pose. A pad asks for its space fresh at each scan and move.
- [x] Scans: candidates come from the world bounds of the area, then each entity's hitbox centre is converted into the pad's grid and tested against the area there. Landing spots are mapped in the destination grid, then converted to world coordinates. Facing is never changed.
- [x] Unit tests with a stand-in turned, moved ship grid. All 32 GameTests still pass without Sable.
- [x] Dev: `./gradlew runClient -PwithShips` adds Sable, Create and Create Aeronautics from Modrinth (dev only; never in GameTests, CI or the published jar). Testbed rig "ship": a ground pad bridged to a pad on a plank raft with a Physics Assembler.
- [x] Hand tested: ship pad ↔ ground pad both ways, landing in the right spot while the ship moves
- [x] Arrival rebase (as in the Waystones Sable addon) not needed: arrivals on a moving ship land right without it
- [x] Area outline in world space: a button in the pad's screen turns it on or off per pad, and it stays until turned off. On a ship it moves and turns with the ship (the ship's render pose). Receive-only pads have no area, so no outline or button. Testbed rigs "boosted" (v3) and "ship" (v2) start with it on.
- [x] Hand tested the outline in the dev client

**Phase 4: Create contraption resilience**
- Singularity registry entries follow the pad through assembly and disassembly
- Third-pad (`ERROR_FULL`) handling
- "In transit" status from `SingularityRegistry`
- Done when: a pad on a Create elevator or train re-links after stopping at a new spot

Status:
- [x] `SingularityRegistry` (SavedData): each end of a pair is a pad holding the singularity, known by an id in the pad's NBT, so a pad a contraption carries off and puts down elsewhere is the same end. It keeps dimension, block position, world position (on ships too) and state (placed / in transit). Placed pads refresh their record every second.
- [x] Telling the ways a pad leaves apart, one tick later: its chunk unloaded (still placed there), its singularity dropped as an item or was taken out (the end is gone), or neither: the block is gone, so a contraption took it (in transit). Create removes the block entity before the block, so AE2 drops nothing.
- [x] Statuses: "No partner", "Off network" (another grid), "Unloaded" (its chunk) and "In transit". The link tooltip shows where the partner is, or was last.
- [x] A third pad with the pair anywhere, on any grid, puts all of them in `ERROR_FULL`.
- [x] Debug command `/ae_singularity singularities [id]`
- [x] GameTests (36): a pad moved the way Create does it re-links and its record moves; breaking a pad leaves the partner missing; a partner on another grid is off the network; a copy on another grid is `ERROR_FULL`. GameTests now start from a fresh world each run (`run-gametest/`), so saved data never carries over.
- [x] Testbed rig "contraption" (needs Create): pad B on a Create piston beside a cable column, so it is on the grid at both stops. A lever on the gearshift reverses it. In the dev client the registry followed it: in transit, then placed 3 blocks up.
- [x] Hand tested in the dev client: the piston rig re-links at both stops

**Phase 5: Spatial mode (v1 scope)**
- When both pads hold spatial components, their cube areas swap **blocks, block entities and entities**. Cost and cooldown follow `spatialSwapCost` / `spatialCooldown`, using the smaller range of the two pads, as the old code did.
- Blocks are swapped in each side's **own block space**: plot coordinates on a Sable ship, world coordinates otherwise. **Blocks are never rotated or mirrored.** They keep their exact state and NBT, so multiparts such as AE2 cable buses stay intact. Entities go through the same position-only transfer as Phase 3.
- Block entities move with their NBT. Respect AE2's spatial blacklist tag, plus our own `ae_singularity:spatial_immovable` tag. Never move bedrock or blocks that can't be broken.
- Study AE2's spatial IO and storage-cell code for how it moves regions safely (neighbour updates, lighting, ticking, chunk loading). Reuse its approach, not its internals.
- Done when: a 3×3×3 spatial swap between ground and a rotated Aeronautics ship moves blocks, a chest with its contents, and a player intact

Status:
- [x] Trigger: spatial pads use the same send and receive modes as entity pads. A pad that is ready to send (cooldown over, send mode met) starts the swap if its partner can receive. Without a Redstone Card ("always") the areas swap back and forth every cooldown.
- [x] `SpatialSwap`: captures both cubes, removes block entities before their blocks (nothing drops), places every block without neighbour updates, loads the saved data into the new block entities, then fits shapes and updates neighbours once everything is in place. Entities move last, through the entity transfer. Each cube is in its own pad's grid, so ships work the same way; nothing is rotated.
- [x] Never moved: AE2's spatial blacklist, `ae_singularity:spatial_immovable` (new, empty) and unbreakable blocks (bedrock). A skipped position keeps both sides as they are. Other pads move with their blocks.
- [x] Interference: in one level, if the areas overlap or either area holds the other pad of the pair, nothing swaps and both pads show "Blocked".
- [x] Cost: each pad pays `spatialSwapCost` per block over the smaller pad's cube (`× volume^costExponent`), with its own Acceleration and Energy Cards. Both pads take `spatialCooldown`. The screen shows the swap cost and cooldown for spatial pads.
- [x] GameTests (41): blocks and a chest with its items swap and nothing drops; bedrock stays, with what faced it; entities swap with the blocks; two 3×3×3 cubes swap block for block; mixed sizes swap the smaller cube. Unit test for the swap cost.
- [x] Testbed rig "spatial": two 3×3×3 pads with creative cells; pad A swaps on its button. v2: a loose pad in cube A rides along.
- [x] Status labels are one or two short words; the status tooltip says exactly what is wrong, never "this or that": offline splits into "No power", "No channel" and "Booting"; a partner elsewhere is "Off network", "Unloaded" or "Partner off" (with its reason); "Blocked" lists each cause that applies (the areas overlap, this pad is in the partner's area, the partner is in this pad's area); "Too many" says how many pads hold the pair.
- [x] Testbed rig "spatial_overlap": two 3×3×3 pads 2 blocks apart; their cubes share a glass column, so both show "Blocked".
- [x] Testbed rig "swivel_ship" (needs `-PwithShips`): a glued platform with pad B on a Simulated swivel bearing lying on its side, so the ship tilts. A creative motor at 2 RPM drives it through a clutch (go/stop lever) and a gearshift (reverse lever); the first turn assembles the ship, and stopping holds its angle. Pad A on the lane swaps 3×3×3 cubes with it on its button. v2: the blocks in pad B's cube rest on the deck, so the glue joins them to the ship. v3: a rebuild removes any ship left in the rig's space.
- [x] Hand test: the spatial rig, and a 3×3×3 swap between the ground and a turned ship (the swivel ship rig) (blocks, a chest with items, a player)

**Phase 6: Polish**

Everything that turns the working pad into something players can get, recognise and understand. No behaviour changes.

- **Recipe.** A shaped crafting recipe for the pad, from AE2 materials:

  | | | |
  |---|---|---|
  | Fluix Pearl | Engineering Processor | Fluix Pearl |
  | Calculation Processor | ME Quantum Link Chamber | Calculation Processor |
  | ME Item Cell Housing | Glass Cable | Energy Acceptor (block or cable part) |

  The housing stands for the pad's mode slot (AE2 has no spatial housing), the Energy Acceptor for its energy cell slot. It makes 1 pad: the pad is meant to be expensive. Test: a GameTest or unit test that the recipe loads and gives the pad.
- **Model and textures.** The pad stops borrowing AE2's Energy Acceptor model and gets its own:
  - a part model: a flat pad on the cable face, with a ring around the top;
  - status lights, like AE2's own parts: off, on, and linked;
  - an item model built from the same parts;
  - 16×16 textures in AE2's style. Placeholder pixel art made in-house for now (decided 2026-12-10); the user may replace the PNGs later.
- **Datagen.** NeoForge data providers generate:
  - the recipe;
  - the item model;
  - the `spatial_immovable` tag.
  
  Running `./gradlew runData` rewrites them into `src/generated`, and CI fails if the generated files are out of date. Lang stays hand-written: it changes too often for code to be worth it.
- **Item tooltip.** Hovering over the pad in an inventory says what it does in one line: links with the pad holding the other half of its singularity pair, on the same ME network. Shift shows how: insert a Quantum Entangled Singularity, and a mode component sets entity or spatial mode and its range.
- **Jade tooltip** (when Jade is installed). Looking at a pad shows, without opening it:
  - its status label, plus the exact cause line from the status tooltip;
  - mode and range;
  - cooldown left, in seconds;
  - the partner's position, when it is known.
  
  Jade is an optional dependency: compile against its API, and add it to the dev client only with a `-PwithJade` flag, like `-PwithShips`. AE2's own Jade support picks the part under the crosshair. Check whether we can add lines to it before writing a separate provider.
- **JEI info** (when JEI is installed). An information page on the pad: linking, the two modes, redstone modes, and the cards. Uncomment and use the JEI lines already in `build.gradle`.
- **Ponder** (when Create is installed). Two short scenes:
  1. linking two pads with a singularity pair, then entities moving between them;
  2. a spatial swap.
  
  Moved to a later version (decided 2026-12-10): not in Phase 6.

Phase 6 status (branch `feature/phase-6-polish`):
- [x] Recipe, generated by datagen. Glass cable is AE2's `ae2:glass_cable` tag (any colour); the Energy Acceptor is the block or the cable part. GameTest: both variants make 1 pad.
- [x] Model: `part/teleporter_pad_base` (plate, ring and neck) plus one light model per state. Off: dim ring inlays. On (powered): the four ring inlays light up. Linked: the inlays light, and the fluix centre glows dimly; each scan (or swap) flashes it full, and it fades back over the cooldown; a pad that receives entities flashes too, fading with the sender's cooldown. The glow is drawn each frame (`PadGlowRenderer`); clients get a flash count and the fade length through the part's stream. The neck carries AE2's indicator too. The client gets "linked" through the part's stream. The collision boxes follow the new shape (still 4 deep, so the cable stub is unchanged). Placeholder textures: `textures/part/teleporter_pad_{top,ring,lights,glow}.png`.
- [x] Datagen: recipe, item model and the `spatial_immovable` tag, in `src/generated`. CI (`github.actions.test`) runs `runData` first and fails if `src/generated` changes.
- [x] Item tooltip: one line on what the pad does; Shift shows the singularity, the components and receive-only.
- [x] Jade (and The One Probe): through AE2's own `PartTooltips` API, so no Jade dependency. It shows the status label, its cause (except when linked), mode and range, cooldown left (s) and where the partner is. Dev client: `-PwithJade`.
- [x] JEI: an information page on the pad (linking, entity, spatial, redstone, cards, energy). The JEI API is `compileOnly`; dev client: `-PwithJei`.
- [x] Testbed rig "polish": a linked pair, a powered pad with no singularity, a pad with no cable, and a chest with one recipe's ingredients beside a crafting table.
- [x] Hand tested in the dev client: model, ring and light states, flash on scan and on arrival, item tooltip (and Shift), JEI recipe and info page, crafting in survival.
- Done when: in a fresh survival world with AE2 (plus Jade and JEI), a player can craft a pad, see what it is and its status without opening it, and read how to use it in JEI. The pad has its own look in the world and in the inventory.

Open questions (to decide before starting):
1. ~~Recipe~~: decided, see Recipe above (1 pad per craft).
2. ~~Textures~~: decided, placeholder pixel art (see Textures above).
3. ~~Ponder~~: decided, a later version.

Status:
- [x] Open questions decided

**Phase 7: Ship reach**

A pad on an Aeronautics ship reaches outside the ship, and a world pad reaches into ships passing through its area: a crane arm's pad grabs items and blocks off the ground, two ships' pads grab off each other.

- Entities (items, mobs, players) already worked: Sable keeps them in world coordinates, and the scan converts each one into the pad's grid (Phase 3). Now tested on moving ships.
- Blocks (spatial): each cell of a pad's cube finds its block at the cell's centre in world space: the pad's own grid first, then the world, then any other ship there (Sable Companion's `runIncludingSubLevels`). An empty cell is the pad's own ship's when it is inside that ship's block bounds (its deck, its hold), else another ship's when it is inside that one's bounds (a block sent onto a passing boom joins it), else the world's (decided 2026-12-10: blocks dropped from a crane arm into open air land in the world; no "keep on my ship" toggle for now). Nothing is rotated: only the cell's centre point is converted, so on a tilted ship what it grabs comes out at a slant.
- Each block is taken at most once (cells of a tilted cube can land on the same block), and the two pads never move.
- Repeatable rigs: `/aesdev testbed run <rig>` rebuilds a rig and plays its script (levers, buttons, waits), reporting PASS or FAIL for each check in chat and the log. `./gradlew runClient -PtestbedRun=<rig>` plays it on its own once the world loads.

Phase 7 status (branch `feature/phase-7-reach`):
- [x] `ShipReach` (cells across grids) and `SpatialSwap` taking each block once
- [x] GameTest: a cube whose cells all land on one block takes it once (47 GameTests)
- [x] Rig runner (`RigRun`): scripts of waits, actions and checks, played side by side.
- [x] Create contraptions: anchored ones (piston, bearing, gantry, train) never teleport (Create tags them `c:teleporting_not_supported`); people on them do. A minecart contraption rides its cart, so it goes with it and still works on arrival. A spatial swap leaves the controller of an assembled contraption (piston, bearing, pulley) where it is: moving it away made the contraption delete itself with all its blocks.
- [x] Moving testbed rigs, one case each. Each has a Loop lever (plays its cycle over and over; each cycle undoes the last, so it can run forever) and a Reset button (rebuilds it, ships included) by its signs; a second sign says what should happen. `/aesdev testbed run <rig>` (or `-PtestbedRun=<rig>[*cycles]`) rebuilds it and plays one cycle (or that many) with every check in chat. They live in their own dev world, "Moving Rigs" (`-PquickPlay="Moving Rigs"`), 40 blocks apart; other worlds get only the stationary rigs. A looping rig starts a new cycle only with a player within 64 blocks. Cranes are Aeronautics booms on swivel bearings, turned by Create Sequenced Gearshifts.
  - `crane_pile`: a crane's pad (under its boom tip, facing down) swaps a pile on a stand (blocks, a chest, items) with lane pad A's cube.
  - `ship_pass`: a world pad over a boom's tip swaps the block on it with lane pad B's each time the boom comes round.
  - `ship_to_ship`: a low boom swings under a high one, whose pad swaps its cargo with lane pad A's cube.
  - `ship_grab`: a crane with both pads on its own ship takes the pile off a stand into its hold and carries it home.
  - `bearing_swap`: spatial pads swap while a turning bearing in the cube stays with its arm.
  - `arm_field`: an armor stand goes between entity pads while a bearing arm turning through the area stays.
  - `minecart`: a chest rides a minecart contraption between two pads; cart assemblers mount it and put it down.
  - All seven pass their scripted cycle.
- [x] Hand tested in the dev client

**Phase 8: Mixed components**

What happens when the two pads of a pair hold different components (decided 2026-12-11):
- Entity pads of different sizes: arrivals land in the receiver's own area, positions scaled to fit (was: a cube the sender's size in front of the receiver, outside its outline).
- Spatial pads of different sizes: they swap the smaller pad's cube (as before). The bigger pad's outline shows the cube that swaps in solid blue and the rest of its area in half-transparent orange.
- A spatial pad with an entity or receive-only partner works as an entity pad of its range (as before).

Phase 8 status (branch `feature/mixed-components`):
- [x] Arrivals in the receiver's own area; GameTest `arrivalsLandInTheReceiversArea` (48 GameTests)
- [x] Outline: blue for the cube that moves, half-transparent orange for the unused rest; synced as the pad's active range
- [x] Testbed rigs `spatial_sizes` (3x3x3 with 1x1x1, button) and `entity_sizes` (4k with 1k), outlines on
- [x] Hand tested in the dev client

**Phase 9: Entity components**

Items and living things are split by component (decided 2026-12-11):
- New items: 1k, 4k, 16k, 64k and 256k Entity Components. In a pad they send everything (players, mobs, items), ranges 1 to 9.
- AE2's own cell components now send only items: dropped items and XP orbs. Same ranges.
- Recipes follow AE2's spatial components with ender pearls for fluix pearls and fluix dust for glowstone: 1k is fluix dust and ender pearls round an Engineering Processor, each next tier four of the one below.
- Textures: AE2's storage components with the blue turned ender green.
- A spatial pad with a non-spatial partner still acts as an entity pad (sends everything).
- Later idea, not planned: a drive-like block whose item, entity or spatial cells are the other end of a pad.

Phase 9 status (branch `feature/entity-components`):
- [x] `ModeComponents`: one table of component → mode and range; `PadMode.ITEMS`; the scan keeps only items for it
- [x] Items, recipes (datagen), item models, textures, creative tab, tooltips, lang and JEI page
- [x] GameTests: a storage-component pad sends a diamond and leaves a pig; the five recipes (50 GameTests). Tests and testbed rigs that move mobs and players use entity components now (every such rig bumped).
- [x] Testbed rig `items_only`: AE2 1k pad sends items only, entity pad sends everything back
- [x] Hand tested in the dev client

**Phase 10: Review fixes**

A logic review of the teleporter (2026-12-11) found 13 holes. Decisions on how each is closed:
- Dragons: the scan skips multipart pieces (`PartEntity`) and anything in the new entity tag `ae_singularity:teleport_blacklist` (the Ender Dragon by default). Moving a dragon part used to clone the dragon in the other dimension.
- Claims: a pad acts as its owner (the grid node's owning player) through AE2's fake player. A block is protected when `mayInteract` fails or a `BreakEvent` for it is cancelled, as AE2's Matter Cannon checks. Protected blocks don't swap, entities standing in protected blocks aren't picked up, and nothing lands in one.
- The world's edge: a spatial cell swaps only if it is inside build height, below the dimension's logical height (the Nether roof) and inside the world border. Cells on a Sable ship skip the last two checks.
- Swapped blocks that can't stay where they land (torches, buttons) drop as items instead of vanishing.
- Spatial swaps move everything standing in the cube, including entities other pads skip (immune mobs, item frames), so nothing is left inside a block.
- Arrivals: an entity lands at its mapped spot or straight above or below it inside the receiver's area, in free space, inside the world and not in a protected block. If there is no such spot it stays home, and the pad pays nothing.
- Config `playersMustSneak` (off by default): entity pads send a player only while they sneak, a vehicle only if every player on it sneaks. Spatial swaps ignore it.
- Sleepers wake before they go. Item frames, paintings and leashes stay on their wall.
- A two-way pair whose areas overlap moves each entity once.
- Ship pads: overlap between two pads on different grids (ship and world, two ships) is checked in world blocks, not in grid coordinates.
- Memory Card import keeps the energy cells it can hold.
- Removing the Redstone Card drops a latched pulse.
- A running cooldown scales when Acceleration Cards change.
- "Too many pads" counts every recorded end of the singularity, loaded or not.
- Registry lookups are indexed by frequency.

Phase 10 status (branch `fix/teleporter-review`):
- [x] Fixes above; `SafetyTests` adds 18 GameTests (68 GameTests)
- [x] Testbed rigs `safe_landing` (slabs over the receiver), `spatial_edges` (wall torch and item frame at a swap's edge) and `frames_stay` (item frame on an entity pad)
- [x] Hand tested in the dev client

**Phase 11: Code review fixes**

A code review of `main` (2026-12-12). Decisions:
- Pads send their state to clients only when it changes. A blocked spatial pair used to set "linked" and then "interference" every tick, so each pad resent its lights twice a tick.
- Ship interference (Sable lookups for every cell) is looked up every tick only while it matters (a side is ready and the pair is not blocked); otherwise once a second. Sable's methods found by reflection are looked up once per class.
- A copied pad becomes an end of its own (see Duplicates above).
- The Memory Card never takes an item from the player that the slot would refuse, and gives back anything that does not go in.
- The per-slot card limit is read from the config each time.
- If Create's contraption class loses its `controllerPos` field, the log says so once.
- Dev code (testbed, GameTests, their structure) moved to the `dev` source set. The client, server and GameTest runs load it with the mod; the jar does not have it.
- AE2 19.2.20 or later is required; the bundled Sable Companion range is capped below 2. The pad's glow sprite is added to the block atlas by our own atlas file.
- The energy pool moved out of `TeleporterPadPart` into `PadEnergy`; GameTests share their setup helpers in `Rig`.

Phase 11 status (branch `fix/code-review`):
- [x] Fixes above, a GameTest for each bug fix and a pad NBT round trip (75 GameTests)
- [x] Hand tested in the dev client

## Decisions

1. **Pad form:** an AE2 cable-bus part, as in the old mod. No full-block pad.
2. **Mod ID and package:** `ae_singularity` / `io.github.myrddraall.aesingularity`.
3. **License:** MIT.
4. **Spatial mode:** in scope for v1 (Phase 5).
5. **Partner chunk not ticking entities:** pads still send. If the partner's chunk is loaded but not ticking entities (at the edge of the loaded area), arrivals wait there, frozen and unseen, until it ticks. They are not lost.

## Dev notes

- Layout: a pnpm workspace on cpdevtools/git-flow. The mod is in `packages/ae-singularity` (Gradle).
- Build: `./gradlew build`. Run: `./gradlew runClient`. GameTests: `./gradlew runGameTestServer`. Run all of these from `packages/ae-singularity`.
- CI runs `github.actions.build` and `github.actions.test`, which call Gradle with `-Pmod_version=$PROJECT_VERSION`. Put JUnit tests where `./gradlew test` picks them up.
- AE2 comes from `https://maven.neoforged.net/releases` (`org.appliedenergistics:appliedenergistics2`).
- Reference clone of the old project, for reading only; never copy its build setup.
