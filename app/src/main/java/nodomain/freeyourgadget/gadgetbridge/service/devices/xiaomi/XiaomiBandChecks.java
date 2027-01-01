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

import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.IntSummaryStatistics;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Alarms;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services.XiaomiHealthService;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.util.SignalHistory;
import nodomain.freeyourgadget.gadgetbridge.util.TransferStats;

/**
 * Answers open questions about a band without any help of the user, see PROTOCOL.md in the fork.
 * <p>
 * The results are remembered, and all of them are written to the log after each transfer. So any log has everything that
 * was found out so far. Search for "Band check". They contain numbers, times and alarms, but no names and no addresses. There
 * is no health data either, only differences such as how much faster the pulse is while walking.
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
    /** How fast the battery gets empty with which settings. */
    static final String BATTERY = "battery";
    /** How often the connection is lost, and why. */
    static final String LOST = "lost connections";
    /** Whether data is missing, see {@link XiaomiDataChecks}. */
    static final String DATA = "data";
    static final String INTENSITY = "intensity";
    /** Whether brisk walks count as active minutes. */
    static final String WALKS = "walks";
    /** How often the band ignores the first commands after the login. */
    static final String FIRST_COMMANDS = "first commands";
    private static final String[] CHECKS = {
            FILES, SPEED, CONNECTION, ALARMS, SLEEP, WORKOUTS, BATTERY, LOST, DATA, INTENSITY, WALKS, FIRST_COMMANDS
    };

    private static final String PREF_BATTERY = PREF_PREFIX + "battery_state";
    private static final String PREF_LOST = PREF_PREFIX + "lost_state";
    private static final String PREF_FIRST_COMMANDS = PREF_PREFIX + "first_commands_state";

    private static final String ENDED_BY_APP = "by the app";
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
    /**
     * Since the last transfer. The band sends a workout as soon as it ends if there is a connection, so these can come before the
     * next transfer starts.
     */
    private final List<XiaomiTestRules.WorkoutFile> workoutFiles = new ArrayList<>();

    /** Or 0 if the phone did not report it */
    private double connectionIntervalMillis;
    /** Each interval since the start of the transfer, and when it came */
    private final List<String> intervals = new ArrayList<>();
    /** In dBm, as the phone receives the band during the transfer */
    private IntSummaryStatistics signal = new IntSummaryStatistics();
    private long transferStartMillis;
    private int connectionLatency;
    /** Or -1 if the connection is not being watched */
    private long transferEndMillis = -1;

    @Nullable
    private Alarms alarms;
    private boolean alarmCheckPending;
    private long lastAlarmCheckMillis = -MIN_ALARM_CHECK_INTERVAL_MILLIS;
    private int alarmChecks;

    /** Or -1 if there is no connection */
    private long connectedMillis = -1;
    /** Or -1 if the result of this login was written already */
    private long loginMillis = -1;
    private long ignoredAfterMillis = -1;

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
            signal = new IntSummaryStatistics();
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
            workoutFiles.add(new XiaomiTestRules.WorkoutFile(
                    fileId.getTimestamp().getTime(), fileId.getSubtypeCode(), fileId.getDetailTypeCode(), data.length, success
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
                "%s: %d files (up to %d at once, %d repeated, %d failed), %d bytes in %d ms, %d kbit/s. %d files from the phone in %d ms. %d could be read%s. Signal: %s. Intervals: %s",
                now(), stats.getFiles(), largestRequest, repeated, stats.getFailedFiles(), stats.getBytes(), stats.getDurationMillis(),
                stats.getBitsPerSecond() / 1000, stats.getReusedFiles(), phoneMillis, parsed,
                notParsed.isEmpty() ? "" : ", but not " + notParsed, getSignal(), String.join(", ", intervals)
        ));

        if (signal.getCount() > 0) {
            SignalHistory.add(GBApplication.getContext(), deviceSupplier.get(), new SignalHistory.Entry(
                    System.currentTimeMillis(), (int) Math.round(signal.getAverage()), signal.getMin(), signal.getMax(),
                    (int) (Math.max(0, stats.getBitsPerSecond()) / 1000)
            ));
        }

        XiaomiDataChecks.run(deviceSupplier.get(), (check, start, rest) -> addLine(deviceSupplier.get(), check, start, rest));
        XiaomiTestRules.onTransferFinished(deviceSupplier.get(), stats, repeated, workoutFiles);
        workoutFiles.clear();
        XiaomiAlarmSlotTest.onTransferFinished(deviceSupplier.get());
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

    /** @param rssi in dBm. It is about the band only, nobody knows how well the band receives the phone. */
    public synchronized void onSignalStrength(final int rssi) {
        // 127 means that it is not available
        if (rssi < 0) {
            signal.accept(rssi);
        }
    }

    private String getSignal() {
        if (signal.getCount() == 0) {
            return "unknown";
        }
        return String.format(
                Locale.ROOT, "%.0f dBm (%d to %d, %d values)",
                signal.getAverage(), signal.getMin(), signal.getMax(), signal.getCount()
        );
    }

    private void addInterval() {
        if (connectionIntervalMillis > 0 && intervals.size() < MAX_LINES) {
            intervals.add(String.format(
                    Locale.ROOT, "%.2f ms after %.1f s", connectionIntervalMillis,
                    (SystemClock.elapsedRealtime() - transferStartMillis) / 1000d
            ));
        }
    }

    /** Also called if the app ends the connection. */
    public synchronized void onDisconnect() {
        endConnection(ENDED_BY_APP);
        if (loginMillis >= 0) {
            XiaomiTestRules.onFirstAnswerMissing(deviceSupplier.get(), SystemClock.elapsedRealtime() - loginMillis);
            addFirstCommands("never answered");
        }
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

    /** The settings that the band has reported, after the app has stored them */
    void onCommandHandled(final XiaomiProto.Command cmd) {
        if (cmd.getType() != XiaomiHealthService.COMMAND_TYPE) {
            return;
        }
        if (cmd.getHealth().hasSpo2()) {
            XiaomiSettingsTest.onSpo2(deviceSupplier.get(), cmd.getHealth().getSpo2());
        }
        if (cmd.getHealth().hasHeartRate()) {
            XiaomiSettingsTest.onHeartRate(deviceSupplier.get(), cmd.getHealth().getHeartRate());
            XiaomiAlarmSlotTest.onSettings(deviceSupplier.get());
        }
    }

    public synchronized void onAlarms(final Alarms newAlarms) {
        final Alarms before = alarms;
        alarms = newAlarms;
        XiaomiAlarmSlotTest.onAlarms(deviceSupplier.get());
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

    // Battery

    /** @param lastChargeMillis when the last charge ended, or 0 if the band did not say it */
    public synchronized void onBattery(final int level, final long lastChargeMillis) {
        if (level <= 0) {
            return;
        }
        final long now = System.currentTimeMillis();
        final String settings = getBatterySettings();
        try {
            JSONObject state = new JSONObject(getPrefs().getString(PREF_BATTERY, "{}"));
            if (state.length() == 0 || level > state.getInt("last") || lastChargeMillis > state.getLong("start")
                    || !settings.equals(state.getString("settings"))) {
                // Charged, or something else is turned on now, so this can't be compared with before
                state = new JSONObject().put("start", now).put("level", level).put("settings", settings);
            }
            state.put("last", level);
            getPrefs().edit().putString(PREF_BATTERY, state.toString()).apply();

            final double hours = (now - state.getLong("start")) / 3_600_000d;
            final int used = state.getInt("level") - level;
            addLine(deviceSupplier.get(), BATTERY, format(new Date(state.getLong("start"))), String.format(
                    Locale.ROOT, ": %d%% to %d%% in %.1f hours%s. %s", state.getInt("level"), level, hours,
                    hours < 1 ? "" : String.format(Locale.ROOT, ", %.2f%% an hour", used / hours), settings
            ));
            XiaomiTestRules.onBattery(deviceSupplier.get(), used, hours);
        } catch (final JSONException e) {
            LOG.error("Failed to check the battery", e);
        }
    }

    private String getBatterySettings() {
        final SharedPreferences prefs = getPrefs();
        return "Breathing score " + onOff(prefs, DeviceSettingsPreferenceConst.PREF_HEARTRATE_SLEEP_BREATHING_QUALITY_MONITORING)
                + ", SpO2 all day " + onOff(prefs, DeviceSettingsPreferenceConst.PREF_SPO2_ALL_DAY_MONITORING)
                // In seconds. 0 is off and -1 is smart.
                + ", heart rate interval " + prefs.getString(DeviceSettingsPreferenceConst.PREF_HEARTRATE_MEASUREMENT_INTERVAL, "unknown");
    }

    private static String onOff(final SharedPreferences prefs, final String key) {
        return prefs.getBoolean(key, false) ? "on" : "off";
    }

    // Lost connections

    public synchronized void onConnected() {
        connectedMillis = SystemClock.elapsedRealtime();
        try {
            final JSONObject state = getLostState();
            final long lost = state.optLong("lost");
            if (lost > 0) {
                state.put("longest", Math.max(state.optLong("longest"), (System.currentTimeMillis() - lost) / 1000));
                state.remove("lost");
                storeLostState(state);
            }
        } catch (final JSONException e) {
            LOG.error("Failed to check the lost connections", e);
        }
    }

    /** @param status the reason, from Android */
    public synchronized void onConnectionLost(final int status) {
        endConnection(switch (status) {
            case 0 -> "0 normal";
            case 8 -> "8 timeout";
            case 19 -> "19 by the band";
            case 22 -> "22 by the phone";
            default -> String.valueOf(status);
        });
    }

    private void endConnection(final String reason) {
        if (connectedMillis < 0) {
            return;
        }
        final long seconds = (SystemClock.elapsedRealtime() - connectedMillis) / 1000;
        connectedMillis = -1;
        try {
            final JSONObject state = getLostState();
            state.put("seconds", state.optLong("seconds") + seconds);
            final JSONObject reasons = state.has("reasons") ? state.getJSONObject("reasons") : new JSONObject();
            reasons.put(reason, reasons.optInt(reason) + 1);
            state.put("reasons", reasons);
            if (!reason.equals(ENDED_BY_APP)) {
                state.put("lost", System.currentTimeMillis());
            }
            storeLostState(state);
        } catch (final JSONException e) {
            LOG.error("Failed to check the lost connections", e);
        }
    }

    private JSONObject getLostState() throws JSONException {
        final JSONObject state = new JSONObject(getPrefs().getString(PREF_LOST, "{}"));
        if (!state.has("since")) {
            state.put("since", now());
        }
        return state;
    }

    private void storeLostState(final JSONObject state) throws JSONException {
        getPrefs().edit().putString(PREF_LOST, state.toString()).apply();
        final List<String> reasons = new ArrayList<>();
        int ends = 0;
        int losses = 0;
        if (state.has("reasons")) {
            final JSONObject counts = state.getJSONObject("reasons");
            for (final Iterator<String> keys = counts.keys(); keys.hasNext(); ) {
                final String reason = keys.next();
                reasons.add(counts.getInt(reason) + "x " + reason);
                ends += counts.getInt(reason);
                losses += reason.equals(ENDED_BY_APP) ? 0 : counts.getInt(reason);
            }
        }
        Collections.sort(reasons);
        addLine(deviceSupplier.get(), LOST, "since " + state.getString("since"), String.format(
                Locale.ROOT, ": connected for %.1f hours, ended %s. Longest time until the next connection after it was lost: %d s",
                state.optLong("seconds") / 3600d, reasons.isEmpty() ? "never" : String.join(", ", reasons), state.optLong("longest")
        ));
        XiaomiTestRules.onConnections(deviceSupplier.get(), ends, losses, state.optLong("seconds"));
    }

    // First commands

    public synchronized void onLogin() {
        loginMillis = SystemClock.elapsedRealtime();
        ignoredAfterMillis = -1;
    }

    /** The app repeats the first commands now. */
    public synchronized void onFirstCommandsIgnored() {
        if (loginMillis >= 0) {
            ignoredAfterMillis = SystemClock.elapsedRealtime() - loginMillis;
        }
    }

    public synchronized void onFirstAnswer() {
        if (loginMillis >= 0) {
            XiaomiTestRules.onFirstAnswer(deviceSupplier.get(), SystemClock.elapsedRealtime() - loginMillis);
            addFirstCommands("answered " + (SystemClock.elapsedRealtime() - loginMillis) + " ms after the login");
        }
    }

    private void addFirstCommands(final String result) {
        loginMillis = -1;
        final String[] counts = getPrefs().getString(PREF_FIRST_COMMANDS, "0,0").split(",");
        final int ignored = Integer.parseInt(counts[0]) + (ignoredAfterMillis >= 0 ? 1 : 0);
        final int all = Integer.parseInt(counts[1]) + 1;
        getPrefs().edit().putString(PREF_FIRST_COMMANDS, ignored + "," + all).apply();
        addLine(FIRST_COMMANDS, String.format(
                Locale.ROOT, "%s: %s, %s. Ignored in %d of %d connections", now(), result,
                ignoredAfterMillis >= 0 ? "repeated after " + ignoredAfterMillis + " ms" : "not repeated", ignored, all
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
        final String id = getId(device);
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
        if (XiaomiTests.isSupported(device)) {
            for (final String line : XiaomiTests.describe(device)) {
                LOG.info("Test {}: {}", id, line);
            }
        }
    }

    /** To tell several bands apart in the log, without their address. */
    static String getId(final GBDevice device) {
        return String.format(Locale.ROOT, "%02X", device.getAddress().hashCode() & 0xff);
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
