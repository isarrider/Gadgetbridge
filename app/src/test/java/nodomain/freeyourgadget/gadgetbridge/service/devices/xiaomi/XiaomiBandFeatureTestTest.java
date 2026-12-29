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

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Day;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Night;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Part;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.TestAlarm;

/** Runs the guided test with a simulated band and a simulated user, at 2000 times the speed. */
public class XiaomiBandFeatureTestTest {
    private static final String ADDRESS = "00:11:22:33:44:55";
    private static final String OTHER_ADDRESS = "00:11:22:33:44:66";
    private static final long NOW_SECONDS = System.currentTimeMillis() / 1000L;

    /** Does everything right, unless a test changes that. */
    private static class Simulation implements XiaomiBandFeatureTest.Ui, XiaomiBandFeatureTest.Band {
        final List<String> questions = new ArrayList<>();
        boolean connected = true;
        boolean alarmsWork = true;
        boolean firstCommandsAnswered = true;
        boolean newEvents = true;
        boolean sendSleep = false;
        boolean sleepShown = false;
        boolean answersToSync = true;
        boolean otherBand = false;
        boolean bandTakesAlarms = true;
        boolean workoutArrives = true;
        boolean workoutValuesReadable = true;
        int moreWorkouts = 0;
        String stopAt = null;
        int clockOffset = 0;
        int syncs = 0;
        Night night = new Night(System.currentTimeMillis() - 9 * 3_600_000L, System.currentTimeMillis() - 3_600_000L, 400, 30, true);
        List<TestAlarm> alarms = new ArrayList<>();

        Simulation() {
            for (int i = 0; i < 10; i++) {
                alarms.add(new TestAlarm(i, 6, 30, i == 4, i != 4, i == 4 ? 31 : 0, false));
            }
        }

        @Override
        public void status(final String text) {
        }

        @Override
        public int ask(final String title, final String message, final String... buttons) throws InterruptedException {
            questions.add(message);
            if (stopAt != null && message.contains(stopAt)) {
                stopAt = null;
                throw new InterruptedException();
            }
            if (message.contains("before the app sends it")) {
                return sleepShown ? 0 : 1;
            }
            if (message.contains("Does it show the last night, about")) {
                sleepShown = true;
            }
            if (message.contains("another sport")) {
                return moreWorkouts-- > 0 ? 1 : 0;
            }
            if (message.contains("Do you want to keep")) {
                return 1;
            }
            return 0;
        }

        @Override
        public Integer askNumber(final String title, final String message) {
            return switch (title) {
                case "Active minutes" -> 21;
                case "Calories" -> 1200;
                case "Steps" -> 5000;
                default -> 72;
            };
        }

        @NonNull
        @Override
        public String getAddress() {
            return ADDRESS;
        }

        /** Another band that does everything at the same time, and answers to everything. */
        private void actAsOtherBand() {
            if (!otherBand) {
                return;
            }
            // It must always get the right time
            assertEquals(0, XiaomiBandFeatureTest.getClockOffsetMinutes(OTHER_ADDRESS));
            XiaomiBandFeatureTest.onLogin(OTHER_ADDRESS);
            XiaomiBandFeatureTest.onCommandReceived(OTHER_ADDRESS, 8, 1);
            XiaomiBandFeatureTest.onCommandReceived(OTHER_ADDRESS, 8, 8);
            XiaomiBandFeatureTest.onCommandReceived(OTHER_ADDRESS, 2, 1);
            XiaomiBandFeatureTest.onCommandReceived(OTHER_ADDRESS, 17, 0);
            XiaomiBandFeatureTest.onCommandSent(OTHER_ADDRESS, 8, 41);
            XiaomiBandFeatureTest.onWorkoutFile(OTHER_ADDRESS, System.currentTimeMillis(), 1, 1, 5, 100, false);
            XiaomiBandFeatureTest.onEventLog(OTHER_ADDRESS, 10, NOW_SECONDS + 100);
        }

        @Override
        public void connect() {
            connected = true;
            actAsOtherBand();
            clockOffset = XiaomiBandFeatureTest.getClockOffsetMinutes(ADDRESS);
            XiaomiBandFeatureTest.onLogin(ADDRESS);
            if (firstCommandsAnswered) {
                XiaomiBandFeatureTest.onCommandReceived(ADDRESS, 8, 8);
            }
            XiaomiBandFeatureTest.onCommandReceived(ADDRESS, 2, 1);
        }

        @Override
        public void disconnect() {
            connected = false;
        }

        @Override
        public void sync() {
            syncs++;
            actAsOtherBand();
            if (!answersToSync) {
                return;
            }
            XiaomiBandFeatureTest.onCommandReceived(ADDRESS, 8, 1);
            // One from yesterday, which must not count
            XiaomiBandFeatureTest.onWorkoutFile(ADDRESS, System.currentTimeMillis() - 86_400_000L, 8, 1, 5, 100, false);
            if (workoutArrives) {
                final long start = System.currentTimeMillis();
                XiaomiBandFeatureTest.onWorkoutFile(ADDRESS, start, 14, 1, 5, 100, true);
                XiaomiBandFeatureTest.onWorkoutFile(ADDRESS, start, 14, 0, 5, 400, workoutValuesReadable);
                XiaomiBandFeatureTest.onWorkoutFile(ADDRESS, start, 14, 2, 1, 13, false);
            }
            XiaomiBandFeatureTest.onEventLog(ADDRESS, 115, newEvents ? NOW_SECONDS + syncs : 1_700_000_000L);
            if (sendSleep) {
                XiaomiBandFeatureTest.onCommandSent(ADDRESS, 8, 41);
            }
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public boolean isBusy() {
            return false;
        }

        @Override
        public int getAlarmSlots() {
            return alarmsWork ? 10 : 0;
        }

        @NonNull
        @Override
        public List<TestAlarm> getAlarms() {
            return new ArrayList<>(alarms);
        }

        @Override
        public void setAlarms(final List<TestAlarm> alarms) {
            if (bandTakesAlarms) {
                this.alarms = new ArrayList<>(alarms);
            }
        }

        @Override
        public void requestAlarms() {
            XiaomiBandFeatureTest.onCommandReceived(ADDRESS, 17, 0);
        }

        @Override
        public Night getLastNight() {
            return night;
        }

        @NonNull
        @Override
        public Day getToday() {
            return new Day(20, 4990, 300);
        }

        @Override
        public Integer getHandMeasuredHeartRate(final long sinceMillis) {
            return 72;
        }

        @NonNull
        @Override
        public Map<Integer, Integer> getIntensities(final long fromMillis, final long toMillis) {
            return Map.of(20, 1, 60, 5);
        }

        @Override
        public boolean isSleepSentToBand() {
            return sendSleep;
        }

        @Override
        public void setSleepSentToBand(final boolean enabled) {
            sendSleep = enabled;
        }

        String run(final Set<Part> parts) {
            return new XiaomiBandFeatureTest(this, this, parts, 2000).run();
        }

        void assertRestored() {
            assertEquals(10, alarms.size());
            for (final TestAlarm alarm : alarms) {
                assertEquals(alarm.position == 4, alarm.enabled);
                assertEquals(6, alarm.hour);
                assertEquals(alarm.position == 4 ? 31 : 0, alarm.repetition);
            }
            assertEquals(0, clockOffset);
            assertFalse(sendSleep);
        }
    }

    @Test
    public void everythingWorks() {
        final Simulation simulation = new Simulation();
        final String result = simulation.run(EnumSet.allOf(Part.class));
        assertTrue(result, result.startsWith("No problems found"));
        assertFalse(result, result.contains("✗"));
        for (int number = 1; number <= 8; number++) {
            assertTrue(result, result.contains("\n" + number + " ✓"));
        }
        simulation.assertRestored();
        // It must not go on after the test
        assertEquals(0, XiaomiBandFeatureTest.getClockOffsetMinutes(ADDRESS));
    }

    @Test
    public void onlyTheChosenParts() {
        final Simulation simulation = new Simulation();
        final String result = simulation.run(EnumSet.of(Part.HAND_MEASURED));
        assertEquals("No problems found\n5 ✓ Heart rate measured by hand: app 72, band 72", result);
        assertEquals(1, simulation.syncs);
    }

    @Test
    public void findsProblems() {
        final Simulation simulation = new Simulation();
        simulation.alarmsWork = false;
        simulation.firstCommandsAnswered = false;
        simulation.newEvents = false;
        final String result = simulation.run(EnumSet.of(Part.ALARMS, Part.EVENT_LOG, Part.TIME));
        assertTrue(result, result.contains("1 ✗ The app offers 0 alarms instead of 10"));
        assertTrue(result, result.contains("6 ✗ The band sent only the same old events again"));
        assertTrue(result, result.contains("2 ✗ Connect 1: no answer to the first commands"));
        simulation.assertRestored();
    }

    @Test
    public void workouts() {
        final Simulation simulation = new Simulation();
        simulation.moreWorkouts = 1;
        String result = simulation.run(EnumSet.of(Part.WORKOUT));
        assertTrue(result, result.startsWith("No problems found"));
        assertEquals(result, 3, result.split("sport 14: could read summary v5 \\(100 bytes\\), values over time v5 \\(400 bytes\\)", -1).length);
        assertEquals(2, simulation.syncs);

        simulation.workoutValuesReadable = false;
        result = simulation.run(EnumSet.of(Part.WORKOUT));
        assertTrue(result, result.contains("sport 14: could not read the values over time v5 (400 bytes)"));

        simulation.workoutArrives = false;
        result = simulation.run(EnumSet.of(Part.WORKOUT));
        assertTrue(result, result.contains("8 ✗ The workout did not arrive"));
    }

    @Test
    public void alarmsNeedOnlyOneAnswer() {
        final Simulation simulation = new Simulation();
        final String result = simulation.run(EnumSet.of(Part.ALARMS));
        assertTrue(result, result.startsWith("No problems found"));
        assertTrue(result, result.contains("1 ✓ The band has your own alarms again"));
        assertEquals(1, simulation.questions.size());
        simulation.assertRestored();
    }

    @Test
    public void bandDoesNotTakeAlarms() {
        final Simulation simulation = new Simulation();
        simulation.bandTakesAlarms = false;
        final String result = simulation.run(EnumSet.of(Part.ALARMS));
        assertTrue(result, result.contains("1 ✗ The band doesn't have the first and the last alarm"));
        assertTrue(result, result.contains("1 ✗ The app can't turn it on again"));
    }

    @Test
    public void withoutANight() {
        final Simulation simulation = new Simulation();
        simulation.night = null;
        final String result = simulation.run(EnumSet.of(Part.SLEEP_VITALS, Part.SLEEP_ON_BAND));
        assertTrue(result, result.startsWith("No problems found"));
        assertTrue(result, result.contains("3 • "));
        assertTrue(result, result.contains("7 • "));
        simulation.assertRestored();
    }

    @Test
    public void stoppingRestoresTheAlarms() {
        final Simulation simulation = new Simulation();
        simulation.stopAt = "Did the band ring";
        final String result = simulation.run(EnumSet.of(Part.ALARMS, Part.TIME));
        assertTrue(result, result.contains("✗ stopped"));
        simulation.assertRestored();
    }

    @Test
    public void stoppingRestoresTheTime() {
        final Simulation simulation = new Simulation();
        simulation.stopAt = "wrong time on purpose";
        final String result = simulation.run(EnumSet.of(Part.TIME));
        assertTrue(result, result.contains("✗ stopped"));
        assertTrue(result, result.contains("2 ✓ The band has the right time again"));
        simulation.assertRestored();
    }

    @Test
    public void stoppingRestoresTheSleepSetting() {
        final Simulation simulation = new Simulation();
        simulation.stopAt = "has sent your sleep";
        simulation.run(EnumSet.of(Part.SLEEP_ON_BAND));
        simulation.assertRestored();
    }

    @Test
    public void withAnotherBand() {
        final Simulation simulation = new Simulation();
        simulation.otherBand = true;
        final String result = simulation.run(EnumSet.allOf(Part.class));
        assertTrue(result, result.startsWith("No problems found"));
        simulation.assertRestored();
    }

    @Test
    public void anotherBandDoesNotHideProblems() {
        final Simulation simulation = new Simulation();
        simulation.otherBand = true;
        simulation.firstCommandsAnswered = false;
        simulation.newEvents = false;
        final String result = simulation.run(EnumSet.of(Part.EVENT_LOG, Part.TIME));
        assertTrue(result, result.contains("6 ✗ The band sent only the same old events again"));
        assertTrue(result, result.contains("2 ✗ Connect 1: no answer to the first commands"));
        simulation.assertRestored();
    }

    @Test
    public void anotherBandDoesNotAnswerForThisOne() {
        final Simulation simulation = new Simulation();
        simulation.otherBand = true;
        simulation.answersToSync = false;
        final String result = simulation.run(EnumSet.of(Part.HAND_MEASURED));
        assertTrue(result, result.contains("did not answer to the request for its data"));
    }
}
