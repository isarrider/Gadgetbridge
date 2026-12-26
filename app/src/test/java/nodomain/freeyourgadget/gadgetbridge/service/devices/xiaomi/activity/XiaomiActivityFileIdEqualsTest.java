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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Date;
import java.util.PriorityQueue;
import java.util.Queue;

public class XiaomiActivityFileIdEqualsTest {
    private static XiaomiActivityFileId id(final int detailType, final int version) {
        return new XiaomiActivityFileId(new Date(1_798_200_000_000L), 4, 0, 8, detailType, version);
    }

    @Test
    public void sameFile() {
        assertEquals(id(0, 4), id(0, 4));
        assertEquals(id(0, 4).hashCode(), id(0, 4).hashCode());
        assertEquals(id(0, 4), XiaomiActivityFileId.from(id(0, 4).toBytes()));
    }

    @Test
    public void otherFile() {
        assertNotEquals(id(0, 4), id(1, 4));
        assertNotEquals(id(0, 4), id(0, 5));
        assertNotEquals(id(0, 4), null);
    }

    /** As in XiaomiActivityFileFetcher, which should not fetch a file twice (#4305). */
    @Test
    public void isFoundInAQueue() {
        final Queue<XiaomiActivityFileId> queue = new PriorityQueue<>();
        queue.add(id(0, 4));
        assertTrue(queue.contains(id(0, 4)));
    }
}
