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
package nodomain.freeyourgadget.gadgetbridge.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Before;
import org.junit.Test;

import java.time.LocalDate;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.devices.DefaultRestingMetabolicRateProvider.DefaultRestingMetabolicRateSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.heartratezones.HeartRateZonesResolver;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class ActivityUserTest extends TestBase {
    private final GBDevice device = new GBDevice("00:11:22:33:44:55", "Band", null, null, DeviceType.MIBAND9ACTIVE);
    private final GBDevice other = new GBDevice("00:11:22:33:44:66", "Band", null, null, DeviceType.MIBAND9ACTIVE);

    @Before
    public void setUpProfiles() {
        // As the settings pages store it
        GBApplication.getPrefs().getPreferences().edit()
                .putString(ActivityUser.PREF_USER_DATE_OF_BIRTH, "1980-05-17")
                .putString(ActivityUser.PREF_USER_GENDER, "1")
                .putString(ActivityUser.PREF_USER_HEIGHT_CM, "180")
                .putString(ActivityUser.PREF_USER_WEIGHT_KG, "80")
                .putString(ActivityUser.PREF_USER_STEP_LENGTH_CM, "75")
                .putString(ActivityUser.PREF_USER_STEPS_GOAL, "9000")
                .commit();
        edit().clear().commit();
    }

    private SharedPreferences.Editor edit() {
        return GBApplication.getDevicePrefs(device).getPreferences().edit();
    }

    private void storeProfile(final boolean enabled) {
        edit().putBoolean(DeviceSettingsPreferenceConst.PREF_USER_DEVICE_PROFILE, enabled)
                .putString(ActivityUser.PREF_USER_DATE_OF_BIRTH, LocalDate.now().minusYears(8).toString())
                .putString(ActivityUser.PREF_USER_GENDER, "0")
                .putString(ActivityUser.PREF_USER_HEIGHT_CM, "130")
                .putString(ActivityUser.PREF_USER_WEIGHT_KG, "27")
                .commit();
    }

    private static void assertProfileOfTheApp(final ActivityUser user) {
        assertEquals(LocalDate.of(1980, 5, 17), user.getDateOfBirth());
        assertEquals(ActivityUser.GENDER_MALE, user.getGender());
        assertEquals(180, user.getHeightCm());
        assertEquals(80, user.getWeightKg());
        assertEquals(75, user.getStepLengthCm());
    }

    @Test
    public void usesTheProfileOfTheAppUnlessTurnedOn() {
        assertProfileOfTheApp(new ActivityUser(device));
        assertProfileOfTheApp(new ActivityUser(null));
        storeProfile(false);
        assertProfileOfTheApp(new ActivityUser(device));
    }

    @Test
    public void usesTheProfileOfTheDevice() {
        storeProfile(true);
        final ActivityUser user = new ActivityUser(device);
        assertEquals(8, user.getAge());
        assertEquals(ActivityUser.GENDER_FEMALE, user.getGender());
        assertEquals(130, user.getHeightCm());
        assertEquals(27, user.getWeightKg());
        assertEquals(55, user.getStepLengthCm());
        assertEquals(9000, user.getStepsGoal());

        // Nobody else gets it
        assertProfileOfTheApp(new ActivityUser(other));
        assertProfileOfTheApp(new ActivityUser());
    }

    @Test
    public void usesTheProfileOfTheAppForWhatIsMissing() {
        edit().putBoolean(DeviceSettingsPreferenceConst.PREF_USER_DEVICE_PROFILE, true).commit();
        assertProfileOfTheApp(new ActivityUser(device));

        edit().putString(ActivityUser.PREF_USER_HEIGHT_CM, "")
                .putString(ActivityUser.PREF_USER_WEIGHT_KG, "0")
                .putString(ActivityUser.PREF_USER_GENDER, "0")
                .commit();
        final ActivityUser user = new ActivityUser(device);
        assertEquals(180, user.getHeightCm());
        assertEquals(80, user.getWeightKg());
        assertEquals(ActivityUser.GENDER_FEMALE, user.getGender());
        assertEquals(LocalDate.of(1980, 5, 17), user.getDateOfBirth());
    }

    @Test
    public void calculatesForTheRightPerson() {
        storeProfile(true);
        // 10 * 27 + 6.25 * 130 - 5 * 8 - 161
        assertEquals(882, new DefaultRestingMetabolicRateSample(device, 0).getRestingMetabolicRate());
        assertTrue(new DefaultRestingMetabolicRateSample(other, 0).getRestingMetabolicRate() > 1500);

        // The zones are a part of the maximum heart rate, which is higher for children
        assertTrue(HeartRateZonesResolver.resolve(device, new ActivityUser(device)).getZone5()
                > HeartRateZonesResolver.resolve(other, new ActivityUser(other)).getZone5() + 20);
    }
}
