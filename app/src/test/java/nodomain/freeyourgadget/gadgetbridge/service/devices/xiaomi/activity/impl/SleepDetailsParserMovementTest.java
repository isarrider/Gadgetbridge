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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiChartsProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiManualSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiSpo2SampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiStressSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiTemperatureSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession;
import nodomain.freeyourgadget.gadgetbridge.model.SleepStage;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class SleepDetailsParserMovementTest extends TestBase {
    private static final int BED_TIME = 1_798_239_600;
    private static final int BED_MINUTE = BED_TIME / 60;

    private GBDevice device;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = createDummyGDevice("AA:BB:CC:DD:EE:01");
        DBHelper.getDevice(device, daoSession);
    }

    private void parse(final byte[]... packets) {
        final byte[] file = SleepTestData.file(BED_TIME, BED_TIME + 3600, packets);
        final XiaomiActivityFileId fileId = XiaomiActivityFileId.from(Arrays.copyOf(file, 7));
        assertTrue(new SleepDetailsParser().parse(getContext(), device, fileId, file));
    }

    private Map<Integer, Integer> getMovement() {
        return new XiaomiManualSampleProvider(device, daoSession)
                .getSleepValues(XiaomiManualSampleProvider.TYPE_SLEEP_MOVEMENT, 0, Long.MAX_VALUE);
    }

    private static byte[] movement(final int value, final int from, final int to) {
        return SleepTestData.packet(0, (BED_TIME + 600) * 1_000_000_000L, SleepMovementTest.packet(value, from, to));
    }

    @Test
    public void valuesAreStored() {
        parse(movement(0, 60, 80));
        assertEquals(10, getMovement().size());
        assertEquals(20, (int) getMovement().get(BED_MINUTE + 1));
        assertEquals(0, (int) getMovement().get(BED_MINUTE + 2));

        // The same file can come again
        parse(movement(0, 60, 80));
        assertEquals(10, getMovement().size());
    }

    @Test
    public void otherValuesDontContainThem() {
        parse(movement(0, 0, 600));
        assertTrue(new XiaomiSpo2SampleProvider(device, daoSession).getAllSamples(0, Long.MAX_VALUE).isEmpty());
        assertTrue(new XiaomiStressSampleProvider(device, daoSession).getAllSamples(0, Long.MAX_VALUE).isEmpty());
        assertTrue(new XiaomiTemperatureSampleProvider(device, daoSession).getAllSamples(0, Long.MAX_VALUE).isEmpty());
    }

    @Test
    public void nothingWithoutMovementPackets() {
        parse();
        assertTrue(getMovement().isEmpty());
    }

    private static SleepStage stage(final ActivityKind kind, final int from, final int to) {
        return new SleepStage(kind, from * 60_000L, to * 60_000L);
    }

    @Test
    public void restlessMoments() {
        final List<SleepSession> night = List.of(new SleepSession(List.of(
                stage(ActivityKind.LIGHT_SLEEP, 100, 110),
                stage(ActivityKind.AWAKE_SLEEP, 110, 120),
                stage(ActivityKind.DEEP_SLEEP, 120, 130)
        )));
        // 101 and 102 belong together, 104 is too short, 115 is awake, 130 is after the night
        assertEquals(2, (int) XiaomiChartsProvider.countRestlessMoments(
                Map.of(100, 0, 101, 10, 102, 40, 104, 9, 115, 60, 125, 12, 130, 60), night
        ));
        assertEquals(0, (int) XiaomiChartsProvider.countRestlessMoments(Map.of(101, 0), night));
        assertNull(XiaomiChartsProvider.countRestlessMoments(Map.of(115, 60), night));
        assertNull(XiaomiChartsProvider.countRestlessMoments(Map.of(), night));
    }
}
