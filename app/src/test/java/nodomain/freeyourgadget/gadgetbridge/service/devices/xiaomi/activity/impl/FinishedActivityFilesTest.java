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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.text.format.DateUtils;

import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericHrvValueSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiPreferences;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandChecks;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileFetcher;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services.XiaomiHealthService;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

/** Transfers from a device that keeps its files and offers all of them each time. */
public class FinishedActivityFilesTest extends TestBase {
    private static final int WAKEUP_TIME = 1_798_200_000;
    private static final long HOUR = DateUtils.HOUR_IN_MILLIS;
    private static final long DAY = DateUtils.DAY_IN_MILLIS;

    /** The files that the app asked the device for. */
    private final List<XiaomiActivityFileId> requested = new ArrayList<>();
    private GBDevice device;
    private XiaomiHealthService healthService;
    private long now;
    private XiaomiActivityFileFetcher fetcher;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        setDevice(DeviceType.MIBAND9ACTIVE);

        final XiaomiSupport support = mock(XiaomiSupport.class);
        when(support.getDevice()).thenAnswer(invocation -> device);
        when(support.getContext()).thenReturn(getContext());
        when(support.getBandChecks()).thenReturn(mock(XiaomiBandChecks.class));
        healthService = mock(XiaomiHealthService.class);
        when(healthService.getSupport()).thenReturn(support);
        doAnswer(invocation -> {
            requested.add(invocation.getArgument(0));
            return null;
        }).when(healthService).requestRecordedData(any(XiaomiActivityFileId.class));
        restartApp();
    }

    private void setDevice(final DeviceType type) {
        device = new GBDevice("AA:BB:CC:DD:EE:01", "Test", "", null, type);
        device.setFirmwareVersion("1");
        DBHelper.getDevice(device, daoSession);
    }

    private void setPreference(final String key, final boolean value) {
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit().putBoolean(key, value).commit();
    }

    private void restartApp() {
        fetcher = new XiaomiActivityFileFetcher(healthService) {
            @Override
            protected long getCurrentMillis() {
                return now;
            }
        };
    }

    private static byte[] night(final int wakeupTime, final int heartRate) {
        final int bedTime = wakeupTime - 8 * 3600;
        return SleepTestData.file(bedTime, wakeupTime, SleepTestData.packet(1, bedTime * 1000L, SleepTestData.toIntervals(
                SleepTestData.heartbeats(605, heartRate, 15, 20, 20), SleepTestData.RESOLUTION_MILLIS
        )));
    }

    private static XiaomiActivityFileId getId(final byte[] file) {
        return XiaomiActivityFileId.from(Arrays.copyOf(file, 7));
    }

    /** @return how many of the files were transferred */
    private int transfer(final long millisAfterWakeup, final byte[]... files) {
        now = WAKEUP_TIME * 1000L + millisAfterWakeup;
        requested.clear();
        final List<XiaomiActivityFileId> ids = new ArrayList<>();
        for (final byte[] file : files) {
            ids.add(getId(file));
        }
        fetcher.fetch(ids);
        for (int i = 0; i < requested.size(); i++) {
            for (final byte[] file : files) {
                if (getId(file).equals(requested.get(i))) {
                    fetcher.addChunk(ByteBuffer.allocate(4 + file.length).order(ByteOrder.LITTLE_ENDIAN)
                            .putShort((short) 1).putShort((short) 1).put(file).array());
                    break;
                }
            }
        }
        return requested.size();
    }

    private long countSamples() {
        return new GenericHrvValueSampleProvider(device, daoSession).getAllSamples(0, Long.MAX_VALUE).size();
    }

    private File getFile(final byte[] file) {
        return XiaomiActivityFileFetcher.getRawFile(device, getId(file));
    }

    /** Received twice with a day in between, so it is read from the phone from now on. */
    private byte[] finishedNight() {
        final byte[] night = night(WAKEUP_TIME, 60);
        assertEquals(1, transfer(HOUR, night));
        assertEquals(1, transfer(26 * HOUR, night));
        assertEquals(0, transfer(27 * HOUR, night));
        return night;
    }

    @Test
    public void onlyAfterADayWithoutChanges() {
        final byte[] night = night(WAKEUP_TIME, 60);
        assertEquals(1, transfer(HOUR, night));
        assertEquals(1, transfer(2 * HOUR, night));
        // The last time it was received is only an hour after the first time
        assertEquals(1, transfer(30 * HOUR, night));
        assertEquals(0, transfer(31 * HOUR, night));
    }

    @Test
    public void changedFileStartsAgain() {
        assertEquals(1, transfer(HOUR, night(WAKEUP_TIME, 60)));
        assertEquals(1, transfer(26 * HOUR, night(WAKEUP_TIME, 70)));
        assertEquals(1, transfer(27 * HOUR, night(WAKEUP_TIME, 70)));
        assertEquals(1, transfer(51 * HOUR, night(WAKEUP_TIME, 70)));
        assertEquals(0, transfer(52 * HOUR, night(WAKEUP_TIME, 70)));
    }

    @Test
    public void onceAWeekFromTheDevice() {
        final byte[] night = finishedNight();
        assertEquals(0, transfer(26 * HOUR + 7 * DAY - 1, night));
        assertEquals(1, transfer(26 * HOUR + 7 * DAY, night));
        assertEquals(0, transfer(26 * HOUR + 8 * DAY, night));
    }

    @Test
    public void alsoAfterARestart() {
        final byte[] night = finishedNight();
        restartApp();
        assertEquals(0, transfer(28 * HOUR, night));
    }

    @Test
    public void onlyWhatIsMissing() {
        final byte[] night = finishedNight();
        final byte[] nextNight = night(WAKEUP_TIME + 86_400, 65);
        assertEquals(1, transfer(28 * HOUR, night, nextNight));
        assertEquals(getId(nextNight), requested.get(0));

        // The size on the device is the one of both
        final String stored = device.getDeviceInfo(getContext().getString(R.string.transfer_stored_title)).getDetails();
        assertTrue(stored, stored.contains("files: 2, days: 2"));
    }

    /** For example after an older backup was restored. */
    @Test
    public void databaseIsFilledFromThePhone() {
        final byte[] night = finishedNight();
        final long samples = countSamples();
        assertTrue(samples > 0);
        daoSession.getGenericHrvValueSampleDao().deleteAll();
        assertEquals(0, countSamples());

        assertEquals(0, transfer(28 * HOUR, night));
        assertEquals(samples, countSamples());
    }

    @Test
    public void damagedOrMissingFile() throws Exception {
        final byte[] night = finishedNight();
        final byte[] damaged = night.clone();
        damaged[100]++;
        Files.write(getFile(night).toPath(), damaged);
        assertEquals(1, transfer(28 * HOUR, night));
        assertEquals(0, transfer(29 * HOUR, night));

        Files.write(getFile(night).toPath(), Arrays.copyOf(night, night.length - 10));
        assertEquals(1, transfer(30 * HOUR, night));

        assertTrue(getFile(night).delete());
        assertEquals(1, transfer(31 * HOUR, night));
        assertEquals(0, transfer(32 * HOUR, night));
    }

    /** Valid, but not the one that was received. */
    @Test
    public void otherFileOnThePhone() throws Exception {
        final byte[] night = finishedNight();
        Files.write(getFile(night).toPath(), night(WAKEUP_TIME, 61));
        assertEquals(1, transfer(28 * HOUR, night));
    }

    @Test
    public void clockOfThePhoneWasSetBack() {
        final byte[] night = finishedNight();
        assertEquals(1, transfer(20 * HOUR, night));
    }

    /** The clock of a device that was empty can start at the same wrong date again, with other data. */
    @Test
    public void wrongDate() {
        final byte[] night = night(WAKEUP_TIME - 365 * 86_400, 60);
        assertEquals(1, transfer(HOUR, night));
        assertEquals(1, transfer(26 * HOUR, night));
        assertEquals(1, transfer(27 * HOUR, night));
    }

    @Test
    public void canBeTurnedOff() {
        final byte[] night = finishedNight();
        setPreference(XiaomiPreferences.PREF_REUSE_FINISHED_FILES, false);
        assertEquals(1, transfer(28 * HOUR, night));
    }

    @Test
    public void onlyForDevicesThatKeepTheirFiles() {
        setDevice(DeviceType.MIBAND8);
        restartApp();
        final byte[] night = night(WAKEUP_TIME, 60);
        assertEquals(1, transfer(HOUR, night));
        assertEquals(1, transfer(26 * HOUR, night));
        assertEquals(1, transfer(27 * HOUR, night));

        // The user can choose that a device keeps its files
        setPreference("keep_activity_data_on_device", true);
        assertEquals(0, transfer(28 * HOUR, night));
    }

    /** The files of today are offered first, and those of the past while the first one is still on its way. */
    @Test
    public void pastFilesDuringATransfer() {
        final byte[] night = finishedNight();
        final byte[] nextNight = night(WAKEUP_TIME + 86_400, 65);
        now = WAKEUP_TIME * 1000L + 28 * HOUR;
        requested.clear();
        fetcher.setAwaitingPastResponse(true);
        fetcher.fetch(List.of(getId(nextNight)));
        assertEquals(List.of(getId(nextNight)), requested);
        fetcher.fetch(List.of(getId(night)));
        fetcher.setAwaitingPastResponse(false);
        fetcher.resumeFetching();
        fetcher.addChunk(ByteBuffer.allocate(4 + nextNight.length).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) 1).putShort((short) 1).put(nextNight).array());

        assertEquals(1, requested.size());
        final String stored = device.getDeviceInfo(getContext().getString(R.string.transfer_stored_title)).getDetails();
        assertTrue(stored, stored.contains("files: 2, days: 2"));
    }
}
