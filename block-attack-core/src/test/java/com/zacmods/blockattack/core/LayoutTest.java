package com.zacmods.blockattack.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LayoutTest {

    @Test
    void spritesCountFromTheBottomLeft() {
        Sprite s = Sprite.of("#.", "##");
        assertTrue(s.solid(0, 0) && s.solid(1, 0) && s.solid(0, 1));
        assertFalse(s.solid(1, 1));
        assertFalse(s.solid(-1, 0) || s.solid(0, 2) || s.solid(2, 0));
        assertEquals(List.of(new Pos(10, 5), new Pos(11, 5), new Pos(10, 6)), s.cellsAt(10, 5));
        assertThrows(IllegalArgumentException.class, () -> Sprite.of("##", "#"));
    }

    @Test
    void everyShipPictureIsTheRightSizeAndTouchesItsBottomRow() {
        for (ShipKind kind : ShipKind.values()) {
            for (int frame = 0; frame < 2; frame++) {
                Sprite s = kind.sprite(frame);
                assertEquals(ShipKind.WIDTH, s.width());
                assertEquals(ShipKind.HEIGHT, s.height());
                boolean bottom = false;
                for (int x = 0; x < s.width(); x++) {
                    bottom |= s.solid(x, 0);
                }
                assertTrue(bottom, kind + " frame " + frame);
            }
        }
    }

    @Test
    void bunkersAreCentredAndClearOfTheCannon() {
        int leftMargin = Layout.bunkerX(0);
        int rightMargin = Layout.WIDTH - Layout.bunkerX(Layout.BUNKER_COUNT - 1) - Layout.BUNKER.width();
        assertEquals(leftMargin, rightMargin);
        assertTrue(Layout.BUNKER_Y > Layout.CANNON.height() + 1);
    }

    @Test
    void theFleetHasRoomToMarch() {
        int width = (Layout.FLEET_COLUMNS - 1) * Layout.COLUMN_SPACING + ShipKind.WIDTH;
        assertEquals(40, width);
        assertTrue(Layout.WIDTH - width >= 16);
    }
}
