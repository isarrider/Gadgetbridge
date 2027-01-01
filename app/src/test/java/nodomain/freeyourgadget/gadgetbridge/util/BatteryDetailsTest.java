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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.GregorianCalendar;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventBatteryInfo;
import nodomain.freeyourgadget.gadgetbridge.devices.BatteryLevelProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.BatteryLevel;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.BatteryState;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.ItemWithDetails;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class BatteryDetailsTest extends TestBase {
    private static final long HOUR = 60 * 60 * 1000L;

    private final long now = System.currentTimeMillis();

    private GBDevice device;

    @Override
    public void setUp() throws Exception {
        super.setUp();
        // Nothing here is only for this brand
        device = new GBDevice("00:11:22:33:44:55", "Band", null, null, DeviceType.MIBAND5);
        DBHelper.getDevice(device, daoSession);
    }

    private static GregorianCalendar calendar(final long millis) {
        final GregorianCalendar calendar = new GregorianCalendar();
        calendar.setTimeInMillis(millis);
        return calendar;
    }

    private void storeLevel(final long hoursAgo, final int level) {
        final BatteryLevel sample = new BatteryLevel();
        sample.setTimestamp((int) ((now - hoursAgo * HOUR) / 1000));
        sample.setBatteryIndex(0);
        sample.setLevel(level);
        new BatteryLevelProvider(device, daoSession).persistSamples(sample, getContext());
    }

    private String getInfo(final int title) {
        final ItemWithDetails info = device.getDeviceInfo(getContext().getString(title));
        return info != null ? info.getDetails() : null;
    }

    private long estimateHours(final GregorianCalendar lastCharge) {
        final long remaining = BatteryDetails.estimateRemainingMillis(device, daoSession, lastCharge, now);
        return remaining < 0 ? -1 : Math.round((double) remaining / HOUR);
    }

    @Test
    public void estimate_withoutTheTimeOfTheLastCharge() {
        storeLevel(100, 40);
        storeLevel(60, 20);
        // Charged
        storeLevel(48, 90);
        storeLevel(24, 75);
        storeLevel(0, 60);
        assertEquals(96, estimateHours(null));
    }

    @Test
    public void estimate_usesOnlyLevelsAfterTheLastCharge() {
        // Charged from 90 to 91, which can't be seen from the levels
        storeLevel(100, 100);
        storeLevel(60, 99);
        storeLevel(48, 90);
        storeLevel(24, 75);
        storeLevel(0, 60);
        assertEquals(92, estimateHours(null));
        assertEquals(96, estimateHours(calendar(now - 49 * HOUR)));
    }

    @Test
    public void estimate_withoutLevels() {
        assertEquals(-1, estimateHours(null));
    }

    @Test
    public void lastCharge_mustBePlausible() {
        assertTrue(BatteryDetails.isPlausible(calendar(now - 48 * HOUR), now));
        assertFalse(BatteryDetails.isPlausible(null, now));
        // Some devices use the current time if they don't know it
        assertFalse(BatteryDetails.isPlausible(calendar(now), now));
        assertFalse(BatteryDetails.isPlausible(calendar(now + 48 * HOUR), now));
        assertFalse(BatteryDetails.isPlausible(calendar(0), now));
    }

    @Test
    public void remaining_isShownInHoursOrDays() {
        BatteryDetails.showRemaining(getContext(), device, 8 * 24 * HOUR);
        assertEquals("about 8 days", getInfo(R.string.battery_remaining_title));
        BatteryDetails.showRemaining(getContext(), device, 30 * HOUR);
        assertEquals("about 30 hours", getInfo(R.string.battery_remaining_title));
        BatteryDetails.showRemaining(getContext(), device, -1);
        assertNull(getInfo(R.string.battery_remaining_title));
    }

    @Test
    public void event_showsTheLastCharge_andHidesTheRemainingTimeWhileCharging() {
        BatteryDetails.showRemaining(getContext(), device, 30 * HOUR);

        final GBDeviceEventBatteryInfo event = new GBDeviceEventBatteryInfo();
        event.level = 50;
        event.state = BatteryState.BATTERY_CHARGING;
        event.lastChargeTime = calendar(now - 48 * HOUR);
        event.evaluate(getContext(), device);

        assertNotNull(getInfo(R.string.battery_last_charged_title));
        assertNull(getInfo(R.string.battery_remaining_title));
    }
}
