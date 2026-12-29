package com.zacmods.blockattack.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RewardsAndHighScoresTest {

    @Test
    void rewardsGrowWithSkill() {
        assertTrue(Rewards.forGame(0, 0, 0).isEmpty());
        assertEquals(new Rewards(5, 0), Rewards.forGame(10, 0, 0));
        assertEquals(new Rewards(12 + 10, 1), Rewards.forGame(24, 1, 1));
    }

    @Test
    void keepsTheBestFiveInOrder() {
        HighScores table = new HighScores();
        for (int score : new int[] {100, 500, 300, 200, 400}) {
            table.submit(new HighScores.Entry("p" + score, score, 1, Difficulty.NORMAL));
        }
        assertEquals(500, table.best());
        assertEquals(3, table.submit(new HighScores.Entry("new", 400, 2, Difficulty.HARD)), "ties keep the earlier game ahead");
        assertEquals(HighScores.SIZE, table.entries().size());
        assertEquals(0, table.submit(new HighScores.Entry("low", 100, 1, Difficulty.EASY)));
        assertEquals(0, table.submit(new HighScores.Entry("none", 0, 1, Difficulty.EASY)));
    }

    @Test
    void savesAndSkipsDamagedEntries() {
        HighScores table = new HighScores();
        table.submit(new HighScores.Entry("Zac|;x", 1200, 3, Difficulty.HARD));
        HighScores loaded = HighScores.load("junk;a|b|c|d;" + table.save());
        assertEquals(table.entries(), loaded.entries());
        assertEquals("Zac__x", loaded.entries().get(0).player());
        assertTrue(HighScores.load(null).isEmpty());
    }
}
