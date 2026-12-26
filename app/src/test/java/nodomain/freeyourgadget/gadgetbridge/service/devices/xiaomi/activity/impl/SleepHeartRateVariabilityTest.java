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

public class SleepHeartRateVariabilityTest {
    private static List<SleepHeartRateVariability.Sample> calculate(final byte[] intervals) {
        final HeartbeatIntervals heartbeats = new HeartbeatIntervals();
        heartbeats.add(0, intervals);
        return SleepHeartRateVariability.calculate(heartbeats);
    }

    private static double getAverage(final List<SleepHeartRateVariability.Sample> samples) {
        return samples.stream().mapToInt(s -> s.rmssd).average().orElse(-1);
    }

    /** From the exact times, without rounding. */
    private static double getExact(final double[] times) {
        double sum = 0;
        for (int i = 2; i < times.length; i++) {
            final double difference = times[i] - 2 * times[i - 1] + times[i - 2];
            sum += difference * difference;
        }
        return Math.sqrt(sum / (times.length - 2));
    }

    @Test
    public void roundedTimesGiveTheSameResult() {
        for (final int random : new int[]{10, 20, 30, 50}) {
            final double[] times = SleepTestData.heartbeats(600, 60, 15, random, random);
            final double exact = getExact(times);
            assertEquals(exact, getAverage(calculate(SleepTestData.toIntervals(times, 40))), 4);
            assertEquals(exact, getAverage(calculate(SleepTestData.toIntervals(times, 10))), 2);
        }
    }

    @Test
    public void oneValueForEachMinute() {
        final List<SleepHeartRateVariability.Sample> samples = calculate(SleepTestData.toIntervals(
                SleepTestData.heartbeats(605, 60, 15, 20, 20), SleepTestData.RESOLUTION_MILLIS
        ));
        assertEquals(6, samples.size());
        // In the middle of the 5 minutes
        assertEquals(150_000, samples.get(0).millis);
        assertEquals(210_000, samples.get(1).millis);
    }

    @Test
    public void missedHeartbeatsAreLeftOut() {
        final double[] times = SleepTestData.heartbeats(600, 60, 15, 20, 20);
        final byte[] intervals = SleepTestData.toIntervals(times, SleepTestData.RESOLUTION_MILLIS);
        for (int i = 20; i < intervals.length; i += 40) {
            intervals[i] = (byte) (2 * intervals[i]);
        }
        assertEquals(getExact(times), getAverage(calculate(intervals)), 4);
    }

    @Test
    public void nothingIfTooManyAreMissed() {
        final byte[] intervals = SleepTestData.toIntervals(
                SleepTestData.heartbeats(600, 60, 15, 20, 20), SleepTestData.RESOLUTION_MILLIS
        );
        for (int i = 0; i < intervals.length; i += 4) {
            intervals[i] = (byte) (2 * intervals[i]);
        }
        assertTrue(calculate(intervals).isEmpty());
    }

    @Test
    public void neverZero() {
        final byte[] intervals = new byte[600];
        Arrays.fill(intervals, (byte) 100);
        for (final SleepHeartRateVariability.Sample sample : calculate(intervals)) {
            assertEquals(1, sample.rmssd);
        }
    }

    @Test
    public void tooShort() {
        assertTrue(calculate(new byte[0]).isEmpty());
        assertTrue(calculate(new byte[]{100, 100, 100}).isEmpty());
    }
}
