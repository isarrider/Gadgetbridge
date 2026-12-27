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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.Before;
import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ItemWithDetails;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiEventLogTest;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;

public class XiaomiEventLogShownTest extends TestBase {
    private static final long OLD = 1_767_268_800L;
    private static final long NEW = OLD + 1_000_000;

    private final XiaomiSupport support = mock(XiaomiSupport.class);
    private GBDevice device;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        connect();
        when(support.getContext()).thenReturn(getContext());
    }

    /** After a restart of the app, the device has no details. */
    private void connect() {
        device = createDummyGDevice("AA:BB:CC:DD:EE:09");
        when(support.getDevice()).thenReturn(device);
    }

    private void receive(final String events) {
        new XiaomiSystemService(support).handleEventLogPart(XiaomiEventLogTest.part(1, 1, XiaomiEventLogTest.file("test.csv", events)));
    }

    private void assertShown(final int count, final long latestSeconds) {
        assertEquals(
                getContext().getString(R.string.xiaomi_event_log_value, count, DateTimeUtils.formatIsoDateTime(latestSeconds * 1000L)),
                getItem().getDetails()
        );
    }

    private ItemWithDetails getItem() {
        return device.getDeviceInfo(getContext().getString(R.string.xiaomi_event_log_title));
    }

    /** What the Smart Band 9 Active does with each transfer. */
    @Test
    public void sameOldEventsAgain() {
        receive("3,18," + OLD + ",1,2\n");
        assertShown(1, OLD);
        receive("3,18," + (NEW - 5) + ",1,2\n2,35," + NEW + ",12\n");
        assertShown(2, NEW);
        receive("3,18," + OLD + ",1,2\n");
        assertShown(2, NEW);
        receive("");
        assertShown(2, NEW);
        receive("2,35," + (NEW + 60) + ",12\n");
        assertShown(1, NEW + 60);
    }

    @Test
    public void afterARestart() {
        receive("2,35," + NEW + ",12\n");
        connect();
        assertNull(getItem());
        receive("3,18," + OLD + ",1,2\n");
        assertShown(1, NEW);
    }

    @Test
    public void wrongClock() {
        final long future = System.currentTimeMillis() / 1000L + 7 * 24 * 60 * 60;
        receive("2,35," + future + ",12\n");
        assertShown(1, future);
        receive("2,35," + NEW + ",12\n");
        assertShown(1, NEW);
    }
}
