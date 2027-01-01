/*  Copyright (C) 2027 isarrider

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
package nodomain.freeyourgadget.gadgetbridge.deviceevents;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.BatteryState;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class BatteryNotificationTest extends TestBase {
    private GBDevice device;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = new GBDevice("00:11:22:33:44:91", "Band", null, null, DeviceType.MIBAND5);
    }

    private boolean isNotifyingAt(final int level, final BatteryState state) {
        device.setBatteryLevel(level, 0);
        device.setBatteryState(state, 0);
        return GBDeviceEventBatteryInfo.isAnyBatteryNotifying(device);
    }

    /** The device can report the same low level again, this must not remove the notification. */
    @Test
    public void staysWhileTheBatteryIsLow() {
        assertFalse(isNotifyingAt(11, BatteryState.BATTERY_NORMAL));
        assertTrue(isNotifyingAt(10, BatteryState.BATTERY_NORMAL));
        assertTrue(isNotifyingAt(10, BatteryState.BATTERY_NORMAL));
        assertTrue(isNotifyingAt(5, BatteryState.BATTERY_LOW));
        assertTrue(isNotifyingAt(5, BatteryState.UNKNOWN));
    }

    @Test
    public void goesAwayWhenCharging() {
        assertFalse(isNotifyingAt(10, BatteryState.BATTERY_CHARGING));
        assertFalse(isNotifyingAt(50, BatteryState.BATTERY_NORMAL));
    }

    @Test
    public void staysWhileTheBatteryIsFull() {
        assertTrue(isNotifyingAt(100, BatteryState.BATTERY_CHARGING));
        assertFalse(isNotifyingAt(100, BatteryState.BATTERY_NORMAL));
    }

    @Test
    public void usesTheSettings() {
        final String lowThreshold = DeviceSettingsPreferenceConst.PREF_BATTERY_NOTIFY_LOW_THRESHOLD + 0;
        final String lowEnabled = DeviceSettingsPreferenceConst.PREF_BATTERY_NOTIFY_LOW_ENABLED + 0;
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit().putString(lowThreshold, "20").commit();
        assertTrue(isNotifyingAt(20, BatteryState.BATTERY_NORMAL));
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit().putBoolean(lowEnabled, false).commit();
        assertFalse(isNotifyingAt(20, BatteryState.BATTERY_NORMAL));
    }
}
