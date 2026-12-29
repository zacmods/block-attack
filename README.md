# Block Attack

A Minecraft mod that builds a giant arcade shooter in the world. A fleet of block-built ships drops in from the sky and marches down toward the ground; you stand back with a Remote and drive the cannon.

Sister mod to [Blockfall](https://github.com/zacmods/blockfall). Planned target: Fabric, Minecraft Java Edition 26.4.

## What's here

| Module | Status | What it is |
| --- | --- | --- |
| `block-attack-core` | Done | The whole game with no Minecraft code: fleet, cannon, shots, bombs, bunkers, bonus ship, waves, score, saving. |
| `block-attack-fabric` | Not started | The Fabric mod that builds the board and runs the game on it. |

## How the game plays

- The board is 56 wide and 44 tall. The fleet is 24 ships (6 × 4), each 5 × 4 blocks.
- The fleet marches side to side and comes down 2 rows at each edge. It speeds up as ships are destroyed, and each wave is faster and starts lower than the last.
- The game ends when you run out of lives, or when the fleet comes down to the bunkers.
- Bombs break a bunker block in one hit. Your own shots crack it, then break it. Bunkers are rebuilt every wave.
- A shot can destroy a falling bomb.
- Once per wave a bonus ship may cross the top, worth 100, 200 or 300 points.
- Ships are worth 10, 20, 30 or 40 points (higher rows are worth more), clearing a wave 100 × its number. Every 3,000 points is an extra life, up to 6.

| | Easy | Normal | Hard |
| --- | --- | --- | --- |
| Lives | 5 | 3 | 3 |
| Your shots in the air at once | 3 | 2 | 1 |
| Bombs in the air at once | 2 | 3 | 5 |
| Average time between bombs | 2 s | 1.4 s | 0.9 s |
| Ticks per fleet step, full fleet | 14 | 12 | 10 |

All of these numbers are in `GameRules.java`.

**Rewards:** 1 experience for every 2 ships, 10 for each wave cleared, and an emerald for each bonus ship.

## Building

You need JDK 21 or newer (the Fabric mod will need JDK 25).

```
./gradlew test     # run the game-logic unit tests
./gradlew build
```

Every push to `main` builds and runs the tests on GitHub (Actions tab).

## How the mod will use it

```java
BlockAttackGame game = new BlockAttackGame(Difficulty.NORMAL, seed);
game.start();

// From the Remote's packets. Every key is held, FIRE included:
game.press(Input.LEFT);
game.release(Input.LEFT);

// Once per server tick, from the Game Base's block entity:
game.tick();
for (GameEvent e : game.drainEvents()) {
    // particles, sounds and messages
}
// Then draw what's there now: ships(), frame(), shots(), bombs(), bonusShip(), cannonX(), bunkerStrength(x, y)
```

- x is 0 to 55 left to right; y is 0 at the ground and points up, like Minecraft.
- Each ship is one position, so it can be one display entity with a custom block model. Shots and bombs keep the same `id` for their whole flight, so each can keep its display entity.
- While the phase is `ENTERING`, `ships()` gives the spots the fleet is dropping to and `entryProgress()` how far along it is.
- Only the bunkers need real blocks. `bunkerStrength` is 2 whole, 1 cracked, 0 gone.
- `save()` and `load()` keep a game as one line of text. `load` throws `IllegalArgumentException` on a damaged save.
- Call `setPaused(true)` when any of the board's chunks unloads, and `releaseAll()` when the player puts the Remote away or walks out of range.

## Files in block-attack-core

| File | What it does |
| --- | --- |
| `BlockAttackGame` | The game: phases, movement, hits, waves, scoring, saving |
| `GameRules`, `Difficulty` | Every timing and difficulty number |
| `Layout` | Board size and where everything stands |
| `ShipKind`, `Sprite` | The ship designs. Hits use the same pictures, so a shot through a gap misses |
| `GameEvent` | What happened each tick, for the world to show |
| `Rewards`, `HighScores` | What a finished game earns; a board's top-5 table |
| `Input`, `Pos`, `SplitMix64` | Keys, positions, and randomness with savable state |

The tests include `Bot`, a simulated player that plays whole games to check that Easy, Normal and Hard really are in that order.
