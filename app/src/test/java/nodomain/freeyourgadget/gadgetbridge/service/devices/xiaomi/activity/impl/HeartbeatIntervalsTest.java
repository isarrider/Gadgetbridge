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

public class HeartbeatIntervalsTest {
    private final HeartbeatIntervals heartbeats = new HeartbeatIntervals();

    @Test
    public void packetsWithoutAGapAreJoined() {
        heartbeats.add(10_000, new byte[]{100, 100, 100});
        // 300 ms later than expected
        heartbeats.add(13_300, new byte[]{100, 100});
        // A gap of a minute
        heartbeats.add(75_000, new byte[]{100});

        assertEquals(2, heartbeats.getRuns().size());
        final HeartbeatIntervals.Run run = heartbeats.getRuns().get(0);
        assertEquals(5, run.size());
        assertEquals(10_000, run.getStartMillis());
        assertEquals(11_000, run.getMillis(0));
        assertEquals(15_000, run.getEndMillis());
        assertEquals(75_000, heartbeats.getRuns().get(1).getStartMillis());
    }

    @Test
    public void bytesAreUnsigned() {
        heartbeats.add(0, new byte[]{(byte) 200});
        assertEquals(2000, heartbeats.getRuns().get(0).getInterval(0));
    }

    @Test
    public void missedHeartbeatIsNotPlausible() {
        heartbeats.add(0, new byte[]{100, 104, 96, 100, (byte) 200, 100, 104, 96});
        final HeartbeatIntervals.Run run = heartbeats.getRuns().get(0);
        for (int i = 0; i < run.size(); i++) {
            assertEquals(i != 4, run.isPlausible(i));
        }
        assertEquals(1000, run.getMedian(4));
    }

    @Test
    public void resolutionIsTheLargestCommonStep() {
        assertEquals(0, heartbeats.getResolutionMillis());
        heartbeats.add(0, new byte[]{100, 104, 96});
        assertEquals(40, heartbeats.getResolutionMillis());
        heartbeats.add(3000, new byte[]{101});
        assertEquals(10, heartbeats.getResolutionMillis());
    }

    @Test
    public void indexOfATime() {
        heartbeats.add(0, new byte[]{100, 100, 100});
        final HeartbeatIntervals.Run run = heartbeats.getRuns().get(0);
        assertEquals(0, run.indexOf(500));
        assertEquals(1, run.indexOf(2000));
        assertEquals(2, run.indexOf(2001));
        assertEquals(3, run.indexOf(5000));
        assertTrue(run.isPlausible(0));
        assertFalse(heartbeats.getRuns().isEmpty());
    }
}
