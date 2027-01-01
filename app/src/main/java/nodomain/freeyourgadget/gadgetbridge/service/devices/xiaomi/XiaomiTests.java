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

import android.content.Intent;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;

/**
 * FOR THIS FORK ONLY: the list of tests in the tab "Tests", and what is known about each of them. The results are kept in
 * the preferences of each band.
 * <p>
 * The details are also written to the log, so they must not have names, addresses or health values.
 */
public final class XiaomiTests {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiTests.class);

    /** Sent when a result has changed. */
    public static final String ACTION_CHANGED = "nodomain.freeyourgadget.gadgetbridge.xiaomi.tests_changed";

    private static final String PREF_RESULTS = "xiaomi_tests";
    /** One good day can be luck, so what runs by itself has to work on some days before it counts as finished. */
    private static final int DAYS_BY_ITSELF = 3;

    public enum Group {
        /** The user does something, and the app finds out by itself that it was done. */
        DO,
        /** Only the user can see if it worked. */
        ASK,
        /** Nothing to do for the user. */
        BY_ITSELF
    }

    /** The order is the one on the screen. The names are stored, so with a new name, the old result doesn't count anymore. */
    public enum Test {
        NEW_SPORT(Group.DO, "Record a new sport", "Walk, run or cycle. Others often use a format that is known.", "2 min",
                "Start walking, running or cycling on the band, move for at least 2 minutes and end it on the band. "
                        + "Then refresh. The app checks if it can read the workout."),
        FAR_ROOM(Group.DO, "Refresh from another room", "To compare near and far", "1 min",
                "Refresh once with the band next to the phone, and once from another room. The app compares the signal and the speed."),
        HAND_MEASURED(Group.DO, "Measure your heart rate on the band", "The app looks for it at the next refresh", "1 min",
                "Open the heart rate on the band, and wait for the result. Then refresh. The app checks if the value has arrived."),

        ALARM_RINGS(Group.ASK, "Alarms", "Does the band ring?", "3 min",
                "The app sets an alarm that rings after 1 to 2 minutes, and asks you if it did. It only uses a free alarm."),
        NUMBERS(Group.ASK, "Steps and active minutes", "Type in what the band shows", "1 min",
                "The app asks for two numbers that the band shows for today, and compares them with its own."),

        CONNECTING(Group.BY_ITSELF, "Time and battery after connecting", "Waits for the next connection", null,
                "How long it takes after connecting until the band answers. The app sets the time and asks for the battery at this moment."),
        ALARM_SLOT(Group.BY_ITSELF, "Alarms: set, change and delete", "Waits for the next refresh", null,
                "After a refresh, the app sets an alarm for the next day in a free slot, turns it off, changes it, and deletes it. After each "
                        + "step it asks the band for its alarms. This takes about 15 seconds, and is repeated after an update of the app or the band."),
        SETTINGS(Group.BY_ITSELF, "Settings: heart rate and SpO₂ alerts", "Waits for the next refresh", null,
                "After a refresh, the app changes two alerts on the band for a few seconds, reads them back, and then restores your settings. If the "
                        + "connection ends in between, they are restored after the next one. This is only done once for each band."),
        SPEED(Group.BY_ITSELF, "Transfer speed", "Waits for the next refresh", null, "If all files arrived, and how fast."),
        SIGNAL(Group.BY_ITSELF, "Signal strength", "Waits for the next refresh", null, "How strong the phone receives the band."),
        LOST(Group.BY_ITSELF, "Lost connections", "Waits for the next connection", null,
                "If the connection ends again and again without the app wanting it."),
        MISSING(Group.BY_ITSELF, "Missing minutes", "Waits for the next refresh", null,
                "If there is data for each minute of the last 7 days. The band also has none for the time in which it was off."),
        STEPS(Group.BY_ITSELF, "Steps add up", "Waits for the next refresh", null,
                "If the steps of all minutes of a day are the same as the total of the band."),
        SLEEP_VALUES(Group.BY_ITSELF, "Heart rate and SpO₂ during sleep", "Needs a night with the band", null,
                "If the values of the last night have arrived."),
        EVENT_LOG(Group.BY_ITSELF, "Event log", "Only old events so far", null, "If the band sends new events, not only the old ones again."),
        WALKS(Group.BY_ITSELF, "Brisk walks count as active", "Needs 5 minutes of brisk walking", null,
                "If a walk with at least 100 steps in each of at least 5 minutes counts as active minutes."),
        WORKOUTS(Group.BY_ITSELF, "Workouts can be read", "Waits for the next workout", null, "If the app could read all files of the last workout."),
        BATTERY(Group.BY_ITSELF, "Battery use", "Needs a day without charging", null, "How fast the battery gets empty.");

        public final Group group;
        public final String title;
        /** Shown as long as there is no result. */
        public final String hint;
        /** Or null if the user has nothing to do */
        public final String duration;
        public final String explanation;

        Test(final Group group, final String title, final String hint, final String duration, final String explanation) {
            this.group = group;
            this.title = title;
            this.hint = hint;
            this.duration = duration;
            this.explanation = explanation;
        }

        private int getNeededDays() {
            // The app repeats these two only after an update, so waiting for more days would take forever
            return group == Group.BY_ITSELF && this != ALARM_SLOT && this != SETTINGS ? DAYS_BY_ITSELF : 1;
        }
    }

    public enum State {OPEN, WORKED, PROBLEM}

    /**
     * @param timestampMillis of the latest result, or of the reset if it is open, or 0
     * @param days            on how many days in a row with a result it worked
     */
    public record Result(Test test, State state, String detail, long timestampMillis, int days) {
        /** Whether it doesn't have to be tested anymore. */
        public boolean isFinished() {
            return state == State.WORKED && days >= test.getNeededDays();
        }

        public String getText() {
            return detail.isEmpty() ? test.hint : detail;
        }
    }

    private XiaomiTests() {
    }

    public static boolean isSupported(final GBDevice device) {
        return device.getType() == DeviceType.MIBAND9ACTIVE;
    }

    // Results

    /** @return the result of this band only */
    @NonNull
    public static synchronized Result get(final GBDevice device, final Test test) {
        final JSONObject json = load(device).optJSONObject(test.name());
        if (json == null) {
            return new Result(test, State.OPEN, "", 0, 0);
        }
        return new Result(test, State.valueOf(json.optString("state", State.OPEN.name())), json.optString("detail"),
                json.optLong("time"), json.optInt("days"));
    }

    /**
     * If the user has done something with one band, it isn't needed with the others.
     *
     * @param bands all bands, also the first one
     */
    @NonNull
    public static Result get(final GBDevice device, final List<GBDevice> bands, final Test test) {
        final Result own = get(device, test);
        if (own.state != State.OPEN || test.group == Group.BY_ITSELF) {
            return own;
        }
        for (final GBDevice band : bands) {
            final Result other = get(band, test);
            if (other.state == State.WORKED) {
                return other;
            }
        }
        return own;
    }

    /** @param detail something short for the user, without health values */
    static void worked(final GBDevice device, final Test test, final String detail) {
        store(device, test, State.WORKED, detail);
    }

    static void problem(final GBDevice device, final Test test, final String detail) {
        store(device, test, State.PROBLEM, detail);
    }

    /** There is nothing to say yet. It doesn't replace a real result. */
    static void open(final GBDevice device, final Test test, final String detail) {
        if (get(device, test).state == State.OPEN) {
            store(device, test, State.OPEN, detail);
        }
    }

    private static synchronized void store(final GBDevice device, final Test test, final State state, final String detail) {
        if (!isSupported(device)) {
            return;
        }
        final Result before = get(device, test);
        final long now = System.currentTimeMillis();
        int days = 0;
        if (state == State.WORKED) {
            days = before.state == State.WORKED && getDay(before.timestampMillis).equals(getDay(now)) ? before.days : before.days + 1;
        }
        // An open one keeps the time of its reset
        put(device, test, state, detail, state == State.OPEN ? before.timestampMillis : now, days);
        if (before.state != state) {
            LOG.info("Test {}: {} is now {}: {}", XiaomiBandChecks.getId(device), test, state, detail);
        }
    }

    /** Forgets the result, so that it can be tested again. Older data doesn't count then. */
    public static synchronized void reset(final GBDevice device, final List<GBDevice> bands, final Test test) {
        for (final GBDevice band : test.group == Group.BY_ITSELF ? List.of(device) : bands) {
            put(band, test, State.OPEN, "", System.currentTimeMillis(), 0);
        }
        if (test == Test.ALARM_SLOT) {
            XiaomiAlarmSlotTest.reset(device);
        } else if (test == Test.SETTINGS) {
            XiaomiSettingsTest.reset(device);
        }
    }

    /** Tests the alarms again after the next transfer, also if this version was tested already. */
    public static void repeatAlarms(final GBDevice device) {
        XiaomiAlarmSlotTest.reset(device);
    }

    /** @return since when data counts for a test that is open, or 0 */
    static long getSince(final GBDevice device, final Test test) {
        final Result result = get(device, test);
        return result.state == State.OPEN ? result.timestampMillis : 0;
    }

    private static JSONObject load(final GBDevice device) {
        try {
            return new JSONObject(getPrefs(device).getString(PREF_RESULTS, "{}"));
        } catch (final JSONException e) {
            LOG.error("Failed to read the results of the tests", e);
            return new JSONObject();
        }
    }

    private static void put(final GBDevice device, final Test test, final State state, final String detail, final long time, final int days) {
        try {
            final JSONObject results = load(device);
            results.put(test.name(), new JSONObject()
                    .put("state", state.name()).put("detail", detail).put("time", time).put("days", days));
            getPrefs(device).edit().putString(PREF_RESULTS, results.toString()).apply();
        } catch (final JSONException e) {
            LOG.error("Failed to store the result of a test", e);
        }
        notifyChanged();
    }

    static void notifyChanged() {
        LocalBroadcastManager.getInstance(GBApplication.getContext()).sendBroadcast(new Intent(ACTION_CHANGED));
    }

    private static SharedPreferences getPrefs(final GBDevice device) {
        return GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
    }

    private static String getDay(final long millis) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(millis));
    }

    /** @return one line per test, for the log */
    @NonNull
    @VisibleForTesting
    static List<String> describe(final GBDevice device) {
        final List<String> lines = new ArrayList<>();
        for (final Test test : Test.values()) {
            final Result result = get(device, test);
            lines.add(test + ": " + result.state + (result.isFinished() ? " and finished" : "") + ", " + result.getText()
                    + (result.state == State.WORKED ? ", on " + result.days + " days" : ""));
        }
        return lines;
    }
}
