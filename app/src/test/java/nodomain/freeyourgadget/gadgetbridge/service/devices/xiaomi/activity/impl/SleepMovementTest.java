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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Map;

public class SleepMovementTest {
    private static final int MINUTE = 29_970_660;
    private static final int END = (MINUTE + 10) * 60;

    /** 10 minutes, in which the given seconds have this value and all others are still. */
    static byte[] packet(final int value, final int fromSecond, final int toSecond) {
        final byte[] packet = new byte[150];
        Arrays.fill(packet, (byte) 0b10101010);
        for (int i = fromSecond; i < toSecond; i++) {
            final int shift = 6 - 2 * (i % 4);
            packet[i / 4] = (byte) (packet[i / 4] & ~(3 << shift) | value << shift);
        }
        return packet;
    }

    private static Map<Integer, Integer> parse(final long endMillis, final byte[]... packets) {
        final SleepMovement movement = new SleepMovement();
        for (int i = 0; i < packets.length; i++) {
            movement.add((endMillis + i * 606_000L) * 1_000_000L, packets[i]);
        }
        return movement.getSecondsByMinute();
    }

    @Test
    public void timeIsTheEnd() {
        final Map<Integer, Integer> seconds = parse(END * 1000L, packet(0, 65, 78));
        assertEquals(10, seconds.size());
        assertEquals(0, (int) seconds.get(MINUTE));
        assertEquals(13, (int) seconds.get(MINUTE + 1));
        assertEquals(0, (int) seconds.get(MINUTE + 2));
        assertFalse(seconds.containsKey(MINUTE + 10));
    }

    @Test
    public void bothKindsOfMovementCount() {
        assertEquals(4, (int) parse(END * 1000L, packet(1, 0, 4)).get(MINUTE));
        assertEquals(60, (int) parse(END * 1000L, packet(0, 0, 60)).get(MINUTE));
    }

    @Test
    public void severalPackets() {
        // There are 6 seconds between them, so all minutes except for the last one are there
        final Map<Integer, Integer> seconds = parse(END * 1000L, packet(2, 0, 0), packet(0, 0, 10));
        assertEquals(20, seconds.size());
        assertEquals(10, (int) seconds.get(MINUTE + 10));
    }

    @Test
    public void incompleteMinutesAreLeftOut() {
        final Map<Integer, Integer> seconds = parse((END + 30) * 1000L, packet(0, 0, 600));
        assertEquals(9, seconds.size());
        assertFalse(seconds.containsKey(MINUTE));
        assertEquals(60, (int) seconds.get(MINUTE + 1));
    }

    @Test
    public void otherFormatsAreIgnored() {
        assertTrue(parse(END * 1000L, packet(3, 5, 6)).isEmpty());
        assertTrue(parse(END * 1000L, new byte[0]).isEmpty());
        assertTrue(parse(END * 1000L, new byte[151]).isEmpty());
    }
}
