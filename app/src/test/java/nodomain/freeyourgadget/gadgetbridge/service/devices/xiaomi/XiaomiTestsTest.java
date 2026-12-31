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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;

import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.SettingsActivity;
import nodomain.freeyourgadget.gadgetbridge.activities.xiaomi.XiaomiTestRunActivity;
import nodomain.freeyourgadget.gadgetbridge.activities.xiaomi.XiaomiTestsFragment;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Outcome;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.TestAlarm;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTestRules.WorkoutFile;
import nodomain.freeyourgadget.gadgetbridge.util.TransferStats;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTests.Result;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTests.State;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.SignalHistory;

public class XiaomiTestsTest extends TestBase {
    private GBDevice band;
    private GBDevice other;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        band = new GBDevice("00:11:22:33:44:81", "Band 1", null, null, DeviceType.MIBAND9ACTIVE);
        other = new GBDevice("00:11:22:33:44:82", "Band 2", null, null, DeviceType.MIBAND9ACTIVE);
    }

    private State state(final XiaomiTests.Test test) {
        return XiaomiTests.get(band, test).state();
    }

    private String text(final XiaomiTests.Test test) {
        return XiaomiTests.get(band, test).getText();
    }

    /** As if the last result was from the day before. */
    private void makeOlder(final XiaomiTests.Test test) throws Exception {
        final SharedPreferences prefs = GBApplication.getDeviceSpecificSharedPrefs(band.getAddress());
        final JSONObject json = new JSONObject(prefs.getString("xiaomi_tests", "{}"));
        final JSONObject result = json.getJSONObject(test.name());
        result.put("time", result.getLong("time") - 24 * 3_600_000L);
        prefs.edit().putString("xiaomi_tests", json.toString()).commit();
    }

    @Test
    public void finishedAfterThreeDays() throws Exception {
        final XiaomiTests.Test test = XiaomiTests.Test.SPEED;
        assertEquals("Waits for the next refresh", text(test));
        for (int day = 1; day <= 3; day++) {
            XiaomiTests.worked(band, test, "fine");
            XiaomiTests.worked(band, test, "fine");
            assertEquals(day, XiaomiTests.get(band, test).days());
            assertEquals(day == 3, XiaomiTests.get(band, test).isFinished());
            makeOlder(test);
        }

        // It is still watched
        XiaomiTests.problem(band, test, "broken");
        assertFalse(XiaomiTests.get(band, test).isFinished());
        assertEquals("broken", text(test));
        XiaomiTests.worked(band, test, "fine");
        assertEquals(1, XiaomiTests.get(band, test).days());
    }

    @Test
    public void openDoesNotReplaceResults() {
        XiaomiTests.open(band, XiaomiTests.Test.BATTERY, "waiting");
        assertEquals("waiting", text(XiaomiTests.Test.BATTERY));
        XiaomiTests.worked(band, XiaomiTests.Test.BATTERY, "8% a day");
        XiaomiTests.open(band, XiaomiTests.Test.BATTERY, "waiting");
        assertEquals("8% a day", text(XiaomiTests.Test.BATTERY));
    }

    @Test
    public void oneBandIsEnoughForTheUser() {
        final List<GBDevice> bands = List.of(band, other);
        XiaomiTests.worked(other, XiaomiTests.Test.ALARM_RINGS, "yes");
        XiaomiTests.worked(other, XiaomiTests.Test.SPEED, "fast");
        assertTrue(XiaomiTests.get(band, bands, XiaomiTests.Test.ALARM_RINGS).isFinished());
        assertEquals(State.OPEN, XiaomiTests.get(band, bands, XiaomiTests.Test.SPEED).state());

        XiaomiTests.problem(band, XiaomiTests.Test.ALARM_RINGS, "no");
        assertEquals(State.PROBLEM, XiaomiTests.get(band, bands, XiaomiTests.Test.ALARM_RINGS).state());

        XiaomiTests.reset(band, bands, XiaomiTests.Test.ALARM_RINGS);
        assertEquals(State.OPEN, XiaomiTests.get(band, bands, XiaomiTests.Test.ALARM_RINGS).state());
        assertEquals(State.OPEN, XiaomiTests.get(other, bands, XiaomiTests.Test.ALARM_RINGS).state());
    }

    @Test
    public void otherDevicesHaveNoTests() {
        final GBDevice device = createDummyGDevice("AA:BB:CC:DD:EE:09");
        XiaomiTests.worked(device, XiaomiTests.Test.SPEED, "fine");
        assertEquals(State.OPEN, XiaomiTests.get(device, XiaomiTests.Test.SPEED).state());
    }

    @Test
    public void afterConnecting() {
        XiaomiTestRules.onFirstAnswer(band, 558);
        assertEquals("After 0.6 seconds", text(XiaomiTests.Test.CONNECTING));
        // The connection ended before there could be an answer
        XiaomiTestRules.onFirstAnswerMissing(band, 300);
        assertEquals(State.WORKED, state(XiaomiTests.Test.CONNECTING));
        XiaomiTestRules.onFirstAnswer(band, 2992);
        assertEquals("Only after 3.0 seconds", text(XiaomiTests.Test.CONNECTING));

        XiaomiTestRules.onConnections(band, 9, 0, 400);
        assertEquals("None in 9 connections", text(XiaomiTests.Test.LOST));
        XiaomiTestRules.onConnections(band, 20, 8, 3600);
        assertEquals(State.PROBLEM, state(XiaomiTests.Test.LOST));
        XiaomiTestRules.onConnections(band, 20, 8, 100 * 3600);
        assertEquals("8 in 20 connections", text(XiaomiTests.Test.LOST));
    }

    @Test
    public void workouts() {
        final long now = System.currentTimeMillis();
        XiaomiTestRules.checkWorkouts(band, List.of(new WorkoutFile(now, 14, 1, 100, true), new WorkoutFile(now, 14, 0, 300, true)));
        assertEquals("Last one: jump rope", text(XiaomiTests.Test.WORKOUTS));
        assertEquals(State.OPEN, state(XiaomiTests.Test.NEW_SPORT));

        XiaomiTestRules.checkWorkouts(band, List.of(
                new WorkoutFile(now, 0x16, 1, 100, true), new WorkoutFile(now, 0x16, 0, 300, true), new WorkoutFile(now, 0x16, 2, 13, false)
        ));
        assertEquals("Could read walking", text(XiaomiTests.Test.NEW_SPORT));

        XiaomiTestRules.checkWorkouts(band, List.of(new WorkoutFile(now, 99, 1, 100, true), new WorkoutFile(now, 99, 0, 300, false)));
        assertEquals("sport 99: could not read the values over time", text(XiaomiTests.Test.NEW_SPORT));
        assertEquals(State.PROBLEM, state(XiaomiTests.Test.WORKOUTS));
    }

    /** On 31 December, the band sent a workout right after it ended, and the next refresh forgot it. */
    @Test
    public void workoutBeforeTheTransfer() {
        final XiaomiBandChecks checks = new XiaomiBandChecks(() -> band);
        final java.util.Date start = new java.util.Date();
        checks.onFileParsed(new XiaomiActivityFileId(start, 4, 1, 8, 1, 5), new byte[79], true);
        checks.onFileParsed(new XiaomiActivityFileId(start, 4, 1, 8, 0, 3), new byte[104], true);
        checks.onFilesOffered(false, List.of());
        checks.onTransferFinished(new TransferStats(), 1, 0, 0);
        assertEquals(XiaomiTests.State.WORKED, XiaomiTests.get(band, XiaomiTests.Test.WORKOUTS).state());
        assertEquals("Last one: freestyle", XiaomiTests.get(band, XiaomiTests.Test.WORKOUTS).detail());
    }

    @Test
    public void nearAndFar() {
        final SignalHistory.Entry near = new SignalHistory.Entry(1000, -58, -58, -58, 126);
        final SignalHistory.Entry far = new SignalHistory.Entry(2000, -82, -90, -80, 40);
        XiaomiTestRules.checkSignal(band, List.of(near));
        assertEquals("-58 dBm, good", text(XiaomiTests.Test.SIGNAL));
        assertEquals("The weakest was -58 dBm, it needs -75 dBm or less", text(XiaomiTests.Test.FAR_ROOM));
        // Both were next to the phone
        XiaomiTestRules.checkSignal(band, List.of(near, new SignalHistory.Entry(1500, -22, -24, -21, 101)));
        assertEquals(State.OPEN, state(XiaomiTests.Test.FAR_ROOM));
        XiaomiTestRules.checkSignal(band, List.of(near, far));
        assertEquals("Near -58 dBm and 126 kbit/s, far -82 dBm and 40 kbit/s", text(XiaomiTests.Test.FAR_ROOM));

        // The same data must not count again
        XiaomiTests.reset(band, List.of(band), XiaomiTests.Test.FAR_ROOM);
        XiaomiTestRules.checkSignal(band, List.of(near, far));
        assertEquals(State.OPEN, state(XiaomiTests.Test.FAR_ROOM));
    }

    @Test
    public void storedData() {
        XiaomiTestRules.onData(band, 0, 0.0, List.of());
        assertEquals("None in 7 days", text(XiaomiTests.Test.MISSING));
        assertEquals("Same as the total of the band", text(XiaomiTests.Test.STEPS));
        assertEquals(State.OPEN, state(XiaomiTests.Test.WALKS));

        XiaomiTestRules.onData(band, 12, 0.05, List.of(new XiaomiDataChecks.Walk(0, 5, 4)));
        assertEquals(State.PROBLEM, state(XiaomiTests.Test.MISSING));
        assertEquals("5.0% different from the band", text(XiaomiTests.Test.STEPS));
        assertEquals("1 of 1 walk", text(XiaomiTests.Test.WALKS));
    }

    @Test
    public void alarmSlotOncePerVersion() {
        final String version = XiaomiAlarmSlotTest.getVersion(band);
        XiaomiAlarmSlotTest.onFinished(band, Outcome.ENDED, "", "All in use", version);
        assertEquals(State.OPEN, state(XiaomiTests.Test.ALARM_SLOT));
        XiaomiAlarmSlotTest.onFinished(band, Outcome.WORKED, "", "", version);
        assertTrue(XiaomiTests.get(band, XiaomiTests.Test.ALARM_SLOT).isFinished());

        XiaomiAlarmSlotTest.setLeftAlarms(band, List.of(new TestAlarm(9, 12, 30, true, false, 0, false)));
        final List<TestAlarm> left = XiaomiAlarmSlotTest.getLeftAlarms(band);
        assertEquals(1, left.size());
        assertEquals(9, left.get(0).position);
        assertEquals(30, left.get(0).minute);
        XiaomiAlarmSlotTest.setLeftAlarms(band, List.of());
        assertTrue(XiaomiAlarmSlotTest.getLeftAlarms(band).isEmpty());
    }

    @Test
    public void everyTestIsInTheLog() {
        XiaomiTests.worked(band, XiaomiTests.Test.SPEED, "fine");
        final List<String> lines = XiaomiTests.describe(band);
        assertEquals(XiaomiTests.Test.values().length, lines.size());
        assertTrue(lines.toString(), lines.contains("SPEED: WORKED, fine, on 1 days"));
    }

    @Test
    public void tabOpens() {
        XiaomiTests.worked(band, XiaomiTests.Test.ALARM_RINGS, "yes");
        XiaomiTests.problem(band, XiaomiTests.Test.MISSING, "12 in 7 days");
        final AppCompatActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        final XiaomiTestsFragment fragment =
                new XiaomiTestsFragment();
        activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
        assertNotNull(fragment.requireView().findViewById(R.id.tests_title));
        fragment.show(List.of(band, other), band);
        assertEquals("4 tests left for you", ((TextView) fragment.requireView().findViewById(R.id.tests_title)).getText().toString());
        assertEquals(View.VISIBLE, fragment.requireView().findViewById(R.id.tests_problems).getVisibility());
        fragment.requireView().findViewById(R.id.tests_finished_header).performClick();
    }

    /** It can't connect in this test, so it is stopped. */
    @Test
    public void runScreen() throws Exception {
        assertTrue(XiaomiTestRunner.start(getContext(), band, XiaomiTests.Test.ALARM_RINGS));
        assertFalse(XiaomiTestRunner.start(getContext(), band, XiaomiTests.Test.NUMBERS));
        final var controller = Robolectric.buildActivity(XiaomiTestRunActivity.class, new Intent()).setup();
        final XiaomiTestRunner runner = XiaomiTestRunner.getCurrent();
        assertNotNull(runner);
        runner.stop();
        for (int i = 0; i < 100 && runner.getOutcome() == null; i++) {
            Thread.sleep(50);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals(Outcome.ENDED, runner.getOutcome());
        assertEquals(View.VISIBLE, controller.get().findViewById(R.id.test_close).getVisibility());
        controller.pause().stop().destroy();
        final Result result = XiaomiTests.get(band, XiaomiTests.Test.ALARM_RINGS);
        assertEquals(State.OPEN, result.state());
    }
}
