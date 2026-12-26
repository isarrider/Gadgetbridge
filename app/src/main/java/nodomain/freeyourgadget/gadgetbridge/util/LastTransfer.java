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
package nodomain.freeyourgadget.gadgetbridge.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.Formatter;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.GenericItem;

/**
 * The last finished transfer, for the details of the device. It is kept in the preferences of the device, so that it is
 * still there after a restart of the app.
 * <p>
 * Only the numbers are stored, not the text, so that it follows the language of the phone.
 */
public class LastTransfer {
    private static final Logger LOG = LoggerFactory.getLogger(LastTransfer.class);

    static final String PREF_LAST_TRANSFER = "last_transfer";
    /** From the time when this was only for Xiaomi. It was always shown as everything on the device. */
    static final String PREF_LAST_TRANSFER_OLD = "xiaomi_last_transfer";

    /// When it was finished
    private final long timestampMillis;
    private final long bytes;
    /// With the files that did not have to be transferred, since the phone already has them
    private final long storedBytes;
    private final long durationMillis;
    private final long bitsPerSecond;
    private final int files;
    private final int failedFiles;
    private final int days;
    /// Whether this was everything that is stored on the device
    private final boolean isEverything;

    LastTransfer(final long timestampMillis, final long bytes, final long durationMillis, final long bitsPerSecond,
                 final int files, final int failedFiles, final int days, final boolean isEverything) {
        this(timestampMillis, bytes, bytes, durationMillis, bitsPerSecond, files, failedFiles, days, isEverything);
    }

    /** @param files including those that did not have to be transferred */
    private LastTransfer(final long timestampMillis, final long bytes, final long storedBytes, final long durationMillis,
                         final long bitsPerSecond, final int files, final int failedFiles, final int days,
                         final boolean isEverything) {
        this.timestampMillis = timestampMillis;
        this.bytes = bytes;
        this.storedBytes = storedBytes;
        this.durationMillis = durationMillis;
        this.bitsPerSecond = bitsPerSecond;
        this.files = files;
        this.failedFiles = failedFiles;
        this.days = days;
        this.isEverything = isEverything;
    }

    static LastTransfer of(final TransferStats stats, final long timestampMillis, final boolean isEverything) {
        return new LastTransfer(
                timestampMillis, stats.getBytes(), stats.getStoredBytes(), stats.getDurationMillis(), stats.getBitsPerSecond(),
                stats.getStoredFiles(), stats.getFailedFiles(), stats.getDays(), isEverything
        );
    }

    /** @return the stored one, or null if there was no transfer yet */
    @Nullable
    private static LastTransfer load(final GBDevice device) {
        final SharedPreferences prefs = GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
        final String stored = prefs.getString(PREF_LAST_TRANSFER, prefs.getString(PREF_LAST_TRANSFER_OLD, null));
        if (stored == null) {
            return null;
        }
        try {
            final JSONObject json = new JSONObject(stored);
            return new LastTransfer(
                    json.getLong("timestamp"), json.getLong("bytes"), json.optLong("stored", json.getLong("bytes")), json.getLong("duration"), json.getLong("bitrate"),
                    json.getInt("files"), json.getInt("failed"), json.getInt("days"), json.optBoolean("everything", true)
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
                    .put("stored", storedBytes)
                    .put("duration", durationMillis)
                    .put("bitrate", bitsPerSecond)
                    .put("files", files)
                    .put("failed", failedFiles)
                    .put("days", days)
                    .put("everything", isEverything)
                    .toString();
            GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit().putString(PREF_LAST_TRANSFER, json).apply();
        } catch (final JSONException e) {
            LOG.warn("Failed to store the last transfer", e);
        }
    }

    /** Shows the stored transfer of a device that was not connected yet since the start of the app. */
    public static void restore(@NonNull final Context context, @NonNull final GBDevice device) {
        final LastTransfer lastTransfer = load(device);
        if (lastTransfer != null) {
            lastTransfer.show(context, device);
        }
    }

    /** Replaces the previous transfer in the details of the device. */
    void show(final Context context, final GBDevice device) {
        final String size = Formatter.formatShortFileSize(context, bytes);
        device.addDeviceInfo(new GenericItem(
                context.getString(R.string.transfer_last_title),
                context.getString(
                        R.string.transfer_last,
                        size,
                        TransferDetails.formatDuration(durationMillis),
                        Math.round(Math.max(0, bitsPerSecond) / 1000f),
                        DateTimeUtils.formatIsoDateTime(timestampMillis)
                )
        ));

        if (isEverything) {
            device.addDeviceInfo(new GenericItem(
                    context.getString(R.string.transfer_stored_title),
                    context.getString(
                            // Files that did not arrive are still on the device, and their size is unknown
                            failedFiles > 0 ? R.string.transfer_stored_at_least : R.string.transfer_stored,
                            Formatter.formatShortFileSize(context, storedBytes), files, days
                    )
            ));
        }
    }
}
