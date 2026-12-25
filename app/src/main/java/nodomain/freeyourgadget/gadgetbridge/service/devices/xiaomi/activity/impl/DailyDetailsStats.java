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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.impl;

import androidx.annotation.NonNull;

import java.util.Map;
import java.util.TreeMap;

/** Sums up values that are not stored, or whose meaning is not certain, to be able to check them in the log. */
class DailyDetailsStats {
    private final Map<Integer, Integer> minutesByActivityType = new TreeMap<>();
    private final Map<Integer, Integer> minutesByIntensity = new TreeMap<>();
    private final Map<Integer, Integer> minutesByTotalCalories = new TreeMap<>();
    private int totalCalories = 0;

    void addActivityType(final int activityType) {
        minutesByActivityType.merge(activityType, 1, Integer::sum);
    }

    void addIntensity(final int intensity) {
        minutesByIntensity.merge(intensity, 1, Integer::sum);
    }

    void addTotalCalories(final int calories) {
        minutesByTotalCalories.merge(calories, 1, Integer::sum);
        totalCalories += calories;
    }

    /** @return their sum, in the unknown unit of the device */
    int getTotalCalories() {
        return totalCalories;
    }

    @NonNull
    @Override
    public String toString() {
        return "minutes by activity type " + minutesByActivityType +
                ", by intensity " + minutesByIntensity +
                ", by total calories " + minutesByTotalCalories +
                ", sum of total calories " + totalCalories + " (unknown unit)";
    }
}
