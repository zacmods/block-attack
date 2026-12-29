package com.zacmods.blockattack.core;

import java.util.List;

/**
 * What happened during a tick. The Minecraft side drains these after each tick and turns them into
 * particles, sounds and messages. Positions of everything still on the board come from the game itself.
 */
public sealed interface GameEvent {

    /** A fleet is dropping in from the sky, with fresh bunkers. */
    record WaveStarted(int wave) implements GameEvent {
    }

    /** The fleet is in place: ships march and the cannon can fire. */
    record FleetArrived(int wave) implements GameEvent {
    }

    /** The fleet stepped sideways, or {@code dropped} down a row or two at an edge. */
    record FleetStepped(boolean dropped) implements GameEvent {
    }

    record ShotFired(int id, Pos at) implements GameEvent {
    }

    record BombDropped(int id, Pos at) implements GameEvent {
    }

    /** A bomb reached the ground without hitting anything. */
    record BombLanded(Pos at) implements GameEvent {
    }

    /** A shot and a bomb met and destroyed each other. */
    record BombShotDown(Pos at) implements GameEvent {
    }

    /** A bunker block was hit: {@code destroyed}, or only cracked. */
    record BunkerHit(Pos at, boolean destroyed) implements GameEvent {
    }

    /** {@code cells} are the ship's blocks, for the burst. */
    record ShipDestroyed(ShipKind kind, int row, int column, List<Pos> cells, int points) implements GameEvent {
    }

    record BonusAppeared(boolean movingRight) implements GameEvent {
    }

    record BonusDestroyed(List<Pos> cells, int points) implements GameEvent {
    }

    /** The bonus ship got away. */
    record BonusLeft() implements GameEvent {
    }

    record CannonHit(List<Pos> cells, int livesLeft) implements GameEvent {
    }

    /** A new cannon is in place and play carries on. */
    record CannonReady() implements GameEvent {
    }

    record ExtraLife(int lives) implements GameEvent {
    }

    record WaveCleared(int wave, int points) implements GameEvent {
    }

    record GameOver(Reason reason, long score, int wave, int shipsDestroyed) implements GameEvent {
    }

    enum Reason {
        /** The last cannon was hit. */
        OUT_OF_LIVES,
        /** The fleet came down to the bunkers. */
        FLEET_LANDED,
        /** The game was stopped from the menu or the base was removed. */
        STOPPED
    }
}
