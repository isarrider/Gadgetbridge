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
 * Calculates the breathing rate during sleep from the intervals between the heartbeats.
 * <p>
 * The heart beats a bit faster while breathing in, and slower while breathing out
 * (<a href="https://en.wikipedia.org/wiki/Respiratory_sinus_arrhythmia">respiratory sinus arrhythmia</a>). So the
 * intervals go up and down with each breath. For each minute, this looks for the frequency with the largest share in
 * these changes. Not every minute has a clear one, for example when dreaming or moving. Such minutes are left out, since
 * no value is better than a wrong one.
 */
final class SleepBreathingRate {
    /** The slowest and the fastest rate, in breaths per minute. Children breathe faster than adults. */
    private static final double MIN_RATE = 8;
    private static final double MAX_RATE = 40;
    private static final double RATE_STEP = 0.25;

    private static final int STEP_MILLIS = 60_000;
    private static final int WINDOW_MILLIS = 64_000;
    /** The intervals are needed at regular times. */
    private static final int SAMPLE_MILLIS = 250;

    /** The rate and its surroundings need this share of all changes, or else it is not clear. */
    private static final double MIN_SHARE = 0.4;
    private static final double SHARE_WIDTH = 1.5;
    /** At least one of the minutes nearby needs about the same rate. */
    private static final int NEARBY_MINUTES = 2;
    private static final double NEARBY_DIFFERENCE = 2;

    static class Sample {
        final long millis;
        final float rate;

        private Sample(final long millis, final float rate) {
            this.millis = millis;
            this.rate = rate;
        }
    }

    private SleepBreathingRate() {
        // utility class
    }

    @NonNull
    static List<Sample> calculate(@NonNull final HeartbeatIntervals heartbeats) {
        final List<Sample> samples = new ArrayList<>();
        for (final HeartbeatIntervals.Run run : heartbeats.getRuns()) {
            final long duration = run.getEndMillis() - run.getStartMillis();
            final int count = duration < WINDOW_MILLIS ? 0 : (int) ((duration - WINDOW_MILLIS) / STEP_MILLIS) + 1;
            final double[] rates = new double[count];
            for (int i = 0; i < count; i++) {
                rates[i] = getRate(run, run.getStartMillis() + (long) i * STEP_MILLIS);
            }
            for (int i = 0; i < count; i++) {
                if (rates[i] > 0 && isConfirmed(rates, i)) {
                    samples.add(new Sample(
                            run.getStartMillis() + (long) i * STEP_MILLIS + WINDOW_MILLIS / 2,
                            (float) rates[i]
                    ));
                }
            }
        }
        return samples;
    }

    private static boolean isConfirmed(final double[] rates, final int index) {
        final int last = Math.min(rates.length - 1, index + NEARBY_MINUTES);
        for (int i = Math.max(0, index - NEARBY_MINUTES); i <= last; i++) {
            if (i != index && rates[i] > 0 && Math.abs(rates[i] - rates[index]) <= NEARBY_DIFFERENCE) {
                return true;
            }
        }
        return false;
    }

    /** @return breaths per minute, or -1 if there is no clear rate */
    private static double getRate(final HeartbeatIntervals.Run run, final long fromMillis) {
        final int first = run.indexOf(fromMillis);
        final int end = run.indexOf(fromMillis + WINDOW_MILLIS);
        if (end - first < WINDOW_MILLIS / 2000) {
            // Less than 30 heartbeats per minute
            return -1;
        }

        // A breath needs at least two heartbeats to be seen
        final double heartRate = (end - first) * 60_000d / WINDOW_MILLIS;
        final double maxRate = Math.min(MAX_RATE, heartRate / 2);

        final double[] changes = getChanges(run, first, end, fromMillis);
        final double minRate = MIN_RATE - 2;
        final int count = (int) ((maxRate - minRate) / RATE_STEP) + 1;
        if (count < 3) {
            return -1;
        }
        final double[] power = new double[count];
        double sum = 0;
        int best = 0;
        for (int i = 0; i < count; i++) {
            power[i] = getPower(changes, minRate + i * RATE_STEP);
            sum += power[i];
            if (power[i] > power[best]) {
                best = i;
            }
        }

        final double rate = minRate + best * RATE_STEP;
        // The slow changes of the heart rate, which have nothing to do with breathing, are at the lower end
        if (rate < MIN_RATE || best == count - 1) {
            return -1;
        }

        double share = 0;
        final int width = (int) (SHARE_WIDTH / RATE_STEP);
        for (int i = Math.max(0, best - width); i <= Math.min(count - 1, best + width); i++) {
            share += power[i];
        }
        return share >= MIN_SHARE * sum ? rate : -1;
    }

    /**
     * The changes of the intervals from sample to sample. Without the intervals themselves, since most of them is the
     * heart rate and its slow changes. Faded in and out, as usual for a spectrum.
     */
    private static double[] getChanges(final HeartbeatIntervals.Run run, final int first, final int end, final long fromMillis) {
        final double[] changes = new double[WINDOW_MILLIS / SAMPLE_MILLIS - 1];
        double previous = 0;
        double mean = 0;
        int index = first;
        for (int i = 0; i <= changes.length; i++) {
            final long millis = fromMillis + (long) i * SAMPLE_MILLIS;
            while (index < end - 1 && run.getMillis(index) < millis) {
                index++;
            }
            final double value = interpolate(run, index, first, millis);
            if (i > 0) {
                changes[i - 1] = value - previous;
                mean += changes[i - 1] / changes.length;
            }
            previous = value;
        }
        for (int i = 0; i < changes.length; i++) {
            final double window = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (changes.length - 1));
            changes[i] = (changes[i] - mean) * window;
        }
        return changes;
    }

    private static double interpolate(final HeartbeatIntervals.Run run, final int index, final int first, final long millis) {
        final double value = getCleanInterval(run, index);
        if (index == first || run.getMillis(index) <= millis) {
            return value;
        }
        final double before = getCleanInterval(run, index - 1);
        final double share = (double) (millis - run.getMillis(index - 1)) / (run.getMillis(index) - run.getMillis(index - 1));
        return before + (value - before) * share;
    }

    private static int getCleanInterval(final HeartbeatIntervals.Run run, final int index) {
        return run.isPlausible(index) ? run.getInterval(index) : run.getMedian(index);
    }

    /** How much of the changes has this frequency. */
    private static double getPower(final double[] changes, final double rate) {
        final double angle = 2 * Math.PI * rate / 60_000 * SAMPLE_MILLIS;
        double real = 0;
        double imaginary = 0;
        for (int i = 0; i < changes.length; i++) {
            real += changes[i] * Math.cos(angle * i);
            imaginary += changes[i] * Math.sin(angle * i);
        }
        // Fast changes are larger from sample to sample than slow ones, so they would have an advantage
        return (real * real + imaginary * imaginary) / Math.sin(angle / 2);
    }
}
