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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.impl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class SleepBreathingRateTest {
    private static List<SleepBreathingRate.Sample> calculate(final byte[] intervals) {
        final HeartbeatIntervals heartbeats = new HeartbeatIntervals();
        heartbeats.add(0, intervals);
        return SleepBreathingRate.calculate(heartbeats);
    }

    private static byte[] sleep(final double heartRate, final double breathingRate, final double breathing) {
        return SleepTestData.toIntervals(
                SleepTestData.heartbeats(600, heartRate, breathingRate, breathing, 15),
                SleepTestData.RESOLUTION_MILLIS
        );
    }

    private static void assertRate(final double heartRate, final double breathingRate) {
        final List<SleepBreathingRate.Sample> samples = calculate(sleep(heartRate, breathingRate, 40));
        assertTrue("only " + samples.size(), samples.size() >= 7);
        for (final SleepBreathingRate.Sample sample : samples) {
            assertEquals(breathingRate, sample.rate, 1);
        }
    }

    @Test
    public void adults() {
        assertRate(50, 10);
        assertRate(58, 14);
        assertRate(65, 18);
    }

    @Test
    public void children() {
        assertRate(78, 20);
        assertRate(88, 25);
        assertRate(95, 32);
    }

    @Test
    public void nothingWithoutAClearRate() {
        assertTrue(calculate(sleep(60, 15, 0)).isEmpty());
    }

    @Test
    public void aFewMissedHeartbeatsDoNotMatter() {
        final byte[] intervals = sleep(58, 14, 40);
        for (int i = 20; i < intervals.length; i += 40) {
            intervals[i] = (byte) (2 * intervals[i]);
        }
        final List<SleepBreathingRate.Sample> samples = calculate(intervals);
        assertTrue("only " + samples.size(), samples.size() >= 5);
        for (final SleepBreathingRate.Sample sample : samples) {
            assertEquals(14, sample.rate, 1);
        }
    }

    @Test
    public void tooShort() {
        assertTrue(calculate(new byte[0]).isEmpty());
        assertTrue(calculate(new byte[]{100, 100, 100}).isEmpty());
    }

    /** Would need more than one breath for two heartbeats. */
    @Test
    public void tooFewHeartbeats() {
        final byte[] intervals = new byte[300];
        Arrays.fill(intervals, (byte) 250);
        assertTrue(calculate(intervals).isEmpty());
    }
}
