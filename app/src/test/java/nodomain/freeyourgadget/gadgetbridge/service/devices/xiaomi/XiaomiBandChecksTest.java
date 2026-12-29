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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import org.junit.Before;
import org.junit.Test;

import java.time.Duration;
import java.util.Date;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.AlarmInfo;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Alarms;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.TransferStats;

public class XiaomiBandChecksTest extends TestBase {
    private static final int FAST = 15;
    private static final int SLOW = 39;

    private GBDevice device;
    private XiaomiBandChecks checks;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = createDummyGDevice("AA:BB:CC:DD:EE:01");
        checks = new XiaomiBandChecks(() -> device);
    }

    private static XiaomiActivityFileId file(final int subtype, final int hour) {
        return new XiaomiActivityFileId(new Date(1_798_200_000_000L + hour * 3_600_000L), 4, 0, subtype, 0, 3);
    }

    private void transfer(final XiaomiActivityFileId... files) {
        checks.onFilesOffered(false, List.of());
        checks.onFilesOffered(true, List.of(files));
        for (final XiaomiActivityFileId file : files) {
            checks.onFileConfirmed(file);
            checks.onFileParsed(file, new byte[20], true);
        }
        checks.onTransferFinished(new TransferStats(), files.length, 0, 0);
    }

    private List<String> getLines(final String check) {
        return XiaomiBandChecks.getLines(device, check);
    }

    private String getLastLine(final String check) {
        final List<String> lines = getLines(check);
        return lines.get(lines.size() - 1);
    }

    @Test
    public void filesThatComeAgain() {
        transfer(file(0, 0), file(0, 4), file(8, 5));
        assertTrue(getLines(XiaomiBandChecks.FILES).isEmpty());

        // As in a ring buffer, the oldest one has to go for the new one
        transfer(file(0, 4), file(0, 8));
        final String line = getLastLine(XiaomiBandChecks.FILES);
        assertTrue(line, line.contains("minutes: 1 again, 1 new, 1 gone (1 of them older than all others)"));
        assertTrue(line, line.contains("sleep: 0 again, 0 new, 1 gone (0 of them older than all others)"));
    }

    @Test
    public void connectionGetsSlow() {
        checks.onConnectionUpdated(FAST, 0);
        transfer(file(0, 0));
        assertTrue(getLines(XiaomiBandChecks.CONNECTION).isEmpty());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20));
        checks.onConnectionUpdated(SLOW, 5);
        final String line = getLastLine(XiaomiBandChecks.CONNECTION);
        assertTrue(line, line.endsWith("slow again 20 s after the transfer, every 48.75 ms, can skip 5"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(11));
        assertEquals(1, getLines(XiaomiBandChecks.CONNECTION).size());
    }

    @Test
    public void connectionStaysFast() {
        checks.onConnectionUpdated(FAST, 0);
        transfer(file(0, 0));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(11));
        final String line = getLastLine(XiaomiBandChecks.CONNECTION);
        assertTrue(line, line.contains("still fast 600 s after the transfer"));
        checks.onDisconnect();
        assertEquals(1, getLines(XiaomiBandChecks.CONNECTION).size());
    }

    @Test
    public void intervalsDuringTheTransfer() {
        checks.onConnectionUpdated(SLOW, 5);
        checks.onFilesOffered(false, List.of());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500));
        checks.onConnectionUpdated(FAST, 0);
        checks.onTransferFinished(new TransferStats(), 1, 0, 0);
        final String line = getLastLine(XiaomiBandChecks.SPEED);
        assertTrue(line, line.endsWith("Intervals: 48.75 ms after 0.0 s, 18.75 ms after 1.5 s"));
    }

    @Test
    public void signalDuringTheTransfer() {
        checks.onSignalStrength(-90);
        checks.onFilesOffered(false, List.of());
        checks.onSignalStrength(-50);
        checks.onSignalStrength(-60);
        checks.onSignalStrength(127);
        checks.onTransferFinished(new TransferStats(), 1, 0, 0);
        // Neither the one from before the transfer nor the missing one
        assertTrue(getLastLine(XiaomiBandChecks.SPEED).contains("Signal: -55 dBm (-60 to -50, 2 values). Intervals: "));

        checks.onFilesOffered(false, List.of());
        checks.onTransferFinished(new TransferStats(), 1, 0, 0);
        assertTrue(getLastLine(XiaomiBandChecks.SPEED).contains("Signal: unknown. "));
    }

    @Test
    public void connectionIsNotReported() {
        transfer(file(0, 0));
        assertTrue(getLastLine(XiaomiBandChecks.CONNECTION).contains("does not report"));
    }

    private static Alarms alarms(final int... ids) {
        final Alarms.Builder alarms = Alarms.newBuilder();
        for (final int id : ids) {
            alarms.addAlarm(AlarmInfo.newBuilder().setId(id));
        }
        return alarms.build();
    }

    @Test
    public void changedAlarms() {
        // Nothing to compare with
        assertFalse(checks.onScheduleChanged());
        checks.onAlarms(alarms(1, 2));
        assertTrue(getLines(XiaomiBandChecks.ALARMS).isEmpty());

        assertTrue(checks.onScheduleChanged());
        checks.onAlarms(alarms(1, 2));
        assertTrue(getLastLine(XiaomiBandChecks.ALARMS).endsWith("alarms are the same"));

        // Not too often
        assertFalse(checks.onScheduleChanged());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        assertTrue(checks.onScheduleChanged());
        checks.onAlarms(alarms(1, 3));
        final String line = getLastLine(XiaomiBandChecks.ALARMS);
        assertTrue(line, line.matches(".*17/7, \\[.*2.*] is now \\[.*3.*]"));
    }

    @Test
    public void sameNightIsReplaced() {
        XiaomiBandChecks.onSleepFile(device, 1_798_200_000, 1_798_203_600, true, true, 1, 2, 3, 4);
        XiaomiBandChecks.onSleepFile(device, 1_798_200_000, 1_798_207_200, true, true, 5, 6, 7, 8);
        assertEquals(1, getLines(XiaomiBandChecks.SLEEP).size());
        final String line = getLastLine(XiaomiBandChecks.SLEEP);
        assertTrue(line, line.endsWith("120 minutes: 5 heartbeats, breathing rate for 6 minutes, HRV for 7, movement for 8, finished"));
    }

    @Test
    public void onlyTheLastOnesAreKept() {
        for (int i = 0; i < 10; i++) {
            XiaomiBandChecks.onSleepFile(device, 1_798_200_000 + i * 86_400, 1_798_203_600 + i * 86_400, true, true, i, 0, 0, 0);
        }
        assertEquals(6, getLines(XiaomiBandChecks.SLEEP).size());
        assertTrue(getLastLine(XiaomiBandChecks.SLEEP).contains(": 9 heartbeats"));
    }

    @Test
    public void battery() {
        checks.onBattery(80, 0);
        checks.onBattery(79, 0);
        assertEquals(1, getLines(XiaomiBandChecks.BATTERY).size());
        assertTrue(getLastLine(XiaomiBandChecks.BATTERY).contains(": 80% to 79% in 0.0 hours. Breathing score off"));

        // Charged. The lines can have the same second, so only the content counts.
        checks.onBattery(100, 0);
        assertTrue(getLastLine(XiaomiBandChecks.BATTERY).contains(": 100% to 100% in"));

        // Another setting can't be compared
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit()
                .putBoolean(DeviceSettingsPreferenceConst.PREF_HEARTRATE_SLEEP_BREATHING_QUALITY_MONITORING, true).commit();
        checks.onBattery(99, 0);
        assertTrue(getLastLine(XiaomiBandChecks.BATTERY).contains(": 99% to 99% in 0.0 hours. Breathing score on"));

        // Charged for a short time, so the level is not higher
        checks.onBattery(98, System.currentTimeMillis() + 1000);
        assertTrue(getLastLine(XiaomiBandChecks.BATTERY).contains(": 98% to 98% in"));
        checks.onBattery(0, 0);
        assertTrue(getLastLine(XiaomiBandChecks.BATTERY).contains(": 98% to 98% in"));
    }

    @Test
    public void lostConnections() {
        // Failed before it was there
        checks.onConnectionLost(133);
        assertTrue(getLines(XiaomiBandChecks.LOST).isEmpty());

        for (int i = 0; i < 2; i++) {
            checks.onConnected();
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(30));
            checks.onConnectionLost(8);
            // Android calls both
            checks.onDisconnect();
        }
        checks.onConnected();
        checks.onDisconnect();
        assertEquals(1, getLines(XiaomiBandChecks.LOST).size());
        final String line = getLastLine(XiaomiBandChecks.LOST);
        assertTrue(line, line.contains("connected for 1.0 hours, ended 1x by the app, 2x 8 timeout."));
    }

    @Test
    public void firstCommands() {
        checks.onLogin();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        checks.onFirstAnswer();
        // It answers more often
        checks.onFirstAnswer();
        assertEquals(1, getLines(XiaomiBandChecks.FIRST_COMMANDS).size());
        assertTrue(getLastLine(XiaomiBandChecks.FIRST_COMMANDS).endsWith(
                "answered 100 ms after the login, not repeated. Ignored in 0 of 1 connections"));

        checks.onLogin();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        checks.onFirstCommandsIgnored();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200));
        checks.onFirstAnswer();
        assertTrue(getLastLine(XiaomiBandChecks.FIRST_COMMANDS).endsWith(
                "answered 700 ms after the login, repeated after 500 ms. Ignored in 1 of 2 connections"));

        checks.onLogin();
        checks.onDisconnect();
        assertTrue(getLastLine(XiaomiBandChecks.FIRST_COMMANDS).endsWith("never answered, not repeated. Ignored in 1 of 3 connections"));
        checks.onDisconnect();
        assertEquals(3, getLines(XiaomiBandChecks.FIRST_COMMANDS).size());
    }
}
