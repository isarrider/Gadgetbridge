/*  Copyright (C) 2023-2024 José Rebelo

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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

import de.greenrobot.dao.Property;
import nodomain.freeyourgadget.gadgetbridge.devices.AbstractSampleToTimeSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiManualSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.Spo2Sample;

public class XiaomiSpo2SampleProvider extends AbstractSampleToTimeSampleProvider<Spo2Sample, XiaomiActivitySample> {
    /**
     * The device measures every 10 minutes during sleep. In the sleep file, the values have a fixed
     * distance, so their times are off by several minutes at the end of the night.
     */
    private static final long SAME_VALUE_MILLIS = 15 * 60_000L;

    private final XiaomiManualSampleProvider manualSampleProvider;

    public XiaomiSpo2SampleProvider(final GBDevice device, final DaoSession session) {
        super(new XiaomiSampleProvider(device, session), device, session);
        manualSampleProvider = new XiaomiManualSampleProvider(device, session);
    }

    @NonNull
    @Override
    public List<Spo2Sample> getAllSamples(final long timestampFrom, final long timestampTo) {
        final List<Spo2Sample> samples = new ArrayList<>(super.getAllSamples(timestampFrom, timestampTo));

        // Also the ones just outside, as they can be the same as a value of the sleep file that is inside
        final TreeSet<Long> measured = new TreeSet<>();
        for (final Spo2Sample sample : super.getAllSamples(timestampFrom - SAME_VALUE_MILLIS, timestampTo + SAME_VALUE_MILLIS)) {
            measured.add(sample.getTimestamp());
        }

        for (final XiaomiManualSample manualSample : manualSampleProvider.getAllSamples(timestampFrom, timestampTo)) {
            final Spo2Sample converted = convertManualSample(manualSample);
            if (converted != null && (converted.getType() == Spo2Sample.Type.MANUAL
                    || !isMeasured(measured, converted.getTimestamp()))) {
                samples.add(converted);
            }
        }

        samples.sort(Comparator.comparingLong(Spo2Sample::getTimestamp));
        return samples;
    }

    /**
     * The values of the sleep file are usually also in the files with the data of each minute, and only
     * there with their exact time.
     */
    private static boolean isMeasured(final TreeSet<Long> measured, final long timestamp) {
        return !measured.subSet(timestamp - SAME_VALUE_MILLIS, true, timestamp + SAME_VALUE_MILLIS, true).isEmpty();
    }

    @Nullable
    @Override
    protected Spo2Sample convertSample(final XiaomiActivitySample sample) {
        if (sample == null || sample.getSpo2() == null || sample.getSpo2() == 0) {
            return null;
        }

        return new XiaomiSpo2Sample(
                sample.getTimestamp() * 1000L,
                sample.getSpo2(),
                Spo2Sample.Type.UNKNOWN
        );
    }

    @Nullable
    private Spo2Sample convertManualSample(final XiaomiManualSample sample) {
        if (sample == null || sample.getValue() <= 0) {
            return null;
        }

        if (sample.getType() == XiaomiManualSampleProvider.TYPE_SLEEP_SPO2) {
            return new XiaomiSpo2Sample(
                    // Without the milliseconds, see XiaomiManualSampleProvider.getSleepSampleTimestamp
                    sample.getTimestamp() / 1000L * 1000L,
                    sample.getValue(),
                    Spo2Sample.Type.AUTOMATIC
            );
        }

        if (sample.getType() != XiaomiManualSampleProvider.TYPE_SPO2) {
            return null;
        }

        return new XiaomiSpo2Sample(
                sample.getTimestamp(),
                sample.getValue(),
                Spo2Sample.Type.MANUAL
        );
    }

    @Nullable
    @Override
    public Spo2Sample getLatestSample() {
        return latest(
                latest(
                        super.getLatestSample(),
                        convertManualSample(manualSampleProvider.getLatestSample(XiaomiManualSampleProvider.TYPE_SPO2))
                ),
                convertManualSample(manualSampleProvider.getLatestSample(XiaomiManualSampleProvider.TYPE_SLEEP_SPO2))
        );
    }

    @Nullable
    @Override
    public Spo2Sample getLatestSample(final long until) {
        return latest(
                latest(
                        super.getLatestSample(until),
                        convertManualSample(manualSampleProvider.getLatestSample(XiaomiManualSampleProvider.TYPE_SPO2, until))
                ),
                convertManualSample(manualSampleProvider.getLatestSample(XiaomiManualSampleProvider.TYPE_SLEEP_SPO2, until))
        );
    }

    @Nullable
    @Override
    public Spo2Sample getFirstSample() {
        return earliest(
                earliest(
                        super.getFirstSample(),
                        convertManualSample(manualSampleProvider.getFirstSample(XiaomiManualSampleProvider.TYPE_SPO2))
                ),
                convertManualSample(manualSampleProvider.getFirstSample(XiaomiManualSampleProvider.TYPE_SLEEP_SPO2))
        );
    }

    @Nullable
    private static Spo2Sample latest(@Nullable final Spo2Sample first, @Nullable final Spo2Sample second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return first.getTimestamp() >= second.getTimestamp() ? first : second;
    }

    @Nullable
    private static Spo2Sample earliest(@Nullable final Spo2Sample first, @Nullable final Spo2Sample second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return first.getTimestamp() <= second.getTimestamp() ? first : second;
    }

    @NonNull
    @Override
    protected Property getFilterColumn() {
        return XiaomiActivitySampleDao.Properties.Spo2;
    }

    protected static class XiaomiSpo2Sample implements Spo2Sample {
        private final long timestamp;
        private final int spo2;
        private final Type type;

        public XiaomiSpo2Sample(final long timestamp, final int spo2, final Type type) {
            this.timestamp = timestamp;
            this.spo2 = spo2;
            this.type = type;
        }

        @Override
        public long getTimestamp() {
            return timestamp;
        }

        @Override
        public Type getType() {
            return type;
        }

        @Override
        public int getSpo2() {
            return spo2;
        }
    }
}
