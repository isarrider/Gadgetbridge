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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import nodomain.freeyourgadget.gadgetbridge.model.Alarm;

/**
 * FOR THIS FORK ONLY, not meant for the official project.
 * <p>
 * A guided test of the changes for the Smart Band 9 Active, on a real band. It is started from the
 * debug screen. It does what it can by itself, and asks the user for the things that only a person can
 * see, such as what the band shows. The numbers of the parts are the ones of the pull requests.
 * <p>
 * This class only has the steps. {@link Ui} talks to the user, {@link Band} to the app and the band, so
 * that a unit test can replace both. The static on...() methods are called by the Xiaomi support classes
 * of all connected devices. They do nothing unless a test is running, and only for the band that is
 * tested, so that other devices can stay connected. Each line of the result is logged with the prefix SELFTEST.
 */
public final class XiaomiBandFeatureTest {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiBandFeatureTest.class);

    /** In the order in which they run. */
    public enum Part {
        SLEEP_VITALS(3, "Heart rate and SpO₂ during sleep", "1 min, needs a night with the band", true),
        DAY(4, "Active minutes and calories", "1 min", true),
        HAND_MEASURED(5, "Heart rate measured by hand", "2 min", true),
        EVENT_LOG(6, "Event log", "1 min", true),
        SLEEP_ON_BAND(7, "Sleep on the band", "2 min, needs a night with the band", true),
        WALK(4, "Brisk walk", "6 min, outside is best", false),
        WORKOUT(8, "Record a workout", "3 min for each sport", true),
        ALARMS(1, "Alarms", "3 min, the band rings once", true),
        TIME(2, "Time right after connecting", "6 min", true);

        public final int number;
        public final String title;
        public final String duration;
        public final boolean selected;

        Part(final int number, final String title, final String duration, final boolean selected) {
            this.number = number;
            this.title = title;
            this.duration = duration;
            this.selected = selected;
        }
    }

    /** Both ask methods block until the user has answered. */
    public interface Ui {
        void status(String text);

        /** @return the index of the button. There are at most three of them. */
        int ask(String title, String message, String... buttons) throws InterruptedException;

        /** @return the number, or null if the user skipped it */
        @Nullable
        Integer askNumber(String title, String message) throws InterruptedException;
    }

    /** All methods are called on the test thread. */
    public interface Band {
        /** Must not change during the test. */
        @NonNull
        String getAddress();

        void connect();

        void disconnect();

        void sync();

        boolean isConnected();

        /** Whether data is being transferred. */
        boolean isBusy();

        int getAlarmSlots();

        @NonNull
        List<TestAlarm> getAlarms();

        /** Stores the alarms in the app, and sends all of them to the band. */
        void setAlarms(List<TestAlarm> alarms);

        /** Asks the band for its alarms. The answer replaces the ones of the app. */
        void requestAlarms();

        /** @return the last night, or null if none ended within the last 24 hours */
        @Nullable
        Night getLastNight();

        @NonNull
        Day getToday();

        /** @return the latest heart rate that was measured by hand since then, or null */
        @Nullable
        Integer getHandMeasuredHeartRate(long sinceMillis);

        /** @return the number of minutes for each intensity from 0 to 100 */
        @NonNull
        Map<Integer, Integer> getIntensities(long fromMillis, long toMillis);

        boolean isSleepSentToBand();

        void setSleepSentToBand(boolean enabled);
    }

    /** What the test needs to know of an alarm. */
    public static final class TestAlarm {
        public final int position;
        public final int hour;
        public final int minute;
        public final boolean enabled;
        public final boolean unused;
        public final int repetition;
        public final boolean smartWakeup;

        public TestAlarm(final int position, final int hour, final int minute, final boolean enabled, final boolean unused,
                         final int repetition, final boolean smartWakeup) {
            this.position = position;
            this.hour = hour;
            this.minute = minute;
            this.enabled = enabled;
            this.unused = unused;
            this.repetition = repetition;
            this.smartWakeup = smartWakeup;
        }

        static TestAlarm once(final int position, final long millis, final boolean enabled, final boolean unused) {
            final Calendar calendar = Calendar.getInstance();
            calendar.setTimeInMillis(millis);
            return new TestAlarm(position, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), enabled, unused, 0, false);
        }

        static TestAlarm weekly(final int position, final long millis, final int days) {
            final TestAlarm once = once(position, millis, true, false);
            return new TestAlarm(position, once.hour, once.minute, true, false, days, false);
        }

        /** Whether it would ring at the time of the other one. */
        boolean ringsLike(final TestAlarm other) {
            return enabled && !unused && hour == other.hour && minute == other.minute;
        }

        boolean isOff() {
            return unused || !enabled;
        }
    }

    public static final class Night {
        public final long startMillis;
        public final long endMillis;
        public final int heartRateMinutes;
        public final int spo2Minutes;
        /** The sleep that is sent to the band is the one that ended today. */
        public final boolean endedToday;

        public Night(final long startMillis, final long endMillis, final int heartRateMinutes, final int spo2Minutes, final boolean endedToday) {
            this.startMillis = startMillis;
            this.endMillis = endMillis;
            this.heartRateMinutes = heartRateMinutes;
            this.spo2Minutes = spo2Minutes;
            this.endedToday = endedToday;
        }
    }

    public static final class Day {
        public final int activeMinutes;
        public final int steps;
        public final int activeCalories;

        public Day(final int activeMinutes, final int steps, final int activeCalories) {
            this.activeMinutes = activeMinutes;
            this.steps = steps;
            this.activeCalories = activeCalories;
        }
    }

    // Types and subtypes of the commands
    private static final int ACTIVITY_FETCH_TODAY = key(8, 1);
    private static final int USER_PROFILE_REQUEST = key(8, 7);
    private static final int SPO2_CONFIG = key(8, 8);
    private static final int SLEEP_RESULT = key(8, 41);
    private static final int BATTERY = key(2, 1);
    private static final int ALARMS_GET = key(17, 0);

    private static final int TIME_CONNECTS = 3;
    /// Minutes the clock is off. Neighbours are far apart, so that a clock that was not set, and thus
    /// still runs on the offset of the round before, can't be mistaken for a right one.
    static final int[] CLOCK_OFFSETS = {7, -9, 12};
    /// The band ignored the first commands more often after a longer break
    private static final long BREAK_MILLIS = 60_000;
    /// Without the shortcut, they were only repeated after 5 s
    private static final long MAX_FIRST_ANSWER_MILLIS = 3_000;
    private static final long WALK_MILLIS = 5 * 60_000;

    private static volatile XiaomiBandFeatureTest running;

    private final Ui ui;
    private final Band band;
    private final String address;
    private final Set<Part> parts;
    /// Divides all waiting times, so that a unit test doesn't take minutes
    private final int speed;

    // guarded by this
    private int logins = 0;
    private long loginNanos = 0;
    /// Milliseconds between the login and the first message of each kind
    private final Map<Integer, Long> received = new HashMap<>();
    private final Map<Integer, Integer> receivedCount = new HashMap<>();
    private final Map<Integer, Integer> sentCount = new HashMap<>();
    private int eventLogs = 0;
    private int eventLogEvents = 0;
    private long eventLogLatest = 0;

    /// What arrived of the workouts since the last call of takeWorkoutFiles
    private final List<WorkoutFile> workoutFiles = new ArrayList<>();

    private volatile int clockOffsetMinutes = 0;

    private final List<String> report = new ArrayList<>();
    private int failures = 0;

    public XiaomiBandFeatureTest(final Ui ui, final Band band, final Set<Part> parts) {
        this(ui, band, parts, 1);
    }

    XiaomiBandFeatureTest(final Ui ui, final Band band, final Set<Part> parts, final int speed) {
        this.ui = ui;
        this.band = band;
        this.address = band.getAddress();
        this.parts = parts;
        this.speed = speed;
    }

    private static int key(final int type, final int subtype) {
        return (type << 16) | subtype;
    }

    // ---- called by the Xiaomi support classes ----

    /** @return the running test, or null if there is none or if it tests another band */
    @Nullable
    private static XiaomiBandFeatureTest getRunning(final String address) {
        final XiaomiBandFeatureTest test = running;
        return test != null && test.address.equalsIgnoreCase(address) ? test : null;
    }

    /** @return minutes to add to the time that is sent to the band */
    public static int getClockOffsetMinutes(final String address) {
        final XiaomiBandFeatureTest test = getRunning(address);
        return test != null ? test.clockOffsetMinutes : 0;
    }

    static void onLogin(final String address) {
        final XiaomiBandFeatureTest test = getRunning(address);
        if (test != null) {
            synchronized (test) {
                test.logins++;
                test.loginNanos = System.nanoTime();
                test.received.clear();
            }
        }
    }

    static void onCommandSent(final String address, final int type, final int subtype) {
        final XiaomiBandFeatureTest test = getRunning(address);
        if (test != null) {
            synchronized (test) {
                test.sentCount.merge(key(type, subtype), 1, Integer::sum);
            }
        }
    }

    static void onCommandReceived(final String address, final int type, final int subtype) {
        final XiaomiBandFeatureTest test = getRunning(address);
        if (test != null) {
            synchronized (test) {
                test.received.putIfAbsent(key(type, subtype), (System.nanoTime() - test.loginNanos) / 1_000_000L);
                test.receivedCount.merge(key(type, subtype), 1, Integer::sum);
            }
        }
    }

    /** @param latest the time of the newest event, in seconds */
    public static void onEventLog(final String address, final int events, final long latest) {
        final XiaomiBandFeatureTest test = getRunning(address);
        if (test != null) {
            synchronized (test) {
                // One transfer can bring two: the old events that the band sends by itself, and the requested ones
                test.eventLogs++;
                test.eventLogEvents += events;
                test.eventLogLatest = Math.max(test.eventLogLatest, latest);
            }
        }
    }

    /**
     * @param detail  0 for the values over time, 1 for the summary, 2 for the GPS track
     * @param success whether the app could read it
     */
    static void onWorkoutFile(final String address, final long startMillis, final int sport, final int detail,
                              final int version, final int bytes, final boolean success) {
        final XiaomiBandFeatureTest test = getRunning(address);
        if (test != null) {
            synchronized (test) {
                test.workoutFiles.add(new WorkoutFile(startMillis, sport, detail, version, bytes, success));
            }
        }
    }

    // ---- helpers ----

    private interface Condition {
        boolean isMet();
    }

    private synchronized int logins() {
        return logins;
    }

    private synchronized int countReceived(final int key) {
        return receivedCount.getOrDefault(key, 0);
    }

    private synchronized int countSent(final int key) {
        return sentCount.getOrDefault(key, 0);
    }

    /** @return milliseconds after the login, or -1 */
    private synchronized long receivedAfter(final int key) {
        return received.getOrDefault(key, -1L);
    }

    private void sleep(final long millis) throws InterruptedException {
        Thread.sleep(Math.max(1, millis / speed));
    }

    private boolean waitFor(final long timeoutMillis, final Condition condition) throws InterruptedException {
        final long end = System.nanoTime() + timeoutMillis * 1_000_000L / speed;
        while (!condition.isMet()) {
            if (System.nanoTime() > end) {
                return false;
            }
            Thread.sleep(speed > 1 ? 1 : 100);
        }
        return true;
    }

    /** Ends a part early, for example since the user skipped it. */
    private static final class PartEndedException extends Exception {
        PartEndedException(final String reason) {
            super(reason);
        }
    }

    private void line(final Part part, final String mark, final String text) {
        final String line = part.number + " " + mark + " " + text;
        LOG.info("SELFTEST {}", line);
        report.add(line);
    }

    private void note(final Part part, final String text) {
        line(part, "•", text);
    }

    private void check(final Part part, final boolean passed, final String ifPassed, final String ifFailed) {
        if (!passed) {
            failures++;
        }
        line(part, passed ? "✓" : "✗", passed ? ifPassed : ifFailed);
    }

    private static String clock(final long millis) {
        final Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        return clock(calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE));
    }

    private static String clock(final int hour, final int minute) {
        return String.format(Locale.ROOT, "%02d:%02d", hour, minute);
    }

    // ---- the test ----

    /**
     * Runs the test. Blocks for some minutes, so it needs its own thread. Interrupt it to stop.
     *
     * @return the result, one line per check
     */
    public String run() {
        running = this;
        LOG.info("SELFTEST started: {}", parts);
        try {
            ui.status("Connecting");
            if (!ensureConnected()) {
                failures++;
                report.add("✗ The band is not connected. Is it close, and disconnected from other apps?");
            } else {
                runParts();
            }
        } catch (final InterruptedException e) {
            failures++;
            report.add("✗ stopped");
        } finally {
            clockOffsetMinutes = 0;
            running = null;
        }

        report.add(0, failures == 0 ? "No problems found" : failures + (failures == 1 ? " problem" : " problems") + " found");
        final String result = String.join("\n", report);
        LOG.info("SELFTEST finished: {}", report.get(0));
        return result;
    }

    private void runParts() throws InterruptedException {
        final boolean needsData = parts.contains(Part.SLEEP_VITALS) || parts.contains(Part.DAY) || parts.contains(Part.EVENT_LOG);
        if (needsData && !sync()) {
            failures++;
            report.add("✗ The band did not answer to the request for its data");
        }
        final EventLog firstEventLog = takeEventLog();

        for (final Part part : Part.values()) {
            if (!parts.contains(part)) {
                continue;
            }
            try {
                if (!ensureConnected()) {
                    throw new PartEndedException("not connected");
                }
                switch (part) {
                    case SLEEP_VITALS -> testSleepVitals();
                    case DAY -> testDay(part);
                    case HAND_MEASURED -> testHandMeasured();
                    case EVENT_LOG -> testEventLog(firstEventLog);
                    case SLEEP_ON_BAND -> testSleepOnBand();
                    case WALK -> testWalk();
                    case WORKOUT -> testWorkouts();
                    case ALARMS -> testAlarms();
                    case TIME -> testTime();
                }
            } catch (final PartEndedException e) {
                note(part, part.title + ": " + e.getMessage());
            } catch (final RuntimeException e) {
                LOG.error("SELFTEST failed in {}", part, e);
                failures++;
                line(part, "✗", part.title + ": error, " + e);
            }
        }
    }

    private boolean ensureConnected() throws InterruptedException {
        if (band.isConnected()) {
            return true;
        }
        ui.status("Waiting for the band to connect.\n\nKeep it next to the phone.");
        band.connect();
        return waitFor(60_000, band::isConnected);
    }

    /** @return false if the band did not answer */
    private boolean sync() throws InterruptedException {
        ui.status("Transferring the data of the band");
        waitFor(180_000, () -> !band.isBusy());
        final int before = countReceived(ACTIVITY_FETCH_TODAY);
        band.sync();
        if (!waitFor(30_000, () -> countReceived(ACTIVITY_FETCH_TODAY) > before)) {
            return false;
        }
        sleep(3_000);
        waitFor(180_000, () -> !band.isBusy());
        // The band took 6 s to send the event log to the official app
        sleep(12_000);
        return true;
    }

    private void syncOrEnd() throws InterruptedException, PartEndedException {
        if (!sync()) {
            failures++;
            throw new PartEndedException("the band did not answer to the request for its data");
        }
    }

    // 3

    private void testSleepVitals() throws PartEndedException {
        final Part part = Part.SLEEP_VITALS;
        final Night night = band.getLastNight();
        if (night == null) {
            throw new PartEndedException("no sleep in the last 24 hours. Repeat this part after a night with the band.");
        }
        note(part, "Sleep from " + clock(night.startMillis) + " to " + clock(night.endMillis));
        check(part, night.heartRateMinutes > 0,
                "Heart rate during sleep: " + night.heartRateMinutes + " minutes",
                "Heart rate during sleep: none in the sleep file");
        if (night.spo2Minutes > 0) {
            check(part, true, "SpO₂ during sleep: " + night.spo2Minutes + " minutes", "");
        } else {
            // It depends on a setting, so it is not necessarily wrong
            note(part, "SpO₂ during sleep: none. Only expected if it is turned on for the night.");
        }
    }

    // 4

    /** @return the active minutes of the band, or null if the user skipped them */
    @Nullable
    private Integer testDay(final Part part) throws InterruptedException {
        final Day day = band.getToday();
        final Integer activeMinutes = ui.askNumber("Active minutes",
                "On the band, open the activity data of today.\n\nHow many active minutes does it show? "
                        + "They can also be called moving time or medium and high intensity.\n\nSkip it if you can't find them.");
        final Integer calories = ui.askNumber("Calories", "How many calories does the band show for today?");
        final Integer steps = ui.askNumber("Steps", "How many steps does the band show for today?");

        if (activeMinutes == null) {
            note(part, "Active minutes: app " + day.activeMinutes + ", band skipped");
        } else if (activeMinutes == 0 && day.activeMinutes == 0) {
            note(part, "Active minutes: both 0, so this proves nothing yet. The brisk walk helps.");
        } else {
            final String values = "Active minutes: app " + day.activeMinutes + ", band " + activeMinutes;
            // The band goes on counting after the transfer
            check(part, Math.abs(activeMinutes - day.activeMinutes) <= 2, values, values);
        }

        // The app has the same ones as the official app. It is not known if the band shows others.
        note(part, "Calories: app " + day.activeCalories + ", band " + (calories == null ? "skipped" : calories));
        note(part, "Steps: app " + day.steps + ", band " + (steps == null ? "skipped" : steps));
        return activeMinutes;
    }

    private void testWalk() throws InterruptedException, PartEndedException {
        final Part part = Part.WALK;
        if (ui.ask(part.title, "Walk briskly for at least 5 minutes, fast enough to breathe harder. "
                + "Wear the band. The phone can stay here or come along.\n\nTap Start when you begin to walk.", "Start", "Skip") != 0) {
            throw new PartEndedException("skipped");
        }
        final long start = System.currentTimeMillis();
        ui.status("Walk briskly until about " + clock(start + WALK_MILLIS) + ", then come back.");
        sleep(WALK_MILLIS);
        ui.ask(part.title, "Tap Done as soon as you are back.", "Done");
        final long end = System.currentTimeMillis();

        if (!ensureConnected()) {
            throw new PartEndedException("the band did not connect again");
        }
        syncOrEnd();
        final Map<Integer, Integer> intensities = new TreeMap<>(band.getIntensities(start, end));
        int minutes = 0;
        int active = 0;
        final List<String> levels = new ArrayList<>();
        for (final Map.Entry<Integer, Integer> entry : intensities.entrySet()) {
            // The app stores the levels 0 to 5 as 0 to 100
            levels.add("level " + entry.getKey() / 20 + ": " + entry.getValue() + " min");
            minutes += entry.getValue();
            active += entry.getKey() >= 60 ? entry.getValue() : 0;
        }
        note(part, "Walk from " + clock(start) + " to " + clock(end) + ": "
                + (minutes == 0 ? "no minutes arrived" : String.join(", ", levels)));
        check(part, active > 0, "The walk counts as " + active + " active minutes", "The walk doesn't count as active");
        testDay(part);
    }

    // 8

    private record WorkoutFile(long startMillis, int sport, int detail, int version, int bytes, boolean success) {
        private static final int VALUES = 0;
        private static final int SUMMARY = 1;
        private static final int GPS = 2;

        /** Without GPS, the band sends a track that has no points. */
        boolean isEmptyTrack() {
            return detail == GPS && bytes <= 16;
        }

        @NonNull
        @Override
        public String toString() {
            final String name = switch (detail) {
                case VALUES -> "values over time";
                case SUMMARY -> "summary";
                case GPS -> "GPS track";
                default -> "file " + detail;
            };
            return name + " v" + version + " (" + bytes + " bytes)";
        }
    }

    private synchronized List<WorkoutFile> takeWorkoutFiles() {
        final List<WorkoutFile> files = new ArrayList<>(workoutFiles);
        workoutFiles.clear();
        return files;
    }

    private void testWorkouts() throws InterruptedException, PartEndedException {
        final Part part = Part.WORKOUT;
        boolean another = true;
        while (another) {
            final long start = System.currentTimeMillis();
            if (ui.ask(part.title, "On the band, start any workout and move for at least 2 minutes. The most useful are sports "
                    + "that you have not recorded yet, such as running, walking or cycling.\n\n"
                    + "End it on the band, so that it is saved. Then tap Done.", "Done", "Skip") != 0) {
                throw new PartEndedException("skipped");
            }
            if (!ensureConnected()) {
                throw new PartEndedException("the band did not connect again");
            }
            takeWorkoutFiles();
            syncOrEnd();
            checkWorkouts(part, start);
            another = ui.ask(part.title, "Do you want to record another sport?", "No", "Yes") == 1;
        }
    }

    private void checkWorkouts(final Part part, final long since) {
        final Map<Long, List<WorkoutFile>> workouts = new TreeMap<>();
        for (final WorkoutFile file : takeWorkoutFiles()) {
            // Up to a minute earlier, since the band may round the time
            if (file.startMillis >= since - 60_000) {
                workouts.computeIfAbsent(file.startMillis, key -> new ArrayList<>()).add(file);
            }
        }
        if (workouts.isEmpty()) {
            check(part, false, "", "The workout did not arrive. The band doesn't save very short ones.");
        }
        for (final Map.Entry<Long, List<WorkoutFile>> workout : workouts.entrySet()) {
            final List<String> read = new ArrayList<>();
            final List<String> problems = new ArrayList<>();
            boolean hasSummary = false;
            boolean hasValues = false;
            for (final WorkoutFile file : workout.getValue()) {
                hasSummary |= file.detail == WorkoutFile.SUMMARY;
                hasValues |= file.detail == WorkoutFile.VALUES;
                if (file.success) {
                    read.add(file.toString());
                } else if (!file.isEmptyTrack()) {
                    problems.add("could not read the " + file);
                }
            }
            if (!hasSummary) {
                problems.add("no summary");
            }
            if (!hasValues) {
                problems.add("no values over time");
            }
            final String name = "Workout at " + clock(workout.getKey()) + ", sport " + workout.getValue().get(0).sport + ": ";
            check(part, problems.isEmpty(), name + "could read " + String.join(", ", read), name + String.join(", ", problems));
        }
    }

    // 5

    private void testHandMeasured() throws InterruptedException, PartEndedException {
        final Part part = Part.HAND_MEASURED;
        final long start = System.currentTimeMillis();
        if (ui.ask(part.title, "On the band, open the heart rate and measure it.\n\n"
                + "Wait for the result and remember the number. Then tap Done.", "Done", "Skip") != 0) {
            throw new PartEndedException("skipped");
        }
        final Integer onBand = ui.askNumber(part.title, "Which heart rate did the band show?");
        syncOrEnd();
        // Up to a minute earlier, since the band may round the time
        final Integer inApp = band.getHandMeasuredHeartRate(start - 60_000);
        if (inApp == null) {
            check(part, false, "", "Heart rate measured by hand: it did not arrive in the app");
        } else if (onBand == null) {
            check(part, true, "Heart rate measured by hand: it arrived, not compared", "");
        } else {
            final String values = "Heart rate measured by hand: app " + inApp + ", band " + onBand;
            check(part, Math.abs(inApp - onBand) <= 2, values, values);
        }
    }

    // 6

    private static final class EventLog {
        final int events;
        final long latest;

        EventLog(final int events, final long latest) {
            this.events = events;
            this.latest = latest;
        }

        @NonNull
        @Override
        public String toString() {
            return events + " events, latest " + String.format(Locale.ROOT, "%tF %<tR", new Date(latest * 1000L));
        }
    }

    private static boolean isRecent(@Nullable final EventLog eventLog) {
        return eventLog != null && eventLog.latest * 1000L > System.currentTimeMillis() - 3 * 24 * 60 * 60_000L;
    }

    /** @return everything since the last call, or null */
    @Nullable
    private synchronized EventLog takeEventLog() {
        final EventLog eventLog = eventLogs > 0 ? new EventLog(eventLogEvents, eventLogLatest) : null;
        eventLogs = 0;
        eventLogEvents = 0;
        eventLogLatest = 0;
        return eventLog;
    }

    private void testEventLog(@Nullable final EventLog first) throws InterruptedException, PartEndedException {
        final Part part = Part.EVENT_LOG;
        note(part, "First transfer: " + (first == null ? "no event log" : first.toString()));
        takeEventLog();
        syncOrEnd();
        final EventLog second = takeEventLog();
        note(part, "Second transfer: " + (second == null ? "no event log" : second.toString()));

        if (isRecent(first) || isRecent(second)) {
            // Without the request, the band sent only events that were months old
            check(part, true, "The band sends new events", "");
        } else if (first != null && second != null && second.latest <= first.latest) {
            check(part, false, "", "The band sent only the same old events again");
        } else {
            note(part, "No new events yet. Use the band a bit, and repeat this part tomorrow.");
        }
    }

    // 7

    private void testSleepOnBand() throws InterruptedException, PartEndedException {
        final Part part = Part.SLEEP_ON_BAND;
        final Night night = band.getLastNight();
        if (night == null || !night.endedToday) {
            throw new PartEndedException("no sleep that ended today. Repeat this part after a night with the band.");
        }
        final boolean wasOn = band.isSleepSentToBand();
        final int shownBefore = ui.ask(part.title, "On the band, open Sleep.\n\nDoes it show the last night now, before the app sends it?",
                "Yes", "No", "Skip");
        if (shownBefore == 2) {
            throw new PartEndedException("skipped");
        }

        boolean keep = wasOn;
        try {
            band.setSleepSentToBand(true);
            final int sentBefore = countSent(SLEEP_RESULT);
            final int answeredBefore = countReceived(SLEEP_RESULT);
            syncOrEnd();
            if (!waitFor(5_000, () -> countSent(SLEEP_RESULT) > sentBefore)) {
                check(part, false, "", "Sleep on the band: the app did not send it");
                return;
            }
            sleep(3_000);
            note(part, "Sleep was sent, the band " + (countReceived(SLEEP_RESULT) > answeredBefore ? "answered" : "did not answer"));

            final boolean shown = ui.ask(part.title, "The app has sent your sleep to the band. Open Sleep on the band again.\n\n"
                            + "Does it show the last night, about " + clock(night.startMillis) + " to " + clock(night.endMillis) + "?",
                    "Yes", "No") == 0;
            if (shown && shownBefore == 0) {
                note(part, "Sleep on the band: shown before and after, so this proves nothing"
                        + (wasOn ? ". It was already turned on." : ""));
            } else {
                check(part, shown, "Sleep on the band: shown", "Sleep on the band: not shown");
            }
            if (shown && !wasOn) {
                keep = ui.ask(part.title, "Do you want to keep sending your sleep to the band after each transfer?\n\n"
                        + "You can change it in the settings of the band, under Developer settings.", "Keep it on", "Turn it off") == 0;
            }
        } finally {
            band.setSleepSentToBand(keep);
        }
    }

    // 1

    private void testAlarms() throws InterruptedException, PartEndedException {
        final Part part = Part.ALARMS;
        final int slots = band.getAlarmSlots();
        check(part, slots == 10, "The app offers 10 alarms", "The app offers " + slots + " alarms instead of 10");
        if (slots < 2) {
            return;
        }

        final List<TestAlarm> original = new ArrayList<>(band.getAlarms());
        try {
            testAlarms(part, original, slots - 1);
        } finally {
            // Whatever happened, the alarms of the user must come back
            band.setAlarms(original);
            note(part, "Your own alarms were sent to the band again");
        }

        readBack(part);
        boolean restored = true;
        for (final TestAlarm alarm : original) {
            final TestAlarm onBand = find(alarm.position);
            restored &= alarm.isOff() ? onBand.isOff() : onBand.ringsLike(alarm) && onBand.repetition == alarm.repetition;
        }
        check(part, restored, "The band has your own alarms again", "The band doesn't have your own alarms, please check them");
    }

    /** Only the ringing needs a person. Everything else is sent to the band and read back. */
    private void testAlarms(final Part part, final List<TestAlarm> original, final int last) throws InterruptedException, PartEndedException {
        // Between one and two minutes, enough for the checks before it rings
        final long ringMillis = (System.currentTimeMillis() / 60_000L + 2) * 60_000L;
        final long lastMillis = ringMillis + 3 * 60 * 60_000L;
        final TestAlarm first = TestAlarm.once(0, ringMillis, true, false);
        final TestAlarm second = TestAlarm.once(last, lastMillis, true, false);
        final String firstTime = clock(ringMillis);

        ui.status("Testing the alarms.\n\nThe band rings at " + firstTime + ". Watch or feel it, and stop the alarm on the band.");
        band.setAlarms(replace(original, first, second));
        readBack(part);
        check(part, find(0).ringsLike(first) && find(last).ringsLike(second),
                "The band has the first and the last alarm", "The band doesn't have the first and the last alarm");

        band.setAlarms(replace(original, first, TestAlarm.once(last, lastMillis, false, false)));
        readBack(part);
        check(part, find(last).isOff() && find(0).ringsLike(first), "The app can turn off one alarm", "The app can't turn off one alarm");

        // On again, with another time and on three days of the week
        final TestAlarm changed = TestAlarm.weekly(last, lastMillis + 7 * 60_000L, Alarm.ALARM_TUE | Alarm.ALARM_THU | Alarm.ALARM_SAT);
        band.setAlarms(replace(original, first, changed));
        readBack(part);
        check(part, find(last).ringsLike(changed) && find(last).repetition == changed.repetition,
                "The app can turn it on again, and change its time and days", "The app can't turn it on again, or change its time and days");

        final long wait = ringMillis + 25_000 - System.currentTimeMillis();
        if (wait > 0) {
            sleep(wait);
        }
        check(part, ui.ask(part.title, "Did the band ring at " + firstTime + "?", "Yes", "No") == 0,
                "The alarm rang", "The alarm did not ring");
        readBack(part);
        // If it does, this could replace the question
        note(part, "The band " + (find(0).isOff() ? "turned" : "did not turn") + " off the alarm by itself after it rang");

        band.setAlarms(replace(original, TestAlarm.once(0, ringMillis, false, true), TestAlarm.once(last, lastMillis, false, true)));
        readBack(part);
        check(part, find(0).isOff() && find(last).isOff(), "Deleted alarms are off on the band", "Deleted alarms are still on");
    }

    private void readBack(final Part part) throws InterruptedException {
        sleep(2_000);
        final int before = countReceived(ALARMS_GET);
        band.requestAlarms();
        if (!waitFor(10_000, () -> countReceived(ALARMS_GET) > before)) {
            check(part, false, "", "The band did not answer to the request for its alarms");
        }
        // The answer is stored right after it was received
        sleep(1_500);
    }

    private TestAlarm find(final int position) {
        for (final TestAlarm alarm : band.getAlarms()) {
            if (alarm.position == position) {
                return alarm;
            }
        }
        return new TestAlarm(position, 0, 0, false, true, 0, false);
    }

    private static List<TestAlarm> replace(final List<TestAlarm> alarms, final TestAlarm... replacements) {
        final Map<Integer, TestAlarm> byPosition = new TreeMap<>();
        for (final TestAlarm alarm : alarms) {
            byPosition.put(alarm.position, alarm);
        }
        for (final TestAlarm alarm : replacements) {
            byPosition.put(alarm.position, alarm);
        }
        return new ArrayList<>(byPosition.values());
    }

    // 2

    private void testTime() throws InterruptedException {
        final Part part = Part.TIME;
        int ignored = 0;
        try {
            for (int i = 0; i < TIME_CONNECTS; i++) {
                final String name = "Connect " + (i + 1);
                ui.status(name + " of " + TIME_CONNECTS + "\n\nThe band stays disconnected for a minute. Keep it next to the phone.");
                clockOffsetMinutes = CLOCK_OFFSETS[i];
                if (!reconnect(BREAK_MILLIS)) {
                    check(part, false, "", name + ": no connection");
                    continue;
                }

                final long answer = receivedAfter(SPO2_CONFIG);
                final long battery = receivedAfter(BATTERY);
                final boolean wasIgnored = receivedAfter(USER_PROFILE_REQUEST) >= 0;
                ignored += wasIgnored ? 1 : 0;
                note(part, name + ": the band " + (wasIgnored ? "ignored the first commands, they were sent again" : "took the first commands"));
                check(part, answer >= 0 && answer <= MAX_FIRST_ANSWER_MILLIS,
                        name + ": first answer after " + answer + " ms",
                        name + ": " + (answer < 0 ? "no answer to the first commands" : "first answer only after " + answer + " ms"));
                check(part, battery >= 0, name + ": battery after " + battery + " ms", name + ": no battery level");
                askClock(part, name, CLOCK_OFFSETS[i]);
            }
            if (ignored == 0) {
                note(part, "The band never ignored the first commands this time, so the new shortcut was not needed");
            }
        } finally {
            // Whatever happened, the band must not be left with a wrong clock
            clockOffsetMinutes = 0;
            restoreClock(part);
        }
    }

    /** Waits until there is a new login, and everything after it had time to be answered. */
    private boolean reconnect(final long breakMillis) throws InterruptedException {
        final int before = logins();
        band.disconnect();
        waitFor(10_000, () -> !band.isConnected());
        sleep(breakMillis);
        // Gadgetbridge may have reconnected on its own already
        if (logins() == before && !band.isConnected()) {
            band.connect();
        }
        if (!waitFor(60_000, () -> logins() > before)) {
            return false;
        }
        waitFor(10_000, () -> receivedAfter(BATTERY) >= 0);
        // Without the shortcut, the first commands are repeated 5 s after the login
        sleep(8_000);
        return true;
    }

    private void askClock(final Part part, final String name, final int offset) throws InterruptedException {
        final long now = System.currentTimeMillis();
        final boolean right = ui.ask(name, "The test has set the clock of the band to a wrong time on purpose.\n\n"
                + "Does the band show about " + clock(now + offset * 60_000L) + "?\nOne minute more or less is fine. "
                + "The real time is " + clock(now) + ".", "Yes", "No") == 0;
        check(part, right, name + ": time set", name + ": time NOT set");
    }

    private void restoreClock(final Part part) {
        try {
            ui.status("Setting the right time again");
            final boolean connected = reconnect(4_000);
            final boolean right = connected && ui.ask("Right time",
                    "Does the band show the right time again, " + clock(System.currentTimeMillis()) + "?", "Yes", "No") == 0;
            check(part, right, "The band has the right time again", "The band may have a wrong time. Reconnect it to correct it.");
        } catch (final InterruptedException e) {
            failures++;
            line(part, "✗", "Stopped before the time was corrected. Reconnect the band to correct it.");
            Thread.currentThread().interrupt();
        }
    }
}
