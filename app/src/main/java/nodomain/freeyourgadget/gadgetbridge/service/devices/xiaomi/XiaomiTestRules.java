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

import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTests.Test;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;
import nodomain.freeyourgadget.gadgetbridge.util.SignalHistory;
import nodomain.freeyourgadget.gadgetbridge.util.TransferStats;

/** FOR THIS FORK ONLY: decides which of the {@link XiaomiTests} worked. Most limits come from logs of two bands. */
public final class XiaomiTestRules {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiTestRules.class);

    private static final long DAY_MILLIS = 24 * 60 * 60_000L;

    /** Without the first commands before all others, it was 2 to 3 seconds. */
    private static final long MAX_FIRST_ANSWER_MILLIS = 2_000;
    /** A shorter connection may just have ended before the answer. */
    private static final long MIN_MISSING_ANSWER_MILLIS = 10_000;
    /** Going away with the band also ends the connection, so some losses are normal. */
    private static final int MAX_LOSSES = 3;
    private static final double MAX_STEP_DIFFERENCE = 0.01;
    private static final int MIN_FAR_DIFFERENCE_DB = 12;
    /** Next to the phone, it was -22 to -63 dBm. */
    private static final int MAX_FAR_DBM = -75;
    private static final int MIN_BATTERY_HOURS = 24;

    // Sports that are known already
    private static final int FREESTYLE = 0x08;
    private static final int JUMP_ROPE = 0x0E;

    private XiaomiTestRules() {
    }

    /** @param detail 0 for the values over time, 1 for the summary, 2 for the GPS track */
    record WorkoutFile(long startMillis, int sport, int detail, int bytes, boolean success) {
        /** Without GPS, the band sends a track that has no points. */
        boolean isEmptyTrack() {
            return detail == 2 && bytes <= 16;
        }
    }

    // After connecting

    static void onFirstAnswer(final GBDevice device, final long millis) {
        if (millis <= MAX_FIRST_ANSWER_MILLIS) {
            XiaomiTests.worked(device, Test.CONNECTING, String.format(Locale.ROOT, "After %.1f seconds", millis / 1000d));
        } else {
            XiaomiTests.problem(device, Test.CONNECTING, String.format(Locale.ROOT, "Only after %.1f seconds", millis / 1000d));
        }
    }

    static void onFirstAnswerMissing(final GBDevice device, final long millis) {
        if (millis >= MIN_MISSING_ANSWER_MILLIS) {
            XiaomiTests.problem(device, Test.CONNECTING, "No answer from the band");
        }
    }

    /** @param losses those that the app did not want */
    static void onConnections(final GBDevice device, final int ends, final int losses, final long seconds) {
        final String connections = " in " + ends + (ends == 1 ? " connection" : " connections");
        if (losses > MAX_LOSSES && losses * 3600L > seconds) {
            XiaomiTests.problem(device, Test.LOST, "Lost " + losses + " times" + connections);
        } else if (ends > 0) {
            XiaomiTests.worked(device, Test.LOST, (losses == 0 ? "None" : String.valueOf(losses)) + connections);
        }
    }

    static void onBattery(final GBDevice device, final int used, final double hours) {
        if (hours >= MIN_BATTERY_HOURS && used > 0) {
            XiaomiTests.worked(device, Test.BATTERY, String.format(Locale.ROOT, "%.1f%% a day", used / hours * 24));
        }
    }

    /** @param latestSeconds the time of the newest event */
    public static void onEventLog(final GBDevice device, final long latestSeconds) {
        // Without the right request, the band sent only events that were months old
        if (latestSeconds * 1000L > System.currentTimeMillis() - 3 * DAY_MILLIS) {
            XiaomiTests.worked(device, Test.EVENT_LOG, "New events arrived");
        }
    }

    // After a transfer

    static void onTransferFinished(final GBDevice device, final TransferStats stats, final int repeated, final List<WorkoutFile> workoutFiles) {
        if (!XiaomiTests.isSupported(device)) {
            return;
        }
        if (stats.getFailedFiles() > 0) {
            XiaomiTests.problem(device, Test.SPEED, stats.getFailedFiles() + " files did not arrive");
        } else if (stats.getBytes() > 0) {
            XiaomiTests.worked(device, Test.SPEED, stats.getBitsPerSecond() / 1000 + " kbit/s, "
                    + (repeated == 0 ? "no file repeated" : "files repeated: " + repeated));
        }

        // Until 30 December, this test also turned off an alarm. If only that failed, it did ring.
        final XiaomiTests.Result rings = XiaomiTests.get(device, Test.ALARM_RINGS);
        if (rings.state() == XiaomiTests.State.PROBLEM && rings.detail().equals("The app can't turn off an alarm")) {
            XiaomiTests.worked(device, Test.ALARM_RINGS, "Confirmed by you");
        }

        checkSignal(device, SignalHistory.load(device));
        checkWorkouts(device, workoutFiles);
        try {
            checkStoredData(device);
        } catch (final RuntimeException e) {
            // This must never disturb a transfer
            LOG.error("Failed to check the stored data", e);
        }
    }

    private static void checkStoredData(final GBDevice device) {
        final Long measured = XiaomiBandAccess.getLastHandMeasurement(device);
        if (measured != null && measured > XiaomiTests.getSince(device, Test.HAND_MEASURED)) {
            keep(device, Test.HAND_MEASURED, "Arrived, measured on " + DateTimeUtils.formatIsoDateTime(measured));
        }

        final XiaomiBandFeatureTest.Night night = new XiaomiBandAccess(device).getLastNight();
        if (night != null && night.heartRateMinutes > 0) {
            XiaomiTests.worked(device, Test.SLEEP_VALUES, night.spo2Minutes > 0 ? "Both arrived for the last night"
                    : "Heart rate arrived. SpO₂ is probably turned off.");
        } else if (night != null) {
            XiaomiTests.problem(device, Test.SLEEP_VALUES, "No heart rate for the last night");
        }
    }

    /** Something that was done once stays as it is, so that its date is the one of the test. */
    private static void keep(final GBDevice device, final Test test, final String detail) {
        if (XiaomiTests.get(device, test).state() != XiaomiTests.State.WORKED) {
            XiaomiTests.worked(device, test, detail);
        }
    }

    static void checkSignal(final GBDevice device, final List<SignalHistory.Entry> entries) {
        if (entries.isEmpty()) {
            return;
        }
        final int last = entries.get(entries.size() - 1).average();
        XiaomiTests.worked(device, Test.SIGNAL, last + " dBm, " + (last >= -70 ? "good" : last >= -85 ? "medium" : "weak"));

        final long since = XiaomiTests.getSince(device, Test.FAR_ROOM);
        SignalHistory.Entry near = null;
        SignalHistory.Entry far = null;
        for (final SignalHistory.Entry entry : entries) {
            if (entry.timestampMillis() < since) {
                continue;
            }
            near = near == null || entry.average() > near.average() ? entry : near;
            far = far == null || entry.average() < far.average() ? entry : far;
        }
        if (near == null) {
            return;
        }
        if (far.average() <= MAX_FAR_DBM && near.average() - far.average() >= MIN_FAR_DIFFERENCE_DB) {
            keep(device, Test.FAR_ROOM, String.format(
                    Locale.ROOT, "Near %d dBm and %d kbit/s, far %d dBm and %d kbit/s",
                    near.average(), near.kbitPerSecond(), far.average(), far.kbitPerSecond()
            ));
        } else {
            XiaomiTests.open(device, Test.FAR_ROOM, "The weakest was " + far.average() + " dBm, it needs " + MAX_FAR_DBM + " dBm or less");
        }
    }

    static void checkWorkouts(final GBDevice device, final List<WorkoutFile> files) {
        final Map<Long, List<WorkoutFile>> workouts = new TreeMap<>();
        for (final WorkoutFile file : files) {
            workouts.computeIfAbsent(file.startMillis, key -> new ArrayList<>()).add(file);
        }
        for (final Map.Entry<Long, List<WorkoutFile>> workout : workouts.entrySet()) {
            final int sport = workout.getValue().get(0).sport;
            final String problem = getProblem(workout.getValue());
            final String name = getName(sport);
            final boolean isNew = sport != FREESTYLE && sport != JUMP_ROPE && workout.getKey() > XiaomiTests.getSince(device, Test.NEW_SPORT);
            if (problem == null) {
                XiaomiTests.worked(device, Test.WORKOUTS, "Last one: " + name);
                if (isNew) {
                    keep(device, Test.NEW_SPORT, "Could read " + name);
                }
            } else {
                XiaomiTests.problem(device, Test.WORKOUTS, name + ": " + problem);
                if (isNew) {
                    XiaomiTests.problem(device, Test.NEW_SPORT, name + ": " + problem);
                }
            }
        }
    }

    @Nullable
    private static String getProblem(final List<WorkoutFile> files) {
        boolean hasSummary = false;
        boolean hasValues = false;
        for (final WorkoutFile file : files) {
            hasSummary |= file.detail == 1;
            hasValues |= file.detail == 0;
            if (!file.success && !file.isEmptyTrack()) {
                return "could not read the " + (file.detail == 0 ? "values over time" : file.detail == 1 ? "summary" : "GPS track");
            }
        }
        return !hasSummary ? "no summary" : !hasValues ? "no values over time" : null;
    }

    /** Only the sports that were seen in the code. The number helps with all others. */
    private static String getName(final int sport) {
        return switch (sport) {
            case 0x01 -> "running";
            case 0x02, 0x16 -> "walking";
            case 0x03 -> "treadmill";
            case 0x06, 0x17 -> "cycling";
            case 0x07 -> "indoor cycling";
            case FREESTYLE -> "freestyle";
            case 0x09 -> "swimming";
            case 0x0B -> "elliptical";
            case 0x0D -> "rowing";
            case JUMP_ROPE -> "jump rope";
            case 0x10 -> "HIIT";
            default -> "sport " + sport;
        };
    }

    /**
     * @param missing        minutes without data in the last days
     * @param stepDifference as a part of the steps of the day, or null if no day can be compared
     */
    static void onData(final GBDevice device, final int missing, @Nullable final Double stepDifference, final List<XiaomiDataChecks.Walk> walks) {
        if (missing <= 0) {
            XiaomiTests.worked(device, Test.MISSING, "None in 7 days");
        } else {
            XiaomiTests.problem(device, Test.MISSING, missing + " in 7 days. Was the band off?");
        }

        if (stepDifference != null && stepDifference <= MAX_STEP_DIFFERENCE) {
            XiaomiTests.worked(device, Test.STEPS, "Same as the total of the band");
        } else if (stepDifference != null) {
            XiaomiTests.problem(device, Test.STEPS, String.format(Locale.ROOT, "%.1f%% different from the band", stepDifference * 100));
        }

        if (!walks.isEmpty()) {
            final long counted = walks.stream().filter(XiaomiDataChecks.Walk::counts).count();
            final String text = counted + " of " + walks.size() + (walks.size() == 1 ? " walk" : " walks");
            // The pulse doesn't always rise enough, so one of two is fine
            if (counted * 2 >= walks.size()) {
                XiaomiTests.worked(device, Test.WALKS, text);
            } else {
                XiaomiTests.problem(device, Test.WALKS, "Only " + text);
            }
        }
    }
}
