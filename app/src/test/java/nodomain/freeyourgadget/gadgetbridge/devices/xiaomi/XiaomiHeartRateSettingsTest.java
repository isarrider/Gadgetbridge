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
package nodomain.freeyourgadget.gadgetbridge.devices.xiaomi;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.content.SharedPreferences;

import androidx.preference.Preference;

import org.junit.Before;
import org.junit.Test;

import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsHandler;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.watches.MiBand9ActiveCoordinator;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiPreferences;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

/** Which of the pages with the settings for heart rate, SpO₂ and stress is shown. */
public class XiaomiHeartRateSettingsTest extends TestBase {
    private GBDevice device;
    private SharedPreferences preferences;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = createDummyGDevice("AA:BB:CC:DD:EE:01");
        preferences = GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
    }

    private void setFeatures(final boolean stress, final boolean spo2) {
        preferences.edit()
                .putBoolean(XiaomiPreferences.FEAT_STRESS, stress)
                .putBoolean(XiaomiPreferences.FEAT_SPO2, spo2)
                .commit();
    }

    private void assertOnlyPage(final int expected) {
        final List<Integer> screens = new MiBand9ActiveCoordinator().getDeviceSpecificSettings(device).getRootScreens();
        for (final int page : new int[]{
                R.xml.devicesettings_heartrate_sleep_activity,
                R.xml.devicesettings_heartrate_sleep_alert_activity_stress,
                R.xml.devicesettings_heartrate_sleep_alert_activity_stress_spo2
        }) {
            assertEquals(page == expected, screens.contains(page));
        }
    }

    private void assertStressVisible(final boolean visible) {
        final Preference header = mock(Preference.class);
        final DeviceSpecificSettingsHandler handler = mock(DeviceSpecificSettingsHandler.class);
        when(handler.findPreference("pref_key_header_stress")).thenReturn(header);
        new XiaomiSettingsCustomizer().customizeSettings(handler, new Prefs(preferences), null);
        verify(header).setVisible(visible);
    }

    /** As the Smart Band 9 Active. */
    @Test
    public void spo2WithoutStress() {
        setFeatures(false, true);
        assertOnlyPage(R.xml.devicesettings_heartrate_sleep_alert_activity_stress_spo2);
        assertStressVisible(false);
    }

    @Test
    public void spo2AndStress() {
        setFeatures(true, true);
        assertOnlyPage(R.xml.devicesettings_heartrate_sleep_alert_activity_stress_spo2);
        assertStressVisible(true);
    }

    @Test
    public void stressWithoutSpo2() {
        setFeatures(true, false);
        assertOnlyPage(R.xml.devicesettings_heartrate_sleep_alert_activity_stress);
    }

    @Test
    public void neither() {
        setFeatures(false, false);
        assertOnlyPage(R.xml.devicesettings_heartrate_sleep_activity);
    }
}
