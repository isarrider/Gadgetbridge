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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.Test;

import java.util.List;
import java.util.TimeZone;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession;
import nodomain.freeyourgadget.gadgetbridge.model.SleepStage;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.SleepResult;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiPreferences;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class XiaomiSleepResultTest extends TestBase {
    /** 2 January 2026, 22:00 UTC */
    private static final long EVENING = 1767391200000L;
    private static final long HOUR = 60 * 60 * 1000L;

    private static SleepStage stage(final ActivityKind kind, final double from, final double to) {
        return new SleepStage(kind, EVENING + (long) (from * HOUR), EVENING + (long) (to * HOUR));
    }

    @Test
    public void oneNight() {
        final SleepSession night = new SleepSession(List.of(
                stage(ActivityKind.AWAKE_SLEEP, 0, 0.5),
                stage(ActivityKind.LIGHT_SLEEP, 0.5, 3),
                stage(ActivityKind.AWAKE_SLEEP, 3, 3.25),
                stage(ActivityKind.DEEP_SLEEP, 3.25, 6),
                stage(ActivityKind.REM_SLEEP, 6, 7),
                stage(ActivityKind.AWAKE_SLEEP, 7, 7.5)
        ));

        final SleepResult result = XiaomiSleepResult.of(List.of(night), TimeZone.getTimeZone("Europe/Berlin"), section -> 55, section -> 96);
        assertNotNull(result);
        assertEquals(1, result.getSectionCount());
        assertEquals(4, result.getSection(0).getTimeZone().getOffset());
        assertEquals((int) (6.25 * 3600), result.getSection(0).getAsleepSeconds());
        assertEquals((EVENING + HOUR / 2) / 1000, result.getSection(0).getFellAsleep());
        assertEquals((EVENING + 7 * HOUR) / 1000, result.getSection(0).getWokeUp());
        assertEquals(55, result.getSection(0).getAverageHeartRate());
        assertEquals(96, result.getSection(0).getAverageSpo2());
    }

    @Test
    public void timeZone_isWithoutDaylightSavingTime() {
        // Half a year later, it is summer in Berlin
        final long summer = EVENING + 180 * 24 * HOUR;
        final TimeZone berlin = TimeZone.getTimeZone("Europe/Berlin");
        assertEquals(2 * HOUR, berlin.getOffset(summer));

        final SleepSession night = new SleepSession(List.of(
                new SleepStage(ActivityKind.LIGHT_SLEEP, summer, summer + 6 * HOUR)
        ));
        final SleepResult result = XiaomiSleepResult.of(List.of(night), berlin, section -> 0, section -> 0);
        assertNotNull(result);
        assertEquals(4, result.getSection(0).getTimeZone().getOffset());
    }

    @Test
    public void bytes() {
        final SleepSession night = new SleepSession(List.of(stage(ActivityKind.LIGHT_SLEEP, 0, 1)));
        final SleepResult result = XiaomiSleepResult.of(List.of(night), TimeZone.getTimeZone("GMT+1"), section -> 0, section -> 0);
        assertNotNull(result);
        // The time zone is zigzag encoded, and the averages are also sent if they are 0
        assertEquals("0A170A02080810901C18E0FFE0CA0620F09BE1CA0628003000", GB.hexdump(result.toByteArray()));
    }

    @Test
    public void nothingSlept() {
        assertNull(XiaomiSleepResult.of(List.of(), TimeZone.getDefault(), section -> 0, section -> 0));

        final SleepSession awake = new SleepSession(List.of(stage(ActivityKind.AWAKE_SLEEP, 0, 1)));
        assertNull(XiaomiSleepResult.of(List.of(awake), TimeZone.getDefault(), section -> 0, section -> 0));
    }

    @Test
    public void average() {
        assertEquals(0, XiaomiSleepResult.average(List.of()));
        assertEquals(56, XiaomiSleepResult.average(List.of(55, 56)));
    }

    @Test
    public void nothingInTheDatabase() {
        final GBDevice device = createDummyGDevice("AA:BB:CC:DD:EE:07");
        assertNull(XiaomiSleepResult.ofToday(device, daoSession, EVENING));
    }

    @Test
    public void isOffByDefault() {
        final GBDevice device = createDummyGDevice("AA:BB:CC:DD:EE:08");
        final XiaomiSupport support = mock(XiaomiSupport.class);
        when(support.getDevice()).thenReturn(device);

        new XiaomiHealthService(support).sendSleepResult();
        verify(support, never()).sendCommand(anyString(), any(XiaomiProto.Command.class));

        // Without any sleep, there is nothing to send
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit()
                .putBoolean(XiaomiPreferences.PREF_SEND_SLEEP_RESULT, true).commit();
        new XiaomiHealthService(support).sendSleepResult();
        verify(support, never()).sendCommand(anyString(), any(XiaomiProto.Command.class));
    }
}
