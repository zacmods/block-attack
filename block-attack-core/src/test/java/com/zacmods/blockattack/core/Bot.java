package com.zacmods.blockattack.core;

/** A simulated player, for playing whole games in tests. It leads its shots and steps out from under bombs. */
final class Bot {
    private final BlockAttackGame game;
    /** Ticks between decisions: 1 is superhuman, about 6 is a person. */
    private final int reaction;
    private int dir;
    private int fleetDir = 1;
    private int lastFleetX;

    Bot(BlockAttackGame game, int reaction) {
        this.game = game;
        this.reaction = reaction;
    }

    /** Plays until the game ends or the tick limit. Returns the ticks played. */
    int play(int maxTicks) {
        for (int t = 0; t < maxTicks; t++) {
            if (game.isOver()) {
                return t;
            }
            if (t % reaction == 0) {
                decide();
            }
            game.tick();
            watchFleet();
            game.drainEvents();
        }
        return maxTicks;
    }

    private void decide() {
        int muzzle = game.cannonX() + 2;
        int want = 0;
        for (BlockAttackGame.Projectile bomb : game.bombs()) {
            if (bomb.y() < 14 && Math.abs(bomb.x() - muzzle) <= 3 && !sheltered(bomb)) {
                want = bomb.x() >= muzzle ? -1 : 1;
                if (game.cannonX() + want * 4 < 0 || game.cannonX() + want * 4 > Layout.CANNON_MAX_X) {
                    want = -want;
                }
            }
        }
        boolean dodging = want != 0;
        boolean aimed = false;
        if (!dodging) {
            int best = Integer.MAX_VALUE;
            for (BlockAttackGame.Ship ship : game.ships()) {
                int gap = whereItWillBe(ship) + 2 - muzzle;
                if (Math.abs(gap) < Math.abs(best)) {
                    best = gap;
                }
            }
            aimed = Math.abs(best) <= 1;
            want = aimed ? 0 : Integer.signum(best);
        }
        steer(want);
        if (aimed) {
            game.press(Input.FIRE);
        } else {
            game.release(Input.FIRE);
        }
    }

    /** Where a ship's left edge will be when a shot fired now gets up to it. */
    private int whereItWillBe(BlockAttackGame.Ship ship) {
        int flight = (ship.y() - Layout.CANNON.height()) / game.rules().shotSpeed();
        int x = ship.x() + fleetDir * flight / game.rules().fleetTicks(game.wave(), Math.max(1, game.shipsLeft()));
        int max = Layout.WIDTH - ShipKind.WIDTH;
        return x < 0 ? -x : x > max ? 2 * max - x : x;
    }

    /** Watches which way the fleet is going, as a person would. */
    private void watchFleet() {
        int x = game.ships().stream().mapToInt(s -> s.x() - s.column() * Layout.COLUMN_SPACING).findFirst().orElse(lastFleetX);
        if (x != lastFleetX) {
            fleetDir = Integer.signum(x - lastFleetX);
            lastFleetX = x;
        }
    }

    private boolean sheltered(BlockAttackGame.Projectile bomb) {
        for (int y = Layout.BUNKER_Y; y <= Math.min(bomb.y(), Layout.BUNKER_TOP); y++) {
            if (game.bunkerStrength(bomb.x(), y) > 0) {
                return true;
            }
        }
        return false;
    }

    private void steer(int want) {
        if (want == dir) {
            return;
        }
        game.release(Input.LEFT);
        game.release(Input.RIGHT);
        if (want != 0) {
            game.press(want < 0 ? Input.LEFT : Input.RIGHT);
        }
        dir = want;
    }
}
