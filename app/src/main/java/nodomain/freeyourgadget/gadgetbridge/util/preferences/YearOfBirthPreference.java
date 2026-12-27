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

import android.content.Context;
import android.text.TextUtils;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.EditTextPreference;

import java.time.LocalDate;

import nodomain.freeyourgadget.gadgetbridge.model.ActivityUser;

/**
 * Asks only for the year of birth, but stores a whole date, since that is what the rest of the app and all devices use.
 * <p>
 * An exact date that was entered before is kept, unless the year changes.
 */
public class YearOfBirthPreference extends EditTextPreference {
    public YearOfBirthPreference(@NonNull final Context context, @Nullable final AttributeSet attrs) {
        super(context, attrs);
    }

    /** @param text the year, or the whole date when the settings page reloads the stored value */
    @Override
    public void setText(@Nullable final String text) {
        super.setText(toYear(text));
    }

    @Override
    protected String getPersistedString(@Nullable final String defaultReturnValue) {
        return toYear(super.getPersistedString(defaultReturnValue));
    }

    @Override
    protected boolean persistString(@Nullable final String year) {
        // Not a year, or it is the same year as before, so the stored date stays as it is
        if (!isPossible(year) || year.equals(getPersistedString(null))) {
            return true;
        }
        return super.persistString(ActivityUser.getMiddleOfTheYear(Integer.parseInt(year)).toString());
    }

    @Nullable
    private static String toYear(@Nullable final String date) {
        return date != null && date.length() == 10 && date.charAt(4) == '-' ? date.substring(0, 4) : date;
    }

    private static boolean isPossible(@Nullable final String year) {
        if (year == null || year.length() != 4 || !TextUtils.isDigitsOnly(year)) {
            return false;
        }
        final int value = Integer.parseInt(year);
        return value >= ActivityUser.MIN_YEAR_OF_BIRTH && value <= LocalDate.now().getYear();
    }
}
