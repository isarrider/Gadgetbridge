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
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiManualSample;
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

    @Test
    public void heartRate_fillsOnlyTheMinutesWithoutOne() {
        storeMinute(MINUTE, 0, 0);
        storeMinute(MINUTE + 1, 70, 0);
        storeMinute(MINUTE + 2, 0, 0);
        storeSleep(MINUTE, XiaomiManualSampleProvider.TYPE_SLEEP_HR, 52);
        storeSleep(MINUTE + 1, XiaomiManualSampleProvider.TYPE_SLEEP_HR, 53);

        final List<XiaomiActivitySample> samples = new XiaomiSampleProvider(gbDevice, daoSession)
                .getAllActivitySamples(MINUTE * 60, (MINUTE + 2) * 60);
        assertEquals(3, samples.size());
        assertEquals(52, samples.get(0).getHeartRate());
        assertEquals(70, samples.get(1).getHeartRate());
        assertEquals(0, samples.get(2).getHeartRate());
    }

    @Test
    public void spo2_isAddedOncePerMinute() {
        storeMinute(MINUTE, 0, 96);
        storeMinute(MINUTE + 1, 0, 0);
        storeSleep(MINUTE, XiaomiManualSampleProvider.TYPE_SLEEP_SPO2, 95);
        storeSleep(MINUTE + 1, XiaomiManualSampleProvider.TYPE_SLEEP_SPO2, 97);
        // At the same time, and must not replace the SpO₂
        storeSleep(MINUTE + 1, XiaomiManualSampleProvider.TYPE_SLEEP_HR, 53);

        final XiaomiSpo2SampleProvider provider = new XiaomiSpo2SampleProvider(gbDevice, daoSession);
        final List<Spo2Sample> samples = provider.getAllSamples(MINUTE * 60_000L, (MINUTE + 2) * 60_000L);
        assertEquals(2, samples.size());
        assertEquals(96, samples.get(0).getSpo2());
        assertEquals(97, samples.get(1).getSpo2());
        assertEquals((MINUTE + 1) * 60_000L, samples.get(1).getTimestamp());
        assertEquals(97, provider.getLatestSample().getSpo2());
    }
}
