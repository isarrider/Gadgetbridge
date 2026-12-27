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

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Alarms;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.util.TransferStats;

/**
 * Answers open questions about a band without any help of the user, see PROTOCOL.md in the fork.
 * <p>
 * The results are remembered, and all of them are written to the log after each transfer. So any log has everything that
 * was found out so far. Search for "Band check". They contain numbers and times of alarms, but no health data, no names and
 * no addresses.
 */
public class XiaomiBandChecks {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiBandChecks.class);

    private static final String PREF_PREFIX = "xiaomi_band_check_";
    private static final String PREF_CONFIRMED = PREF_PREFIX + "confirmed_files";

    /** Which confirmed files the band offers again. */
    static final String FILES = "files";
    static final String SPEED = "speed";
    /** How long the connection stays fast after a transfer. */
    static final String CONNECTION = "connection";
    /** What the command 17/7 means. */
    static final String ALARMS = "alarms";
    /** How much could be calculated for each night. */
    static final String SLEEP = "sleep";
    static final String WORKOUTS = "workouts";
    private static final String[] CHECKS = {FILES, SPEED, CONNECTION, ALARMS, SLEEP, WORKOUTS};

    private static final int MAX_LINES = 6;
    /** Fast is 18.75 ms and slow is 48.75 ms with the Smart Band 9 Active. */
    private static final double MAX_FAST_INTERVAL_MILLIS = 30;
    private static final long CONNECTION_CHECK_MILLIS = 10 * 60_000L;
    private static final long MIN_ALARM_CHECK_INTERVAL_MILLIS = 3000;
    private static final int MAX_ALARM_CHECKS = 20;

    private final Supplier<GBDevice> deviceSupplier;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final List<XiaomiActivityFileId> offered = new ArrayList<>();
    private boolean offeredPast;
    private final Set<String> confirmed = new HashSet<>();
    private int parsed;
    private final List<String> notParsed = new ArrayList<>();

    /** Or 0 if the phone did not report it */
    private double connectionIntervalMillis;
    /** Each interval since the start of the transfer, and when it came */
    private final List<String> intervals = new ArrayList<>();
    private long transferStartMillis;
    private int connectionLatency;
    /** Or -1 if the connection is not being watched */
    private long transferEndMillis = -1;

    @Nullable
    private Alarms alarms;
    private boolean alarmCheckPending;
    private long lastAlarmCheckMillis = -MIN_ALARM_CHECK_INTERVAL_MILLIS;
    private int alarmChecks;

    XiaomiBandChecks(final Supplier<GBDevice> deviceSupplier) {
        this.deviceSupplier = deviceSupplier;
    }

    // Files

    public synchronized void onFilesOffered(final boolean past, final List<XiaomiActivityFileId> fileIds) {
        if (!past) {
            offered.clear();
            confirmed.clear();
            notParsed.clear();
            parsed = 0;
            intervals.clear();
            transferStartMillis = SystemClock.elapsedRealtime();
            addInterval();
        }
        offeredPast = past;
        offered.addAll(fileIds);
    }

    public synchronized void onFileConfirmed(final XiaomiActivityFileId fileId) {
        confirmed.add(toHex(fileId));
    }

    public synchronized void onFileParsed(final XiaomiActivityFileId fileId, final byte[] data, final boolean success) {
        if (success) {
            parsed++;
        } else {
            notParsed.add(getKind(fileId) + " v" + fileId.getVersion());
        }
        if (fileId.getType() == XiaomiActivityFileId.Type.SPORTS) {
            // The bytes after the ID say which values are valid
            addLine(WORKOUTS, String.format(
                    Locale.ROOT, "%s, %s v%d: %d bytes, valid %s, %s", format(fileId.getTimestamp()), getKind(fileId), fileId.getVersion(),
                    data.length, GB.hexdump(Arrays.copyOfRange(data, Math.min(8, data.length), Math.min(16, data.length))),
                    success ? "could be read" : "could not be read"
            ));
        }
    }

    /**
     * @param largestRequest how many files the band was asked for at once
     * @param repeated       how many of them did not arrive, and were asked for again
     */
    public synchronized void onTransferFinished(final TransferStats stats, final int largestRequest, final int repeated, final long phoneMillis) {
        final SharedPreferences prefs = getPrefs();
        final String before = prefs.getString(PREF_CONFIRMED, "");
        if (offeredPast && !before.isEmpty()) {
            addLine(FILES, now() + ": " + compare(new HashSet<>(Arrays.asList(before.split(","))), offered));
        }
        if (offeredPast) {
            prefs.edit().putString(PREF_CONFIRMED, String.join(",", confirmed)).apply();
        }

        addLine(SPEED, String.format(
                Locale.ROOT,
                "%s: %d files (up to %d at once, %d repeated, %d failed), %d bytes in %d ms, %d kbit/s. %d files from the phone in %d ms. %d could be read%s. Intervals: %s",
                now(), stats.getFiles(), largestRequest, repeated, stats.getFailedFiles(), stats.getBytes(), stats.getDurationMillis(),
                stats.getBitsPerSecond() / 1000, stats.getReusedFiles(), phoneMillis, parsed,
                notParsed.isEmpty() ? "" : ", but not " + notParsed, String.join(", ", intervals)
        ));

        watchConnection();
        writeToLog();
    }

    /** Compares the files that were confirmed in the last transfer with the ones that the band offers now. */
    @VisibleForTesting
    static String compare(final Set<String> confirmedBefore, final List<XiaomiActivityFileId> offered) {
        final TreeMap<String, int[]> kinds = new TreeMap<>();
        final TreeMap<String, Long> oldest = new TreeMap<>();
        final Set<String> offeredHex = new HashSet<>();
        for (final XiaomiActivityFileId fileId : offered) {
            offeredHex.add(toHex(fileId));
            final int[] counts = kinds.computeIfAbsent(getKind(fileId), key -> new int[4]);
            counts[confirmedBefore.contains(toHex(fileId)) ? 0 : 1]++;
            oldest.merge(getKind(fileId), fileId.getTimestamp().getTime(), Math::min);
        }
        for (final String hex : confirmedBefore) {
            if (!offeredHex.contains(hex)) {
                final XiaomiActivityFileId fileId = XiaomiActivityFileId.from(GB.hexStringToByteArray(hex));
                final int[] counts = kinds.computeIfAbsent(getKind(fileId), key -> new int[4]);
                counts[2]++;
                final Long oldestOffered = oldest.get(getKind(fileId));
                if (oldestOffered != null && fileId.getTimestamp().getTime() < oldestOffered) {
                    counts[3]++;
                }
            }
        }
        final List<String> texts = new ArrayList<>();
        for (final String kind : kinds.keySet()) {
            final int[] counts = kinds.get(kind);
            texts.add(String.format(
                    Locale.ROOT, "%s: %d again, %d new, %d gone (%d of them older than all others)",
                    kind, counts[0], counts[1], counts[2], counts[3]
            ));
        }
        return String.join("; ", texts);
    }

    private static String getKind(final XiaomiActivityFileId fileId) {
        final String name = switch (fileId.getTypeCode() << 16 | fileId.getSubtypeCode() << 8 | fileId.getDetailTypeCode()) {
            case 0x000000 -> "minutes";
            case 0x000001 -> "summaries";
            case 0x000800 -> "sleep";
            default -> null;
        };
        return name != null ? name : (fileId.getType() == XiaomiActivityFileId.Type.SPORTS ? "workout " : "kind ")
                + fileId.getSubtypeCode() + "/" + fileId.getDetailTypeCode();
    }

    private static String toHex(final XiaomiActivityFileId fileId) {
        return GB.hexdump(fileId.toBytes());
    }

    // Connection

    /** @param interval in units of 1.25 ms */
    public synchronized void onConnectionUpdated(final int interval, final int latency) {
        connectionIntervalMillis = interval * 1.25;
        connectionLatency = latency;
        addInterval();
        LOG.debug("Connection interval: {} ms, latency {}", connectionIntervalMillis, latency);
        if (transferEndMillis >= 0 && isSlow()) {
            stopWatching("slow again");
        }
    }

    private void addInterval() {
        if (connectionIntervalMillis > 0 && intervals.size() < MAX_LINES) {
            intervals.add(String.format(
                    Locale.ROOT, "%.2f ms after %.1f s", connectionIntervalMillis,
                    (SystemClock.elapsedRealtime() - transferStartMillis) / 1000d
            ));
        }
    }

    public synchronized void onDisconnect() {
        if (transferEndMillis >= 0) {
            stopWatching("connection ended, it was still fast");
        }
        connectionIntervalMillis = 0;
        alarmCheckPending = false;
        alarmChecks = 0;
        alarms = null;
    }

    private boolean isSlow() {
        return connectionIntervalMillis > MAX_FAST_INTERVAL_MILLIS;
    }

    private void watchConnection() {
        handler.removeCallbacksAndMessages(null);
        transferEndMillis = -1;
        if (connectionIntervalMillis == 0) {
            addLine(CONNECTION, now() + ": the phone does not report the interval");
        } else if (isSlow()) {
            addLine(CONNECTION, now() + ": slow at the end of the transfer already, " + getConnection());
        } else {
            transferEndMillis = SystemClock.elapsedRealtime();
            handler.postDelayed(() -> {
                synchronized (this) {
                    if (transferEndMillis >= 0) {
                        stopWatching("still fast");
                    }
                }
            }, CONNECTION_CHECK_MILLIS);
        }
    }

    private void stopWatching(final String result) {
        handler.removeCallbacksAndMessages(null);
        final long seconds = (SystemClock.elapsedRealtime() - transferEndMillis) / 1000;
        transferEndMillis = -1;
        addLine(CONNECTION, now() + ": " + result + " " + seconds + " s after the transfer, " + getConnection());
        writeToLog();
    }

    private String getConnection() {
        return String.format(Locale.ROOT, "every %.2f ms, can skip %d", connectionIntervalMillis, connectionLatency);
    }

    // Alarms

    /**
     * The band sent 17/7, which has no content.
     *
     * @return whether to ask the band for its alarms, to see if they changed
     */
    public synchronized boolean onScheduleChanged() {
        final long now = SystemClock.elapsedRealtime();
        if (alarms == null || now - lastAlarmCheckMillis < MIN_ALARM_CHECK_INTERVAL_MILLIS || alarmChecks >= MAX_ALARM_CHECKS) {
            return false;
        }
        lastAlarmCheckMillis = now;
        alarmChecks++;
        alarmCheckPending = true;
        return true;
    }

    public synchronized void onAlarms(final Alarms newAlarms) {
        final Alarms before = alarms;
        alarms = newAlarms;
        if (!alarmCheckPending || before == null) {
            return;
        }
        alarmCheckPending = false;
        final List<String> changes = new ArrayList<>();
        for (int i = 0; i < Math.max(before.getAlarmCount(), newAlarms.getAlarmCount()); i++) {
            final String from = i < before.getAlarmCount() ? toText(before.getAlarm(i)) : "none";
            final String to = i < newAlarms.getAlarmCount() ? toText(newAlarms.getAlarm(i)) : "none";
            if (!from.equals(to)) {
                changes.add("[" + from + "] is now [" + to + "]");
            }
        }
        addLine(ALARMS, now() + ": 17/7, " + (changes.isEmpty() ? "alarms are the same" : String.join(", ", changes)));
        if (!changes.isEmpty()) {
            writeToLog();
        }
    }

    private static String toText(final Object message) {
        return message.toString().replaceAll("#.*", "").replaceAll("\\s+", " ").trim();
    }

    // Sleep

    public static void onSleepFile(final GBDevice device, final int bedTime, final int wakeupTime, final boolean complete, final boolean awake,
                                   final int heartbeats, final int breathingRates, final int hrvValues, final int movementMinutes) {
        // The same night can come several times, so its line is replaced
        addLine(device, SLEEP, format(new Date(bedTime * 1000L)), String.format(
                Locale.ROOT, ", %d minutes: %d heartbeats, breathing rate for %d minutes, HRV for %d, movement for %d%s%s",
                (wakeupTime - bedTime) / 60, heartbeats, breathingRates, hrvValues, movementMinutes, awake ? ", finished" : ", not finished",
                complete ? "" : ", damaged"
        ));
    }

    // Results

    private void addLine(final String check, final String line) {
        addLine(deviceSupplier.get(), check, line, "");
    }

    /** Replaces a line with the same start. Otherwise, the oldest line has to go. */
    private static synchronized void addLine(final GBDevice device, final String check, final String start, final String rest) {
        final SharedPreferences prefs = GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
        final List<String> lines = getLines(device, check);
        lines.removeIf(line -> line.startsWith(start));
        lines.add(start + rest);
        while (lines.size() > MAX_LINES) {
            lines.remove(0);
        }
        prefs.edit().putString(PREF_PREFIX + check, String.join("\n", lines)).apply();
    }

    @NonNull
    @VisibleForTesting
    static List<String> getLines(final GBDevice device, final String check) {
        final String lines = GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).getString(PREF_PREFIX + check, "");
        return lines.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(lines.split("\n")));
    }

    private void writeToLog() {
        final GBDevice device = deviceSupplier.get();
        final SharedPreferences prefs = getPrefs();
        // To tell several bands apart
        final String id = String.format(Locale.ROOT, "%02X", device.getAddress().hashCode() & 0xff);
        LOG.info(
                "Band check {}: firmware {}, breathing score {} and {}, keeps its files {}", id, device.getFirmwareVersion(),
                prefs.getBoolean(XiaomiPreferences.FEAT_SLEEP_BREATHING_SCORE, false) ? "supported" : "not supported",
                prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_HEARTRATE_SLEEP_BREATHING_QUALITY_MONITORING, false) ? "on" : "off",
                XiaomiPreferences.keepActivityDataOnDevice(device) ? "on" : "off"
        );
        for (final String check : CHECKS) {
            for (final String line : getLines(device, check)) {
                LOG.info("Band check {}: {}: {}", id, check, line);
            }
        }
    }

    private SharedPreferences getPrefs() {
        return GBApplication.getDeviceSpecificSharedPrefs(deviceSupplier.get().getAddress());
    }

    private static String now() {
        return format(new Date());
    }

    private static String format(final Date date) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(date);
    }
}
