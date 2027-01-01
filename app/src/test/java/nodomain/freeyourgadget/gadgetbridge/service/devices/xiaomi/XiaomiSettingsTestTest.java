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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.Nullable;

import org.junit.Before;
import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.AdvancedMonitoring;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.HeartRate;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.HeartRateAlarmLow;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.SpO2;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Spo2AlarmLow;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Spo2Mode;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSettingsTest.Outcome;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSettingsTest.Settings;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class XiaomiSettingsTestTest extends TestBase {
    private GBDevice device;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = new GBDevice("00:11:22:33:44:83", "Band", null, null, DeviceType.MIBAND9ACTIVE);
        device.setFirmwareVersion("2.4.152");
    }

    private static Settings settings(final int heartRateLimit, final int spo2Limit) {
        return new Settings(
                HeartRate.newBuilder().setDisabled(false).setInterval(0)
                        .setAlarmHighEnabled(heartRateLimit > 0).setAlarmHighThreshold(heartRateLimit > 0 ? heartRateLimit : 140)
                        .setAdvancedMonitoring(AdvancedMonitoring.newBuilder().setEnabled(true)).setUnknown7(1)
                        .setHeartRateAlarmLow(HeartRateAlarmLow.newBuilder().setAlarmLowEnabled(false).setAlarmLowThreshold(0))
                        .setBreathingScore(1).build(),
                SpO2.newBuilder().setAllDayCapable(1).setMode(Spo2Mode.SPO2_MODE_ALL_DAY).setInterval(0)
                        .setAlarmLow(Spo2AlarmLow.newBuilder().setAlarmLowEnabled(spo2Limit > 0).setAlarmLowThreshold(spo2Limit > 0 ? spo2Limit : 90)).build()
        );
    }

    /** Does everything right, unless a test changes that. */
    private static class Simulation implements XiaomiSettingsTest.Band {
        Settings onBand;
        Settings old = null;
        boolean takesChanges = true;
        boolean takesOld = true;
        boolean changesMore = false;
        /** How many requests the band answers before the connection ends */
        int answers = 100;
        int busy = 0;
        boolean answered = false;
        XiaomiSettingsTest test;

        Simulation(final Settings onBand) {
            this.onBand = onBand;
        }

        Outcome run() {
            test = new XiaomiSettingsTest(this, 1000);
            test.run();
            return test.getOutcome();
        }

        @Override
        public boolean isConnected() {
            return answers > 0;
        }

        @Override
        public boolean isBusy() {
            return busy > 0 && busy-- > 0;
        }

        @Override
        public void request() {
            answered = --answers > 0;
        }

        @Nullable
        @Override
        public Settings getReceived() {
            return answered ? onBand : null;
        }

        @Override
        public void change(final int heartRateLimit, final int spo2Limit) {
            // Must be stored before
            assertEquals(onBand, old);
            assertTrue(heartRateLimit == 150 || heartRateLimit == 140);
            assertTrue(spo2Limit == 80 || spo2Limit == 85);
            assertNotEquals(onBand.getHeartRateLimit(), heartRateLimit);
            assertNotEquals(onBand.getSpo2Limit(), spo2Limit);
            if (takesChanges && busy == 0) {
                onBand = settings(heartRateLimit, spo2Limit);
                if (changesMore) {
                    onBand = new Settings(onBand.heartRate().toBuilder().setBreathingScore(2).build(), onBand.spo2());
                }
            }
        }

        @Override
        public void send(final Settings settings) {
            if (takesOld) {
                onBand = settings;
            }
        }

        @Nullable
        @Override
        public Settings getOld() {
            return old;
        }

        @Override
        public void setOld(@Nullable final Settings settings) {
            old = settings;
        }
    }

    @Test
    public void changesAndRestores() {
        for (final int[] limits : new int[][]{{0, 0}, {150, 80}, {140, 85}, {100, 90}}) {
            final Settings before = settings(limits[0], limits[1]);
            final Simulation simulation = new Simulation(before);
            simulation.busy = 3;
            assertEquals(Outcome.WORKED, simulation.run());
            assertEquals(before, simulation.onBand);
            assertNull(simulation.old);
        }
    }

    @Test
    public void bandIgnoresIt() {
        final Simulation simulation = new Simulation(settings(0, 0));
        simulation.takesChanges = false;
        assertEquals(Outcome.PROBLEM, simulation.run());
        assertEquals("The app can't change the heart rate alert. The app can't change the SpO₂ alert", simulation.test.getProblem());
        assertEquals(settings(0, 0), simulation.onBand);
    }

    @Test
    public void otherSettingsChange() {
        final Simulation simulation = new Simulation(settings(0, 0));
        simulation.changesMore = true;
        assertEquals(Outcome.PROBLEM, simulation.run());
        assertEquals("This also changed other settings", simulation.test.getProblem());
        assertEquals(settings(0, 0), simulation.onBand);
    }

    /** The app sends 0 for an alert that is off, and the band can keep any limit for it. */
    @Test
    public void limitOfAnAlertThatIsOffDoesntMatter() {
        final Settings before = settings(0, 0);
        final HeartRate otherLimits = before.heartRate().toBuilder().setAlarmHighThreshold(150)
                .setHeartRateAlarmLow(HeartRateAlarmLow.newBuilder().setAlarmLowEnabled(false).setAlarmLowThreshold(40)).build();
        assertTrue(before.isSame(new Settings(otherLimits, before.spo2())));
        assertTrue(before.isSameExceptLimits(new Settings(otherLimits, before.spo2())));

        final HeartRate lowAlert = before.heartRate().toBuilder()
                .setHeartRateAlarmLow(HeartRateAlarmLow.newBuilder().setAlarmLowEnabled(true).setAlarmLowThreshold(40)).build();
        assertFalse(before.isSame(new Settings(lowAlert, before.spo2())));
        assertFalse(before.isSame(settings(150, 0)));
        assertFalse(before.isSame(settings(0, 80)));
    }

    @Test
    public void unreadableOldSettingsAreRemoved() {
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit().putString("xiaomi_tests_settings_old", "FF").commit();
        assertNull(XiaomiSettingsTest.loadOld(device));
        assertFalse(XiaomiSettingsTest.hasOld(device));
    }

    /** Whenever the connection ends, the next test brings the old settings back. */
    @Test
    public void connectionEnds() {
        final Settings before = settings(120, 90);
        for (int answers = 1; answers <= 3; answers++) {
            final Simulation simulation = new Simulation(before);
            simulation.answers = answers;
            assertEquals(Outcome.ENDED, simulation.run());
            assertTrue(simulation.test.getEndReason().contains("connection ended"));
            assertEquals(answers > 1, simulation.old != null);

            simulation.answers = 100;
            assertEquals(Outcome.WORKED, simulation.run());
            assertEquals(before, simulation.onBand);
            assertNull(simulation.old);
        }
    }

    /** What the user sets in between is more important. */
    @Test
    public void userChangesItInBetween() {
        final Simulation simulation = new Simulation(settings(110, 80));
        simulation.old = settings(120, 90);
        assertEquals(Outcome.WORKED, simulation.run());
        assertEquals(settings(110, 90), simulation.onBand);
    }

    @Test
    public void oldSettingsDontComeBack() {
        final Simulation simulation = new Simulation(settings(0, 0));
        simulation.takesOld = false;
        assertEquals(Outcome.PROBLEM, simulation.run());
        assertTrue(simulation.test.getProblem().startsWith("The old settings are not back"));
        // Again after the next connection
        assertEquals(settings(0, 0), simulation.old);
        assertEquals(Outcome.ENDED, simulation.run());
        simulation.takesOld = true;
        assertEquals(Outcome.WORKED, simulation.run());
        assertEquals(settings(0, 0), simulation.onBand);
    }

    @Test
    public void oldSettingsAreStored() {
        assertFalse(XiaomiSettingsTest.hasOld(device));
        XiaomiSettingsTest.storeOld(device, settings(120, 0));
        assertTrue(XiaomiSettingsTest.hasOld(device));
        assertEquals(settings(120, 0), XiaomiSettingsTest.loadOld(device));
        XiaomiSettingsTest.storeOld(device, null);
        assertFalse(XiaomiSettingsTest.hasOld(device));
    }

    @Test
    public void onlyOnceForEachBand() {
        assertTrue(XiaomiSettingsTest.isNeeded(device));
        XiaomiSettingsTest.onFinished(device, Outcome.ENDED, "", "");
        assertTrue(XiaomiSettingsTest.isNeeded(device));
        XiaomiSettingsTest.onFinished(device, Outcome.PROBLEM, "No", "");
        assertFalse(XiaomiSettingsTest.isNeeded(device));
        XiaomiSettingsTest.onFinished(device, Outcome.WORKED, "", "");
        assertFalse(XiaomiSettingsTest.isNeeded(device));
        assertTrue(XiaomiTests.get(device, XiaomiTests.Test.SETTINGS).isFinished());
        XiaomiSettingsTest.reset(device);
        assertTrue(XiaomiSettingsTest.isNeeded(device));
    }
}
