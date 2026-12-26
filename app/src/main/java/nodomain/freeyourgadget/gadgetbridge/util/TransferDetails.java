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
import android.text.format.DateUtils;
import android.text.format.Formatter;

import androidx.annotation.NonNull;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.GenericItem;

/** The texts for a transfer, for the notification and for the details of the device. */
public final class TransferDetails {
    private TransferDetails() {
        // util class
    }

    /** @return files, size, speed and remaining time of a running transfer, as far as they are known */
    @NonNull
    public static String getProgress(@NonNull final Context context, @NonNull final TransferStats stats) {
        final long estimatedBytes = stats.getEstimatedBytes();
        final long bitsPerSecond = stats.getBitsPerSecond();
        final long remainingMillis = stats.getRemainingMillis();
        if (estimatedBytes < 0 || bitsPerSecond < 0 || remainingMillis < 0) {
            return context.getString(R.string.busy_task_progress_int, (long) stats.getEndedFiles(), (long) stats.getFiles());
        }
        return context.getString(
                R.string.transfer_progress,
                stats.getEndedFiles(),
                stats.getFiles(),
                Formatter.formatShortFileSize(context, stats.getBytes()),
                Formatter.formatShortFileSize(context, estimatedBytes),
                Math.round(bitsPerSecond / 1000f),
                formatDuration(remainingMillis)
        );
    }

    /**
     * Shows a finished transfer in the details of the device, until the next one.
     *
     * @param isEverything whether the device keeps its data after a transfer and sends all of it each time, so that the
     *                     transfer also tells how much is stored on it
     */
    public static void show(@NonNull final Context context,
                            @NonNull final GBDevice device,
                            @NonNull final TransferStats stats,
                            final boolean isEverything) {
        if (stats.getBytes() == 0) {
            return;
        }

        final String size = Formatter.formatShortFileSize(context, stats.getBytes());
        device.addDeviceInfo(new GenericItem(
                context.getString(R.string.transfer_last_title),
                context.getString(
                        R.string.transfer_last,
                        size,
                        formatDuration(stats.getDurationMillis()),
                        Math.round(Math.max(0, stats.getBitsPerSecond()) / 1000f)
                )
        ));

        if (isEverything) {
            device.addDeviceInfo(new GenericItem(
                    context.getString(R.string.transfer_stored_title),
                    context.getString(
                            // Files that did not arrive are still on the device, and their size is unknown
                            stats.getFailedFiles() > 0 ? R.string.transfer_stored_at_least : R.string.transfer_stored,
                            size, stats.getFiles(), stats.getDays()
                    )
            ));
        }
    }

    /** Rounded up, so that it doesn't show 0 seconds while there is still something to do. */
    private static String formatDuration(final long millis) {
        return DateUtils.formatElapsedTime((millis + 999) / 1000);
    }
}
