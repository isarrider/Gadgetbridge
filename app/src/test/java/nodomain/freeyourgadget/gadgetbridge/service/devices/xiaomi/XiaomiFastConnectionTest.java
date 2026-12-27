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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class XiaomiFastConnectionTest {
    /** 60 ms, as the Smart Band 9 Active asks for it */
    private static final int SLOW = 48;
    private static final int FAST = 12;

    @Test
    public void onlyDuringATransfer() {
        assertTrue(XiaomiBleSupport.shouldRepeatFast(true, SLOW, 0));
        assertFalse(XiaomiBleSupport.shouldRepeatFast(false, SLOW, 0));
    }

    @Test
    public void onlyIfSlow() {
        assertFalse(XiaomiBleSupport.shouldRepeatFast(true, FAST, 0));
        // 18.75 ms is fast too
        assertFalse(XiaomiBleSupport.shouldRepeatFast(true, 15, 0));
    }

    @Test
    public void notForever() {
        assertTrue(XiaomiBleSupport.shouldRepeatFast(true, SLOW, XiaomiBleSupport.MAX_FAST_REPEATS - 1));
        assertFalse(XiaomiBleSupport.shouldRepeatFast(true, SLOW, XiaomiBleSupport.MAX_FAST_REPEATS));
    }
}
