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
package nodomain.freeyourgadget.gadgetbridge.devices.xiaomi;

import static org.junit.Assert.assertEquals;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.XiaomiSleepTimeSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiManualSample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepTimeSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.Spo2Sample;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class XiaomiSleepVitalsTest extends TestBase {
    private static final int MINUTE = 29_700_000;

    private GBDevice gbDevice;
    private long deviceId;
    private long userId;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        gbDevice = createDummyGDevice("00:11:22:33:44:66");
        deviceId = DBHelper.getDevice(gbDevice, daoSession).getId();
        userId = DBHelper.getUser(daoSession).getId();
    }

    private void storeMinute(final int minute, final int heartRate, final int spo2) {
        final XiaomiSampleProvider provider = new XiaomiSampleProvider(gbDevice, daoSession);
        final XiaomiActivitySample sample = provider.createActivitySample();
        sample.setDeviceId(deviceId);
        sample.setUserId(userId);
        sample.setTimestamp(minute * 60);
        sample.setHeartRate(heartRate);
        sample.setSpo2(spo2);
        provider.addGBActivitySamples(new ArrayList<>(List.of(sample)));
    }

    private void storeSleep(final int minute, final int type, final int value) {
        final XiaomiManualSample sample = new XiaomiManualSample();
        sample.setDeviceId(deviceId);
        sample.setUserId(userId);
        sample.setTimestamp(XiaomiManualSampleProvider.getSleepSampleTimestamp(minute, type));
        sample.setType(type);
        sample.setValue(value);
        new XiaomiManualSampleProvider(gbDevice, daoSession).addSample(sample);
    }

    private void storeNight(final int firstMinute, final int minutes) {
        final XiaomiSleepTimeSample night = new XiaomiSleepTimeSample();
        night.setDeviceId(deviceId);
        night.setUserId(userId);
        night.setTimestamp(firstMinute * 60_000L);
        night.setWakeupTime((firstMinute + minutes) * 60_000L);
        night.setIsAwake(true);
        new XiaomiSleepTimeSampleProvider(gbDevice, daoSession).addSample(night);
    }

    private List<Integer> heartRates(final int firstMinute, final int minutes) {
        final List<Integer> heartRates = new ArrayList<>();
        for (final XiaomiActivitySample sample : new XiaomiSampleProvider(gbDevice, daoSession)
                .getAllActivitySamples(firstMinute * 60, (firstMinute + minutes - 1) * 60)) {
            heartRates.add(sample.getHeartRate());
        }
        return heartRates;
    }

    @Test
    public void heartRate_fillsOnlyTheMinutesWithoutOne() {
        storeNight(MINUTE, 3);
        storeMinute(MINUTE, 0, 0);
        storeMinute(MINUTE + 1, 70, 0);
        storeMinute(MINUTE + 2, 0, 0);
        storeSleep(MINUTE, XiaomiManualSampleProvider.TYPE_SLEEP_HR, 52);
        storeSleep(MINUTE + 1, XiaomiManualSampleProvider.TYPE_SLEEP_HR, 53);

        assertEquals(List.of(52, 70, 0), heartRates(MINUTE, 3));
    }

    @Test
    public void heartRate_withGapsInTheNight_isNotUsed() {
        storeNight(MINUTE, 20);
        for (int i = 0; i < 20; i++) {
            storeMinute(MINUTE + i, i == 10 ? 70 : 0, 0);
        }
        for (int i = 0; i < 17; i++) {
            storeSleep(MINUTE + i, XiaomiManualSampleProvider.TYPE_SLEEP_HR, 50);
        }
        // 3 values are missing, and nobody knows where
        assertEquals(0, (int) heartRates(MINUTE, 20).get(5));
        assertEquals(70, (int) heartRates(MINUTE, 20).get(10));

        // With one more, the times are right except for up to 2 minutes, also if only a part is shown
        storeSleep(MINUTE + 17, XiaomiManualSampleProvider.TYPE_SLEEP_HR, 50);
        assertEquals(List.of(50, 50, 70, 50), heartRates(MINUTE + 8, 4));
    }

    @Test
    public void heartRate_withoutNight_isNotUsed() {
        storeMinute(MINUTE, 0, 0);
        storeSleep(MINUTE, XiaomiManualSampleProvider.TYPE_SLEEP_HR, 52);
        assertEquals(List.of(0), heartRates(MINUTE, 1));
    }

    @Test
    public void spo2_isNotAddedTwice() {
        storeMinute(MINUTE, 0, 96);
        storeMinute(MINUTE + 60, 0, 0);
        // The same value, with the approximate time of the sleep file
        storeSleep(MINUTE - 9, XiaomiManualSampleProvider.TYPE_SLEEP_SPO2, 96);
        storeSleep(MINUTE + 60, XiaomiManualSampleProvider.TYPE_SLEEP_SPO2, 97);
        // At the same time, and must not replace the SpO₂
        storeSleep(MINUTE + 60, XiaomiManualSampleProvider.TYPE_SLEEP_HR, 53);

        final XiaomiSpo2SampleProvider provider = new XiaomiSpo2SampleProvider(gbDevice, daoSession);
        final List<Spo2Sample> samples = provider.getAllSamples((MINUTE - 30) * 60_000L, (MINUTE + 90) * 60_000L);
        assertEquals(2, samples.size());
        assertEquals(96, samples.get(0).getSpo2());
        assertEquals(MINUTE * 60_000L, samples.get(0).getTimestamp());
        assertEquals(97, samples.get(1).getSpo2());
        assertEquals((MINUTE + 60) * 60_000L, samples.get(1).getTimestamp());
        assertEquals(97, provider.getLatestSample().getSpo2());

        // The exact time is outside of this range
        assertEquals(0, provider.getAllSamples((MINUTE - 30) * 60_000L, (MINUTE - 5) * 60_000L).size());
    }
}
