package com.zacmods.blockattack.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zacmods.blockattack.core.BlockAttackGame.Phase;
import com.zacmods.blockattack.core.BlockAttackGame.Ship;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BlockAttackGameTest {

    /** Normal, but the fleet never bombs. */
    private static final GameRules PEACEFUL =
            new GameRules(3, 2, 2, 5, 3, 12, 2, 2, 0, 28, 2, 30, 30, 40, 3000, 6);
    /** The fleet and bombs hardly move, so a test can line things up. */
    private static final GameRules FROZEN =
            new GameRules(3, 2, 2, 5, 3, 100000, 100000, 2, 0, 28, 2, 30, 30, 40, 3000, 6);

    private static BlockAttackGame playing(GameRules rules, long seed) {
        BlockAttackGame g = new BlockAttackGame(Difficulty.NORMAL, rules, seed);
        g.start();
        ticks(g, rules.entryDelay());
        assertEquals(Phase.PLAYING, g.phase());
        g.drainEvents();
        return g;
    }

    private static void ticks(BlockAttackGame g, int n) {
        for (int i = 0; i < n; i++) {
            g.tick();
        }
    }

    private static void tap(BlockAttackGame g, Input input) {
        g.press(input);
        g.release(input);
        g.tick();
    }

    /** Moves the cannon so its muzzle is in this column. */
    private static void aimAt(BlockAttackGame g, int x) {
        while (g.cannonX() + 2 != x) {
            tap(g, g.cannonX() + 2 < x ? Input.RIGHT : Input.LEFT);
        }
        g.drainEvents();
    }

    private static <E> List<E> eventsOf(BlockAttackGame g, Class<E> type) {
        return g.drainEvents().stream().filter(type::isInstance).map(type::cast).toList();
    }

    /** A standard game changed by editing its save text. */
    private static BlockAttackGame edited(BlockAttackGame g, String... keysAndValues) {
        String save = g.save();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            save = save.replaceFirst("(^|;)" + keysAndValues[i] + "=[^;]*;", "$1" + keysAndValues[i] + "=" + keysAndValues[i + 1] + ";");
        }
        return BlockAttackGame.load(save);
    }

    private static BlockAttackGame standardPlaying() {
        BlockAttackGame g = new BlockAttackGame(Difficulty.NORMAL, 1);
        g.start();
        ticks(g, g.rules().entryDelay());
        return g;
    }

    // ------------------------------------------------------------------ start

    @Test
    void theFleetDropsInThenPlayStarts() {
        BlockAttackGame g = new BlockAttackGame(Difficulty.NORMAL, 1);
        g.tick();
        assertEquals(Phase.READY, g.phase());
        g.start();
        assertEquals(0.0, g.entryProgress());
        assertEquals(Phase.ENTERING, g.phase());
        g.press(Input.FIRE);
        ticks(g, g.rules().entryDelay() - 1);
        assertTrue(g.shots().isEmpty(), "can't fire while the fleet enters");
        g.tick();
        assertEquals(Phase.PLAYING, g.phase());
        assertEquals(1.0, g.entryProgress());
        assertEquals(Layout.FLEET_SIZE, g.shipsLeft());
        assertThrows(IllegalStateException.class, g::start);
    }

    @Test
    void everyShipStartsInsideTheBoardAndAboveTheBunkers() {
        for (int seed = 0; seed < 10; seed++) {
            for (Ship ship : playing(PEACEFUL, seed).ships()) {
                assertTrue(ship.x() >= 0 && ship.x() + ShipKind.WIDTH <= Layout.WIDTH);
                assertTrue(ship.y() > Layout.BUNKER_TOP && ship.y() + ShipKind.HEIGHT <= Layout.HEIGHT);
            }
        }
    }

    // ------------------------------------------------------------------ cannon

    @Test
    void aTapMovesOneBlockAndHoldingKeepsMoving() {
        BlockAttackGame g = playing(FROZEN, 1);
        int x = g.cannonX();
        tap(g, Input.RIGHT);
        ticks(g, 10);
        assertEquals(x + 1, g.cannonX());

        g.press(Input.LEFT);
        g.tick();
        assertEquals(x, g.cannonX());
        ticks(g, FROZEN.repeatDelay() - 1);
        assertEquals(x, g.cannonX(), "waits before repeating");
        ticks(g, 5);
        assertEquals(x - 5, g.cannonX());
    }

    @Test
    void theCannonStopsAtBothEdges() {
        BlockAttackGame g = playing(FROZEN, 1);
        g.press(Input.LEFT);
        ticks(g, 100);
        assertEquals(0, g.cannonX());
        g.release(Input.LEFT);
        g.press(Input.RIGHT);
        ticks(g, 100);
        assertEquals(Layout.CANNON_MAX_X, g.cannonX());
    }

    @Test
    void releaseAllStopsMovingAndFiring() {
        BlockAttackGame g = playing(FROZEN, 1);
        g.press(Input.RIGHT);
        g.press(Input.FIRE);
        g.releaseAll();
        int x = g.cannonX();
        ticks(g, 20);
        assertEquals(x, g.cannonX());
        assertTrue(g.shots().isEmpty());
    }

    @Test
    void holdingFireNeverPutsUpMoreShotsThanAllowed() {
        for (Difficulty d : Difficulty.values()) {
            BlockAttackGame g = new BlockAttackGame(d, 3);
            g.start();
            g.press(Input.FIRE);
            int most = 0;
            for (int i = 0; i < 300 && !g.isOver(); i++) {
                g.tick();
                most = Math.max(most, g.shots().size());
            }
            assertEquals(g.rules().maxShots(), most, d.name());
        }
    }

    // ------------------------------------------------------------------ hits

    @Test
    void aShotDestroysTheShipAboveItAndScores() {
        BlockAttackGame g = playing(FROZEN, 1);
        Ship target = lowestShipNotBehindABunker(g);
        aimAt(g, target.x() + 2);
        tap(g, Input.FIRE);
        ticks(g, 30);
        List<GameEvent.ShipDestroyed> hits = eventsOf(g, GameEvent.ShipDestroyed.class);
        // The lowest ships have a gap in the middle of their feet, but are solid above it.
        assertEquals(1, hits.size());
        assertEquals(target.column(), hits.get(0).column());
        assertEquals(ShipKind.ANVIL, hits.get(0).kind());
        assertEquals(ShipKind.ANVIL.points(), g.score());
        assertEquals(Layout.FLEET_SIZE - 1, g.shipsLeft());
        assertEquals(1, g.shipsDestroyed());
        assertTrue(g.shots().isEmpty(), "the shot is used up");
    }

    @Test
    void aShotThroughTheGapBetweenColumnsMissesEverything() {
        BlockAttackGame g = playing(FROZEN, 1);
        int gap = -1;
        for (Ship ship : g.ships()) {
            int x = ship.x() + ShipKind.WIDTH;
            if (ship.row() == 0 && ship.column() < Layout.FLEET_COLUMNS - 1 && !bunkerAbove(g, x)) {
                gap = x;
            }
        }
        aimAt(g, gap);
        tap(g, Input.FIRE);
        ticks(g, 40);
        assertEquals(Layout.FLEET_SIZE, g.shipsLeft());
        assertTrue(g.shots().isEmpty(), "it leaves the top of the board");
    }

    private static boolean bunkerAbove(BlockAttackGame g, int x) {
        for (int y = 0; y < Layout.HEIGHT; y++) {
            if (g.bunkerStrength(x, y) > 0) {
                return true;
            }
        }
        return false;
    }

    private static Ship lowestShipNotBehindABunker(BlockAttackGame g) {
        return g.ships().stream().filter(s -> s.row() == 0 && !bunkerAbove(g, s.x() + 2)).findFirst().orElseThrow();
    }

    @Test
    void theCannonsOwnShotsCrackThenBreakBunkerBlocks() {
        BlockAttackGame g = playing(FROZEN, 1);
        int x = Layout.bunkerX(1) + 3;
        int y = Layout.BUNKER_Y + 1; // the middle of a bunker is open at the bottom
        aimAt(g, x);
        tap(g, Input.FIRE);
        ticks(g, 10);
        assertEquals(1, g.bunkerStrength(x, y));
        assertEquals(List.of(new GameEvent.BunkerHit(new Pos(x, y), false)), eventsOf(g, GameEvent.BunkerHit.class));
        tap(g, Input.FIRE);
        ticks(g, 10);
        assertEquals(0, g.bunkerStrength(x, y));
        assertEquals(List.of(new GameEvent.BunkerHit(new Pos(x, y), true)), eventsOf(g, GameEvent.BunkerHit.class));
        assertEquals(2, g.bunkerStrength(x, y + 1), "the block above is untouched");
    }

    @Test
    void aBombBreaksABunkerBlockInOneHit() {
        int x = Layout.bunkerX(2) + 3;
        BlockAttackGame g = edited(standardPlaying(), "bombs", "50," + x + ",12", "bombtimers", "1000,1");
        ticks(g, 20);
        assertEquals(0, g.bunkerStrength(x, Layout.BUNKER_TOP));
        assertEquals(2, g.bunkerStrength(x, Layout.BUNKER_TOP - 1));
        assertTrue(g.bombs().isEmpty());
        assertEquals(3, g.lives());
    }

    @Test
    void aShotAndABombDestroyEachOtherWhateverTheirSpacing() {
        for (int bombY = 8; bombY < 16; bombY++) {
            BlockAttackGame g = edited(standardPlaying(), "bombs", "50,27," + bombY, "bombtimers", "1000,1",
                    "cannon", "25,0");
            tap(g, Input.FIRE);
            ticks(g, 12);
            assertTrue(g.bombs().isEmpty() && g.shots().isEmpty(), "bomb from " + bombY);
            assertEquals(1, eventsOf(g, GameEvent.BombShotDown.class).size(), "bomb from " + bombY);
            assertEquals(3, g.lives());
        }
    }

    @Test
    void aBombOnTheCannonCostsALifeAndPlayCarriesOn() {
        BlockAttackGame g = edited(standardPlaying(), "bombs", "50,26,6/51,2,30", "bombtimers", "1000,1", "cannon", "25,0");
        while (g.phase() == Phase.PLAYING) {
            g.tick();
        }
        assertEquals(Phase.CANNON_HIT, g.phase());
        assertEquals(2, g.lives());
        assertFalse(g.cannonVisible());
        assertTrue(g.bombs().isEmpty(), "the sky clears, so the next cannon isn't hit at once");
        List<Ship> before = g.ships();
        ticks(g, g.rules().hitDelay() - 1);
        assertEquals(before, g.ships(), "everything holds");
        g.tick();
        assertEquals(Phase.PLAYING, g.phase());
        assertTrue(g.cannonVisible());
    }

    @Test
    void walkingIntoABombCountsAsAHit() {
        // The bomb is beside the cannon and won't fall for a long time.
        BlockAttackGame g = edited(standardPlaying(), "bombs", "50,30,1", "bombtimers", "1000,1000", "cannon", "25,0");
        g.tick();
        assertEquals(3, g.lives());
        tap(g, Input.RIGHT);
        assertEquals(2, g.lives());
    }

    @Test
    void losingTheLastCannonEndsTheGame() {
        BlockAttackGame g = edited(standardPlaying(), "lives", "1", "bombs", "50,27,4", "bombtimers", "1000,1", "cannon", "25,0");
        ticks(g, 5);
        assertTrue(g.isOver());
        assertEquals(GameEvent.Reason.OUT_OF_LIVES, eventsOf(g, GameEvent.GameOver.class).get(0).reason());
        g.stop();
        assertTrue(g.drainEvents().isEmpty(), "a finished game can't end twice");
    }

    // ------------------------------------------------------------------ fleet

    @Test
    void theFleetMarchesInsideTheBoardAndDropsAtEachEdge() {
        BlockAttackGame g = playing(PEACEFUL, 2);
        int drops = 0;
        int y = g.ships().get(0).y();
        while (!g.isOver()) {
            g.tick();
            for (GameEvent.FleetStepped step : eventsOf(g, GameEvent.FleetStepped.class)) {
                int now = g.ships().get(0).y();
                assertEquals(step.dropped() ? y - PEACEFUL.dropRows() : y, now);
                drops += step.dropped() ? 1 : 0;
                y = now;
            }
            for (Ship ship : g.ships()) {
                assertTrue(ship.x() >= 0 && ship.x() + ShipKind.WIDTH <= Layout.WIDTH);
            }
        }
        assertEquals(7, drops);
        assertEquals(3, g.lives(), "a landed fleet ends the game whatever lives are left");
    }

    @Test
    void aLandedFleetEndsTheGame() {
        BlockAttackGame g = playing(PEACEFUL, 2);
        List<GameEvent> all = new ArrayList<>();
        while (!g.isOver()) {
            g.tick();
            all.addAll(g.drainEvents());
        }
        assertEquals(new GameEvent.GameOver(GameEvent.Reason.FLEET_LANDED, 0, 1, 0), all.get(all.size() - 1));
    }

    @Test
    void aFleetWithItsOuterColumnsGoneMarchesFurther() {
        // Only column 0 left, moving right: it can go all the way to the right edge.
        BlockAttackGame g = edited(standardPlaying(), "fleet", "100000".repeat(4), "fleetat", "1,21,1,1,0", "bombtimers", "100000,1");
        int furthest = 0;
        for (int i = 0; i < 200; i++) {
            g.tick();
            furthest = Math.max(furthest, g.ships().get(0).x());
        }
        assertEquals(Layout.WIDTH - ShipKind.WIDTH, furthest);
    }

    @Test
    void theFleetSpeedsUpAsShipsAreLostAndWavesPass() {
        for (Difficulty d : Difficulty.values()) {
            GameRules r = GameRules.of(d);
            for (int ships = 2; ships <= Layout.FLEET_SIZE; ships++) {
                assertTrue(r.fleetTicks(1, ships - 1) <= r.fleetTicks(1, ships));
            }
            assertTrue(r.fleetTicks(1, 1) < r.fleetTicks(1, Layout.FLEET_SIZE));
            for (int wave = 1; wave < 60; wave++) {
                assertTrue(r.fleetTicks(wave + 1, 24) <= r.fleetTicks(wave, 24));
                assertTrue(r.bombGap(wave + 1) <= r.bombGap(wave));
                assertTrue(r.fleetStartY(wave) > Layout.BUNKER_TOP + 2 * r.dropRows(), "even late waves leave time to play");
            }
        }
    }

    // ------------------------------------------------------------------ waves, bonus, lives

    @Test
    void clearingAWaveBringsAFasterOneWithFreshBunkers() {
        String broken = "0".repeat(Layout.BUNKER_COUNT * 21);
        BlockAttackGame g = edited(standardPlaying(), "fleet", "000001" + "000000".repeat(3), "bunkers", broken,
                "fleetat", "-10,21,1,1000,0", "cannon", "25,0", "bombtimers", "100000,1");
        // The last ship is at x = 25, right above the cannon.
        tap(g, Input.FIRE);
        ticks(g, 15);
        assertEquals(Phase.WAVE_CLEARED, g.phase());
        assertEquals(10 + 100, g.score());
        assertEquals(1, g.wavesCleared());
        assertEquals(1, eventsOf(g, GameEvent.WaveCleared.class).size());
        ticks(g, g.rules().clearDelay());
        assertEquals(Phase.ENTERING, g.phase());
        assertEquals(2, g.wave());
        assertEquals(Layout.FLEET_SIZE, g.shipsLeft());
        assertEquals(2, g.bunkerStrength(Layout.bunkerX(0) + 3, Layout.BUNKER_TOP));
    }

    @Test
    void theBonusShipCrossesOncePerWaveAndOnlyWithRoom() {
        BlockAttackGame g = playing(PEACEFUL, 5);
        int appeared = 0;
        int left = 0;
        while (!g.isOver()) {
            g.tick();
            for (GameEvent e : g.drainEvents()) {
                if (e instanceof GameEvent.BonusAppeared) {
                    appeared++;
                    assertTrue(g.ships().stream().allMatch(s -> s.y() + ShipKind.HEIGHT <= Layout.BONUS_Y));
                } else if (e instanceof GameEvent.BonusLeft) {
                    left++;
                }
            }
        }
        assertEquals(1, appeared);
        assertEquals(1, left);
    }

    @Test
    void shootingTheBonusShipScoresAndCountsForRewards() {
        // One ship far left out of the way; the bonus ship will be above the cannon when the shot arrives.
        BlockAttackGame g = edited(standardPlaying(), "fleet", "100000" + "000000".repeat(3), "fleetat", "0,21,1,1000,0",
                "bonus", "15,1", "bonustimers", "-1,2", "cannon", "25,0", "bombtimers", "100000,1");
        tap(g, Input.FIRE);
        ticks(g, 25);
        List<GameEvent.BonusDestroyed> hits = eventsOf(g, GameEvent.BonusDestroyed.class);
        assertEquals(1, hits.size());
        assertTrue(List.of(100, 200, 300).contains(hits.get(0).points()));
        assertEquals(hits.get(0).points(), g.score());
        assertEquals(1, g.rewards().emeralds());
    }

    @Test
    void extraLivesComeAtEachPointsMarkUpToTheLimit() {
        String lastShip = "000001" + "000000".repeat(3);
        BlockAttackGame g = edited(standardPlaying(), "score", "2995", "fleet", lastShip, "fleetat", "-10,21,1,1000,0",
                "cannon", "25,0", "bombtimers", "100000,1");
        tap(g, Input.FIRE);
        ticks(g, 15);
        assertEquals(4, g.lives());
        assertEquals(1, eventsOf(g, GameEvent.ExtraLife.class).size());

        BlockAttackGame full = edited(standardPlaying(), "score", "2995", "lives", "6", "fleet", lastShip,
                "fleetat", "-10,21,1,1000,0", "cannon", "25,0", "bombtimers", "100000,1");
        tap(full, Input.FIRE);
        ticks(full, 15);
        assertEquals(6, full.lives());
    }

    // ------------------------------------------------------------------ pause and stop

    @Test
    void pausedGamesHoldStillAndForgetHeldKeys() {
        BlockAttackGame g = standardPlaying();
        g.press(Input.RIGHT);
        g.setPaused(true);
        String before = g.save();
        ticks(g, 100);
        assertEquals(before, g.save());
        int x = g.cannonX();
        g.setPaused(false);
        ticks(g, 5);
        assertEquals(x, g.cannonX());
    }

    @Test
    void stoppingEndsTheGameFromAnyPhase() {
        BlockAttackGame g = standardPlaying();
        g.drainEvents();
        g.stop();
        assertTrue(g.isOver());
        assertEquals(GameEvent.Reason.STOPPED, eventsOf(g, GameEvent.GameOver.class).get(0).reason());
    }

    // ------------------------------------------------------------------ whole games

    @Test
    void theSameSeedAndKeysGiveTheSameGame() {
        BlockAttackGame a = new BlockAttackGame(Difficulty.NORMAL, 42);
        BlockAttackGame b = new BlockAttackGame(Difficulty.NORMAL, 42);
        BlockAttackGame other = new BlockAttackGame(Difficulty.NORMAL, 43);
        for (BlockAttackGame g : List.of(a, b, other)) {
            g.start();
            new Bot(g, 6).play(1500);
        }
        assertEquals(a.save(), b.save());
        assertNotEquals(a.save(), other.save());
    }

    @Test
    void anIdlePlayerLosesButNotAtOnce() {
        for (Difficulty d : Difficulty.values()) {
            BlockAttackGame g = new BlockAttackGame(d, 9);
            g.start();
            int t = 0;
            while (!g.isOver()) {
                g.tick();
                t++;
                assertTrue(t < 20 * 300);
            }
            assertTrue(t > 20 * 5, d + " lasted " + t + " ticks");
        }
    }

    /** Plays many whole games with a person-like bot, to catch crashes and keep the presets in order. */
    @Test
    void harderPresetsReallyAreHarder() {
        double[] waves = new double[Difficulty.values().length];
        int games = 60;
        for (Difficulty d : Difficulty.values()) {
            for (int seed = 0; seed < games; seed++) {
                BlockAttackGame g = new BlockAttackGame(d, seed);
                g.start();
                new Bot(g, 6).play(200_000);
                assertTrue(g.isOver(), "games always end");
                waves[d.ordinal()] += (double) g.wavesCleared() / games;
            }
        }
        assertTrue(waves[0] > waves[1] + 1 && waves[1] > waves[2] + 0.5,
                "average waves cleared: " + java.util.Arrays.toString(waves));
        assertTrue(waves[2] >= 0.5, "Hard should still be playable: " + waves[2]);
    }
}
