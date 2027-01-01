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

import org.junit.Test;

public class BatteryEstimateTest {
    private static final long HOUR = 60 * 60 * 1000L;

    private final BatteryEstimate estimate = new BatteryEstimate();

    private void add(final int hours, final int level) {
        estimate.add(hours * HOUR, level);
    }

    private void assertRemaining(final long expectedHours, final int nowHours) {
        final long remaining = estimate.getRemainingMillis(nowHours * HOUR);
        assertEquals(expectedHours, remaining < 0 ? -1 : remaining / HOUR);
    }

    private void assertLastCharge(final long expectedHours) {
        final long lastCharge = estimate.getLastChargeMillis();
        assertEquals(expectedHours, lastCharge < 0 ? -1 : lastCharge / HOUR);
    }

    @Test
    public void unknownWithoutLevels() {
        assertRemaining(-1, 0);
        assertLastCharge(-1);
        add(0, 89);
        assertRemaining(-1, 0);
        assertLastCharge(-1);
    }

    @Test
    public void unknownUntilTheLevelDroppedEnough() {
        add(0, 90);
        add(2, 89);
        add(10, 85);
        assertRemaining(-1, 10);
        // 5 percent in 10 hours
        add(12, 84);
        assertRemaining(168, 12);
        assertLastCharge(-1);
    }

    @Test
    public void unknownAfterASingleDrop() {
        // A device with steps of 25 percent
        add(0, 100);
        add(1, 75);
        assertRemaining(-1, 1);
        add(49, 50);
        assertRemaining(96, 49);
    }

    @Test
    public void timeSinceTheLastDropCounts() {
        add(0, 91);
        add(1, 90);
        add(49, 60);
        assertRemaining(96, 49);
        assertRemaining(72, 73);
        // Should be empty by now, so the estimate was wrong
        assertRemaining(-1, 200);
    }

    @Test
    public void timeOnTheChargerDoesntCount() {
        add(0, 20);
        add(1, 100);
        add(10, 100);
        add(12, 99);
        add(22, 89);
        assertLastCharge(1);
        assertRemaining(89, 22);
    }

    @Test
    public void startsAgainAfterCharging() {
        add(0, 50);
        add(5, 30);
        add(10, 20);
        assertRemaining(10, 10);
        add(12, 80);
        assertRemaining(-1, 12);
        assertLastCharge(12);
        add(13, 79);
        add(18, 74);
        assertRemaining(74, 18);
        assertLastCharge(12);
    }

    @Test
    public void chargingInSmallSteps() {
        for (int i = 0; i <= 50; i++) {
            add(i, 50 + i);
        }
        assertLastCharge(50);
        add(51, 99);
        add(61, 89);
        assertRemaining(89, 61);
        assertLastCharge(50);
    }

    @Test
    public void ignoresASmallRise() {
        add(0, 51);
        add(1, 50);
        add(6, 44);
        add(7, 45);
        add(11, 40);
        assertRemaining(40, 11);
        assertLastCharge(-1);
    }

    @Test
    public void emptyBattery() {
        add(0, 10);
        add(5, 5);
        add(10, 0);
        assertRemaining(-1, 10);
    }
}
