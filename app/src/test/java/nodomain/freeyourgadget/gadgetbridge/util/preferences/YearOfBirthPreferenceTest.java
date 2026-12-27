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
package nodomain.freeyourgadget.gadgetbridge.util.preferences;

import static org.junit.Assert.assertEquals;

import android.view.ContextThemeWrapper;

import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;

import org.junit.Test;

import java.time.LocalDate;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityUser;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class YearOfBirthPreferenceTest extends TestBase {
    private static final String KEY = ActivityUser.PREF_USER_DATE_OF_BIRTH;

    private static void store(final String date) {
        GBApplication.getPrefs().getPreferences().edit().putString(KEY, date).commit();
    }

    private static String getStored() {
        return GBApplication.getPrefs().getPreferences().getString(KEY, null);
    }

    /** The real page, so this also checks its XML. */
    private YearOfBirthPreference openPage() {
        final ContextThemeWrapper context = new ContextThemeWrapper(getContext(), R.style.GadgetbridgeTheme);
        final PreferenceScreen screen = new PreferenceManager(context).inflateFromResource(context, R.xml.about_user, null);
        return screen.findPreference(KEY);
    }

    @Test
    public void openingThePageKeepsTheDate() {
        store("1980-05-17");
        final YearOfBirthPreference preference = openPage();
        assertEquals("1980", preference.getText());
        // The page reloads all values when it is shown
        preference.setText(getStored());
        assertEquals("1980", preference.getText());
        assertEquals("1980-05-17", getStored());
    }

    @Test
    public void theSameYearKeepsTheDate() {
        store("1980-05-17");
        openPage().setText("1980");
        assertEquals("1980-05-17", getStored());
    }

    @Test
    public void storesTheMiddleOfAnotherYear() {
        store("1980-05-17");
        final YearOfBirthPreference preference = openPage();
        preference.setText("1985");
        assertEquals("1985", preference.getText());
        assertEquals("1985-07-01", getStored());
        assertEquals(LocalDate.of(1985, 7, 1), new ActivityUser().getDateOfBirth());
    }

    @Test
    public void neverStoresSomethingElse() {
        store("1980-05-17");
        for (final String text : new String[]{null, "", "18", "0085", "abcd", String.valueOf(LocalDate.now().getYear() + 1)}) {
            openPage().setText(text);
            assertEquals("1980-05-17", getStored());
        }
    }
}
