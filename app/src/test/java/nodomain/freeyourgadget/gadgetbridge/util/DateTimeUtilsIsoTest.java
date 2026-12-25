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

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Locale;
import java.util.TimeZone;

import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class DateTimeUtilsIsoTest extends TestBase {
    // 2026-12-25 12:24:56 UTC
    private static final long TIMESTAMP = 1_798_201_496_000L;

    private final TimeZone timeZoneBefore = TimeZone.getDefault();
    private final Locale localeBefore = Locale.getDefault();

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"));
    }

    @After
    public void restoreDefaults() {
        TimeZone.setDefault(timeZoneBefore);
        Locale.setDefault(localeBefore);
    }

    @Test
    public void isInTheTimeZoneOfThePhone() {
        assertEquals("2026-12-25 13:24:56", DateTimeUtils.formatIsoDateTime(TIMESTAMP));
        assertEquals("2026-12-25", DateTimeUtils.formatIsoDate(TIMESTAMP));
        // Summer time
        assertEquals("2026-06-28 14:24:56", DateTimeUtils.formatIsoDateTime(TIMESTAMP - 180L * 24 * 60 * 60 * 1000));
    }

    @Test
    public void doesNotDependOnTheLanguage() {
        // It has its own digits
        Locale.setDefault(new Locale("ar", "EG"));
        assertEquals("2026-12-25 13:24:56", DateTimeUtils.formatIsoDateTime(TIMESTAMP));
    }
}
