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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;

public class XiaomiEventLogTest {
    private static final String NAME = "N69_eventdata_20260101120000_2.4.152R.csv";
    private static final String EVENTS = "3,18,1767268800,1,2\n2,35,1767268900,12\n3,1,1767268850,1\n";

    private final XiaomiEventLog.Receiver receiver = new XiaomiEventLog.Receiver();

    /** The same format as a real file, but with made up events. */
    private static byte[] file(final String name, final String events) {
        final byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        final byte[] eventBytes = events.getBytes(StandardCharsets.UTF_8);
        final ByteBuffer buf = ByteBuffer.allocate(1 + nameBytes.length + 5 + eventBytes.length + 20 + 4).order(ByteOrder.LITTLE_ENDIAN);
        buf.put((byte) nameBytes.length).put(nameBytes);
        buf.put(new byte[]{0x40, -1, -1, -1, -1});
        buf.put(eventBytes).put(new byte[20]);
        buf.putInt(CheckSums.getCRC32(buf.array(), 0, buf.position()));
        return buf.array();
    }

    private static byte[] part(final int current, final int total, final byte[] data) {
        return ByteBuffer.allocate(6 + data.length).order(ByteOrder.LITTLE_ENDIAN)
                .put((byte) 0).put((byte) 0x82)
                .putShort((short) total).putShort((short) current)
                .put(data)
                .array();
    }

    @Test
    public void onePart() {
        final XiaomiEventLog eventLog = receiver.addPart(part(1, 1, file(NAME, EVENTS)));
        assertNotNull(eventLog);
        assertEquals(NAME, eventLog.getFileName());
        assertEquals(EVENTS, new String(eventLog.getContent(), StandardCharsets.UTF_8));
        assertEquals(3, eventLog.countEvents());
        assertEquals(1767268900L, eventLog.getLatestEventTimestamp());
    }

    @Test
    public void severalParts() {
        final byte[] file = file(NAME, EVENTS);
        assertNull(receiver.addPart(part(1, 3, Arrays.copyOfRange(file, 0, 60))));
        assertNull(receiver.addPart(part(2, 3, Arrays.copyOfRange(file, 60, 80))));
        final XiaomiEventLog eventLog = receiver.addPart(part(3, 3, Arrays.copyOfRange(file, 80, file.length)));
        assertNotNull(eventLog);
        assertEquals(EVENTS, new String(eventLog.getContent(), StandardCharsets.UTF_8));
    }

    @Test
    public void missingPart() {
        final byte[] file = file(NAME, EVENTS);
        assertNull(receiver.addPart(part(1, 3, Arrays.copyOfRange(file, 0, 60))));
        assertNull(receiver.addPart(part(3, 3, Arrays.copyOfRange(file, 80, file.length))));

        // The next file is not affected
        assertNotNull(receiver.addPart(part(1, 1, file)));
    }

    @Test
    public void wrongChecksum() {
        final byte[] file = file(NAME, EVENTS);
        file[60] ^= 1;
        assertNull(receiver.addPart(part(1, 1, file)));
    }

    @Test
    public void withoutEvents() {
        final XiaomiEventLog eventLog = receiver.addPart(part(1, 1, file(NAME, "")));
        assertNotNull(eventLog);
        assertEquals(0, eventLog.countEvents());
        assertEquals(0, eventLog.getLatestEventTimestamp());
    }

    @Test
    public void unknownData() {
        assertNull(receiver.addPart(new byte[0]));
        assertNull(receiver.addPart(new byte[]{0, 1, 2}));
        assertNull(receiver.addPart(new byte[]{1, 0, 1, 0, 1, 0, 5, 5, 5}));
        // Shorter than its name
        assertNull(receiver.addPart(part(1, 1, new byte[]{50, 1, 2, 3, 4, 5})));
    }

    @Test
    public void nameCannotLeaveTheDirectory() {
        final XiaomiEventLog eventLog = receiver.addPart(part(1, 1, file("../../a/b.csv", EVENTS)));
        assertNotNull(eventLog);
        assertEquals("_.._a_b.csv", eventLog.getFileName());
    }
}
