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

import java.nio.ByteBuffer;
import java.util.Map;
import java.util.TreeMap;

/**
 * Values that were measured at a fixed interval during sleep, one byte each. A sleep file contains one
 * such block for the heart rate and one for the SpO₂.
 * <p>
 * The device leaves out times without a value and doesn't say which ones, so the times of the values after
 * such a gap are too early. Their average is right.
 */
final class SleepSampleBlock {
    /** Time between two values, in seconds. */
    final int interval;
    /** All values, including the ones that are not valid. */
    final int count;
    /** Average of the valid values of each minute. The keys are minutes since the epoch. */
    final Map<Integer, Integer> valueByMinute;

    private SleepSampleBlock(final int interval, final int count, final Map<Integer, Integer> valueByMinute) {
        this.interval = interval;
        this.count = count;
        this.valueByMinute = valueByMinute;
    }

    /**
     * Reads the block at the current position, and moves the position behind it.
     *
     * @param bedTime time of the first value for files that don't contain it, in seconds
     * @param min     smallest valid value. The device uses 0 or 255 for minutes without a measurement.
     * @param max     largest valid value
     */
    static SleepSampleBlock read(final ByteBuffer buf, final int version, final int bedTime, final int min, final int max) {
        final int interval = buf.getShort() & 0xffff;
        final int count = buf.getShort() & 0xffff;
        int firstTime = bedTime;
        if (count > 0 && version >= 2) {
            firstTime = buf.getInt();
        }

        // sum and count of each minute
        final Map<Integer, int[]> minutes = new TreeMap<>();
        for (int i = 0; i < count; i++) {
            final int value = buf.get() & 0xff;
            // Without an interval, there is no way to tell when the values were measured
            if (interval == 0 || value < min || value > max) {
                continue;
            }
            final int[] minute = minutes.computeIfAbsent((firstTime + i * interval) / 60, key -> new int[2]);
            minute[0] += value;
            minute[1]++;
        }

        final Map<Integer, Integer> valueByMinute = new TreeMap<>();
        for (final Map.Entry<Integer, int[]> minute : minutes.entrySet()) {
            valueByMinute.put(minute.getKey(), Math.round((float) minute.getValue()[0] / minute.getValue()[1]));
        }
        return new SleepSampleBlock(interval, count, valueByMinute);
    }
}
