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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import nodomain.freeyourgadget.gadgetbridge.model.Alarm;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services.XiaomiScheduleService;

/**
 * FOR THIS FORK ONLY, not meant for the official project.
 * <p>
 * Those tests of the tab "Tests" that do something with the band, one at a time. Each one does what it can by itself, and
 * asks the user only for the things that a person has to see, such as what the band shows.
 * <p>
 * This class only has the steps. {@link Ui} talks to the user, {@link Band} to the app and the band, so
 * that a unit test can replace both. The static on...() methods are called by the Xiaomi support classes
 * of all connected devices. They do nothing unless a test is running, and only for the band that is
 * tested, so that other devices can stay connected. Each line of the result is logged with the prefix SELFTEST.
 */
public final class XiaomiBandFeatureTest {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiBandFeatureTest.class);

    public enum Part {
        ALARMS("Set an alarm", "Let it ring", "Delete it", "Check your own alarms"),
        DAY("Get the data of the band", "Compare the numbers"),
        /** Never asks anything. */
        ALARM_SLOT;

        public final List<String> steps;

        Part(final String... steps) {
            this.steps = List.of(steps);
        }
    }

    public enum Outcome {
        WORKED,
        PROBLEM,
        /** Without a result, for example since the user stopped it, or since the connection ended. */
        ENDED
    }

    /** Both ask methods block until the user has answered. */
    public interface Ui {
        void status(String text);

        /** @param index of the step that starts now, see {@link Part#steps} */
        default void step(final int index) {
        }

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

        void sync();

        boolean isConnected();

        /** Whether data is being transferred. */
        boolean isBusy();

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

        /** @return how an alarm is turned off, one of the OFF_ constants of XiaomiScheduleService */
        int getAlarmOffForm();

        void setAlarmOffForm(int form);

        /** @return the alarms of a test that may still be on the band */
        @NonNull
        List<TestAlarm> getLeftAlarms();

        /** They are stored, so that they are still known after a restart of the app. */
        void setLeftAlarms(List<TestAlarm> alarms);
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

        static TestAlarm once(final int position, final long millis, final boolean enabled) {
            final Calendar calendar = Calendar.getInstance();
            calendar.setTimeInMillis(millis);
            return new TestAlarm(position, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), enabled, false, 0, false);
        }

        TestAlarm off() {
            return new TestAlarm(position, hour, minute, false, false, repetition, false);
        }

        TestAlarm deleted() {
            return new TestAlarm(position, hour, minute, false, true, 0, false);
        }

        /** Later, and on three days of the week. */
        TestAlarm changed() {
            final TestAlarm later = later(7);
            return new TestAlarm(position, later.hour, later.minute, true, false,
                    Alarm.ALARM_TUE | Alarm.ALARM_THU | Alarm.ALARM_SAT, false);
        }

        TestAlarm later(final int byMinutes) {
            final int minutes = hour * 60 + minute + byMinutes;
            return new TestAlarm(position, minutes / 60 % 24, minutes % 60, enabled, false, repetition, false);
        }

        boolean hasTimeOf(final TestAlarm other) {
            return hour == other.hour && minute == other.minute;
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

        public Day(final int activeMinutes, final int steps) {
            this.activeMinutes = activeMinutes;
            this.steps = steps;
        }
    }

    // Types and subtypes of the commands
    private static final int ACTIVITY_FETCH_TODAY = key(8, 1);
    private static final int ALARMS_GET = key(17, 0);

    /// Nearly a day, so that there is a lot of time to delete it if the connection ends
    private static final long SLOT_ALARM_MILLIS = 23 * 60 * 60_000L;

    private static final AtomicReference<XiaomiBandFeatureTest> RUNNING = new AtomicReference<>();

    private final Ui ui;
    private final Band band;
    private final String address;
    private final Part part;
    /// Divides all waiting times, so that a unit test doesn't take minutes
    private final int speed;

    // guarded by this
    private final Map<Integer, Integer> receivedCount = new HashMap<>();

    private final List<String> passed = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();
    private boolean ended = false;
    private String endReason = "";

    XiaomiBandFeatureTest(final Ui ui, final Band band, final Part part) {
        this(ui, band, part, 1);
    }

    XiaomiBandFeatureTest(final Ui ui, final Band band, final Part part, final int speed) {
        this.ui = ui;
        this.band = band;
        this.address = band.getAddress();
        this.part = part;
        this.speed = speed;
    }

    private static int key(final int type, final int subtype) {
        return (type << 16) | subtype;
    }

    // ---- called by the Xiaomi support classes ----

    /** There can only be one at a time. */
    public static boolean isRunning() {
        return RUNNING.get() != null;
    }

    /** @return the running test, or null if there is none or if it tests another band */
    @Nullable
    private static XiaomiBandFeatureTest getRunning(final String address) {
        final XiaomiBandFeatureTest test = RUNNING.get();
        return test != null && test.address.equalsIgnoreCase(address) ? test : null;
    }

    static void onCommandReceived(final String address, final int type, final int subtype) {
        final XiaomiBandFeatureTest test = getRunning(address);
        if (test != null) {
            synchronized (test) {
                test.receivedCount.merge(key(type, subtype), 1, Integer::sum);
            }
        }
    }

    // ---- helpers ----

    private interface Condition {
        boolean isMet();
    }

    private synchronized int countReceived(final int key) {
        return receivedCount.getOrDefault(key, 0);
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

    /** There can't be a result, for example since the user skipped a question. */
    private static final class EndedException extends Exception {
        EndedException(final String reason) {
            super(reason);
        }
    }

    private void note(final String text) {
        LOG.info("SELFTEST {} • {}", part, text);
    }

    private void check(final boolean success, final String ifPassed, final String ifFailed) {
        (success ? passed : problems).add(success ? ifPassed : ifFailed);
        LOG.info("SELFTEST {} {} {}", part, success ? "✓" : "✗", success ? ifPassed : ifFailed);
    }

    private static String clock(final long millis) {
        final Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        return String.format(Locale.ROOT, "%02d:%02d", calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE));
    }

    // ---- the test ----

    /** Blocks for up to some minutes, so it needs its own thread. Interrupt it to stop. */
    public void run() {
        if (!RUNNING.compareAndSet(null, this)) {
            ended = true;
            note("Another test is running");
            return;
        }
        note("started");
        try {
            if (part != Part.ALARM_SLOT) {
                ui.status("Waiting for the band to connect. Keep it next to the phone.");
                ensureConnected();
            }
            switch (part) {
                case ALARMS -> testAlarms();
                case DAY -> testDay();
                case ALARM_SLOT -> testAlarmSlot();
            }
        } catch (final EndedException e) {
            ended = true;
            endReason = e.getMessage();
            note("ended: " + e.getMessage());
            ui.status(e.getMessage());
        } catch (final InterruptedException e) {
            ended = true;
            note("stopped");
        } catch (final RuntimeException e) {
            LOG.error("SELFTEST {} failed", part, e);
            problems.add("Error in the app: " + e);
        } finally {
            RUNNING.set(null);
        }
        note("finished: " + getOutcome());
    }

    /** What was found before it ended counts, too. */
    public Outcome getOutcome() {
        if (!problems.isEmpty()) {
            return Outcome.PROBLEM;
        }
        return ended || passed.isEmpty() ? Outcome.ENDED : Outcome.WORKED;
    }

    /** @return why there is no result, or an empty text */
    public String getEndReason() {
        return endReason;
    }

    /** @return all problems in one line, or an empty text */
    public String getProblem() {
        return String.join(". ", problems);
    }

    private void ensureConnected() throws InterruptedException, EndedException {
        if (band.isConnected()) {
            return;
        }
        band.connect();
        if (!waitFor(60_000, band::isConnected)) {
            throw new EndedException("The band did not connect. Is it close, and disconnected from other apps?");
        }
    }

    private void sync() throws InterruptedException, EndedException {
        ui.status("Getting the data of the band");
        waitFor(180_000, () -> !band.isBusy());
        final int before = countReceived(ACTIVITY_FETCH_TODAY);
        band.sync();
        if (!waitFor(30_000, () -> countReceived(ACTIVITY_FETCH_TODAY) > before)) {
            throw new EndedException("The band did not answer to the request for its data");
        }
        sleep(3_000);
        waitFor(180_000, () -> !band.isBusy());
    }

    // Steps and active minutes

    private void testDay() throws InterruptedException, EndedException {
        ui.step(0);
        sync();
        ui.step(1);
        final Day day = band.getToday();
        final Integer steps = ui.askNumber("How many steps does the band show for today?", "");
        final Integer activeMinutes = ui.askNumber("How many active minutes does the band show for today?",
                "They can also be called moving time, or medium and high intensity. Skip it if you can't find them.");
        if (steps == null && activeMinutes == null) {
            throw new EndedException("Both questions were skipped");
        }
        if (steps != null) {
            // The band goes on counting after the transfer
            check(Math.abs(steps - day.steps) <= Math.max(50, day.steps / 50), "Same steps",
                    "The band shows " + (steps > day.steps ? "more" : "fewer") + " steps than the app");
        }
        if (activeMinutes != null) {
            check(Math.abs(activeMinutes - day.activeMinutes) <= 2, "Same active minutes",
                    "The band shows " + Math.abs(activeMinutes - day.activeMinutes) + (activeMinutes > day.activeMinutes ? " more" : " fewer")
                            + " active minutes than the app");
        }
    }

    // Alarms. They only use free slots, so that the alarms of the user are safe whatever happens.

    /** Only checks if an alarm rings, since that needs a person. {@link #testAlarmSlot()} checks everything else. */
    private void testAlarms() throws InterruptedException, EndedException {
        ui.status("Preparing");
        deleteLeftAlarms();
        final List<TestAlarm> own = new ArrayList<>(band.getAlarms());
        // Between one and two minutes, enough to set it
        long millis = (System.currentTimeMillis() / 60_000L + 2) * 60_000L;
        TestAlarm alarm = TestAlarm.once(getFreeSlots(1)[0], millis, true);
        // Not at the same time as one of the user, since the test deletes its alarm by the time
        for (int i = 0; i < own.size() && own.stream().filter(other -> !other.unused).anyMatch(alarm::hasTimeOf); i++) {
            millis += 60_000;
            alarm = TestAlarm.once(alarm.position, millis, true);
        }
        final long ringMillis = millis;
        final String time = clock(ringMillis);

        ui.status("The band rings at " + time + ". Then stop the alarm on the band.");
        try {
            ui.step(0);
            band.setLeftAlarms(List.of(alarm));
            set(alarm);
            alarm = findNew(alarm);
            if (alarm == null) {
                check(false, "", "The band did not take the new alarm");
                return;
            }
            check(true, "The band has the alarm", "");

            ui.step(1);
            final long wait = ringMillis + 25_000 - System.currentTimeMillis();
            if (wait > 0) {
                sleep(wait);
            }
            check(ui.ask("Did the band ring at " + time + "?", "", "Yes", "No") == 0, "It rang", "The band did not ring");
            readBack();
            note("The band " + (find(alarm).isOff() ? "turned" : "did not turn") + " off the alarm by itself after it rang");

            ui.step(2);
            delete(alarm);
        } finally {
            deleteAtTheEnd();
        }

        ui.step(3);
        boolean same = true;
        for (final TestAlarm before : own) {
            final TestAlarm onBand = find(before);
            same &= before.isOff() ? onBand.isOff() : onBand.ringsLike(before) && onBand.repetition == before.repetition;
        }
        check(same, "Your own alarms are the same", "Your own alarms have changed, please check them");
    }

    /** Sets, changes and deletes an alarm that never rings, and reads it back after each step. Without any question. */
    private void testAlarmSlot() throws InterruptedException, EndedException {
        deleteLeftAlarms();
        final List<TestAlarm> own = new ArrayList<>(band.getAlarms());
        TestAlarm alarm = unlike(own, TestAlarm.once(getFreeSlots(1)[0], System.currentTimeMillis() + SLOT_ALARM_MILLIS, true));
        try {
            band.setLeftAlarms(List.of(alarm, alarm.changed()));
            set(alarm);
            alarm = findNew(alarm);
            if (alarm == null) {
                check(false, "", "The band did not take a new alarm");
                return;
            }
            check(true, "The band has the alarm", "");
            band.setLeftAlarms(List.of(alarm, alarm.changed()));
            turnOff(alarm, "an alarm");
            // The band may give it another number each time it is created again
            change(alarm.changed());
            alarm = locate(alarm.changed());
            turnOff(alarm, "a weekly alarm");
            // On again, or it would look deleted
            set(alarm);
            alarm = locate(alarm);
            check(!find(alarm).isOff(), "The app can turn it on again", "The app can't turn it on again");
            delete(alarm);
        } finally {
            deleteAtTheEnd();
        }
    }

    /** If the test was stopped. If this doesn't arrive either, they are deleted after the next connection. */
    private void deleteAtTheEnd() {
        final Map<Integer, TestAlarm> deleted = new HashMap<>();
        for (final TestAlarm onBand : getLeftAlarmsOnBand()) {
            deleted.put(onBand.position, onBand.deleted());
        }
        if (!deleted.isEmpty()) {
            band.setAlarms(new ArrayList<>(deleted.values()));
        }
    }

    /**
     * Finds them by their time, since the band may have stored them in other slots than the app wanted. With another time, an
     * alarm belongs to the user.
     */
    private List<TestAlarm> getLeftAlarmsOnBand() {
        final List<TestAlarm> found = new ArrayList<>();
        final List<TestAlarm> left = band.getLeftAlarms();
        for (final TestAlarm onBand : band.getAlarms()) {
            if (!onBand.unused && left.stream().anyMatch(onBand::hasTimeOf)) {
                found.add(onBand);
            }
        }
        return found;
    }

    /** @return the same alarm, or a later one if the user has one at this time, or at its changed time */
    private static TestAlarm unlike(final List<TestAlarm> own, final TestAlarm wanted) {
        TestAlarm alarm = wanted;
        // Each alarm of the user can be in the way twice
        for (int i = 0; i < own.size() * 2; i++) {
            final TestAlarm current = alarm;
            final TestAlarm changed = alarm.changed();
            if (own.stream().noneMatch(other -> !other.unused && (other.hasTimeOf(current) || other.hasTimeOf(changed)))) {
                break;
            }
            alarm = alarm.later(1);
        }
        return alarm;
    }

    /**
     * A band with an empty list may decide itself where it stores a new alarm.
     *
     * @return the alarm with the slot that it really has, or null if it isn't there
     */
    @Nullable
    private TestAlarm findNew(final TestAlarm wanted) {
        for (final TestAlarm alarm : band.getAlarms()) {
            // None of the user has this time. The band can take the number of one that is only in the app, which then moves.
            if (alarm.ringsLike(wanted)) {
                if (alarm.position != wanted.position) {
                    note("The band stored alarm " + wanted.position + " as " + alarm.position);
                }
                return new TestAlarm(alarm.position, wanted.hour, wanted.minute, true, false, wanted.repetition, false);
            }
        }
        return null;
    }

    private void set(final TestAlarm... alarms) throws InterruptedException, EndedException {
        waitForTransfer();
        band.setAlarms(List.of(alarms));
        readBack();
    }

    /** The app ignores all changes of the alarms while it gets data. */
    private void waitForTransfer() throws InterruptedException {
        if (band.isBusy()) {
            note("Waiting until the transfer is finished");
            waitFor(180_000, () -> !band.isBusy());
        }
    }

    private void turnOff(final TestAlarm alarm, final String name) throws InterruptedException, EndedException {
        set(alarm.off());
        if (!isTurnedOff(alarm)) {
            findOffForm(alarm);
        }
        check(isTurnedOff(alarm), "The app can turn off " + name, "The app can't turn off " + name);
    }

    /** Whether it is still there, but turned off. It must not ring under another number either. */
    private boolean isTurnedOff(final TestAlarm wanted) {
        final TestAlarm alarm = find(wanted);
        return !alarm.unused && !alarm.enabled && alarm.hasTimeOf(wanted)
                && band.getAlarms().stream().noneMatch(other -> !other.isOff() && other.hasTimeOf(wanted));
    }

    /** @return the same alarm with the position that it has now. No other alarm has its time. */
    private TestAlarm locate(final TestAlarm wanted) {
        for (final TestAlarm alarm : band.getAlarms()) {
            if (!alarm.unused && alarm.hasTimeOf(wanted)) {
                return new TestAlarm(alarm.position, wanted.hour, wanted.minute, wanted.enabled, false, wanted.repetition, wanted.smartWakeup);
            }
        }
        return wanted;
    }

    /** Tries the other ways to turn off an alarm. If one works, the app uses it from now on. */
    private void findOffForm(final TestAlarm alarm) throws InterruptedException, EndedException {
        final int before = band.getAlarmOffForm();
        boolean found = false;
        try {
            for (int form = 0; form < XiaomiScheduleService.OFF_FORMS && !found; form++) {
                if (form == before) {
                    continue;
                }
                band.setAlarmOffForm(form);
                set(alarm.off());
                found = isTurnedOff(alarm);
                note("Turning it off in form " + form + " instead of " + before + (found ? " works" : " doesn't work"));
            }
        } finally {
            if (!found) {
                band.setAlarmOffForm(before);
            }
        }
    }

    private void change(final TestAlarm changed) throws InterruptedException, EndedException {
        set(changed);
        final TestAlarm onBand = find(locate(changed));
        check(onBand.ringsLike(changed) && onBand.repetition == changed.repetition,
                "The app can change the time and the days", "The app can't change the time and the days");
    }

    private void delete(final TestAlarm... alarms) throws InterruptedException, EndedException {
        final TestAlarm[] deleted = new TestAlarm[alarms.length];
        for (int i = 0; i < alarms.length; i++) {
            deleted[i] = alarms[i].deleted();
        }
        set(deleted);
        boolean off = true;
        for (final TestAlarm alarm : alarms) {
            off &= find(alarm).isOff();
        }
        check(off, "Deleted alarms are off on the band", "Deleted alarms are still on");
        if (!off) {
            // They must not ring, so try at least this
            final TestAlarm[] turnedOff = new TestAlarm[alarms.length];
            for (int i = 0; i < alarms.length; i++) {
                turnedOff[i] = alarms[i].off();
            }
            set(turnedOff);
        }
        if (off) {
            band.setLeftAlarms(List.of());
        }
    }

    /** The connection ended before the last test could delete its alarms. */
    private void deleteLeftAlarms() throws InterruptedException, EndedException {
        if (band.getLeftAlarms().isEmpty()) {
            return;
        }
        readBack();
        if (!getLeftAlarmsOnBand().isEmpty()) {
            note("Deleting the alarm of the last test");
            waitForTransfer();
            deleteAtTheEnd();
            readBack();
            for (final TestAlarm alarm : getLeftAlarmsOnBand()) {
                if (!alarm.isOff()) {
                    throw new EndedException("The alarm of the last test is still on the band");
                }
            }
        }
        band.setLeftAlarms(List.of());
    }

    private int[] getFreeSlots(final int needed) throws EndedException {
        final List<TestAlarm> alarms = band.getAlarms();
        if (alarms.isEmpty()) {
            throw new EndedException("The app has no alarms for this band");
        }
        final int[] slots = alarms.stream().filter(alarm -> alarm.unused).mapToInt(alarm -> alarm.position).sorted().toArray();
        if (slots.length < needed) {
            throw new EndedException("This needs " + needed + (needed == 1 ? " free alarm" : " free alarms") + ". Please delete one, and try it again.");
        }
        return slots;
    }

    /** Asks the band for its alarms. The answer replaces the ones of the app. */
    private void readBack() throws InterruptedException, EndedException {
        // The band answers in the order of the requests, so this only needs to be sent after the change. Short, since the user may
        // turn off Bluetooth soon after a refresh.
        sleep(300);
        final int before = countReceived(ALARMS_GET);
        band.requestAlarms();
        if (!waitFor(10_000, () -> countReceived(ALARMS_GET) > before || !band.isConnected())) {
            throw new EndedException("The band did not answer to the request for its alarms");
        }
        // The answer is stored right after it was received. After a new alarm, the app also asks by itself, so there can be two
        // answers. The second one must not count as the answer for the next change.
        int received;
        do {
            received = countReceived(ALARMS_GET);
            sleep(700);
        } while (countReceived(ALARMS_GET) > received);
        if (!band.isConnected()) {
            throw new EndedException("The connection ended too early. It starts again after the next refresh.");
        }
    }

    /** @return the current alarm in the slot of this one */
    private TestAlarm find(final TestAlarm wanted) {
        for (final TestAlarm alarm : band.getAlarms()) {
            if (alarm.position == wanted.position) {
                return alarm;
            }
        }
        return wanted.deleted();
    }
}
