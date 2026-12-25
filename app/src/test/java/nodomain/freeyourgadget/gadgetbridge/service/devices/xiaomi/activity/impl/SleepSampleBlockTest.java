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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;

public class SleepSampleBlockTest {
    private static final int FIRST_MINUTE = 29_700_000;
    private static final int FIRST_TIME = FIRST_MINUTE * 60;
    /** Comes after the block in the file. */
    private static final int NEXT = 0x12345678;

    private static ByteBuffer file(final int interval, final Integer firstTime, final int... values) {
        final ByteBuffer buf = ByteBuffer.allocate(100).order(ByteOrder.LITTLE_ENDIAN);
        buf.putShort((short) interval);
        buf.putShort((short) values.length);
        if (firstTime != null) {
            buf.putInt(firstTime);
        }
        for (final int value : values) {
            buf.put((byte) value);
        }
        buf.putInt(NEXT);
        buf.flip();
        return buf;
    }

    @Test
    public void oneValueEachMinute() {
        final ByteBuffer buf = file(60, FIRST_TIME, 52, 0, 255, 180);
        final SleepSampleBlock block = SleepSampleBlock.read(buf, 4, 0, 20, 250);
        assertEquals(Map.of(FIRST_MINUTE, 52, FIRST_MINUTE + 3, 180), block.valueByMinute);
        assertEquals(4, block.count);
        assertEquals(60, block.interval);
        assertEquals(NEXT, buf.getInt());
    }

    @Test
    public void severalValuesEachMinute_areAveraged() {
        final SleepSampleBlock block = SleepSampleBlock.read(file(20, FIRST_TIME, 50, 52, 0, 60), 4, 0, 20, 250);
        assertEquals(Map.of(FIRST_MINUTE, 51, FIRST_MINUTE + 1, 60), block.valueByMinute);
    }

    @Test
    public void version1_startsAtTheBedTime() {
        final ByteBuffer buf = file(60, null, 97);
        final SleepSampleBlock block = SleepSampleBlock.read(buf, 1, FIRST_TIME, 50, 100);
        assertEquals(Map.of(FIRST_MINUTE, 97), block.valueByMinute);
        assertEquals(NEXT, buf.getInt());
    }

    @Test
    public void withoutValues() {
        // The time is left out as well then
        final ByteBuffer buf = file(60, null);
        assertTrue(SleepSampleBlock.read(buf, 4, FIRST_TIME, 20, 250).valueByMinute.isEmpty());
        assertEquals(NEXT, buf.getInt());
    }

    @Test
    public void withoutInterval_nothingIsUsed() {
        final ByteBuffer buf = file(0, FIRST_TIME, 50, 51);
        assertTrue(SleepSampleBlock.read(buf, 4, 0, 20, 250).valueByMinute.isEmpty());
        assertEquals(NEXT, buf.getInt());
    }
}
