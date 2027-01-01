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

import androidx.annotation.NonNull;

import java.util.Locale;

/**
 * Finds out from the stored levels of a battery when it was charged, and how long it will last.
 * <p>
 * The time in which the level stays at its highest value after a charge is not used, since the device may still be on the
 * charger. So it needs at least two drops of the level.
 */
public class BatteryEstimate {
    /** The level is a whole number, so the estimate from a smaller drop could be far off. */
    static final int MIN_DROP_PERCENT = 5;

    private boolean hasLevel;
    private boolean charging;
    /// The lowest level since the last charge
    private int level;
    private long lastChargeMillis = -1;
    private long firstDropMillis = -1;
    private int firstDropLevel;
    private long lastDropMillis;

    /** Adds a level. They have to be added in the order of their time. */
    public void add(final long millis, final int newLevel) {
        if (!hasLevel) {
            hasLevel = true;
            level = newLevel;
        } else if (newLevel > level + 1 || charging && newLevel > level) {
            // A level can go up by one without charging, for example when the battery gets warmer
            charging = true;
            level = newLevel;
            lastChargeMillis = millis;
            firstDropMillis = -1;
        } else if (newLevel < level) {
            charging = false;
            level = newLevel;
            lastDropMillis = millis;
            if (firstDropMillis < 0) {
                firstDropMillis = millis;
                firstDropLevel = newLevel;
            }
        }
    }

    /** @return when the level went up the last time, or -1 if it never did. */
    public long getLastChargeMillis() {
        return lastChargeMillis;
    }

    /** @return the time from now until the battery is empty, or -1 if unknown. */
    public long getRemainingMillis(final long nowMillis) {
        final int drop = firstDropLevel - level;
        if (firstDropMillis < 0 || drop < MIN_DROP_PERCENT) {
            return -1;
        }
        final long remaining = (lastDropMillis - firstDropMillis) * level / drop - (nowMillis - lastDropMillis);
        return remaining > 0 ? remaining : -1;
    }

    /** For the log. */
    @NonNull
    @Override
    public String toString() {
        if (firstDropMillis < 0) {
            return hasLevel ? level + "%, no drop since the last charge" : "no levels";
        }
        return String.format(Locale.ROOT, "%d%% to %d%% in %.1f hours", firstDropLevel, level, (lastDropMillis - firstDropMillis) / 3_600_000d);
    }
}
