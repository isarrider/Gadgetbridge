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

import androidx.annotation.NonNull;

import java.util.Map;
import java.util.TreeMap;

/**
 * How much somebody moved during sleep.
 * <p>
 * Packets of type 0 in the sleep files have 2 bits for each second of the last 10 minutes, the upper bits first:
 * 2 is still, 1 is some movement, 0 is a lot. The Smart Band 9 Active only sends them if the breathing score is on.
 */
final class SleepMovement {
    private static final int VALUES_PER_BYTE = 4;
    /** 10 minutes. Other lengths were never seen, so nobody knows what they mean. */
    private static final int PACKET_LENGTH = 150;
    private static final int STILL = 2;
    /** Never seen. Other devices may use another format. */
    private static final int UNKNOWN = 3;
    /** There are about 6 seconds without values between two packets, so a minute in the middle can miss some. */
    private static final int MIN_KNOWN_SECONDS = 50;

    /** For each minute since the epoch: the seconds with movement, and the seconds with a value */
    private final Map<Integer, int[]> minutes = new TreeMap<>();

    /**
     * @param endNanos time of the packet, which is the end of its values and not the start. Compared with the movement in
     *                 the data of each minute, this fits (correlation 0.83), and the start does not (0.23).
     */
    void add(final long endNanos, @NonNull final byte[] packet) {
        if (packet.length != PACKET_LENGTH || containsUnknown(packet)) {
            return;
        }
        final long start = endNanos / 1_000_000_000L - PACKET_LENGTH * VALUES_PER_BYTE;
        for (int i = 0; i < PACKET_LENGTH * VALUES_PER_BYTE; i++) {
            final int[] minute = minutes.computeIfAbsent((int) ((start + i) / 60), key -> new int[2]);
            if (getValue(packet, i) != STILL) {
                minute[0]++;
            }
            minute[1]++;
        }
    }

    private static boolean containsUnknown(final byte[] packet) {
        for (int i = 0; i < packet.length * VALUES_PER_BYTE; i++) {
            if (getValue(packet, i) == UNKNOWN) {
                return true;
            }
        }
        return false;
    }

    private static int getValue(final byte[] packet, final int index) {
        return packet[index / VALUES_PER_BYTE] >> (6 - 2 * (index % VALUES_PER_BYTE)) & 3;
    }

    /** @return the seconds with movement of each minute, also if there are none. The keys are minutes since the epoch. */
    @NonNull
    Map<Integer, Integer> getSecondsByMinute() {
        final Map<Integer, Integer> seconds = new TreeMap<>();
        for (final Map.Entry<Integer, int[]> minute : minutes.entrySet()) {
            if (minute.getValue()[1] >= MIN_KNOWN_SECONDS) {
                seconds.put(minute.getKey(), Math.min(60, minute.getValue()[0]));
            }
        }
        return seconds;
    }
}
