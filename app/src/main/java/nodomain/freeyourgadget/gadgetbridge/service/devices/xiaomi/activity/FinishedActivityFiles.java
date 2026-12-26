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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity;

import android.content.SharedPreferences;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.btle.BLETypeConversions;
import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;
import nodomain.freeyourgadget.gadgetbridge.util.FileUtils;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * Finds the activity files that don't have to be transferred again, because the phone already has them.
 * <p>
 * Some devices keep their files after a transfer and send all of them again each time. The app stores each file it
 * receives. If such a file is finished, it can be read from the phone instead. It is then handled exactly like a
 * received one, so nothing is missing in the database, even after it was restored from an older backup.
 * <p>
 * A file has to meet all of these conditions, or else it is transferred as usual:
 * <ul>
 *     <li>It is one of the kinds that need the most time: the data of each minute, or sleep.</li>
 *     <li>It started more than a day ago, but not more than 30 days. Older ones can come from a wrong clock.</li>
 *     <li>It was received at least twice, with at least a day in between, and was the same each time. So it was not still
 *     being written.</li>
 *     <li>The last time was less than a week ago. So each file is still transferred once in a while.</li>
 *     <li>The file on the phone has the right ID and checksum, and is the same one that was received.</li>
 * </ul>
 */
class FinishedActivityFiles {
    private static final Logger LOG = LoggerFactory.getLogger(FinishedActivityFiles.class);

    static final String PREF_FINISHED_FILES = "xiaomi_finished_files";

    private static final long MIN_UNCHANGED_MILLIS = DateUtils.DAY_IN_MILLIS;
    private static final long MIN_AGE_MILLIS = DateUtils.DAY_IN_MILLIS;
    private static final long MAX_AGE_MILLIS = 30 * DateUtils.DAY_IN_MILLIS;
    private static final long MAX_REUSE_MILLIS = DateUtils.WEEK_IN_MILLIS;

    /** What is known about a file from the times when it was received. */
    private static class Entry {
        private final int checksum;
        private final int size;
        /** When this content was received for the first and for the last time. */
        private final long firstMillis;
        private final long lastMillis;

        private Entry(final int checksum, final int size, final long firstMillis, final long lastMillis) {
            this.checksum = checksum;
            this.size = size;
            this.firstMillis = firstMillis;
            this.lastMillis = lastMillis;
        }
    }

    private final GBDevice device;
    private final Map<String, Entry> entries = new HashMap<>();

    FinishedActivityFiles(@NonNull final GBDevice device) {
        this.device = device;
        load();
    }

    /** Remembers a file that was received from the device, with a valid checksum. */
    void onReceived(@NonNull final XiaomiActivityFileId fileId, @NonNull final byte[] data, final long nowMillis) {
        if (!isSupported(fileId)) {
            return;
        }
        final String key = getKey(fileId);
        final int checksum = getChecksum(data);
        final Entry previous = entries.get(key);
        final boolean isSame = previous != null && previous.checksum == checksum && previous.size == data.length
                // Or else the clock of the phone was changed
                && previous.firstMillis <= nowMillis;
        entries.put(key, new Entry(checksum, data.length, isSame ? previous.firstMillis : nowMillis, nowMillis));
        save(nowMillis);
    }

    /** @return the content of the file if it does not have to be transferred, or null */
    @Nullable
    byte[] read(@NonNull final XiaomiActivityFileId fileId, @Nullable final File file, final long nowMillis) {
        final Entry entry = entries.get(getKey(fileId));
        if (entry == null || file == null || !isSupported(fileId)) {
            return null;
        }

        final long age = nowMillis - fileId.getTimestamp().getTime();
        final long sinceLast = nowMillis - entry.lastMillis;
        if (age < MIN_AGE_MILLIS || age > MAX_AGE_MILLIS
                || entry.lastMillis - entry.firstMillis < MIN_UNCHANGED_MILLIS
                || sinceLast < 0 || sinceLast >= MAX_REUSE_MILLIS) {
            return null;
        }

        if (!file.isFile() || file.length() != entry.size) {
            LOG.warn("{} is not on the phone any more, or has another size", fileId);
            return null;
        }
        try {
            final byte[] data = FileUtils.readAll(file);
            if (data.length != entry.size
                    || data.length < 13
                    || !Arrays.equals(Arrays.copyOf(data, 7), fileId.toBytes())
                    || getChecksum(data) != entry.checksum
                    || CheckSums.getCRC32(data, 0, data.length - 4) != entry.checksum) {
                LOG.warn("{} is damaged on the phone", fileId);
                return null;
            }
            return data;
        } catch (final IOException e) {
            LOG.warn("Failed to read {} from the phone", fileId, e);
            return null;
        }
    }

    private static boolean isSupported(final XiaomiActivityFileId fileId) {
        return fileId.getType() == XiaomiActivityFileId.Type.ACTIVITY
                && fileId.getDetailType() == XiaomiActivityFileId.DetailType.DETAILS
                && (fileId.getSubtype() == XiaomiActivityFileId.Subtype.ACTIVITY_DAILY
                || fileId.getSubtype() == XiaomiActivityFileId.Subtype.ACTIVITY_SLEEP);
    }

    private static String getKey(final XiaomiActivityFileId fileId) {
        return GB.hexdump(fileId.toBytes());
    }

    /** The checksum that the device calculated, at the end of the file. */
    private static int getChecksum(final byte[] data) {
        return BLETypeConversions.toUint32(data, data.length - 4);
    }

    private void load() {
        final String stored = getPrefs().getString(PREF_FINISHED_FILES, null);
        if (stored == null) {
            return;
        }
        try {
            final JSONObject json = new JSONObject(stored);
            for (final Iterator<String> it = json.keys(); it.hasNext(); ) {
                final String key = it.next();
                final JSONArray values = json.getJSONArray(key);
                entries.put(key, new Entry(values.getInt(0), values.getInt(1), values.getLong(2), values.getLong(3)));
            }
        } catch (final JSONException e) {
            // Everything is transferred again then
            LOG.warn("Failed to read the finished files", e);
            entries.clear();
        }
    }

    private void save(final long nowMillis) {
        // Those that are gone from the device
        entries.values().removeIf(entry -> nowMillis - entry.lastMillis > MAX_AGE_MILLIS);
        try {
            final JSONObject json = new JSONObject();
            for (final Map.Entry<String, Entry> e : entries.entrySet()) {
                final Entry entry = e.getValue();
                json.put(e.getKey(), new JSONArray()
                        .put(entry.checksum)
                        .put(entry.size)
                        .put(entry.firstMillis)
                        .put(entry.lastMillis));
            }
            getPrefs().edit().putString(PREF_FINISHED_FILES, json.toString()).apply();
        } catch (final JSONException e) {
            LOG.warn("Failed to store the finished files", e);
        }
    }

    private SharedPreferences getPrefs() {
        return GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
    }
}
