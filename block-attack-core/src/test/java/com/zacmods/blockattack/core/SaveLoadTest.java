package com.zacmods.blockattack.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zacmods.blockattack.core.BlockAttackGame.Phase;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SaveLoadTest {

    /** The same scripted keys for any game, driven by the tick number. */
    private static void play(BlockAttackGame g, int fromTick, int toTick) {
        for (int t = fromTick; t < toTick && !g.isOver(); t++) {
            Input side = (t / 60) % 2 == 0 ? Input.LEFT : Input.RIGHT;
            if (t % 60 == 0) {
                g.press(side);
            }
            if (t % 60 == 25) {
                g.release(side);
            }
            if (t % 7 == 0) {
                g.press(Input.FIRE);
            }
            if (t % 7 == 3) {
                g.release(Input.FIRE);
            }
            g.tick();
            g.drainEvents();
        }
    }

    @Test
    void aLoadedGameCarriesOnExactlyLikeTheOriginal() {
        for (Difficulty d : Difficulty.values()) {
            for (long seed = 0; seed < 20; seed++) {
                for (int saveAt : new int[] {0, 6, 31, 120, 333, 700}) {
                    BlockAttackGame original = new BlockAttackGame(d, seed);
                    original.start();
                    play(original, 0, saveAt);
                    original.releaseAll(); // held keys aren't saved, so the original lets go too
                    BlockAttackGame loaded = BlockAttackGame.load(original.save());
                    assertEquals(original.save(), loaded.save());
                    play(original, 1200, 2600);
                    play(loaded, 1200, 2600);
                    assertEquals(original.save(), loaded.save(), d + ", seed " + seed + ", saved at tick " + saveAt);
                }
            }
        }
    }

    @Test
    void everyPhaseSurvivesSaving() {
        Set<Phase> seen = EnumSet.noneOf(Phase.class);
        BlockAttackGame fresh = new BlockAttackGame(Difficulty.EASY, 5);
        assertEquals(Phase.READY, BlockAttackGame.load(fresh.save()).phase());
        seen.add(Phase.READY);
        for (long seed = 0; seed < 5; seed++) {
            BlockAttackGame g = new BlockAttackGame(Difficulty.EASY, seed);
            g.start();
            Bot bot = new Bot(g, 6);
            while (!g.isOver()) {
                bot.play(1);
                BlockAttackGame loaded = BlockAttackGame.load(g.save());
                assertEquals(g.save(), loaded.save());
                assertEquals(g.phase(), loaded.phase());
                assertEquals(g.toString(), loaded.toString());
                assertEquals(g.rewards(), loaded.rewards());
                seen.add(g.phase());
            }
        }
        assertEquals(EnumSet.allOf(Phase.class), seen);
    }

    @Test
    void aPausedGameLoadsPaused() {
        BlockAttackGame g = new BlockAttackGame(Difficulty.HARD, 5);
        g.start();
        g.setPaused(true);
        assertTrue(BlockAttackGame.load(g.save()).isPaused());
    }

    @Test
    void damagedSavesAreRefusedNotGuessed() {
        BlockAttackGame g = new BlockAttackGame(Difficulty.NORMAL, 1);
        g.start();
        String good = g.save();
        for (String bad : new String[] {"", "nonsense", good.replace("v=1;", "v=99;"), good.replace("NORMAL", "SILLY"),
                good.replaceFirst("fleet=[01]", "fleet="), good.replaceFirst("bunkers=\\d", "bunkers=7"),
                good.replaceFirst("cannon=\\d+", "cannon=500"), good.replaceFirst("lives=\\d", "lives=0"),
                good.replaceFirst("fleetat=[^;]*", "fleetat=40,21,1,3,0"), good.replaceFirst("shots=-", "shots=1,2"),
                good.replaceFirst("rng=[^;]*;", "")}) {
            assertThrows(IllegalArgumentException.class, () -> BlockAttackGame.load(bad), bad);
        }
    }
}
