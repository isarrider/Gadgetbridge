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

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericRespiratoryRateSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericRespiratoryRateSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class SleepDetailsParserBreathingRateTest extends TestBase {
    private static final int BED_TIME = 1_798_239_600;
    private static final int WAKEUP_TIME = BED_TIME + 3600;
    private static final long START = (BED_TIME + 600) * 1000L;

    /** Two movements, 5 and 7 seconds long. The second one starts after 261 seconds. */
    private static final byte[] MOVEMENTS = SleepTestData.packet(
            0x0a,
            (START + 600_000) * 1_000_000L,
            new byte[]{75, 5, 110, 0, 5, 7, 60, 16}
    );

    private GBDevice device;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = createDummyGDevice("AA:BB:CC:DD:EE:01");
        DBHelper.getDevice(device, daoSession);
    }

    private void parse(final byte[]... packets) {
        final byte[] file = SleepTestData.file(BED_TIME, WAKEUP_TIME, packets);
        final XiaomiActivityFileId fileId = XiaomiActivityFileId.from(Arrays.copyOf(file, 7));
        assertTrue(new SleepDetailsParser().parse(getContext(), device, fileId, file));
    }

    private List<GenericRespiratoryRateSample> getSamples() {
        return new GenericRespiratoryRateSampleProvider(device, daoSession).getAllSamples(0, Long.MAX_VALUE);
    }

    private void addWrongSample(final long timestamp) {
        final GenericRespiratoryRateSample sample = new GenericRespiratoryRateSample();
        sample.setTimestamp(timestamp);
        sample.setRespiratoryRate(7);
        new GenericRespiratoryRateSampleProvider(device, daoSession).persistSamples(Collections.singletonList(sample), getContext());
    }

    @Test
    public void rateComesFromTheHeartbeats() {
        parse(
                SleepTestData.packet(1, START, SleepTestData.toIntervals(
                        SleepTestData.heartbeats(600, 60, 15, 40, 15), SleepTestData.RESOLUTION_MILLIS
                )),
                MOVEMENTS
        );
        final List<GenericRespiratoryRateSample> samples = getSamples();
        assertTrue("only " + samples.size(), samples.size() >= 7);
        for (final GenericRespiratoryRateSample sample : samples) {
            assertEquals(15, sample.getRespiratoryRate(), 1);
            assertTrue(sample.getTimestamp() > START && sample.getTimestamp() < START + 600_000);
        }
    }

    @Test
    public void movementsAreNoBreathingRate() {
        parse(MOVEMENTS);
        assertTrue(getSamples().isEmpty());
    }

    @Test
    public void wrongRatesOfOlderVersionsAreRemoved() {
        addWrongSample(START + 200_000);
        // Another night
        addWrongSample(START - 86_400_000);
        parse(MOVEMENTS);

        final List<GenericRespiratoryRateSample> samples = getSamples();
        assertEquals(1, samples.size());
        assertEquals(START - 86_400_000, samples.get(0).getTimestamp());
    }
}
