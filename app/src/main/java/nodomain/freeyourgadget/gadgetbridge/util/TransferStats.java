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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Size, speed and remaining time of a transfer of files from a device.
 * <p>
 * For devices that announce their files, but not how large they are. The size of the files that are
 * still missing is estimated from the files of the same kind that already arrived. This works well if
 * most files of a kind have the same size. The numbers of a finished transfer are exact.
 * <p>
 * Has no Android dependencies, the caller passes the time in. Synchronized, since the chunks arrive
 * on the Bluetooth thread, but timeouts on the main thread.
 */
public class TransferStats {
    /**
     * A longer time without any data is not part of the transfer. The connection was lost then, and
     * the transfer went on after the reconnect. Longer than the timeout for a file.
     */
    static final long MAX_GAP_MILLIS = 10_000L;

    /** Sum and count of the files of one kind that arrived completely. */
    private static class Kind {
        private int announced;
        private int ended;
        private int received;
        private long receivedBytes;
    }

    private final Map<Integer, Kind> kinds = new HashMap<>();
    /** The days for which there was data on the device, as days since the epoch. */
    private final Set<Long> days = new HashSet<>();

    private long startMillis = -1;
    private long endMillis = -1;
    private int files;
    private int endedFiles;
    private int failedFiles;
    /** Everything that was received, including files that arrived only in part. */
    private long bytes;

    /** Files that are on the device, but did not have to be transferred, since the phone already has them. */
    private int reusedFiles;
    private long reusedBytes;

    /** The file that is being received, or null between files. */
    private Kind current;
    private long currentBytes;
    /** Estimated from the number of chunks, or -1 before the first chunk. */
    private long currentTotalBytes = -1;

    /** Adds a file that the device announced. The first one starts the clock. */
    public synchronized void announce(final int kind, final long epochDay, final long nowMillis) {
        if (startMillis < 0) {
            startMillis = nowMillis;
            endMillis = nowMillis;
        }
        files++;
        days.add(epochDay);
        kind(kind).announced++;
    }

    /** Adds a file that is on the device, but does not have to be transferred. */
    public synchronized void addReusedFile(final long epochDay, final long fileBytes) {
        reusedFiles++;
        reusedBytes += fileBytes;
        days.add(epochDay);
    }

    public synchronized void startFile(final int kind) {
        endFile(false);
        current = kind(kind);
    }

    /**
     * Does not end the file after the last chunk, since the caller has to check it first.
     *
     * @param num   number of this chunk, starting at 1
     * @param total number of chunks of the file
     */
    public synchronized void addChunk(final int chunkBytes, final int num, final int total, final long nowMillis) {
        bytes += chunkBytes;
        final long gap = nowMillis - endMillis;
        if (startMillis >= 0 && gap > MAX_GAP_MILLIS) {
            startMillis += gap;
        }
        endMillis = nowMillis;
        if (current == null) {
            // A late chunk of a file that already timed out
            return;
        }
        currentBytes += chunkBytes;
        if (num > 0) {
            currentTotalBytes = currentBytes * Math.max(num, total) / num;
        }
    }

    /** Ends the current file, if any. Files that did not arrive completely, or with errors, count as failed. */
    public synchronized void endFile(final boolean complete) {
        if (current == null) {
            return;
        }
        current.ended++;
        endedFiles++;
        if (complete) {
            current.received++;
            current.receivedBytes += currentBytes;
        } else {
            failedFiles++;
        }
        current = null;
        currentBytes = 0;
        currentTotalBytes = -1;
    }

    /** Forgets the current file, if any. For files that will be transferred again, so they are not counted twice. */
    public synchronized void cancelFile() {
        current = null;
        currentBytes = 0;
        currentTotalBytes = -1;
    }

    public synchronized int getFiles() {
        return files;
    }

    /** Files that need no more waiting, whether they arrived or not. */
    public synchronized int getEndedFiles() {
        return endedFiles;
    }

    public synchronized int getFailedFiles() {
        return failedFiles;
    }

    public synchronized int getDays() {
        return days.size();
    }

    public synchronized long getBytes() {
        return bytes;
    }

    public synchronized int getReusedFiles() {
        return reusedFiles;
    }

    /** The files that were transferred and those that did not have to be. */
    public synchronized long getStoredBytes() {
        return bytes + reusedBytes;
    }

    public synchronized int getStoredFiles() {
        return files + reusedFiles;
    }

    /** From the first announced file to the last received chunk. */
    public synchronized long getDurationMillis() {
        return endMillis - startMillis;
    }

    /** Including the time that passes between the files, or -1 if unknown. */
    public synchronized long getBitsPerSecond() {
        final long duration = getDurationMillis();
        return bytes > 0 && duration > 0 ? bytes * 8 * 1000 / duration : -1;
    }

    /** @return the expected size of the whole transfer, or -1 before the first chunk arrived. */
    public synchronized long getEstimatedBytes() {
        int received = 0;
        long receivedBytes = 0;
        for (final Kind kind : kinds.values()) {
            received += kind.received;
            receivedBytes += kind.receivedBytes;
        }
        if (received == 0) {
            if (currentTotalBytes < 0) {
                return -1;
            }
            // The first file is a large one with many chunks. It is all there is to go by.
            received = 1;
            receivedBytes = currentTotalBytes;
        }

        double missing = 0;
        for (final Kind kind : kinds.values()) {
            // Kinds without any file so far are assumed to be as large as the average file
            final double average = kind.received > 0
                    ? (double) kind.receivedBytes / kind.received
                    : (double) receivedBytes / received;
            int waiting = kind.announced - kind.ended;
            if (kind == current) {
                waiting--;
                final double size = currentTotalBytes >= 0 ? currentTotalBytes : average;
                missing += Math.max(0, size - currentBytes);
            }
            missing += Math.max(0, waiting) * average;
        }
        return bytes + Math.round(missing);
    }

    /** @return the remaining time, or -1 if unknown. */
    public synchronized long getRemainingMillis() {
        final long estimated = getEstimatedBytes();
        if (estimated < 0 || bytes <= 0 || getDurationMillis() <= 0) {
            return -1;
        }
        return (estimated - bytes) * getDurationMillis() / bytes;
    }

    private Kind kind(final int kind) {
        Kind ret = kinds.get(kind);
        if (ret == null) {
            ret = new Kind();
            kinds.put(kind, ret);
        }
        return ret;
    }
}
