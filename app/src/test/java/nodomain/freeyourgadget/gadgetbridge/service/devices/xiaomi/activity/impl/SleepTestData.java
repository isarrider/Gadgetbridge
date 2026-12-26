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

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;

import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;

/** Makes up heartbeats and sleep files like the ones of the Smart Band 9 Active. */
final class SleepTestData {
    /** The sensor of the band takes 25 values per second. */
    static final int RESOLUTION_MILLIS = 40;

    private SleepTestData() {
        // utility class
    }

    /**
     * @param seconds       how long
     * @param heartRate     heartbeats per minute
     * @param breathingRate breaths per minute
     * @param breathing     how much breathing changes the intervals, in milliseconds
     * @param random        how much the intervals change without a reason, in milliseconds
     * @return exact times of heartbeats in milliseconds, starting at 0
     */
    static double[] heartbeats(final int seconds, final double heartRate, final double breathingRate, final double breathing, final double random) {
        final Random generator = new Random(42);
        final double[] times = new double[(int) (seconds * heartRate / 60)];
        for (int i = 1; i < times.length; i++) {
            final double seconds0 = times[i - 1] / 1000;
            times[i] = times[i - 1]
                    + 60_000 / heartRate
                    // The heart rate also changes slowly
                    + 30 * Math.sin(2 * Math.PI * seconds0 / 40)
                    + breathing * Math.sin(2 * Math.PI * seconds0 * breathingRate / 60)
                    + random * generator.nextGaussian();
        }
        return times;
    }

    /** The intervals between these heartbeats as the band sends them. */
    static byte[] toIntervals(final double[] times, final int resolutionMillis) {
        final byte[] intervals = new byte[times.length - 1];
        for (int i = 0; i < intervals.length; i++) {
            final long from = Math.round(times[i] / resolutionMillis);
            final long to = Math.round(times[i + 1] / resolutionMillis);
            intervals[i] = (byte) ((to - from) * resolutionMillis / 10);
        }
        return intervals;
    }

    /** A packet in a sleep file. */
    static byte[] packet(final int type, final long timestamp, final byte[] data) {
        return ByteBuffer.allocate(17 + data.length)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put(new byte[]{(byte) 0xfb, (byte) 0xfa, (byte) 0xfc, (byte) 0xff, 0x11})
                .putLong(timestamp)
                .put((byte) 0)
                .put((byte) type)
                .put((byte) (data.length >> 8))
                .put((byte) data.length)
                .put(data)
                .array();
    }

    /** A file with version 4, without heart rate, SpO₂ and snoring. */
    static byte[] file(final int bedTime, final int wakeupTime, final byte[]... packets) {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] start = ByteBuffer.allocate(19)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putInt(wakeupTime)
                .put((byte) 4)
                .put((byte) 4)
                .put((byte) (8 << 2))
                .put((byte) 0)
                .put((byte) 0xf0)
                .put((byte) 1)
                .putInt(bedTime)
                .putInt(wakeupTime)
                .put((byte) 0)
                .array();
        out.write(start, 0, start.length);
        for (final byte[] packet : packets) {
            out.write(packet, 0, packet.length);
        }
        final byte[] data = out.toByteArray();
        return ByteBuffer.allocate(data.length + 4)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put(data)
                .putInt(CheckSums.getCRC32(data, 0, data.length))
                .array();
    }
}
