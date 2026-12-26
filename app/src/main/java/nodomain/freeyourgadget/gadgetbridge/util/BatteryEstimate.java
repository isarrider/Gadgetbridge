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

/**
 * Estimates how long a battery lasts, from the levels that were seen since the last charge.
 * <p>
 * It does not assume that the battery was full after the last charge, since most devices don't report
 * that. So there is no estimate until the level has dropped enough.
 * <p>
 * Has no Android dependencies, the caller passes the times in.
 */
public class BatteryEstimate {
    /** The level is a whole number, so the estimate from a smaller drop could be far off. */
    static final int MIN_DROP_PERCENT = 5;
    /** Some devices only know a few levels. After a single drop, nobody knows how long the first level lasted. */
    static final int MIN_DROPS = 2;

    private long firstMillis = -1;
    private int firstLevel;
    private long lastMillis;
    private int lastLevel;
    private int drops;

    /** Adds a level. They have to be added in the order of their time. */
    public void add(final long millis, final int level) {
        // A level can go up by one without charging, for example when the battery gets warmer
        if (firstMillis < 0 || level > lastLevel + 1) {
            firstMillis = millis;
            firstLevel = level;
            drops = 0;
        } else if (level < lastLevel) {
            drops++;
        }
        lastMillis = millis;
        lastLevel = level;
    }

    /** @return the time from the last level until the battery is empty, or -1 if unknown. */
    public long getRemainingMillis() {
        final int drop = firstLevel - lastLevel;
        final long duration = lastMillis - firstMillis;
        if (firstMillis < 0 || drop < MIN_DROP_PERCENT || drops < MIN_DROPS || duration <= 0) {
            return -1;
        }
        return duration * lastLevel / drop;
    }
}
