# They Attack!

A Minecraft mod that builds a giant arcade shooter in the world. A fleet of block-built ships drops in from the sky and marches down toward the ground; you stand back with a Remote and drive the cannon.

Sister mod to [Blockfall](https://github.com/zacmods/blockfall). Both can be installed together.

Target: Minecraft Java Edition 26.4, Fabric Loader 0.20.1, Fabric API 0.169.2+26.4.

## What's here

| Module | Status | What it is |
| --- | --- | --- |
| `they-attack-core` | Done | The whole game with no Minecraft code: fleet, cannon, shots, bombs, bunkers, bonus ship, waves, score, saving. |
| `they-attack-fabric` | Done | The Fabric mod: the They Attack Base builds the board behind itself and runs the game on it, played with the Remote. Packs `they-attack-core` inside its jar. |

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

## Playing

1. Get a **They Attack Base** and a **They Attack Remote**: from the Tools & Utilities creative tab, or crafted in Survival (the recipes unlock once you carry redstone):

   ```
   They Attack Base                 They Attack Remote
   iron   glass      iron            .       lever       .
   redst. target     redst.          button  iron ingot  button
   smooth stone x3                   .       iron ingot  .
   ```

2. Place the base, looking the way you want the board to face away from you. The board stands just behind it and needs a **clear space 58 wide and 45 tall, one block thick, level with the base**. Grass and snow layers are fine. If something is in the way, sparks mark it. On bumpy ground, put the base a few blocks up.
3. Right-click the base with the Remote to link them. Right-click again for the **setup menu**: Difficulty, Frame (Metal, Copper, Light beams, Base only, Invisible) and Theme (Concrete, Builder, Wool, Ore blocks). Press **Start**.
4. Stand about 40 blocks back, so the whole board fits on your screen. Press any game key: after 3-2-1 the fleet drops in.

| Control (while holding the Remote) | Default |
| --- | --- |
| Move left / right (hold to keep moving) | Left / Right arrow |
| Fire (hold to keep firing) | Up arrow, left click or right click |
| Pause / carry on (after a 3-2-1) | Backspace, from anywhere in range |
| Stop a paused game | Sneak + Backspace |

Score, wave and lives show at the top of your screen while you hold the Remote. It works up to 80 blocks from the base. Rebind the keys in Options > Controls > Key Binds, under "They Attack! (while holding its Remote)".

**Stopping at the base:** sneak and right-click it to stop the game; again to put the board away. Breaking the base removes everything and drops the base. A game in progress is saved with the world and comes back paused.

**Commands** (operators, for the nearest base within 80 blocks): `/theyattack start [easy|normal|hard]`, `stop`, `pause`, `resume`, `status`, `left`, `right`, `fire`.

## Changing themes and ships

- Each theme is one line in `BlockTheme.java`, listing vanilla block names. Bright blocks work best.
- Each ship is a small picture in `ShipKind.java` (in `they-attack-core`).

The build writes the models from those two files, so what you see is always exactly what you can hit.

## Building

You need **JDK 25**. The first run downloads Gradle, Minecraft and Fabric, so it takes a few minutes.

```
./gradlew test                                      # game-logic unit tests
./gradlew :they-attack-fabric:runClient            # start Minecraft with the mod
./gradlew :they-attack-fabric:runClientGameTest    # play automatically and take screenshots
./gradlew build                                     # build the mod jar
```

The jar ends up in `they-attack-fabric/build/libs/theyattack-1.0.0+26.4.jar`. To play it, put it in your `mods` folder along with Fabric API for 26.4.

Every push to `main` builds on GitHub (Actions tab), runs the unit tests, and then:

- plays on a real dedicated server, stops it mid-game, starts it again and checks the game came back (`SmokeTest.java`);
- plays in the real game client with real key presses and takes screenshots (`TheyAttackClientTest.java`).

Both tests run with Blockfall installed as well, to check the two get along.

The jar, logs and `screenshots` folder are saved to the `builds` branch.

## How the mod uses the core

```java
TheyAttackGame game = new TheyAttackGame(Difficulty.NORMAL, seed);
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

## Files in they-attack-core

| File | What it does |
| --- | --- |
| `TheyAttackGame` | The game: phases, movement, hits, waves, scoring, saving |
| `GameRules`, `Difficulty` | Every timing and difficulty number |
| `Layout` | Board size and where everything stands |
| `ShipKind`, `Sprite` | The ship designs. Hits use the same pictures, so a shot through a gap misses |
| `GameEvent` | What happened each tick, for the world to show |
| `Rewards`, `HighScores` | What a finished game earns; a board's top-5 table |
| `Input`, `Pos`, `SplitMix64` | Keys, positions, and randomness with savable state |

The tests include `Bot`, a simulated player that plays whole games to check that Easy, Normal and Hard really are in that order.

## Files in they-attack-fabric

| File | What it does |
| --- | --- |
| `block/entity/GameBaseBlockEntity` | Builds the board, runs the game each tick, saves it, hands out rewards |
| `block/GameBaseBlock`, `FrameBlock`, `BunkerBlock` | The block you place; the frame; bunker blocks, whole or cracked |
| `block/PartBlock`, `game/Part` | Ships, cannon, shots and bombs, as models for display entities |
| `game/BoardGeometry` | Maps board squares to world positions |
| `game/BoardVisuals` | Moves everything, debris, effects, sounds, the score text |
| `game/BoardOwnership`, `game/LoadedBases` | Cleans up blocks whose base is gone; finds the nearest base for commands |
| `game/BoardSettings`, `BlockTheme`, `FrameStyle` | The setup menu's choices |
| `item/*`, `network/*`, `command/*` | The Remote, its messages between client and server, and the commands |
| `client/*` | Keys, setup menu, and on-screen text |
| `src/modelgen` | Writes the models during the build |
| `src/gametest` | The client test |
