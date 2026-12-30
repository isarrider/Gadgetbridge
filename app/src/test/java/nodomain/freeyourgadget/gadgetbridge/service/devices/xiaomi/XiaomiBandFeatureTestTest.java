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
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Day;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Night;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Outcome;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Part;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.TestAlarm;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services.XiaomiScheduleService;

/** Runs the tests with a simulated band and a simulated user, at 2000 times the speed. */
public class XiaomiBandFeatureTestTest {
    private static final String ADDRESS = "00:11:22:33:44:55";
    private static final String OTHER_ADDRESS = "00:11:22:33:44:66";

    /** Does everything right, unless a test changes that. */
    private static class Simulation implements XiaomiBandFeatureTest.Ui, XiaomiBandFeatureTest.Band {
        final List<String> questions = new ArrayList<>();
        final List<Integer> steps = new ArrayList<>();
        List<TestAlarm> alarms = new ArrayList<>();
        List<TestAlarm> left = List.of();
        Night night = new Night(System.currentTimeMillis() - 9 * 3_600_000L, System.currentTimeMillis() - 3_600_000L, 400, 30, true);
        boolean connected = true;
        /** How often the app is still busy with a transfer when it is asked */
        int busy = 0;
        boolean bandTakesAlarms = true;
        boolean rings = true;
        /** As if there never was an alarm: the band uses the first free slot. */
        boolean choosesSlot = false;
        boolean canDelete = true;
        /** In which form the band turns off an alarm, or null for all of them */
        Integer offForm = null;
        int usedOffForm = 0;
        /** How many requests for the alarms the band answers before the connection ends */
        int answers = 1000;
        String stopAt = null;
        Integer stepsOnBand = 5000;
        Integer activeOnBand = 21;
        XiaomiBandFeatureTest test;

        Simulation() {
            for (int i = 0; i < 10; i++) {
                alarms.add(new TestAlarm(i, 6, 30, i == 0, i > 1, i == 0 ? 31 : 0, false));
            }
        }

        Outcome run(final Part part) {
            test = new XiaomiBandFeatureTest(this, this, part, 2000);
            test.run();
            assertFalse(XiaomiBandFeatureTest.isRunning());
            return test.getOutcome();
        }

        /** The two of the user must never change, and nothing of the test may stay. */
        void assertOwnAlarms() {
            assertEquals(10, alarms.size());
            assertTrue(alarms.get(0).enabled && alarms.get(0).hour == 6 && alarms.get(0).repetition == 31);
            assertTrue(!alarms.get(1).enabled && !alarms.get(1).unused && alarms.get(1).hour == 6);
            for (final TestAlarm alarm : alarms.subList(2, 10)) {
                assertTrue(alarm.unused);
            }
        }

        @Override
        public void status(final String text) {
        }

        @Override
        public void step(final int index) {
            steps.add(index);
        }

        @Override
        public int ask(final String title, final String message, final String... buttons) throws InterruptedException {
            questions.add(title);
            if (stopAt != null && title.contains(stopAt)) {
                throw new InterruptedException();
            }
            if (title.contains("ring")) {
                return rings ? 0 : 1;
            }
            return 1;
        }

        @Override
        public Integer askNumber(final String title, final String message) {
            questions.add(title);
            return title.contains("steps") ? stepsOnBand : activeOnBand;
        }

        @NonNull
        @Override
        public String getAddress() {
            return ADDRESS;
        }

        @Override
        public void connect() {
        }

        @Override
        public void sync() {
            XiaomiBandFeatureTest.onCommandReceived(ADDRESS, 8, 1);
        }

        @Override
        public boolean isConnected() {
            return connected;
        }

        @Override
        public boolean isBusy() {
            return busy > 0 && busy-- > 0;
        }

        @NonNull
        @Override
        public List<TestAlarm> getAlarms() {
            return new ArrayList<>(alarms);
        }

        @Override
        public void setAlarms(final List<TestAlarm> wanted) {
            // The app ignores it during a transfer
            if (bandTakesAlarms && answers > 0 && busy == 0) {
                for (final TestAlarm alarm : wanted) {
                    int position = alarm.position;
                    if (choosesSlot && !alarm.unused && alarms.get(position).unused) {
                        position = 0;
                        while (!alarms.get(position).unused) {
                            position++;
                        }
                    }
                    if (!alarm.enabled && !alarm.unused && offForm != null && offForm != usedOffForm) {
                        continue;
                    }
                    if (canDelete || !alarm.unused) {
                        alarms.set(position, new TestAlarm(position, alarm.hour, alarm.minute, alarm.enabled, alarm.unused, alarm.repetition, false));
                    }
                }
            }
        }

        @Override
        public void requestAlarms() {
            XiaomiBandFeatureTest.onCommandReceived(OTHER_ADDRESS, 17, 0);
            if (answers-- > 0) {
                XiaomiBandFeatureTest.onCommandReceived(ADDRESS, 17, 0);
            }
        }

        @Override
        public Night getLastNight() {
            return night;
        }

        @NonNull
        @Override
        public Day getToday() {
            return new Day(20, 4990);
        }

        @Override
        public int getAlarmOffForm() {
            return usedOffForm;
        }

        @Override
        public void setAlarmOffForm(final int form) {
            usedOffForm = form;
        }

        @NonNull
        @Override
        public List<TestAlarm> getLeftAlarms() {
            return left;
        }

        @Override
        public void setLeftAlarms(final List<TestAlarm> alarms) {
            left = alarms;
        }
    }

    @Test
    public void alarmsNeedOnlyOneAnswer() {
        final Simulation simulation = new Simulation();
        assertEquals(Outcome.WORKED, simulation.run(Part.ALARMS));
        assertEquals(1, simulation.questions.size());
        assertEquals(List.of(0, 1, 2, 3), simulation.steps);
        assertEquals(4, Part.ALARMS.steps.size());
        assertTrue(simulation.left.isEmpty());
        simulation.assertOwnAlarms();
    }

    @Test
    public void alarmDoesNotRing() {
        final Simulation simulation = new Simulation();
        simulation.rings = false;
        assertEquals(Outcome.PROBLEM, simulation.run(Part.ALARMS));
        assertEquals("The band did not ring", simulation.test.getProblem());
        simulation.assertOwnAlarms();
    }

    @Test
    public void stoppingDeletesTheAlarms() {
        final Simulation simulation = new Simulation();
        simulation.stopAt = "ring";
        assertEquals(Outcome.ENDED, simulation.run(Part.ALARMS));
        simulation.assertOwnAlarms();
        // It is not known if the band got it
        assertFalse(simulation.left.isEmpty());
    }

    @Test
    public void alarmsNeedFreeSlots() {
        final Simulation simulation = new Simulation();
        for (int i = 2; i < 10; i++) {
            simulation.alarms.set(i, simulation.alarms.get(0));
        }
        assertEquals(Outcome.ENDED, simulation.run(Part.ALARMS));
        assertEquals(Outcome.ENDED, simulation.run(Part.ALARMS));
        assertTrue(simulation.questions.isEmpty());
    }

    @Test
    public void alarmSlot() {
        final Simulation simulation = new Simulation();
        assertEquals(Outcome.WORKED, simulation.run(Part.ALARM_SLOT));
        assertTrue(simulation.questions.isEmpty());
        assertTrue(simulation.left.isEmpty());
        simulation.assertOwnAlarms();
    }

    @Test
    public void bandDoesNotTakeAlarms() {
        final Simulation simulation = new Simulation();
        simulation.bandTakesAlarms = false;
        assertEquals(Outcome.PROBLEM, simulation.run(Part.ALARM_SLOT));
        assertTrue(simulation.test.getProblem(), simulation.test.getProblem().contains("The band did not take a new alarm"));
    }

    @Test
    public void alarmIsDeletedAfterTheNextConnection() {
        for (int answers = 0; answers < 4; answers++) {
            final Simulation simulation = new Simulation();
            simulation.answers = answers;
            assertEquals(Outcome.ENDED, simulation.run(Part.ALARM_SLOT));
            assertFalse(simulation.left.isEmpty());

            simulation.answers = 1000;
            assertEquals(Outcome.WORKED, simulation.run(Part.ALARM_SLOT));
            assertTrue(simulation.left.isEmpty());
            simulation.assertOwnAlarms();
        }
    }

    /** The connection can end after each answer, and the next test has to clean up. */
    @Test
    public void bandWithoutAnyAlarm() {
        for (final Part part : new Part[]{Part.ALARMS, Part.ALARM_SLOT}) {
            for (int answers = 0; answers < 9; answers++) {
                final Simulation simulation = new Simulation();
                simulation.alarms.replaceAll(alarm -> new TestAlarm(alarm.position, 6, 30, false, alarm.position != 1, 0, false));
                simulation.choosesSlot = true;
                simulation.answers = answers;
                simulation.run(part);
                simulation.answers = 1000;
                assertEquals(Outcome.WORKED, simulation.run(part));
                assertTrue(simulation.left.isEmpty());
                for (final TestAlarm alarm : simulation.alarms) {
                    assertEquals(alarm.position != 1, alarm.unused);
                }
            }
        }
    }

    @Test
    public void alarmIsAtLeastTurnedOff() {
        final Simulation simulation = new Simulation();
        simulation.canDelete = false;
        assertEquals(Outcome.PROBLEM, simulation.run(Part.ALARM_SLOT));
        assertFalse(simulation.alarms.get(2).enabled);
    }

    /** On 30 December, the app ignored the change during a transfer, so the test could not delete the alarm of the last one. */
    @Test
    public void waitsForTheTransfer() {
        final Simulation simulation = new Simulation();
        simulation.alarms.set(4, new TestAlarm(4, 23, 5, true, false, 0, false));
        simulation.left = List.of(simulation.alarms.get(4));
        simulation.busy = 5;
        assertEquals(Outcome.WORKED, simulation.run(Part.ALARM_SLOT));
        assertTrue(simulation.left.isEmpty());
        simulation.assertOwnAlarms();
    }

    @Test
    public void bluetoothIsTurnedOff() {
        final Simulation simulation = new Simulation();
        simulation.connected = false;
        assertEquals(Outcome.ENDED, simulation.run(Part.ALARM_SLOT));
        assertTrue(simulation.test.getEndReason(), simulation.test.getEndReason().contains("connection ended"));
    }

    /** The band confirmed the usual message, but the alarm stayed on. */
    @Test
    public void findsHowToTurnOffAnAlarm() {
        for (int form = 0; form < XiaomiScheduleService.OFF_FORMS; form++) {
            final Simulation simulation = new Simulation();
            simulation.offForm = form;
            assertEquals(Outcome.WORKED, simulation.run(Part.ALARM_SLOT));
            assertEquals(form, simulation.usedOffForm);
            simulation.assertOwnAlarms();
        }
    }

    @Test
    public void noWayToTurnOffAnAlarm() {
        final Simulation simulation = new Simulation();
        simulation.offForm = 99;
        assertEquals(Outcome.PROBLEM, simulation.run(Part.ALARM_SLOT));
        assertEquals("The app can't turn off an alarm. The app can't turn off a weekly alarm", simulation.test.getProblem());
        assertEquals(0, simulation.usedOffForm);
        simulation.assertOwnAlarms();
    }

    @Test
    public void noAlarmsInTheApp() {
        final Simulation simulation = new Simulation();
        simulation.alarms.clear();
        assertEquals(Outcome.ENDED, simulation.run(Part.ALARMS));
        assertEquals("The app has no alarms for this band", simulation.test.getEndReason());
    }

    @Test
    public void newAlarmOfTheUserIsNotDeleted() {
        final Simulation simulation = new Simulation();
        simulation.left = List.of(new TestAlarm(5, 12, 0, true, false, 0, false));
        simulation.alarms.set(5, new TestAlarm(5, 7, 15, true, false, 0, false));
        assertEquals(Outcome.WORKED, simulation.run(Part.ALARM_SLOT));
        assertTrue(simulation.alarms.get(5).enabled);
        assertEquals(7, simulation.alarms.get(5).hour);
    }

    @Test
    public void numbers() {
        final Simulation simulation = new Simulation();
        assertEquals(Outcome.WORKED, simulation.run(Part.DAY));

        simulation.stepsOnBand = null;
        assertEquals(Outcome.WORKED, simulation.run(Part.DAY));
        simulation.activeOnBand = null;
        assertEquals(Outcome.ENDED, simulation.run(Part.DAY));

        simulation.stepsOnBand = 6000;
        simulation.activeOnBand = 30;
        assertEquals(Outcome.PROBLEM, simulation.run(Part.DAY));
        // Without the numbers of the user, since it is logged
        assertEquals("The band shows more steps than the app. The band shows 10 more active minutes than the app", simulation.test.getProblem());
    }

    @Test
    public void noConnection() {
        final Simulation simulation = new Simulation();
        simulation.connected = false;
        assertEquals(Outcome.ENDED, simulation.run(Part.ALARMS));
        simulation.assertOwnAlarms();
    }
}
