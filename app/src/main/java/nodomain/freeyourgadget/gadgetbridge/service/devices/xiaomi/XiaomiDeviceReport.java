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
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.WireFormat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

import nodomain.freeyourgadget.gadgetbridge.BuildConfig;
import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.util.TransferStats;

/**
 * Collects what a device supports, and what the app does not understand yet, in a form that can be shared in public.
 * <p>
 * A log has health data, addresses and names, so nobody should publish it. This report is built the other way round. Nothing
 * is removed from it, because nothing personal gets in: it only stores numbers and the names of classes, which this class
 * chooses. Never add text that came from the device, the user or an exception. There are no dates and no counts of
 * commands either, since they would show when somebody sleeps or how many messages they get.
 */
public final class XiaomiDeviceReport {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiDeviceReport.class);

    private static final int FORMAT = 1;
    private static final String PREF = "xiaomi_device_report";
    private static final int MAX_TRANSFERS = 5;
    private static final int MAX_ERRORS = 20;
    /** The fields of a command that contain another message, see xiaomi.proto. */
    private static final Set<Integer> MESSAGE_FIELDS = Set.of(3, 4, 6, 9, 10, 12, 14, 19, 20, 22, 23, 24);

    public enum FileResult {
        READ("read"), NOT_READ("not read"), NO_PARSER("unknown kind");

        private final String text;

        FileResult(final String text) {
            this.text = text;
        }
    }

    private static final Map<String, XiaomiDeviceReport> REPORTS = new ConcurrentHashMap<>();

    /** What is known about one type of command. */
    private static final class Command {
        private boolean sent;
        private boolean received;
        private final Set<Integer> statuses = new TreeSet<>();
        /** Only the numbers of the fields: 1000 * field of the command + field of the message in it */
        private final Set<Integer> fields = new TreeSet<>();
    }

    /** What is known about one kind of file. */
    private static final class FileKind {
        private int minKilobytes = Integer.MAX_VALUE;
        private int maxKilobytes;
        private final Set<Integer> results = new TreeSet<>();
    }

    private final String address;
    private String firmware;
    private String protocol = "";
    /** By 1000 * type + subtype */
    private final TreeMap<Integer, Command> commands = new TreeMap<>();
    /** By type/subtype/detail type/version */
    private final TreeMap<String, FileKind> files = new TreeMap<>();
    private final Set<String> errors = new TreeSet<>();
    private final Set<Integer> intervals = new TreeSet<>();
    private final List<String> transfers = new ArrayList<>();

    private XiaomiDeviceReport(final String address) {
        this.address = address;
    }

    @NonNull
    public static XiaomiDeviceReport of(final GBDevice device) {
        final XiaomiDeviceReport report = REPORTS.computeIfAbsent(device.getAddress(), address -> {
            final XiaomiDeviceReport newReport = new XiaomiDeviceReport(address);
            newReport.load();
            return newReport;
        });
        report.setFirmware(device.getFirmwareVersion());
        return report;
    }

    @VisibleForTesting
    static void forgetAll() {
        REPORTS.clear();
    }

    /** Another firmware can support other things, so the report starts again. */
    private synchronized void setFirmware(@Nullable final String newFirmware) {
        if (newFirmware == null || newFirmware.equals(firmware)) {
            return;
        }
        if (firmware != null) {
            commands.clear();
            files.clear();
            errors.clear();
            intervals.clear();
            transfers.clear();
        }
        firmware = newFirmware;
    }

    // Collecting

    /** @param newProtocol a constant, never something from the device */
    synchronized void onProtocol(final String newProtocol) {
        protocol = newProtocol;
    }

    synchronized void onCommandSent(final int type, final int subtype) {
        getCommand(type, subtype).sent = true;
    }

    synchronized void onCommandReceived(final int type, final int subtype, @Nullable final Integer status, final byte[] bytes) {
        final Command command = getCommand(type, subtype);
        command.received = true;
        if (status != null) {
            command.statuses.add(status);
        }
        try {
            addFields(command.fields, CodedInputStream.newInstance(bytes));
        } catch (final IOException e) {
            LOG.warn("Failed to read the fields of {}/{}", type, subtype);
        }
    }

    private Command getCommand(final int type, final int subtype) {
        return commands.computeIfAbsent(type * 1000 + subtype, key -> new Command());
    }

    /**
     * Only looks at the message in the command, and not deeper. A text can look like a message, and its "fields" would then
     * depend on what is written there.
     */
    private static void addFields(final Set<Integer> fields, final CodedInputStream input) throws IOException {
        int tag;
        while ((tag = input.readTag()) != 0) {
            final int field = WireFormat.getTagFieldNumber(tag);
            if (MESSAGE_FIELDS.contains(field) && WireFormat.getTagWireType(tag) == WireFormat.WIRETYPE_LENGTH_DELIMITED) {
                final CodedInputStream message = CodedInputStream.newInstance(input.readByteArray());
                int messageTag;
                while ((messageTag = message.readTag()) != 0) {
                    final int messageField = WireFormat.getTagFieldNumber(messageTag);
                    if (messageField < 1000) {
                        fields.add(field * 1000 + messageField);
                    }
                    message.skipField(messageTag);
                }
            } else {
                input.skipField(tag);
            }
        }
    }

    public synchronized void onFile(final XiaomiActivityFileId fileId, final int length, final FileResult result, @Nullable final Exception exception) {
        final String kind = String.format(
                Locale.ROOT, "%d/%d/%d v%d", fileId.getTypeCode(), fileId.getSubtypeCode(), fileId.getDetailTypeCode(), fileId.getVersion()
        );
        final FileKind file = files.computeIfAbsent(kind, key -> new FileKind());
        // Rounded, since the exact size of a night would show how long it was
        final int kilobytes = roundUp((length + 999) / 1000);
        file.minKilobytes = Math.min(file.minKilobytes, kilobytes);
        file.maxKilobytes = Math.max(file.maxKilobytes, kilobytes);
        file.results.add(result.ordinal());
        if (exception != null) {
            addError(kind + ": " + describe(exception));
        }
    }

    /** 1, 2, 5, 10, 20, 50 and so on */
    private static int roundUp(final int value) {
        int step = 1;
        while (true) {
            for (final int factor : new int[]{1, 2, 5}) {
                if (value <= factor * step) {
                    return factor * step;
                }
            }
            step *= 10;
        }
    }

    public synchronized void onDamagedFile() {
        addError("a file arrived with a wrong checksum");
    }

    private void addError(final String error) {
        if (errors.size() < MAX_ERRORS) {
            errors.add(error);
        }
    }

    /** Without the message of the exception, since it can contain data. */
    private static String describe(final Exception exception) {
        for (final StackTraceElement element : exception.getStackTrace()) {
            if (element.getClassName().startsWith("nodomain.")) {
                final String className = element.getClassName();
                return String.format(
                        Locale.ROOT, "%s in %s.%s:%d", exception.getClass().getSimpleName(),
                        className.substring(className.lastIndexOf('.') + 1), element.getMethodName(), element.getLineNumber()
                );
            }
        }
        return exception.getClass().getSimpleName();
    }

    /** @param interval in units of 1.25 ms */
    synchronized void onConnectionInterval(final int interval) {
        if (intervals.size() < MAX_ERRORS) {
            intervals.add(interval);
        }
    }

    public synchronized void onTransfer(final TransferStats stats, final int largestRequest, final int repeated) {
        transfers.add(String.format(
                Locale.ROOT, "%d kB in about %d s, %d kbit/s, up to %d files at once, %d repeated, %d failed",
                roundUp((int) (stats.getBytes() / 1000)), roundUp((int) (stats.getDurationMillis() / 1000)), stats.getBitsPerSecond() / 1000,
                largestRequest, repeated, stats.getFailedFiles()
        ));
        while (transfers.size() > MAX_TRANSFERS) {
            transfers.remove(0);
        }
        save();
    }

    // Storing

    synchronized void save() {
        try {
            final JSONObject json = new JSONObject();
            json.put("format", FORMAT);
            json.put("firmware", firmware);
            json.put("protocol", protocol);
            final JSONArray jsonCommands = new JSONArray();
            for (final Map.Entry<Integer, Command> entry : commands.entrySet()) {
                final Command command = entry.getValue();
                jsonCommands.put(new JSONObject()
                        .put("id", entry.getKey())
                        .put("sent", command.sent)
                        .put("received", command.received)
                        .put("statuses", new JSONArray(command.statuses))
                        .put("fields", new JSONArray(command.fields)));
            }
            json.put("commands", jsonCommands);
            final JSONArray jsonFiles = new JSONArray();
            for (final Map.Entry<String, FileKind> entry : files.entrySet()) {
                final FileKind file = entry.getValue();
                jsonFiles.put(new JSONObject()
                        .put("kind", entry.getKey())
                        .put("min", file.minKilobytes)
                        .put("max", file.maxKilobytes)
                        .put("results", new JSONArray(file.results)));
            }
            json.put("files", jsonFiles);
            json.put("errors", new JSONArray(errors));
            json.put("intervals", new JSONArray(intervals));
            json.put("transfers", new JSONArray(transfers));
            getPrefs().edit().putString(PREF, json.toString()).apply();
        } catch (final JSONException e) {
            LOG.error("Failed to store the device report", e);
        }
    }

    private synchronized void load() {
        final String stored = getPrefs().getString(PREF, null);
        if (stored == null) {
            return;
        }
        try {
            final JSONObject json = new JSONObject(stored);
            if (json.optInt("format") != FORMAT) {
                return;
            }
            firmware = json.has("firmware") ? json.getString("firmware") : null;
            protocol = json.getString("protocol");
            final JSONArray jsonCommands = json.getJSONArray("commands");
            for (int i = 0; i < jsonCommands.length(); i++) {
                final JSONObject jsonCommand = jsonCommands.getJSONObject(i);
                final Command command = new Command();
                command.sent = jsonCommand.getBoolean("sent");
                command.received = jsonCommand.getBoolean("received");
                addInts(command.statuses, jsonCommand.getJSONArray("statuses"));
                addInts(command.fields, jsonCommand.getJSONArray("fields"));
                commands.put(jsonCommand.getInt("id"), command);
            }
            final JSONArray jsonFiles = json.getJSONArray("files");
            for (int i = 0; i < jsonFiles.length(); i++) {
                final JSONObject jsonFile = jsonFiles.getJSONObject(i);
                final FileKind file = new FileKind();
                file.minKilobytes = jsonFile.getInt("min");
                file.maxKilobytes = jsonFile.getInt("max");
                addInts(file.results, jsonFile.getJSONArray("results"));
                files.put(jsonFile.getString("kind"), file);
            }
            addStrings(errors, json.getJSONArray("errors"));
            addInts(intervals, json.getJSONArray("intervals"));
            addStrings(transfers, json.getJSONArray("transfers"));
        } catch (final JSONException e) {
            LOG.error("Failed to read the stored device report", e);
        }
    }

    private static void addInts(final Collection<Integer> target, final JSONArray source) throws JSONException {
        for (int i = 0; i < source.length(); i++) {
            target.add(source.getInt(i));
        }
    }

    private static void addStrings(final Collection<String> target, final JSONArray source) throws JSONException {
        for (int i = 0; i < source.length(); i++) {
            target.add(source.getString(i));
        }
    }

    private SharedPreferences getPrefs() {
        return GBApplication.getDeviceSpecificSharedPrefs(address);
    }

    // Showing

    public synchronized boolean isEmpty() {
        return commands.isEmpty() && files.isEmpty();
    }

    /** @return the whole report. It is in English, because developers are supposed to read it. */
    @NonNull
    public synchronized String toText(final GBDevice device) {
        save();
        final StringBuilder text = new StringBuilder();
        text.append("Gadgetbridge device report, format ").append(FORMAT).append('\n');
        text.append("App: ").append(BuildConfig.VERSION_NAME).append(" (").append(BuildConfig.GIT_HASH_SHORT).append(")\n");
        text.append("Android: SDK ").append(Build.VERSION.SDK_INT).append('\n');
        text.append("Device: ").append(device.getType().name())
                .append(", model ").append(clean(device.getModel()))
                .append(", firmware ").append(clean(firmware)).append('\n');
        text.append("Connection: ").append(protocol.isEmpty() ? "unknown" : protocol);
        if (!intervals.isEmpty()) {
            text.append(", intervals in ms:");
            for (final int interval : intervals) {
                text.append(String.format(Locale.ROOT, " %.2f", interval * 1.25));
            }
        }
        text.append("\n");

        text.append("\nFeatures:");
        final Set<String> features = new TreeSet<>();
        for (final Map.Entry<String, ?> pref : getPrefs().getAll().entrySet()) {
            // Only the name of a setting that is chosen in the code
            if (pref.getKey().matches("feat_[a-z0-9_]+") && Boolean.TRUE.equals(pref.getValue())) {
                features.add(pref.getKey().substring("feat_".length()));
            }
        }
        text.append(features.isEmpty() ? " none" : " " + String.join(", ", features)).append('\n');

        final List<String> unanswered = new ArrayList<>();
        text.append("\nCommands from the device (type/subtype: fields):\n");
        for (final Map.Entry<Integer, Command> entry : commands.entrySet()) {
            final Command command = entry.getValue();
            final String id = entry.getKey() / 1000 + "/" + entry.getKey() % 1000;
            if (!command.received) {
                unanswered.add(id);
                continue;
            }
            text.append(id).append(command.fields.isEmpty() ? ": no content" : ":");
            for (final int field : command.fields) {
                text.append(' ').append(field / 1000).append('.').append(field % 1000);
            }
            if (!command.statuses.isEmpty()) {
                text.append(", status ").append(command.statuses);
            }
            text.append(command.sent ? "" : ", not asked for").append('\n');
        }
        text.append("\nSent without an answer: ").append(unanswered.isEmpty() ? "none" : String.join(", ", unanswered)).append('\n');

        text.append("\nFiles (type/subtype/detail version):\n");
        for (final Map.Entry<String, FileKind> entry : files.entrySet()) {
            final FileKind file = entry.getValue();
            text.append(entry.getKey()).append(": up to ").append(file.minKilobytes);
            if (file.maxKilobytes != file.minKilobytes) {
                text.append(" or ").append(file.maxKilobytes);
            }
            text.append(" kB");
            for (final int result : file.results) {
                text.append(", ").append(FileResult.values()[result].text);
            }
            text.append('\n');
        }

        text.append("\nTransfers:\n");
        for (final String transfer : transfers) {
            text.append(transfer).append('\n');
        }
        text.append("\nErrors:\n");
        for (final String error : errors) {
            text.append(error).append('\n');
        }
        if (errors.isEmpty()) {
            text.append("none\n");
        }
        return text.toString();
    }

    /** These two come from the device. They should be something like M2435B1 and 2.4.152. */
    private static String clean(@Nullable final String value) {
        return value != null && value.matches("[A-Za-z0-9._-]{1,16}") ? value : "unknown";
    }
}
