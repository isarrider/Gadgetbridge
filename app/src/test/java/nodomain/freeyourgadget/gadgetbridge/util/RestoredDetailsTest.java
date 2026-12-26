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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.GregorianCalendar;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.ItemWithDetails;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

/** What is still shown after a restart of the app, before the device is connected. */
public class RestoredDetailsTest extends TestBase {
    private static final long TIMESTAMP = 1_790_000_000_000L;
    private static final long HOUR = 60 * 60 * 1000L;

    private static GBDevice createDevice(final String address, final DeviceType type) {
        return new GBDevice(address, "Band", null, null, type);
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
    public void lastTransfer() {
        for (final DeviceType type : new DeviceType[]{DeviceType.MIBAND9ACTIVE, DeviceType.MIBAND5}) {
            final GBDevice before = createDevice("00:11:22:33:44:01", type);
            final LastTransfer transfer = new LastTransfer(TIMESTAMP, 176_000, 6_900, 204_058, 48, 2, 9, true);
            transfer.save(before);
            transfer.show(getContext(), before);
            final GBDevice after = restart(before);
            final String last = getInfo(after, R.string.transfer_last_title);
            assertEquals(getInfo(before, R.string.transfer_last_title), last);
            assertTrue(last, last.endsWith("00:07 (204 kbit/s), " + DateTimeUtils.formatIsoDateTime(TIMESTAMP)));
            assertTrue(getInfo(after, R.string.transfer_stored_title).startsWith("at least "));
        }

        // Each device has its own
        assertNull(getInfo(restart(createDevice("00:11:22:33:44:02", DeviceType.MIBAND9ACTIVE)), R.string.transfer_last_title));
    }

    @Test
    public void lastTransfer_fromTheXiaomiVersion() {
        final GBDevice device = createDevice("00:11:22:33:44:03", DeviceType.MIBAND9ACTIVE);
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit()
                .putString(LastTransfer.PREF_LAST_TRANSFER_OLD,
                        "{\"timestamp\":1790000000000,\"bytes\":176000,\"duration\":6900,\"bitrate\":204058,\"files\":48,\"failed\":0,\"days\":9}")
                .apply();
        assertNotNull(getInfo(restart(device), R.string.transfer_last_title));
        assertTrue(getInfo(restart(device), R.string.transfer_stored_title).endsWith("files: 48, days: 9"));
    }

    @Test
    public void lastTransfer_unreadable() {
        final GBDevice device = createDevice("00:11:22:33:44:04", DeviceType.MIBAND9ACTIVE);
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit()
                .putString(LastTransfer.PREF_LAST_TRANSFER, "{\"bytes\":1}").apply();
        assertNull(getInfo(restart(device), R.string.transfer_last_title));
    }

    @Test
    public void lastCharge_butNotTheRemainingTime() {
        final GBDevice before = createDevice("00:11:22:33:44:05", DeviceType.MIBAND5);
        final GregorianCalendar lastCharge = new GregorianCalendar();
        lastCharge.add(GregorianCalendar.DAY_OF_YEAR, -2);
        BatteryDetails.showLastCharge(getContext(), before, lastCharge);
        BatteryDetails.showRemaining(getContext(), before, 30 * HOUR);

        final GBDevice after = restart(before);
        assertEquals(DateTimeUtils.formatIsoDateTime(lastCharge.getTimeInMillis()), getInfo(after, R.string.battery_last_charged_title));
        assertNull(getInfo(after, R.string.battery_remaining_title));
    }
}
