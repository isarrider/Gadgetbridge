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

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateUtils;
import android.text.format.Formatter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.GenericItem;

/**
 * The last finished transfer of activity data, for the details of the device. It is kept in the
 * preferences of the device, so that it is still there after a restart of the app.
 * <p>
 * Only the numbers are stored, not the text, so that it follows the language and the time format of the phone.
 */
public class XiaomiLastTransfer {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiLastTransfer.class);

    @VisibleForTesting
    static final String PREF_LAST_TRANSFER = "xiaomi_last_transfer";

    /// When it was finished
    private final long timestampMillis;
    private final long bytes;
    private final long durationMillis;
    private final long bitsPerSecond;
    private final int files;
    private final int failedFiles;
    private final int days;

    XiaomiLastTransfer(final long timestampMillis, final long bytes, final long durationMillis, final long bitsPerSecond,
                       final int files, final int failedFiles, final int days) {
        this.timestampMillis = timestampMillis;
        this.bytes = bytes;
        this.durationMillis = durationMillis;
        this.bitsPerSecond = bitsPerSecond;
        this.files = files;
        this.failedFiles = failedFiles;
        this.days = days;
    }

    static XiaomiLastTransfer of(final XiaomiTransferStats stats, final long timestampMillis) {
        return new XiaomiLastTransfer(
                timestampMillis, stats.getBytes(), stats.getDurationMillis(), stats.getBitsPerSecond(),
                stats.getFiles(), stats.getFailedFiles(), stats.getDays()
        );
    }

    /** @return the stored one, or null if there was no transfer yet */
    @Nullable
    static XiaomiLastTransfer load(final GBDevice device) {
        final String stored = getPreferences(device).getString(PREF_LAST_TRANSFER, null);
        if (stored == null) {
            return null;
        }
        try {
            final JSONObject json = new JSONObject(stored);
            return new XiaomiLastTransfer(
                    json.getLong("timestamp"), json.getLong("bytes"), json.getLong("duration"), json.getLong("bitrate"),
                    json.getInt("files"), json.getInt("failed"), json.getInt("days")
            );
        } catch (final JSONException e) {
            LOG.warn("Failed to read the last transfer", e);
            return null;
        }
    }

    void save(final GBDevice device) {
        try {
            final String json = new JSONObject()
                    .put("timestamp", timestampMillis)
                    .put("bytes", bytes)
                    .put("duration", durationMillis)
                    .put("bitrate", bitsPerSecond)
                    .put("files", files)
                    .put("failed", failedFiles)
                    .put("days", days)
                    .toString();
            getPreferences(device).edit().putString(PREF_LAST_TRANSFER, json).apply();
        } catch (final JSONException e) {
            LOG.warn("Failed to store the last transfer", e);
        }
    }

    private static SharedPreferences getPreferences(final GBDevice device) {
        return GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
    }

    /** Adds the stored transfer to the details of a device that was not connected yet since the start of the app. */
    public static void restore(@NonNull final GBDevice device, @NonNull final Context context) {
        final XiaomiLastTransfer lastTransfer = load(device);
        if (lastTransfer != null) {
            lastTransfer.show(device, context);
        }
    }

    /** Replaces the previous transfer in the details of the device. */
    void show(final GBDevice device, final Context context) {
        final String size = Formatter.formatShortFileSize(context, bytes);
        final String summary = context.getString(
                R.string.activity_transfer_summary,
                size,
                DateUtils.formatElapsedTime((durationMillis + 999) / 1000),
                Math.round(Math.max(0, bitsPerSecond) / 1000f),
                DateUtils.formatDateTime(
                        context,
                        timestampMillis,
                        DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH
                )
        );
        // Everything that the device has stored. The Smart Band 9 Active keeps its files after they are
        // acked and sends all of them again each time. It doesn't report its capacity.
        final String stored = context.getString(
                // Files that did not arrive are still on the device, and their size is unknown
                failedFiles > 0 ? R.string.activity_transfer_stored_at_least : R.string.activity_transfer_stored,
                size, files, days
        );
        device.addDeviceInfo(new GenericItem(context.getString(R.string.activity_transfer_summary_title), summary));
        device.addDeviceInfo(new GenericItem(context.getString(R.string.activity_transfer_stored_title), stored));
    }
}
