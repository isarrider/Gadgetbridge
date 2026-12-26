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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.Before;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Date;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ItemWithDetails;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandChecks;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services.XiaomiHealthService;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;

public class XiaomiActivityFileFetcherTest extends TestBase {
    /** There is no parser for this one, so the test doesn't need real data. */
    private static final int UNKNOWN_SUBTYPE = 31;

    private GBDevice device;
    private XiaomiActivityFileFetcher fetcher;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = createDummyGDevice("AA:BB:CC:DD:EE:01");
        // Then the transfer is everything that is stored on the device
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit()
                .putBoolean("keep_activity_data_on_device", true)
                .commit();

        final XiaomiSupport support = mock(XiaomiSupport.class);
        when(support.getDevice()).thenReturn(device);
        when(support.getContext()).thenReturn(getContext());
        when(support.getBandChecks()).thenReturn(mock(XiaomiBandChecks.class));
        final XiaomiHealthService healthService = mock(XiaomiHealthService.class);
        when(healthService.getSupport()).thenReturn(support);
        fetcher = new XiaomiActivityFileFetcher(healthService);
    }

    private static XiaomiActivityFileId file(final int minute) {
        return new XiaomiActivityFileId(new Date(1_798_200_000_000L + minute * 60_000L), 4, 0, UNKNOWN_SUBTYPE, 0, 1);
    }

    /** The only chunk of a file with 100 bytes. */
    private static byte[] chunk(final XiaomiActivityFileId fileId, final boolean valid) {
        final byte[] data = new byte[96];
        System.arraycopy(fileId.toBytes(), 0, data, 0, 7);
        return ByteBuffer.allocate(104).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 1)
                .putShort((short) 1)
                .put(data)
                .putInt(CheckSums.getCRC32(data, 0, data.length) + (valid ? 0 : 1))
                .array();
    }

    private String getStored() {
        final ItemWithDetails stored = device.getDeviceInfo(getContext().getString(R.string.transfer_stored_title));
        assertNotNull(stored);
        return stored.getDetails();
    }

    @Test
    public void allFilesArrive() {
        fetcher.fetch(List.of(file(0), file(1)));
        fetcher.addChunk(chunk(file(0), true));
        fetcher.addChunk(chunk(file(1), true));
        assertEquals("200 B, files: 2, days: 1", getStored());
    }

    @Test
    public void wrongChecksum_countsAsMissing() {
        fetcher.fetch(List.of(file(0), file(1)));
        fetcher.addChunk(chunk(file(0), false));
        fetcher.addChunk(chunk(file(1), true));
        assertTrue(getStored(), getStored().startsWith("at least "));
    }

    @Test
    public void tooShortFile_countsAsMissing() {
        fetcher.fetch(List.of(file(0), file(1)));
        fetcher.addChunk(chunk(file(0), true));
        fetcher.addChunk(new byte[]{1, 0, 1, 0, 1, 2, 3});
        assertTrue(getStored(), getStored().startsWith("at least "));
    }
}
