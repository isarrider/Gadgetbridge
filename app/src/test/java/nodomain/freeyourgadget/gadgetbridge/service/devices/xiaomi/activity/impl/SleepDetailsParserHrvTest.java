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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericHrvValueSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericHrvValueSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class SleepDetailsParserHrvTest extends TestBase {
    private static final int BED_TIME = 1_798_239_600;
    private static final int WAKEUP_TIME = BED_TIME + 3600;
    private static final long START = (BED_TIME + 600) * 1000L;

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

    private List<GenericHrvValueSample> getSamples() {
        return new GenericHrvValueSampleProvider(device, daoSession).getAllSamples(0, Long.MAX_VALUE);
    }

    @Test
    public void valuesAreStored() {
        final byte[] intervals = SleepTestData.toIntervals(
                SleepTestData.heartbeats(605, 60, 15, 20, 20), SleepTestData.RESOLUTION_MILLIS
        );
        parse(SleepTestData.packet(1, START, intervals));

        final List<GenericHrvValueSample> samples = getSamples();
        assertEquals(6, samples.size());
        assertEquals(START + 150_000, samples.get(0).getTimestamp());
        for (final GenericHrvValueSample sample : samples) {
            assertTrue("" + sample.getValue(), sample.getValue() > 15 && sample.getValue() < 60);
        }

        // The band keeps its files and sends them again
        parse(SleepTestData.packet(1, START, intervals));
        assertEquals(6, getSamples().size());
        assertNotNull(new GenericHrvValueSampleProvider(device, daoSession).getLatestSample());

        // They would need a lot of space
        assertEquals(0, daoSession.getHeartPulseSampleDao().count());
    }

    @Test
    public void nothingWithoutHeartbeats() {
        parse();
        assertTrue(getSamples().isEmpty());
    }
}
