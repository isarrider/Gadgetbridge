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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.ItemWithDetails;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;

public class XiaomiLastChargeTest extends TestBase {
    private static final long TIMESTAMP = 1_790_000_000_000L;

    private static GBDevice createBand(final String address) {
        return new GBDevice(address, "Band", null, null, DeviceType.MIBAND9ACTIVE);
    }

    /** What happens at the start of the app: the devices are created from the database. */
    private GBDevice restart(final GBDevice device) {
        return device.getDeviceCoordinator().createDevice(DBHelper.getDevice(device, daoSession), device.getType());
    }

    private String getLastCharge(final GBDevice device) {
        final ItemWithDetails info = device.getDeviceInfo(getContext().getString(R.string.battery_last_charged_title));
        return info != null ? info.getDetails() : null;
    }

    @Test
    public void onlyTheTimeIsStillThereAfterARestart() {
        final GBDevice device = createBand("00:11:22:33:44:01");
        XiaomiLastCharge.update(device, getContext(), TIMESTAMP, "about 8 days left");
        assertEquals(DateTimeUtils.formatIsoDateTime(TIMESTAMP) + ", about 8 days left", getLastCharge(device));

        final GBDevice restarted = restart(device);
        assertEquals(DateTimeUtils.formatIsoDateTime(TIMESTAMP), getLastCharge(restarted));

        // The next battery level replaces it
        XiaomiLastCharge.update(restarted, getContext(), TIMESTAMP + 60_000, null);
        assertEquals(DateTimeUtils.formatIsoDateTime(TIMESTAMP + 60_000), getLastCharge(restarted));
    }

    @Test
    public void eachDeviceHasItsOwn() {
        XiaomiLastCharge.update(createBand("00:11:22:33:44:01"), getContext(), TIMESTAMP, null);
        assertNull(getLastCharge(restart(createBand("00:11:22:33:44:02"))));
    }
}
