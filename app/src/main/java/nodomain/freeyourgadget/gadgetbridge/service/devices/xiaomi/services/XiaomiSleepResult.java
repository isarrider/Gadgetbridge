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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.function.Function;

import nodomain.freeyourgadget.gadgetbridge.activities.HeartRateUtils;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiManualSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiSleepSessionProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiSpo2SampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession;
import nodomain.freeyourgadget.gadgetbridge.model.SleepStage;
import nodomain.freeyourgadget.gadgetbridge.model.Spo2Sample;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.SleepResult;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.SleepResultSection;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.SleepResultTimeZone;

/**
 * The sleep of today, as the official app sends it back to the device after a sync, so that the
 * device can show it.
 */
final class XiaomiSleepResult {
    private static final int TIME_ZONE_BLOCK_MILLIS = 15 * 60 * 1000;
    private static final int DAY_SECONDS = 24 * 60 * 60;

    private XiaomiSleepResult() {
    }

    /** @return everything that was slept until a time of today, or null if there is nothing */
    @Nullable
    static SleepResult ofToday(final GBDevice device, final DaoSession session, final long now) {
        final Calendar startOfDay = Calendar.getInstance();
        startOfDay.setTimeInMillis(now);
        startOfDay.set(Calendar.HOUR_OF_DAY, 0);
        startOfDay.set(Calendar.MINUTE, 0);
        startOfDay.set(Calendar.SECOND, 0);
        startOfDay.set(Calendar.MILLISECOND, 0);

        final List<SleepSession> sessions = new ArrayList<>();
        for (final SleepSession sleep : new XiaomiSleepSessionProvider(device, session)
                .getSleepSessions((int) (startOfDay.getTimeInMillis() / 1000L) - DAY_SECONDS, (int) (now / 1000L))) {
            if (sleep.getEndTime() > startOfDay.getTimeInMillis()) {
                sessions.add(sleep);
            }
        }

        return of(
                sessions,
                TimeZone.getDefault(),
                section -> averageHeartRate(device, session, section),
                section -> averageSpo2(device, session, section)
        );
    }

    @Nullable
    static SleepResult of(final List<SleepSession> sessions,
                          final TimeZone timeZone,
                          final Function<SleepResultSection.Builder, Integer> averageHeartRate,
                          final Function<SleepResultSection.Builder, Integer> averageSpo2) {
        final SleepResult.Builder result = SleepResult.newBuilder();
        for (final SleepSession session : sessions) {
            long fellAsleep = 0;
            long wokeUp = 0;
            for (final SleepStage stage : session.getStages()) {
                if (stage.getKind() == ActivityKind.AWAKE_SLEEP) {
                    continue;
                }
                if (fellAsleep == 0) {
                    fellAsleep = stage.getStartTime();
                }
                wokeUp = stage.getEndTime();
            }
            if (session.getTotalSleepDuration() <= 0) {
                continue;
            }

            final SleepResultSection.Builder section = SleepResultSection.newBuilder()
                    // The official app leaves out the daylight saving time: 4 blocks for Europe/Berlin, also in summer
                    .setTimeZone(SleepResultTimeZone.newBuilder().setOffset(timeZone.getRawOffset() / TIME_ZONE_BLOCK_MILLIS))
                    .setAsleepSeconds((int) session.getTotalSleepDuration())
                    .setFellAsleep((int) (fellAsleep / 1000L))
                    .setWokeUp((int) (wokeUp / 1000L));
            section.setAverageHeartRate(averageHeartRate.apply(section));
            section.setAverageSpo2(averageSpo2.apply(section));
            result.addSection(section);
        }
        return result.getSectionCount() == 0 ? null : result.build();
    }

    private static int averageHeartRate(final GBDevice device, final DaoSession session, final SleepResultSection.Builder section) {
        // Like the official app, prefer the values of the sleep file. They are more than the ones of each minute.
        final List<Integer> values = sleepValues(device, session, section, XiaomiManualSampleProvider.TYPE_SLEEP_HR);
        if (!values.isEmpty()) {
            return average(values);
        }
        for (final XiaomiActivitySample sample : new XiaomiSampleProvider(device, session)
                .getAllActivitySamples(section.getFellAsleep(), section.getWokeUp())) {
            if (HeartRateUtils.getInstance().isValidHeartRateValue(sample.getHeartRate())) {
                values.add(sample.getHeartRate());
            }
        }
        return average(values);
    }

    private static int averageSpo2(final GBDevice device, final DaoSession session, final SleepResultSection.Builder section) {
        final List<Integer> values = sleepValues(device, session, section, XiaomiManualSampleProvider.TYPE_SLEEP_SPO2);
        if (!values.isEmpty()) {
            return average(values);
        }
        for (final Spo2Sample sample : new XiaomiSpo2SampleProvider(device, session)
                .getAllSamples(section.getFellAsleep() * 1000L, section.getWokeUp() * 1000L)) {
            if (sample.getSpo2() > 0) {
                values.add(sample.getSpo2());
            }
        }
        return average(values);
    }

    private static List<Integer> sleepValues(final GBDevice device, final DaoSession session,
                                             final SleepResultSection.Builder section, final int type) {
        return new ArrayList<>(new XiaomiManualSampleProvider(device, session)
                .getSleepValues(type, section.getFellAsleep() * 1000L, section.getWokeUp() * 1000L)
                .values());
    }

    /** @return the rounded average, or 0 without any values, which is what the official app sends then */
    static int average(@NonNull final List<Integer> values) {
        if (values.isEmpty()) {
            return 0;
        }
        long sum = 0;
        for (final int value : values) {
            sum += value;
        }
        return (int) Math.round((double) sum / values.size());
    }
}
