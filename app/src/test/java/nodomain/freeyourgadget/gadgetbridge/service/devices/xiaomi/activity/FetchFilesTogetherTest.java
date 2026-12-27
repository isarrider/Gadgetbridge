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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import org.junit.Before;
import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiPreferences;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandChecks;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services.XiaomiHealthService;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;

public class FetchFilesTogetherTest extends TestBase {
    private static final int ACTIVITY = 0;
    private static final int WORKOUT = 1;

    /** The files of each request. */
    private final List<List<XiaomiActivityFileId>> requests = new ArrayList<>();
    private GBDevice device;
    private XiaomiHealthService healthService;
    private XiaomiSupport support;
    private XiaomiActivityFileFetcher fetcher;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        setDevice(DeviceType.MIBAND9ACTIVE);
        support = mock(XiaomiSupport.class);
        when(support.getDevice()).thenAnswer(invocation -> device);
        when(support.getContext()).thenReturn(getContext());
        when(support.getBandChecks()).thenReturn(mock(XiaomiBandChecks.class));
        healthService = mock(XiaomiHealthService.class);
        when(healthService.getSupport()).thenReturn(support);
        doAnswer(invocation -> {
            requests.add(List.of((XiaomiActivityFileId) invocation.getArgument(0)));
            return null;
        }).when(healthService).requestRecordedData(any(XiaomiActivityFileId.class));
        doAnswer(invocation -> {
            requests.add(new ArrayList<>(invocation.<List<XiaomiActivityFileId>>getArgument(0)));
            return null;
        }).when(healthService).requestRecordedData(anyList());
        fetcher = new XiaomiActivityFileFetcher(healthService);
    }

    private void setDevice(final DeviceType type) {
        device = new GBDevice("AA:BB:CC:DD:EE:01", "Test", "", null, type);
        device.setFirmwareVersion("1");
        DBHelper.getDevice(device, daoSession);
        setPreference("keep_activity_data_on_device", true);
    }

    private void setPreference(final String key, final boolean value) {
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit().putBoolean(key, value).commit();
    }

    /** There is no parser for these, so the test doesn't need real data. */
    private static XiaomiActivityFileId file(final int type, final int minute) {
        return new XiaomiActivityFileId(new Date(1_798_200_000_000L + minute * 60_000L), 4, type, 31, 0, 1);
    }

    private static XiaomiActivityFileId file(final int minute) {
        return file(ACTIVITY, minute);
    }

    private static List<XiaomiActivityFileId> files(final int count) {
        final List<XiaomiActivityFileId> files = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            files.add(file(i));
        }
        return files;
    }

    /** A file with 100 bytes, in one or two chunks. */
    private void receive(final XiaomiActivityFileId fileId, final boolean valid, final int chunks) {
        final byte[] data = new byte[96];
        System.arraycopy(fileId.toBytes(), 0, data, 0, 7);
        final byte[] bytes = ByteBuffer.allocate(100).order(ByteOrder.LITTLE_ENDIAN)
                .put(data)
                .putInt(CheckSums.getCRC32(data, 0, data.length) + (valid ? 0 : 1))
                .array();
        for (int i = 0; i < chunks; i++) {
            final int length = bytes.length / chunks;
            fetcher.addChunk(ByteBuffer.allocate(4 + length).order(ByteOrder.LITTLE_ENDIAN)
                    .putShort((short) chunks).putShort((short) (i + 1)).put(bytes, i * length, length).array());
        }
    }

    private void receive(final XiaomiActivityFileId fileId) {
        receive(fileId, true, 1);
    }

    private static void waitForTimeout() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5100));
    }

    private String getStored() {
        return device.getDeviceInfo(getContext().getString(R.string.transfer_stored_title)).getDetails();
    }

    private void assertFinished(final int files) {
        assertFalse(device.isBusy());
        assertEquals("files: " + files, getStored().replaceFirst("^[^,]*, ", "").replaceFirst(",.*", ""));
        assertFalse(getStored(), getStored().startsWith("at least"));
    }

    @Test
    public void theDeviceChoosesTheOrder() {
        fetcher.fetch(files(3));
        assertEquals(List.of(files(3)), requests);
        receive(file(2));
        receive(file(0), true, 2);
        assertTrue(device.isBusy());
        receive(file(1));
        assertFinished(3);
        assertEquals(1, requests.size());
    }

    @Test
    public void pastFilesComeWithTheNextRequest() {
        fetcher.setAwaitingPastResponse(true);
        fetcher.fetch(files(2));
        fetcher.fetch(List.of(file(1), file(2), file(3)));
        fetcher.setAwaitingPastResponse(false);
        fetcher.resumeFetching();
        assertEquals(1, requests.size());
        receive(file(1));
        receive(file(0));
        assertEquals(List.of(files(2), List.of(file(2), file(3))), requests);
        receive(file(2));
        receive(file(3));
        assertFinished(4);
    }

    @Test
    public void notTooManyAtOnce() {
        final int max = XiaomiActivityFileFetcher.MAX_FILES_TOGETHER;
        fetcher.fetch(files(max + 1));
        assertEquals(max, requests.get(0).size());
        for (int i = 0; i < max; i++) {
            receive(file(i));
        }
        assertEquals(List.of(file(max)), requests.get(1));
        receive(file(max));
        assertFinished(max + 1);
    }

    @Test
    public void damagedFileGetsASecondChance() {
        fetcher.fetch(files(3));
        receive(file(0));
        receive(file(1), false, 1);
        assertEquals(1, requests.size());
        receive(file(2));
        // Without waiting for the timeout
        assertEquals(List.of(files(3), List.of(file(1))), requests);
        receive(file(1));
        assertFinished(3);
    }

    @Test
    public void damagedTwice_countsAsMissing() {
        fetcher.fetch(files(2));
        receive(file(0), false, 1);
        receive(file(1));
        receive(file(0), false, 1);
        assertFalse(device.isBusy());
        assertTrue(getStored(), getStored().startsWith("at least "));
    }

    @Test
    public void missingFilesAreFetchedOneByOne() {
        fetcher.fetch(files(4));
        receive(file(0));
        waitForTimeout();
        assertEquals(List.of(files(4), List.of(file(1))), requests);
        receive(file(1));
        receive(file(2));
        receive(file(3));
        assertEquals(4, requests.size());
        assertFinished(4);

        // The next transfer tries it again
        requests.clear();
        fetcher.fetch(List.of(file(8), file(9)));
        assertEquals(1, requests.size());
    }

    @Test
    public void theDeviceStopsInTheMiddleOfAFile() {
        fetcher.fetch(files(2));
        receive(file(0));
        final byte[] start = new byte[54];
        start[0] = 2;
        start[2] = 1;
        System.arraycopy(file(1).toBytes(), 0, start, 4, 7);
        fetcher.addChunk(start);
        waitForTimeout();
        receive(file(1));
        assertFinished(2);
    }

    @Test
    public void theDeviceIgnoresTheRequest() {
        fetcher.fetch(files(2));
        waitForTimeout();
        receive(file(0));
        receive(file(1));
        assertEquals(List.of(files(2), List.of(file(0)), List.of(file(1))), requests);
        assertFinished(2);
    }

    @Test
    public void theSameFileTwice() {
        fetcher.fetch(files(2));
        receive(file(0));
        receive(file(0));
        assertTrue(device.isBusy());
        receive(file(1));
        assertEquals(1, requests.size());
        assertFalse(device.isBusy());
    }

    /** The summary has to be there first. */
    @Test
    public void workoutsAreFetchedOneByOne() {
        fetcher.fetch(List.of(file(WORKOUT, 0), file(WORKOUT, 1), file(2), file(3)));
        receive(file(WORKOUT, 0));
        receive(file(WORKOUT, 1));
        receive(file(2));
        receive(file(3));
        assertEquals(List.of(List.of(file(WORKOUT, 0)), List.of(file(WORKOUT, 1)), List.of(file(2), file(3))), requests);
        assertFinished(4);
    }

    @Test
    public void connectionIsNormalAfterwards() {
        assertTrue(fetcher.usesFasterTransfers());
        fetcher.fetch(files(2));
        receive(file(0));
        verify(support, never()).setFastConnection(false);
        receive(file(1));
        verify(support).setFastConnection(false);
    }

    /** The app asked for the fast connection already, but there was nothing to transfer. */
    @Test
    public void connectionIsNormalWithoutFiles() {
        fetcher.fetch(List.of());
        verify(support).setFastConnection(false);
    }

    @Test
    public void canBeTurnedOff() {
        setPreference(XiaomiPreferences.PREF_FETCH_FILES_TOGETHER, false);
        assertFalse(fetcher.usesFasterTransfers());
        fetcher.fetch(files(2));
        receive(file(0));
        receive(file(1));
        assertEquals(2, requests.size());
        assertFinished(2);
    }

    @Test
    public void otherDevices() {
        setDevice(DeviceType.MIBAND8);
        fetcher.fetch(files(2));
        receive(file(0));
        receive(file(1));
        assertEquals(2, requests.size());
        assertFinished(2);
    }
}
