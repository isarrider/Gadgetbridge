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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TransferStatsTest {
    private static final int DETAILS = 1;
    private static final int SUMMARY = 2;

    private final TransferStats stats = new TransferStats();

    private void receive(final int kind, final int bytes, final long nowMillis) {
        stats.startFile(kind);
        stats.addChunk(bytes, 1, 1, nowMillis);
        stats.endFile(true);
    }

    @Test
    public void nothingIsEstimatedBeforeTheFirstFile() {
        stats.announce(DETAILS, 1, 1000);
        stats.startFile(DETAILS);

        assertEquals(-1, stats.getEstimatedBytes());
        assertEquals(-1, stats.getRemainingMillis());
        assertEquals(-1, stats.getBitsPerSecond());
    }

    @Test
    public void estimatesFromFilesOfTheSameKind() {
        for (int i = 0; i < 4; i++) {
            stats.announce(DETAILS, 1, 0);
        }
        stats.announce(SUMMARY, 1, 0);
        stats.announce(SUMMARY, 2, 0);

        receive(DETAILS, 3000, 250);
        receive(SUMMARY, 100, 310);

        // 3 more details with 3000 bytes each and one more summary with 100 bytes
        assertEquals(3100 + 9100, stats.getEstimatedBytes());
        assertEquals(80_000, stats.getBitsPerSecond());
        assertEquals(910, stats.getRemainingMillis());
        assertEquals(2, stats.getDays());
    }

    @Test
    public void usesTheChunksOfTheCurrentFile() {
        stats.announce(DETAILS, 1, 0);
        stats.announce(DETAILS, 1, 0);
        receive(DETAILS, 1000, 100);

        // A larger file than the one before
        stats.startFile(DETAILS);
        stats.addChunk(1000, 1, 4, 200);

        assertEquals(1000 + 4000, stats.getEstimatedBytes());
        assertEquals(1, stats.getEndedFiles());
    }

    /** For example the GPS track of a workout, when there is nothing else to transfer. */
    @Test
    public void estimatesFromTheFirstChunkOfALargeFile() {
        stats.announce(DETAILS, 1, 0);
        stats.startFile(DETAILS);
        stats.addChunk(1000, 1, 10, 100);

        assertEquals(10_000, stats.getEstimatedBytes());
        assertEquals(900, stats.getRemainingMillis());
    }

    @Test
    public void lostConnectionIsNotPartOfTheDuration() {
        stats.announce(DETAILS, 1, 0);
        stats.announce(DETAILS, 1, 0);
        receive(DETAILS, 1000, 1000);
        // Gone for an hour
        receive(DETAILS, 1000, 3_601_000);
        assertEquals(1000, stats.getDurationMillis());

        // A file that timed out after 5 seconds is still part of it
        stats.announce(DETAILS, 1, 3_601_000);
        receive(DETAILS, 1000, 3_607_000);
        assertEquals(7000, stats.getDurationMillis());
    }

    @Test
    public void finishedTransferIsExact() {
        stats.announce(DETAILS, 1, 1000);
        // The device announces older files a bit later
        receive(DETAILS, 2900, 1200);
        stats.announce(SUMMARY, 1, 1300);
        receive(SUMMARY, 100, 2000);

        assertEquals(2, stats.getFiles());
        assertEquals(2, stats.getEndedFiles());
        assertEquals(0, stats.getFailedFiles());
        assertEquals(3000, stats.getBytes());
        assertEquals(3000, stats.getEstimatedBytes());
        assertEquals(1000, stats.getDurationMillis());
        assertEquals(24_000, stats.getBitsPerSecond());
        assertEquals(0, stats.getRemainingMillis());
    }

    @Test
    public void timedOutFilesAreNotWaitedFor() {
        stats.announce(DETAILS, 1, 0);
        stats.announce(DETAILS, 1, 0);
        receive(DETAILS, 1000, 100);
        stats.startFile(DETAILS);
        stats.addChunk(500, 1, 2, 200);
        stats.endFile(false);

        assertEquals(1, stats.getFailedFiles());
        assertEquals(1500, stats.getEstimatedBytes());
        assertEquals(0, stats.getRemainingMillis());

        // Late, after the timeout
        stats.addChunk(500, 2, 2, 5300);
        assertEquals(2, stats.getEndedFiles());
        assertEquals(1, stats.getFailedFiles());
    }

    /** For example with a wrong checksum. */
    @Test
    public void damagedFilesCountAsFailed() {
        stats.announce(DETAILS, 1, 0);
        stats.announce(DETAILS, 1, 0);
        receive(DETAILS, 1000, 100);
        stats.startFile(DETAILS);
        stats.addChunk(700, 1, 1, 200);
        stats.endFile(false);

        assertEquals(2, stats.getEndedFiles());
        assertEquals(1, stats.getFailedFiles());
        assertEquals(1700, stats.getBytes());
    }

    /** Numbers of a real Smart Band 9 Active: 43 files with about 2.9 kB in 12 seconds. */
    @Test
    public void estimateIsGoodAfterAFewFiles() {
        final int files = 43;
        for (int i = 0; i < files; i++) {
            stats.announce(DETAILS, i / 6, 0);
        }
        for (int i = 1; i <= 5; i++) {
            receive(DETAILS, 2880, i * 260L);
        }

        assertEquals(files * 2880, stats.getEstimatedBytes());
        assertTrue(Math.abs(stats.getRemainingMillis() - (files - 5) * 260L) < 10);
    }
}
