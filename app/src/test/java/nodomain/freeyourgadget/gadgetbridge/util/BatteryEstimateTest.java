/*  Copyright (C) 2026 isarrider

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BatteryEstimateTest {
    private static final long HOUR = 60 * 60 * 1000L;

    private final BatteryEstimate estimate = new BatteryEstimate();

    @Test
    public void unknownWithoutEnoughLevels() {
        assertEquals(-1, estimate.getRemainingMillis());
        estimate.add(0, 89);
        assertEquals(-1, estimate.getRemainingMillis());
    }

    @Test
    public void unknownUntilTheLevelDroppedEnough() {
        estimate.add(0, 89);
        estimate.add(7 * HOUR, 85);
        assertEquals(-1, estimate.getRemainingMillis());
        estimate.add(9 * HOUR, 84);
        assertEquals(9 * HOUR * 84 / 5, estimate.getRemainingMillis());
    }

    @Test
    public void unknownAfterASingleDrop() {
        // A device with steps of 25 percent, connected just before the first drop
        estimate.add(0, 100);
        estimate.add(HOUR, 75);
        assertEquals(-1, estimate.getRemainingMillis());
        estimate.add(49 * HOUR, 50);
        assertEquals(49 * HOUR, estimate.getRemainingMillis());
    }

    @Test
    public void usesTheWholeTimeSinceTheFirstLevel() {
        estimate.add(10 * HOUR, 90);
        estimate.add(20 * HOUR, 88);
        estimate.add(58 * HOUR, 60);
        // 30 percent in 48 hours, 60 percent left
        assertEquals(96 * HOUR, estimate.getRemainingMillis());
    }

    @Test
    public void startsAgainAfterCharging() {
        estimate.add(0, 50);
        estimate.add(5 * HOUR, 30);
        estimate.add(10 * HOUR, 20);
        estimate.add(12 * HOUR, 80);
        assertEquals(-1, estimate.getRemainingMillis());
        estimate.add(17 * HOUR, 75);
        estimate.add(22 * HOUR, 70);
        assertEquals(70 * HOUR, estimate.getRemainingMillis());
    }

    @Test
    public void ignoresASmallRise() {
        estimate.add(0, 50);
        estimate.add(5 * HOUR, 44);
        estimate.add(6 * HOUR, 45);
        estimate.add(10 * HOUR, 40);
        assertEquals(40 * HOUR, estimate.getRemainingMillis());
    }

    @Test
    public void emptyBatteryHasNoTimeLeft() {
        estimate.add(0, 10);
        estimate.add(5 * HOUR, 5);
        estimate.add(10 * HOUR, 0);
        assertEquals(0, estimate.getRemainingMillis());
    }

    @Test
    public void textForTheLog() {
        assertEquals("no levels", estimate.toString());
        estimate.add(0, 20);
        estimate.add(2 * HOUR, 80);
        estimate.add(4 * HOUR, 80);
        estimate.add(12 * HOUR, 74);
        final String text = estimate.toString();
        assertTrue(text, text.startsWith("80% to 74% in 10.0 hours, all levels: 20% at 1970-01-01 "));
        // The level that stayed the same is not in it
        assertEquals(text, 3, text.split(" at ").length - 1);
    }
}
