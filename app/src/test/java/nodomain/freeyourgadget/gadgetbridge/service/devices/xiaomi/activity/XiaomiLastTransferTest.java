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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.text.format.DateUtils;

import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.ItemWithDetails;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class XiaomiLastTransferTest extends TestBase {
    private static final long TIMESTAMP = 1_790_000_000_000L;

    private static GBDevice createBand(final String address) {
        return new GBDevice(address, "Band", null, null, DeviceType.MIBAND9ACTIVE);
    }

    /** What happens at the start of the app: the devices are created from the database. */
    private GBDevice restart(final GBDevice device) {
        return device.getDeviceCoordinator().createDevice(DBHelper.getDevice(device, daoSession), device.getType());
    }

    private String getInfo(final GBDevice device, final int title) {
        final ItemWithDetails info = device.getDeviceInfo(getContext().getString(title));
        return info != null ? info.getDetails() : null;
    }

    @Test
    public void isStillThereAfterARestart() {
        final GBDevice before = createBand("00:11:22:33:44:01");
        final XiaomiLastTransfer transfer = new XiaomiLastTransfer(TIMESTAMP, 176_000, 6_900, 204_058, 48, 0, 9);
        transfer.save(before);
        transfer.show(before, getContext());

        final String summary = getInfo(before, R.string.activity_transfer_summary_title);
        assertNotNull(summary);
        assertTrue(summary, summary.contains("00:07 (204 kbit/s)"));
        // The time of the transfer is at the end
        assertTrue(summary, summary.endsWith(", " + DateUtils.formatDateTime(
                getContext(), TIMESTAMP, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH)));

        final GBDevice after = restart(before);
        assertEquals(summary, getInfo(after, R.string.activity_transfer_summary_title));
        final String stored = getInfo(after, R.string.activity_transfer_stored_title);
        assertEquals(getInfo(before, R.string.activity_transfer_stored_title), stored);
        assertTrue(stored, stored.endsWith("files: 48, days: 9"));
    }

    @Test
    public void eachDeviceHasItsOwn() {
        new XiaomiLastTransfer(TIMESTAMP, 176_000, 6_900, 204_058, 48, 0, 9).save(createBand("00:11:22:33:44:01"));
        final GBDevice other = restart(createBand("00:11:22:33:44:02"));
        assertNull(getInfo(other, R.string.activity_transfer_summary_title));
        assertNull(getInfo(other, R.string.activity_transfer_stored_title));
    }

    @Test
    public void missingFilesAreRemembered() {
        final GBDevice device = createBand("00:11:22:33:44:01");
        new XiaomiLastTransfer(TIMESTAMP, 176_000, 6_900, 204_058, 48, 2, 9).save(device);
        final String stored = getInfo(restart(device), R.string.activity_transfer_stored_title);
        assertTrue(stored, stored.startsWith("at least "));
    }

    @Test
    public void unreadableValue_isIgnored() {
        final GBDevice device = createBand("00:11:22:33:44:01");
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit()
                .putString(XiaomiLastTransfer.PREF_LAST_TRANSFER, "{\"bytes\":1}").apply();
        assertNull(getInfo(restart(device), R.string.activity_transfer_summary_title));
    }
}
