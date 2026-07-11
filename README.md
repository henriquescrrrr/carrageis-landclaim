# LandClaim

A chunk-based land protection plugin for **Paper 1.21.4+** (Java 21). Players can claim chunks for a configurable price, protect them from griefing, and manage trust with other players. Integrates with **MultiBank** (primary) and **Vault** (fallback) for economy.

---

## Features

- **Chunk Claiming** — Claim the chunk you're standing in for a configurable price. Flat or scaling pricing modes.
- **Multi-Chunk Selection** — Select multiple chunks in preview mode and purchase them all at once.
- **Trust System** — Per-chunk and global trust. Trusted players can build, break, and interact in your claims.
- **Full Protection** — Blocks break/place, bucket use, container access, explosions, fire spread, piston grief, enderman grief, and PvP in claimed chunks.
- **Chunk Reservations** — Reserve chunks for a small fee to prevent others from claiming them. Reservations expire after a configurable duration. Reservation price is subtracted when converting to a full claim. Players are notified when reservations expire (on login and in real-time). Preview mode shows red particles for chunks reserved by others.
- **Public API** — `LandClaimApi` interface registered in Bukkit's ServicesManager. Other plugins (ToolMods, Market, etc.) can check `canBuild()`, `isClaimed()`, `isReserved()`, `getOwner()`, `isTrusted()`, and more.
- **Adjacency & Bulk Discounts** — Get discounts when claiming chunks adjacent to existing claims or when purchasing multiple chunks at once. Configurable rates with a max discount cap.
- **Chunk Border Particles** — Visual particle borders shown when entering another player's claim. Configurable particle type, color, duration, and spacing. Can be toggled per-player.
- **Dual Economy** — Seamless integration with MultiBank (primary) and Vault (fallback). Auto-detection or forced provider mode.
- **Async Economy** — All economy operations use `CompletableFuture` — never blocks the main thread.
- **SQLite Storage** — Persistent data stored in `plugins/LandClaim/claims.db`. All claims loaded into memory on startup for O(1) lookups.
- **Multi-Language** — Ships with `en_US`, `pt_PT`, and `fr_FR`. Fully customizable via MiniMessage syntax.
- **Brigadier Commands** — All commands registered via Paper's `LifecycleEvents.COMMANDS` with tab-completion.
- **Login Notifications** — Players are notified about expired reservations when they log in.
- **Faction Integration** — Optional hook interface for future factions plugin (disabled by default).

---

## Commands

| Command | Alias | Description | Permission |
|---|---|---|---|
| `/claim` | `/lc` | Claim the chunk you're standing in | `landclaim.claim` |
| `/unclaim` | | Unclaim the chunk you're standing in | `landclaim.claim` |
| `/claims` | | List all your claimed chunks | `landclaim.claim` |
| `/claiminfo` | | Show info about the current chunk | `landclaim.claim` |
| `/claim particles` | `/lc particles` | Toggle chunk border particles for yourself | `landclaim.claim` |
| `/claim reserve` | `/lc reserve` | Reserve the chunk you're standing in | `landclaim.claim` |
| `/claim unreserve` | `/lc unreserve` | Cancel your reservation on the current chunk | `landclaim.claim` |
| `/claim reservations` | `/lc reservations` | List all your active reservations | `landclaim.claim` |
| `/trust <player>` | | Trust a player in the current chunk | `landclaim.trust` |
| `/untrust <player>` | | Remove trust from a player in the current chunk | `landclaim.trust` |
| `/trustall <player>` | | Trust a player in **all** your chunks | `landclaim.trust` |
| `/untrustall <player>` | | Remove global trust from a player | `landclaim.trust` |
| `/trustlist` | | List trusted players in the current chunk | `landclaim.trust` |
| `/claimadmin unclaim <x> <z> [world]` | | Force-unclaim any chunk | `landclaim.admin` |
| `/claimadmin info <player>` | | List all claims of a player | `landclaim.admin` |
| `/claimadmin bypass` | | Toggle admin bypass (build anywhere) | `landclaim.admin` |
| `/claimadmin reload` | | Reload config and language files | `landclaim.admin` |

---

## Permissions

| Permission | Description | Default |
|---|---|---|
| `landclaim.claim` | Allows claiming/unclaiming chunks and viewing claim info | `true` |
| `landclaim.trust` | Allows trusting/untrusting players | `true` |
| `landclaim.admin` | Admin commands (force unclaim, bypass, reload, info) | `op` |
| `landclaim.bypass` | Bypass claim protection | `false` |
| `landclaim.unlimited` | No claim limit (ignores `max-claims`) | `false` |

---

## Configuration

The main config file is located at `plugins/LandClaim/config.yml`.

### Economy

```yaml
economy:
  # AUTO = try MultiBank first, then Vault
  # MULTIBANK = force MultiBank only
  # VAULT = force Vault only
  mode: AUTO
  priority: ["MULTIBANK", "VAULT"]
```

### Claims

```yaml
claims:
  price: 150000.0           # Price per claim (currency units)
  price-mode: FLAT           # FLAT or MULTIPLIER
  price-multiplier: 0.1      # If MULTIPLIER: price * (1 + owned_claims * multiplier)
  unclaim-refund: 0.0        # 0.0 = no refund, 0.5 = 50%, 1.0 = full refund
  max-claims: 5              # Max claims per player (0 = unlimited)
  disabled-worlds:
    - "world_the_end"        # Worlds where claiming is disabled
```

**Price scaling example** (MULTIPLIER mode, price `150000`, multiplier `0.1`):
| Claim # | Price |
|---|---|
| 1st | $150,000 |
| 2nd | $165,000 |
| 3rd | $180,000 |
| 4th | $195,000 |

### Reservations

```yaml
claims:
  reservation:
    enabled: true              # Enable chunk reservations
    price: 5000.0              # Price to reserve a chunk
    expiry-days: 7             # Days before reservation expires
    max-reservations: 9        # Max active reservations per player
    subtract-from-claim-price: true  # Subtract reservation price when claiming
    unreserve-refund: 0.0      # Refund rate when cancelling (0.0–1.0)
```

### Discounts

```yaml
claims:
  discounts:
    adjacency-enabled: true    # Discount for chunks next to existing claims
    adjacency-rate: 0.10       # 10% off per adjacent chunk
    bulk-enabled: true         # Discount for selecting multiple chunks
    bulk-threshold: 4          # Min chunks to trigger bulk discount
    bulk-rate: 0.05            # 5% off each chunk
    max-discount-rate: 0.25    # Max combined discount (25%)
```

**Discount stacking**: Adjacency and bulk discounts are additive but capped at `max-discount-rate`. Example: chunk is adjacent (10%) + bulk selection of 4+ (5%) = 15% off.

---

## Reservation System — How It Works

The reservation system lets players "lock" chunks before they have enough money to fully claim them.

### Mechanics

1. **Reserve**: `/claim reserve` — pays a small fee (default 5,000€) to reserve the chunk you're standing in
2. **Protection**: reservations do **NOT** protect chunks — anyone can still build/break/interact. The reservation only prevents **other players from claiming** the chunk
3. **Expiry**: reservations expire after a configurable time (default 7 days). No refund on expiry
4. **Convert to claim**: use the normal `/claim` flow on a reserved chunk. The reservation price is subtracted from the claim price (e.g., claim = 150k, reservation = 5k → you pay 145k)
5. **Cancel**: `/claim unreserve` — cancels the reservation. Refund is configurable (default: no refund)
6. **Notifications**: players are notified about expired reservations on login and in real-time when online
7. **Preview hints**: during `/claim` preview mode, reserved chunks show red particles if reserved by someone else, green if reserved by you

### Visual Guide

| Chunk State | Preview Color | Can Select? |
|---|---|---|
| Unclaimed, unreserved | Green | Yes |
| Reserved by **you** | Green + message | Yes (discount applied) |
| Reserved by **someone else** | Red + message | No |
| Already claimed | N/A (blocked at select) | No |
| Already selected | Yellow | Already in selection |

---

## Public API

Other plugins can check claim permissions and reservation status via `LandClaimApi`, registered in Bukkit's `ServicesManager`.

### Usage

```java
RegisteredServiceProvider<LandClaimApi> reg =
    Bukkit.getServicesManager().getRegistration(LandClaimApi.class);
if (reg != null) {
    LandClaimApi api = reg.getProvider();

    // Check if a player can build at a block (respects ownership, trust, bypass, min-Y)
    boolean canBuild = api.canBuild(player, block);

    // Check if a chunk is claimed or reserved
    boolean claimed = api.isClaimed("world", chunkX, chunkZ);
    boolean reserved = api.isReserved("world", chunkX, chunkZ);

    // Get owner/reserver UUID
    UUID owner = api.getOwner("world", chunkX, chunkZ);
    UUID reserver = api.getReserver("world", chunkX, chunkZ);
}
```

### Available Methods

| Method | Description |
|---|---|
| `canBuild(Player, Block)` | Check if a player can build/break at a block (owner, trust, bypass, min-Y) |
| `isClaimed(world, x, z)` | Check if a chunk is claimed |
| `isReserved(world, x, z)` | Check if a chunk is reserved |
| `getOwner(world, x, z)` | Get the owner UUID of a claimed chunk (null if unclaimed) |
| `getReserver(world, x, z)` | Get the UUID of who reserved a chunk (null if not reserved) |
| `isTrusted(UUID, world, x, z)` | Check if a player is trusted in a chunk (chunk + global trust) |
| `isInClaim(Location)` | Check if a location is in a claimed chunk |

### Protection

```yaml
protection:
  block-explosions: true          # Block TNT, creepers, beds, etc.
  block-fire-spread: true         # Block fire spread in claims
  block-piston-grief: true        # Block pistons pushing into claims
  block-enderman-grief: true      # Block enderman picking up blocks
  allow-door-interaction: true    # Non-trusted can use doors/trapdoors/gates
  allow-redstone-interaction: true # Non-trusted can use buttons/levers
  allow-mob-spawning: true        # Allow mobs to spawn in claims
  block-pvp-in-claims: false      # Block PvP if either player is in a claim
```

### Particles

```yaml
particles:
  enabled: true
  duration-seconds: 3        # How long borders are shown
  particle-type: DUST        # DUST, HAPPY_VILLAGER, FLAME, etc.
  dust-color:                # RGB color for DUST particles
    r: 255
    g: 50
    b: 50
  dust-size: 1.0
  spacing: 0.5               # Distance between particles (blocks)
  y-range: 2                 # Y levels above/below player
```

### Factions (Optional)

```yaml
factions:
  enabled: false             # Enable when a factions plugin is installed
  auto-trust-members: true   # Auto-trust faction members in faction claims
```

---

## Protection Details

When a chunk is claimed, the following actions are **blocked** for non-owner, non-trusted players:

| Action | Blocked | Configurable |
|---|---|---|
| Block break | Always | No |
| Block place | Always | No |
| Bucket fill/empty | Always | No |
| Container access (chests, barrels, furnaces, hoppers, etc.) | Always | No |
| Entity interaction (armor stands, item frames) | Always | No |
| Hanging entity break (paintings, item frames) | Always | No |
| Door/trapdoor/gate interaction | Configurable | `allow-door-interaction` |
| Button/lever interaction | Configurable | `allow-redstone-interaction` |
| Explosions (TNT, creeper, bed) | Configurable | `block-explosions` |
| Fire spread | Configurable | `block-fire-spread` |
| Piston push into claim | Configurable | `block-piston-grief` |
| Enderman grief | Configurable | `block-enderman-grief` |
| PvP | Configurable | `block-pvp-in-claims` |

Protection messages are sent via **action bar** with a 2-second cooldown to prevent spam.

---

## Economy Integration

LandClaim uses a dual economy provider system:

1. **MultiBank** (primary) — Direct API integration via `ServicesManager`. Uses `long cents` internally for precision. Async operations.
2. **Vault** (fallback) — Standard Vault `Economy` service. Synchronous calls wrapped in `CompletableFuture`.

### Detection Order

| Config Mode | Behavior |
|---|---|
| `AUTO` | Tries providers in `priority` order (default: MultiBank → Vault) |
| `MULTIBANK` | Forces MultiBank only |
| `VAULT` | Forces Vault only |

If no economy provider is found, claims are **free** and a warning is logged.

---

## Language Files

Language files are located in `plugins/LandClaim/lang/`. The active language is set in `config.yml`:

```yaml
language: en_US
```

Included languages:
- `en_US.yml` — English
- `pt_PT.yml` — Portuguese
- `fr_FR.yml` — French

All messages use [MiniMessage](https://docs.advntr.dev/minimessage/format.html) syntax. The `{prefix}` placeholder is automatically replaced with the configured prefix in every message.

### Adding a Language

1. Copy `lang/en_US.yml` to `lang/<locale>.yml`
2. Translate the values
3. Set `language: <locale>` in `config.yml`
4. Reload with `/claimadmin reload`

---

## Data Storage

All data is stored in an SQLite database at `plugins/LandClaim/claims.db`.

| Table | Purpose |
|---|---|
| `claims` | Claimed chunks (world, x, z, owner, timestamp) |
| `chunk_trust` | Per-chunk trusted players |
| `global_trust` | Global trust relationships |
| `player_settings` | Player settings (particle toggle) |
| `chunk_reservations` | Chunk reservations (world, x, z, owner, expiry, price) |

On startup, all claims are loaded into memory using `ConcurrentHashMap` for O(1) lookups during protection events. Trust and player settings are lazy-loaded and cached.

---

## Installation

1. Download `LandClaim-1.0.0.jar` from the `build/libs/` folder (or build from source)
2. Place the JAR in your server's `plugins/` folder
3. **(Optional)** Install [MultiBank](https://github.com/henriquescrrrr/carrageis-multibank) or [VaultUnlocked](https://modrinth.com/plugin/vaultunlocked) for economy support
4. Start/restart the server
5. Edit `plugins/LandClaim/config.yml` to your liking
6. Reload with `/claimadmin reload`

### Building from Source

```bash
git clone <repository-url>
cd LandClaim
./gradlew build
```

The built JAR will be at `build/libs/LandClaim-1.0.0.jar`.

**Requirements:**
- Java 21+
- Paper 1.21.4+
- (Optional) MultiBank or Vault for economy
- (Optional) PlaceholderAPI for placeholders

---

## Technical Notes

- **O(1) claim lookups** — Protection events (block break/place, interactions) fire very frequently. All lookups use `ConcurrentHashMap<String, ConcurrentHashMap<Long, ClaimedChunk>>` with chunk keys packed into a single `long` for instant access.
- **No main-thread blocking** — Economy operations use `CompletableFuture` with results scheduled back to the main thread via `Bukkit.getScheduler().runTask()`.
- **Chunk key packing** — `chunkX` and `chunkZ` are packed into a single `long` via `((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL)` for memory-efficient and collision-free map keys.
- **Client-side particles** — Border particles use `player.spawnParticle()` so they are only sent to the relevant player, not broadcast to all clients.
- **Graceful restarts** — All data is persisted in SQLite. On startup, claims are loaded into memory. On shutdown, active particle tasks are cancelled and the database connection is closed.

---

## Project Structure

```
src/main/java/pt/henrique/landclaim/
├── LandClaim.java                          # Main plugin class
├── api/
│   ├── LandClaimApi.java                   # Public API interface (ServicesManager)
│   └── LandClaimApiImpl.java               # API implementation delegating to ClaimManager
├── command/
│   └── ClaimCommands.java                  # All Brigadier commands
├── config/
│   ├── ConfigManager.java                  # Config loader with typed getters
│   └── LangManager.java                    # Language file loader (MiniMessage)
├── economy/
│   ├── EconomyManager.java                 # Dual provider manager
│   ├── EconomyProvider.java                # Provider interface
│   ├── MultiBankProvider.java              # MultiBank API integration
│   └── VaultProvider.java                  # Vault Economy integration
├── hook/
│   └── PlayerSettingsHook.java             # PlayerSettings per-player language hook
├── listener/
│   ├── BlockProtectionListener.java        # Block break/place/bucket/explosion/fire/piston/enderman
│   ├── InteractionProtectionListener.java  # Containers/doors/redstone/entities/PvP/hangings
│   ├── PlayerMoveListener.java             # Chunk change detection, enter/leave messages, particles
│   └── ReservationNotifyListener.java      # Login notification for expired reservations
├── manager/
│   └── ClaimManager.java                   # In-memory claim + reservation cache, trust management
├── model/
│   ├── ChunkReservation.java               # Reservation data model (world, chunk, owner, expiry, price)
│   ├── ChunkSelection.java                 # Multi-chunk selection entry (chunk coords + price)
│   ├── ClaimPreview.java                   # Preview/selection session state
│   ├── ClaimedChunk.java                   # Claimed chunk data model
│   └── PlayerClaimData.java                # Per-player data model (trust, particles, bypass)
├── particles/
│   └── ChunkBorderRenderer.java            # Chunk border particle rendering
└── storage/
    └── ClaimStorage.java                   # SQLite persistence layer
```

---

## License

All rights reserved.

