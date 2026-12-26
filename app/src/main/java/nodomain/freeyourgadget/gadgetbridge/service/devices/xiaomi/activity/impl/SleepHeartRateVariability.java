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

import java.util.ArrayList;
import java.util.List;

/**
 * Calculates the heart rate variability during sleep from the intervals between the heartbeats.
 * <p>
 * This is the RMSSD, the square root of the mean of the squared differences between neighbouring intervals, as for the
 * other devices. Each value covers 5 minutes, which is the usual length. There is one for each minute.
 */
final class SleepHeartRateVariability {
    private static final int STEP_MILLIS = 60_000;
    private static final int WINDOW_MILLIS = 5 * 60_000;
    /** Share of the heartbeats that have to be usable. */
    private static final double MIN_USABLE = 0.6;
    private static final int MIN_HEARTBEATS = 100;

    static class Sample {
        final long millis;
        final int rmssd;

        private Sample(final long millis, final int rmssd) {
            this.millis = millis;
            this.rmssd = rmssd;
        }
    }

    private SleepHeartRateVariability() {
        // utility class
    }

    @NonNull
    static List<Sample> calculate(@NonNull final HeartbeatIntervals heartbeats) {
        final List<Sample> samples = new ArrayList<>();
        final double noise = getNoise(heartbeats.getResolutionMillis());
        for (final HeartbeatIntervals.Run run : heartbeats.getRuns()) {
            for (long from = run.getStartMillis(); from + WINDOW_MILLIS <= run.getEndMillis(); from += STEP_MILLIS) {
                final int rmssd = getRmssd(run, run.indexOf(from), run.indexOf(from + WINDOW_MILLIS), noise);
                if (rmssd > 0) {
                    samples.add(new Sample(from + WINDOW_MILLIS / 2, rmssd));
                }
            }
        }
        return samples;
    }

    /**
     * If the device only knows the time of a heartbeat in steps, this makes the differences larger than they are.
     * <p>
     * A time that is rounded to steps of s has an error with the variance s² / 12. Three heartbeats belong to a
     * difference between two intervals. The one in the middle counts twice, so the errors add up to
     * (1 + 4 + 1) * s² / 12.
     *
     * @return the mean square that comes from rounding
     */
    private static double getNoise(final int resolutionMillis) {
        return resolutionMillis * resolutionMillis / 2d;
    }

    private static int getRmssd(final HeartbeatIntervals.Run run, final int first, final int end, final double noise) {
        if (end - first < MIN_HEARTBEATS) {
            return -1;
        }
        double sum = 0;
        int count = 0;
        boolean previous = run.isPlausible(first);
        for (int i = first + 1; i < end; i++) {
            final boolean plausible = run.isPlausible(i);
            if (plausible && previous) {
                final double difference = run.getInterval(i) - run.getInterval(i - 1);
                sum += difference * difference;
                count++;
            }
            previous = plausible;
        }
        if (count < MIN_USABLE * (end - first)) {
            return -1;
        }
        // Can be below the noise by chance if there is almost no variability. 0 would count as invalid.
        return Math.max(1, (int) Math.round(Math.sqrt(Math.max(0, sum / count - noise))));
    }
}
