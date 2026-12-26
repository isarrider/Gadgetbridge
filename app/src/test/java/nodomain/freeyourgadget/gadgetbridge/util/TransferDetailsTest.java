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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.ItemWithDetails;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class TransferDetailsTest extends TestBase {
    private final GBDevice device = new GBDevice("00:11:22:33:44:55", "Band", null, null, DeviceType.MIBAND5);
    private final TransferStats stats = new TransferStats();

    private String getInfo(final int title) {
        final ItemWithDetails info = device.getDeviceInfo(getContext().getString(title));
        return info != null ? info.getDetails() : null;
    }

    /** Two files of 50 kB in 4 seconds. */
    private void transfer(final boolean complete) {
        stats.announce(1, 100, 0);
        stats.announce(1, 101, 0);
        stats.startFile(1);
        stats.addChunk(50_000, 1, 1, 2000);
        stats.endFile(true);
        stats.startFile(1);
        stats.addChunk(50_000, 1, complete ? 1 : 2, 4000);
        stats.endFile(complete);
    }

    @Test
    public void progress_startsWithTheFiles() {
        stats.announce(1, 100, 0);
        stats.announce(1, 101, 0);
        // Nothing else is known yet
        assertEquals(getContext().getString(R.string.busy_task_progress_int, 0L, 2L), TransferDetails.getProgress(getContext(), stats));

        stats.startFile(1);
        stats.addChunk(50_000, 1, 1, 2000);
        stats.endFile(true);
        final String progress = TransferDetails.getProgress(getContext(), stats);
        assertTrue(progress, progress.startsWith("File 1 of 2, "));
        assertTrue(progress, progress.endsWith(", 200 kbit/s, about 00:02 left"));
    }

    @Test
    public void lastTransfer() {
        transfer(true);
        TransferDetails.show(getContext(), device, stats, false);
        final String last = getInfo(R.string.transfer_last_title);
        // The time of the transfer is at the end
        assertTrue(last, last.matches(".* in 00:04 \\(200 kbit/s\\), \\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d"));
        // The device deletes its data after the transfer
        assertNull(getInfo(R.string.transfer_stored_title));
    }

    @Test
    public void storedOnDevice() {
        transfer(true);
        TransferDetails.show(getContext(), device, stats, true);
        final String stored = getInfo(R.string.transfer_stored_title);
        assertTrue(stored, stored.endsWith(", files: 2, days: 2"));
    }

    @Test
    public void storedOnDevice_withAMissingFile() {
        transfer(false);
        TransferDetails.show(getContext(), device, stats, true);
        final String stored = getInfo(R.string.transfer_stored_title);
        assertTrue(stored, stored.startsWith("at least "));
    }

    @Test
    public void nothingIsShownWithoutData() {
        TransferDetails.show(getContext(), device, stats, true);
        assertNull(getInfo(R.string.transfer_last_title));
        assertNull(getInfo(R.string.transfer_stored_title));
    }
}
