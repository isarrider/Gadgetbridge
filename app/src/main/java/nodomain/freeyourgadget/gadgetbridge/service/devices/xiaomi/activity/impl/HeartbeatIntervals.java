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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The intervals between the heartbeats of a night.
 * <p>
 * They come in packets of 10 minutes, with one byte for each heartbeat. Packets that follow each other are joined, so
 * that calculations don't stop at their borders.
 */
class HeartbeatIntervals {
    private static final int UNIT_MILLIS = 10;
    /** The time of a packet can differ a bit from the end of the packet before. */
    private static final long MAX_GAP_MILLIS = 3000;
    /** Heartbeats before and after an interval that it is compared with. */
    private static final int NEIGHBOURS = 5;
    /** Intervals that differ more than this are most likely wrong, for example because a heartbeat was missed. */
    private static final double MAX_DIFFERENCE = 0.2;

    /** Heartbeats without a gap. */
    static class Run {
        private final long startMillis;
        private long[] ends = new long[1024];
        private int[] intervals = new int[1024];
        private int size;

        private Run(final long startMillis) {
            this.startMillis = startMillis;
        }

        private void add(final int interval) {
            if (size == intervals.length) {
                ends = Arrays.copyOf(ends, size * 2);
                intervals = Arrays.copyOf(intervals, size * 2);
            }
            ends[size] = getEndMillis() + interval;
            intervals[size] = interval;
            size++;
        }

        int size() {
            return size;
        }

        long getStartMillis() {
            return startMillis;
        }

        long getEndMillis() {
            return size > 0 ? ends[size - 1] : startMillis;
        }

        /** @return the time of the heartbeat at the end of an interval */
        long getMillis(final int index) {
            return ends[index];
        }

        /** @return the interval in milliseconds */
        int getInterval(final int index) {
            return intervals[index];
        }

        /** @return the median of the intervals around this one */
        int getMedian(final int index) {
            final int[] around = Arrays.copyOfRange(
                    intervals,
                    Math.max(0, index - NEIGHBOURS),
                    Math.min(size, index + NEIGHBOURS + 1)
            );
            Arrays.sort(around);
            return around[around.length / 2];
        }

        boolean isPlausible(final int index) {
            final int median = getMedian(index);
            return Math.abs(intervals[index] - median) <= MAX_DIFFERENCE * median;
        }

        /** @return the index of the first heartbeat at this time or later */
        int indexOf(final long millis) {
            final int index = Arrays.binarySearch(ends, 0, size, millis);
            return index >= 0 ? index : -index - 1;
        }
    }

    private final List<Run> runs = new ArrayList<>();
    private int resolution;

    /**
     * Adds a packet. They have to be added in the order of their time.
     *
     * @param startMillis the time of the heartbeat before the first interval
     */
    void add(final long startMillis, final byte[] packet) {
        Run run = runs.isEmpty() ? null : runs.get(runs.size() - 1);
        if (run == null || Math.abs(startMillis - run.getEndMillis()) > MAX_GAP_MILLIS) {
            run = new Run(startMillis);
            runs.add(run);
        }
        for (final byte b : packet) {
            final int interval = (b & 0xff) * UNIT_MILLIS;
            if (interval > 0) {
                run.add(interval);
                resolution = greatestCommonDivisor(interval, resolution);
            }
        }
    }

    List<Run> getRuns() {
        return runs;
    }

    /**
     * The Smart Band 9 Active only sends multiples of 40 ms, although the unit is 10 ms.
     *
     * @return the resolution of the intervals in milliseconds, or 0 if there are none
     */
    int getResolutionMillis() {
        return resolution;
    }

    private static int greatestCommonDivisor(final int a, final int b) {
        return b == 0 ? a : greatestCommonDivisor(b, a % b);
    }
}
