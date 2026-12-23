package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothGatt;
import android.os.Handler;
import android.os.Looper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * TEST BRANCH ONLY, not meant for upstream.
 * <p>
 * Checks the BLE V2 flow control on a real band. It is started from the debug screen and does:
 * <ol>
 *     <li>Several connects, most of them after a longer break. In each one the clock sent to the band is off by some minutes, and
 *     the user is asked what the band shows. The band can't be asked for its clock, and this is the
 *     only way to tell a clock that was just set from one that was right already.</li>
 *     <li>A refresh of the activity data.</li>
 *     <li>A connect in which the link is cut while packets are still unacked. This checks that
 *     the band gets reconnected and that nothing of the old connection is sent into the new one.</li>
 *     <li>Optionally, walking out of range and back, which also checks the clock.</li>
 *     <li>A last connect that sets the right time again.</li>
 * </ol>
 * The static on...() methods are called by the Xiaomi support classes. They do nothing unless a test
 * is running. Each line of the result is logged with the prefix SELFTEST.
 */
public final class XiaomiBandSelfTest {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiBandSelfTest.class);

    /// Minutes the clock is off in each round. Neighbours are far apart, so that a clock that was not
    /// set, and thus still runs on the offset of the round before, can't be mistaken for a right one.
    static final int[] CLOCK_OFFSETS = {7, -9, 12, -14, 5};
    /// The first rounds connect again within seconds, the next ones after {@link #LONG_BREAK_MILLIS},
    /// and the last offset is for the way back from out of range.
    static final int QUICK_CONNECTS = 1;
    static final int LONG_BREAKS = 3;
    static final int LINK_CUTS = 1;

    /// The band ignored the first commands after a break of 22 s, but not after 6 s.
    private static final long LONG_BREAK_MILLIS = 60_000;
    /// A reply to one of the first commands that comes later than this belongs to their repetition.
    private static final long FIRST_COMMANDS_MILLIS = 4_000;
    private static final int SPO2_CONFIG = key(8, 8);

    private static final int TYPE_AUTH = 1;
    private static final int BATTERY = key(2, 1);
    private static final int ACTIVITY_FETCH_TODAY = key(8, 1);

    /// Time between the login and cutting the link. The band acks the first packet after > 100 ms.
    private static final long CUT_DELAY_MILLIS = 60;

    /** What the test needs from the app. All methods are called on the test thread. */
    public interface App {
        void connect();

        void disconnect();

        void refresh();

        boolean isConnected();

        boolean isBusy();

        void status(String text);

        /** Blocks until the user has answered. */
        boolean ask(String title, String message, String yes, String no) throws InterruptedException;
    }

    /** What happened since a login. */
    private static final class Session {
        final long start = System.nanoTime();
        /// Task names of the commands that were sent, by type and subtype
        final Map<Integer, String> requests = new LinkedHashMap<>();
        final Set<Integer> replies = new HashSet<>();
        long batteryMillis = -1;
        long spo2Millis = -1;
        int maxInFlight = 0;
        int inFlight = 0;
        int resends = 0;
        int stalePackets = 0;

        long millis() {
            return (System.nanoTime() - start) / 1_000_000L;
        }
    }

    private static volatile XiaomiBandSelfTest running;

    private final App app;
    /// Divides all waiting times, so that a simulation doesn't take minutes
    private final int speed;

    // guarded by this
    private final List<Session> sessions = new ArrayList<>();
    private Object currentProtocol;
    private BluetoothGatt gatt;
    private boolean cutLink = false;
    private int inFlightAtCut = -1;
    private int txWindow = -1;

    private volatile int clockOffsetMinutes = 0;

    private final List<String> report = new ArrayList<>();
    private int failures = 0;

    public XiaomiBandSelfTest(final App app) {
        this(app, 1);
    }

    XiaomiBandSelfTest(final App app, final int speed) {
        this.app = app;
        this.speed = speed;
    }

    private static int key(final int type, final int subtype) {
        return (type << 16) | subtype;
    }

    // ---- called by the Xiaomi support classes ----

    /** @return minutes to add to the time that is sent to the band */
    public static int getClockOffsetMinutes() {
        final XiaomiBandSelfTest test = running;
        return test != null ? test.clockOffsetMinutes : 0;
    }

    static void onConnectionStateChange(final BluetoothGatt gatt) {
        final XiaomiBandSelfTest test = running;
        if (test != null) {
            synchronized (test) {
                test.gatt = gatt;
            }
        }
    }

    static void onSessionConfig(final Object protocol, final int txWindow) {
        final XiaomiBandSelfTest test = running;
        if (test != null) {
            synchronized (test) {
                test.currentProtocol = protocol;
                test.txWindow = txWindow;
            }
        }
    }

    static void onAuthSuccess(final XiaomiSupport support) {
        final XiaomiBandSelfTest test = running;
        if (test != null) {
            // Only affects this connection. The link cuts are pointless without it.
            support.setAutoReconnect(true);
            test.startSession();
        }
    }

    static void onCommandSent(final String taskName, final int type, final int subtype) {
        final XiaomiBandSelfTest test = running;
        if (test != null && type != TYPE_AUTH) {
            synchronized (test) {
                final Session session = test.lastSession();
                if (session != null) {
                    session.requests.put(key(type, subtype), taskName);
                }
            }
        }
    }

    static void onCommandReceived(final int type, final int subtype) {
        final XiaomiBandSelfTest test = running;
        if (test != null && type != TYPE_AUTH) {
            synchronized (test) {
                final Session session = test.lastSession();
                if (session != null) {
                    session.replies.add(key(type, subtype));
                    if (key(type, subtype) == BATTERY && session.batteryMillis < 0) {
                        session.batteryMillis = session.millis();
                    }
                    if (key(type, subtype) == SPO2_CONFIG && session.spo2Millis < 0) {
                        session.spo2Millis = session.millis();
                    }
                }
            }
        }
    }

    /**
     * @param packets  number of packets that were written
     * @param inFlight number of unacked packets, including these
     */
    static void onPacketsWritten(final Object protocol, final int packets, final int inFlight, final boolean resend) {
        final XiaomiBandSelfTest test = running;
        if (test != null) {
            synchronized (test) {
                final Session session = test.lastSession();
                if (session == null) {
                    return;
                }
                if (protocol != test.currentProtocol) {
                    session.stalePackets += packets;
                    return;
                }
                session.inFlight = inFlight;
                session.maxInFlight = Math.max(session.maxInFlight, inFlight);
                if (resend) {
                    session.resends++;
                }
            }
        }
    }

    static void onAcked(final Object protocol, final int inFlight) {
        final XiaomiBandSelfTest test = running;
        if (test != null) {
            synchronized (test) {
                final Session session = test.lastSession();
                if (session != null && protocol == test.currentProtocol) {
                    session.inFlight = inFlight;
                }
            }
        }
    }

    // ---- the test ----

    private synchronized Session lastSession() {
        return sessions.isEmpty() ? null : sessions.get(sessions.size() - 1);
    }

    private synchronized int sessionCount() {
        return sessions.size();
    }

    private synchronized void startSession() {
        sessions.add(new Session());
        if (cutLink) {
            cutLink = false;
            new Handler(Looper.getMainLooper()).postDelayed(this::cutLinkNow, CUT_DELAY_MILLIS);
        }
    }

    @SuppressLint("MissingPermission") // there is a connection, so we have it
    private void cutLinkNow() {
        final BluetoothGatt gatt;
        synchronized (this) {
            gatt = this.gatt;
            final Session session = lastSession();
            inFlightAtCut = session != null ? session.inFlight : 0;
        }
        LOG.info("SELFTEST cutting the link");
        if (gatt != null) {
            // Not the disconnect of Gadgetbridge, which would also stop it from reconnecting
            gatt.disconnect();
        }
    }

    private interface Condition {
        boolean isMet();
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

    private void note(final String text) {
        LOG.info("SELFTEST {}", text);
        report.add(text);
    }

    private void check(final boolean passed, final String text) {
        if (!passed) {
            failures++;
        }
        note((passed ? "✓ " : "✗ ") + text);
    }

    /**
     * Runs the test. Blocks for some minutes, so it needs its own thread. Interrupt it to stop.
     *
     * @return the result, one line per check
     */
    public String run() {
        running = this;
        LOG.info("SELFTEST started");
        try {
            for (int i = 0; i < QUICK_CONNECTS + LONG_BREAKS; i++) {
                testConnect(i);
            }
            testRefresh();
            for (int i = 0; i < LINK_CUTS; i++) {
                testLinkCut(i);
            }
            testOutOfRange();
        } catch (final InterruptedException e) {
            failures++;
            note("✗ stopped");
        } catch (final RuntimeException e) {
            LOG.error("SELFTEST failed", e);
            failures++;
            note("✗ error: " + e);
        } finally {
            // Whatever happened, the band must not be left with a wrong clock
            clockOffsetMinutes = 0;
            synchronized (this) {
                cutLink = false;
            }
            try {
                restoreClock();
            } catch (final InterruptedException e) {
                note("✗ stopped before the clock was corrected. Reconnect the band to correct it.");
                failures++;
            } catch (final RuntimeException e) {
                LOG.error("SELFTEST failed to correct the clock", e);
                note("✗ error, reconnect the band to correct its clock: " + e);
                failures++;
            }
            addUnanswered();
            running = null;
        }

        report.add(0, failures == 0 ? "PASSED" : "FAILED, " + failures + " problem(s)");
        LOG.info("SELFTEST finished: {}", report.get(0));
        return String.join("\n", report);
    }

    /** @return the session after a fresh connect, or null if there was none */
    private Session reconnect(final long breakMillis) throws InterruptedException {
        final int before = sessionCount();
        app.disconnect();
        waitFor(10_000, () -> !app.isConnected());
        sleep(breakMillis);
        // Gadgetbridge may have reconnected on its own already
        if (sessionCount() == before && !app.isConnected()) {
            app.connect();
        }
        return waitFor(60_000, () -> sessionCount() > before) ? lastSession() : null;
    }

    /** Waits until everything that is sent on a connect had time to be sent and answered. */
    private void waitForBurst(final Session session) throws InterruptedException {
        waitFor(10_000, () -> {
            synchronized (this) {
                return session.batteryMillis >= 0;
            }
        });
        // The first commands are repeated 5 s after the login
        sleep(8_000);
    }

    private boolean checkSession(final String name, final Session session) {
        if (session == null) {
            check(false, name + ": no connection");
            return false;
        }
        synchronized (this) {
            check(session.batteryMillis >= 0, name + ": battery "
                    + (session.batteryMillis >= 0 ? "after " + session.batteryMillis + " ms" : "missing"));
            if (session.maxInFlight > txWindow || session.inFlight > 0) {
                check(false, String.format(Locale.ROOT, "%s: %d packets in flight, allowed are %d, %d never acked",
                        name, session.maxInFlight, txWindow, session.inFlight));
            }
            if (session.resends > 0) {
                // This is what resending is for, so it is worth to know, but no failure
                note("• " + name + ": resent " + session.resends + " time(s)");
            }
            if (session.stalePackets > 0) {
                check(false, name + ": " + session.stalePackets + " packets of an old connection");
            }
        }
        return true;
    }

    private static String clock(final int offsetMinutes) {
        final Calendar calendar = Calendar.getInstance();
        calendar.add(Calendar.MINUTE, offsetMinutes);
        return String.format(Locale.ROOT, "%02d:%02d", calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE));
    }

    private void testConnect(final int round) throws InterruptedException {
        final boolean longBreak = round >= QUICK_CONNECTS;
        final String name = longBreak ? "Long break " + (round - QUICK_CONNECTS + 1) : "Quick connect " + (round + 1);
        app.status(name + " of " + (longBreak ? LONG_BREAKS : QUICK_CONNECTS) + "\n\nKeep the band next to the phone."
                + (longBreak ? "\n\nThe band stays disconnected for a minute." : ""));
        clockOffsetMinutes = CLOCK_OFFSETS[round];
        final Session session = reconnect(longBreak ? LONG_BREAK_MILLIS : 4_000);
        if (session != null) {
            waitForBurst(session);
        }
        if (checkSession(name, session)) {
            noteFirstCommands(name, session);
            askClock(name, CLOCK_OFFSETS[round]);
        }
    }

    private void askClock(final String name, final int offset) throws InterruptedException {
        final boolean right = app.ask(name,
                "The test has set the clock of the band to a wrong time on purpose.\n\n"
                        + "Does the band show about " + clock(offset) + "?\n"
                        + "One minute more or less is fine. The real time is " + clock(0) + ".",
                "Yes", "No");
        check(right, name + ": clock " + (right ? "set" : "NOT set"));
    }

    /** Tells whether this connect was one of those that need the repetition of the first commands. */
    private synchronized void noteFirstCommands(final String name, final Session session) {
        final boolean answered = session.spo2Millis >= 0 && session.spo2Millis < FIRST_COMMANDS_MILLIS / speed;
        note("• " + name + ": band " + (answered ? "answered" : "IGNORED") + " the first commands"
                + (answered ? "" : session.spo2Millis >= 0 ? ", answered when repeated" : ", also when repeated"));
    }

    private void testRefresh() throws InterruptedException {
        app.status("Refreshing the activity data");
        final Session session = lastSession();
        if (session == null || !app.isConnected()) {
            check(false, "Refresh: not connected");
            return;
        }
        app.refresh();
        final boolean answered = waitFor(30_000, () -> {
            synchronized (this) {
                return session.replies.contains(ACTIVITY_FETCH_TODAY);
            }
        });
        check(answered, "Refresh: " + (answered ? "answered" : "no answer"));
        // the next step disconnects, so let it finish
        sleep(3_000);
        waitFor(180_000, () -> !app.isBusy());
    }

    private void testLinkCut(final int round) throws InterruptedException {
        final String name = "Lost link " + (round + 1);
        app.status(name + " of " + LINK_CUTS + "\n\nThis takes about a minute each time.");
        clockOffsetMinutes = 0;
        synchronized (this) {
            cutLink = true;
            inFlightAtCut = -1;
        }
        if (reconnect(4_000) == null) {
            check(false, name + ": no connection");
            return;
        }
        final int before = sessionCount();
        checkRecovery(name, before, 90_000);
        synchronized (this) {
            // otherwise nothing could have been left over, and the round proves little
            note("• " + name + ": " + inFlightAtCut + " unacked packets when the link was cut");
        }
    }

    /** Waits for a new login without connecting, then checks it for two resend timeouts of the band. */
    private void checkRecovery(final String name, final int sessionsBefore, final long timeout) throws InterruptedException {
        if (!waitFor(timeout, () -> sessionCount() > sessionsBefore)) {
            check(false, name + ": not reconnected");
            return;
        }
        final Session session = lastSession();
        waitForBurst(session);
        sleep(35_000);
        if (checkSession(name, session)) {
            synchronized (this) {
                if (session.stalePackets == 0) {
                    check(true, name + ": reconnected, nothing sent twice");
                }
            }
        }
    }

    private void testOutOfRange() throws InterruptedException {
        if (!app.ask("Out of range",
                "Last test, optional: leave the phone here and walk away with the band until the connection "
                        + "is lost, then come back. The screen shows what to do.\n\nReady?",
                "Start", "Skip")) {
            note("• Out of range: skipped");
            return;
        }
        final int offset = CLOCK_OFFSETS[QUICK_CONNECTS + LONG_BREAKS];
        clockOffsetMinutes = offset;
        final int before = sessionCount();
        app.status("Walk away with the band now.\n\nWait there for about a minute, then come back.");
        if (!waitFor(600_000, () -> !app.isConnected() || sessionCount() > before)) {
            check(false, "Out of range: connection was never lost");
            return;
        }
        app.status("The connection was lost. Come back to the phone.\n\nIt should reconnect on its own.");
        checkRecovery("Out of range", before, 600_000);
        if (sessionCount() > before) {
            noteFirstCommands("Out of range", lastSession());
            askClock("Out of range", offset);
        }
    }

    private void restoreClock() throws InterruptedException {
        app.status("Setting the right time again");
        final Session session = reconnect(4_000);
        if (session != null) {
            waitForBurst(session);
        }
        if (checkSession("Last connect", session)) {
            final boolean right = app.ask("Last connect",
                    "Does the band show the right time again, " + clock(0) + "?", "Yes", "No");
            check(right, "Last connect: clock " + (right ? "right" : "WRONG, reconnect the band to correct it"));
        }
    }

    /**
     * Lists commands that were not answered in a session, but in another one. The first commands after
     * the login are the interesting ones: setting the clock is the very first, and it has no answer.
     */
    private synchronized void addUnanswered() {
        final Set<Integer> answerable = new HashSet<>();
        final Set<String> never = new LinkedHashSet<>();
        for (final Session session : sessions) {
            answerable.addAll(session.replies);
        }
        int complete = 0;
        int counted = 0;
        for (int i = 0; i < sessions.size(); i++) {
            final Session session = sessions.get(i);
            if (session.batteryMillis < 0) {
                continue; // cut, or failed anyway
            }
            counted++;
            final List<String> missing = new ArrayList<>();
            for (final Map.Entry<Integer, String> request : session.requests.entrySet()) {
                if (!answerable.contains(request.getKey())) {
                    never.add(request.getValue());
                } else if (!session.replies.contains(request.getKey())) {
                    missing.add(request.getValue());
                }
            }
            if (missing.isEmpty()) {
                complete++;
            } else {
                note("• Login " + (i + 1) + ", ignored by the band: " + String.join(", ", missing));
            }
        }
        note("• Logins with all answers: " + complete + " of " + counted);
        LOG.info("SELFTEST never answered: {}", String.join(", ", never));
    }
}
