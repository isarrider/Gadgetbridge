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


import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.greenrobot.dao.AbstractDao;
import de.greenrobot.dao.Property;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.AbstractSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.XiaomiSleepTimeSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericDurationSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummary;
import nodomain.freeyourgadget.gadgetbridge.entities.BaseActivitySummaryDao;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericDurationSample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiManualSample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepStageSample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiSleepTimeSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.util.RangeMap;

public class XiaomiSampleProvider extends AbstractSampleProvider<XiaomiActivitySample> {

    /** {@link GenericDurationSample} type of a span a Sleep as Android synthetic workout covered. */
    public static final int DURATION_TYPE_SLEEP_AS_ANDROID = 1;

    /** So many minutes of a night can be without a heart rate, for the others to still be used. */
    private static final int MAX_MISSING_SLEEP_MINUTES = 2;

    public XiaomiSampleProvider(final GBDevice device, final DaoSession session) {
        super(device, session);
    }

    @Override
    public AbstractDao<XiaomiActivitySample, ?> getSampleDao() {
        return getSession().getXiaomiActivitySampleDao();
    }

    @Nullable
    @Override
    protected Property getRawKindSampleProperty() {
        return XiaomiActivitySampleDao.Properties.RawKind;
    }

    @NonNull
    @Override
    protected Property getTimestampSampleProperty() {
        return XiaomiActivitySampleDao.Properties.Timestamp;
    }

    @NonNull
    @Override
    protected Property getDeviceIdentifierSampleProperty() {
        return XiaomiActivitySampleDao.Properties.DeviceId;
    }

    @Override
    public ActivityKind normalizeType(final int rawType) {
        // TODO
        return ActivityKind.fromCode(rawType);
    }

    @Override
    public int toRawActivityKind(final ActivityKind activityKind) {
        // TODO
        return activityKind.getCode();
    }

    @Override
    public float normalizeIntensity(final int rawIntensity) {
        return rawIntensity / 100f;
    }

    @Override
    public XiaomiActivitySample createActivitySample() {
        return new XiaomiActivitySample();
    }

    @Override
    protected List<XiaomiActivitySample> getGBActivitySamples(final int timestamp_from, final int timestamp_to) {
        final List<XiaomiActivitySample> samples = super.getGBActivitySamples(timestamp_from, timestamp_to);

        convertCalories(samples);
        addSleepHeartRate(samples, timestamp_from, timestamp_to);
        dropSleepAsAndroidCalories(samples, timestamp_from, timestamp_to);
        final XiaomiSleepSessionProvider sleepSessionProvider = new XiaomiSleepSessionProvider(getDevice(), getSession());
        overlaySleep(sleepSessionProvider, samples, timestamp_from, timestamp_to);
        addManualHeartRate(samples, timestamp_from, timestamp_to);

        return samples;
    }

    /**
     * The device sends the heart rate during sleep in the sleep file. Use it where the minute has none.
     * <p>
     * The sleep file has only the time of the first value. The device leaves out the minutes without a
     * heart rate, instead of sending an invalid value, and doesn't say which ones. All values after such
     * a gap would be too early, by more than an hour at the end of some nights. So the values are only
     * used if there is one for each minute of the night.
     */
    private void addSleepHeartRate(final List<XiaomiActivitySample> samples,
                                   final int timestamp_from,
                                   final int timestamp_to) {
        if (samples.isEmpty()) {
            return;
        }

        // The nights are stored with their start, and they can begin before the range and end after it
        final long dayMillis = 24 * 60 * 60 * 1000L;
        final Map<Integer, Integer> values = new XiaomiManualSampleProvider(getDevice(), getSession()).getSleepValues(
                XiaomiManualSampleProvider.TYPE_SLEEP_HR, timestamp_from * 1000L - dayMillis, timestamp_to * 1000L + dayMillis);
        if (values.isEmpty()) {
            return;
        }

        final Map<Integer, Integer> sleepHeartRate = new HashMap<>();
        for (final XiaomiSleepTimeSample night : new XiaomiSleepTimeSampleProvider(getDevice(), getSession())
                .getAllSamples(timestamp_from * 1000L - dayMillis, timestamp_to * 1000L)) {
            if (night.getWakeupTime() == null) {
                continue;
            }
            final Map<Integer, Integer> valuesOfNight = new HashMap<>();
            final int firstMinute = (int) (night.getTimestamp() / 60_000L);
            final int lastMinute = (int) (night.getWakeupTime() / 60_000L);
            for (int minute = firstMinute; minute < lastMinute; minute++) {
                final Integer value = values.get(minute);
                if (value != null) {
                    valuesOfNight.put(minute, value);
                }
            }
            if (valuesOfNight.size() >= lastMinute - firstMinute - MAX_MISSING_SLEEP_MINUTES) {
                sleepHeartRate.putAll(valuesOfNight);
            }
        }
        if (sleepHeartRate.isEmpty()) {
            return;
        }

        for (final XiaomiActivitySample sample : samples) {
            final Integer heartRate = sleepHeartRate.get(sample.getTimestamp() / 60);
            if (heartRate != null && (sample.getHeartRate() <= 0 || sample.getHeartRate() == 255)) {
                sample.setHeartRate(heartRate);
            }
        }
    }

    private void convertCalories(final List<XiaomiActivitySample> samples) {
        for (XiaomiActivitySample sample : samples) {
            sample.setActiveCalories(sample.getActiveCalories() * 1000);
        }
    }

    /**
     * Sleep as Android needs the band's raw accelerometer stream, which only runs while a workout
     * is open, so Gadgetbridge opens a synthetic one for the night. The band bills those minutes as
     * exercise at a rate its sport type fixes, regardless of heart rate or movement, and the
     * per-minute figures it later hands over carry that bill. Nobody burnt them, so they read as
     * zero.
     */
    private void dropSleepAsAndroidCalories(final List<XiaomiActivitySample> samples,
                                            final int timestamp_from,
                                            final int timestamp_to) {
        final List<GenericDurationSample> windows = new GenericDurationSampleProvider(getDevice(), getSession())
                .getSamplesOverlapping(DURATION_TYPE_SLEEP_AS_ANDROID, timestamp_from * 1000L, timestamp_to * 1000L);
        if (windows.isEmpty()) {
            return;
        }

        final RangeMap<Long, Boolean> synthetic = new RangeMap<>(RangeMap.Mode.LOWER_BOUND);
        for (final GenericDurationSample window : windows) {
            synthetic.put(window.getTimestamp(), Boolean.TRUE);
            synthetic.put(window.getEndTimestamp() + 1, Boolean.FALSE);
        }

        // A window can outlast the sleep it covered: a session the band never closed is only closed
        // on the next connection, which can be hours later. A workout the wearer really did in the
        // meantime keeps the calories it earned.
        final RangeMap<Long, Boolean> workouts = new RangeMap<>(RangeMap.Mode.LOWER_BOUND);
        for (final BaseActivitySummary workout : workoutsOverlapping(timestamp_from, timestamp_to)) {
            workouts.put(workout.getStartTime().getTime(), Boolean.TRUE);
            workouts.put(workout.getEndTime().getTime() + 1, Boolean.FALSE);
        }

        for (final XiaomiActivitySample sample : samples) {
            final long timestamp = sample.getTimestamp() * 1000L;
            if (Boolean.TRUE.equals(synthetic.get(timestamp))
                    && !Boolean.TRUE.equals(workouts.get(timestamp))) {
                sample.setActiveCalories(0);
            }
        }
    }

    /**
     * The device sends the heart rates that were measured by hand in a file of their own, and not
     * always in the minute. Use them where the minute has none.
     */
    private void addManualHeartRate(final List<XiaomiActivitySample> samples,
                                    final int timestamp_from,
                                    final int timestamp_to) {
        final Map<Integer, Integer> heartRates = new HashMap<>();
        // A whole minute more, since they have the exact second
        for (final XiaomiManualSample manualSample : new XiaomiManualSampleProvider(getDevice(), getSession())
                .getAllSamples(timestamp_from * 1000L, (timestamp_to + 60) * 1000L)) {
            if (manualSample.getType() == XiaomiManualSampleProvider.TYPE_HR && manualSample.getValue() > 0) {
                heartRates.put((int) (manualSample.getTimestamp() / 60_000L), manualSample.getValue());
            }
        }
        if (heartRates.isEmpty()) {
            return;
        }

        for (final XiaomiActivitySample sample : samples) {
            final Integer heartRate = heartRates.get(sample.getTimestamp() / 60);
            if (heartRate != null && (sample.getHeartRate() <= 0 || sample.getHeartRate() == 255)) {
                sample.setHeartRate(heartRate);
            }
        }
    }

    private List<BaseActivitySummary> workoutsOverlapping(final int timestamp_from, final int timestamp_to) {
        final Device device = DBHelper.findDevice(getDevice(), getSession());
        if (device == null) {
            return Collections.emptyList();
        }

        return getSession().getBaseActivitySummaryDao().queryBuilder()
                .where(
                        BaseActivitySummaryDao.Properties.DeviceId.eq(device.getId()),
                        BaseActivitySummaryDao.Properties.StartTime.le(new Date(timestamp_to * 1000L)),
                        BaseActivitySummaryDao.Properties.EndTime.ge(new Date(timestamp_from * 1000L))
                )
                .build().list();
    }

    /**
     * See {@link nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.impl.SleepDetailsParser}
     */
    public static ActivityKind getActivityKindForSample(final XiaomiSleepStageSample sample) {
        return switch (sample.getStage()) {
            case 2 -> ActivityKind.DEEP_SLEEP;
            case 3 -> ActivityKind.LIGHT_SLEEP;
            case 4 -> ActivityKind.REM_SLEEP;
            case 5 -> ActivityKind.AWAKE_SLEEP;
            default -> ActivityKind.UNKNOWN;
        };
    }
}
