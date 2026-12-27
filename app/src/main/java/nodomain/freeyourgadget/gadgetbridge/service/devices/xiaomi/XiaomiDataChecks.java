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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySampleDao;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiDailySummarySample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiDailySummarySampleDao;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;

/**
 * Checks the stored data of the last days for {@link XiaomiBandChecks}. The results only have differences, but no steps of a
 * day and no heart rates.
 */
final class XiaomiDataChecks {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiDataChecks.class);

    private static final int DAYS = 7;
    private static final int DAY_SECONDS = 24 * 60 * 60;
    /** The final summary of a day has the time of some seconds after midnight. */
    private static final int SUMMARY_DELAY_SECONDS = 120;
    private static final int MAX_SUMMARIES = 3;
    /** The parser stores the levels 0 to 5 as 0 to 100. */
    private static final int LEVEL_STEP = 20;

    private XiaomiDataChecks() {
    }

    /** @return the results of the minutes and the steps. The keys are the starts of the lines. */
    @NonNull
    static Map<String, String> checkData(final List<XiaomiActivitySample> minutes, final List<XiaomiDailySummarySample> summaries) {
        final Map<String, String> results = new LinkedHashMap<>();
        results.put("minutes: ", describeGaps(minutes));
        for (final XiaomiDailySummarySample summary : summaries) {
            final int end = (int) (summary.getTimestamp() / 1000);
            final Date day = DateTimeUtils.dayStart(new Date((end - SUMMARY_DELAY_SECONDS) * 1000L));
            final String result = describeSteps(minutes, (int) (day.getTime() / 1000), end, summary.getSteps());
            if (result != null) {
                results.putIfAbsent("steps of " + format("yyyy-MM-dd", day) + ": ", result);
            }
        }
        return results;
    }

    /** Loads the data and calls the other methods. */
    static void run(final GBDevice device, final Consumer consumer) {
        try (DBHandler handler = GBApplication.acquireDB()) {
            final long deviceId = DBHelper.getDevice(device, handler.getDaoSession()).getId();
            final long now = System.currentTimeMillis();
            final List<XiaomiActivitySample> minutes = handler.getDaoSession().getXiaomiActivitySampleDao().queryBuilder()
                    .where(
                            XiaomiActivitySampleDao.Properties.DeviceId.eq(deviceId),
                            XiaomiActivitySampleDao.Properties.Timestamp.ge((int) (now / 1000) - DAYS * DAY_SECONDS)
                    )
                    .orderAsc(XiaomiActivitySampleDao.Properties.Timestamp)
                    .list();
            // The latest one of a day comes first
            final List<XiaomiDailySummarySample> summaries = handler.getDaoSession().getXiaomiDailySummarySampleDao().queryBuilder()
                    .where(
                            XiaomiDailySummarySampleDao.Properties.DeviceId.eq(deviceId),
                            XiaomiDailySummarySampleDao.Properties.Timestamp.ge(now - (DAYS - 1) * DAY_SECONDS * 1000L)
                    )
                    .orderDesc(XiaomiDailySummarySampleDao.Properties.Timestamp)
                    .limit(MAX_SUMMARIES * 4)
                    .list();
            if (minutes.isEmpty()) {
                return;
            }
            for (final Map.Entry<String, String> result : checkData(minutes, summaries).entrySet()) {
                consumer.accept(XiaomiBandChecks.DATA, result.getKey(), result.getValue());
            }
            consumer.accept(XiaomiBandChecks.INTENSITY, "last " + DAYS + " days: ", describeLevels(minutes));
        } catch (final Exception e) {
            LOG.error("Failed to check the data", e);
        }
    }

    interface Consumer {
        void accept(String check, String start, String rest);
    }

    /** The band has a value for each minute in which it is on, also if nobody wears it. So a gap means that it was off, or a bug. */
    static String describeGaps(final List<XiaomiActivitySample> minutes) {
        int gaps = 0;
        int missing = 0;
        int longest = 0;
        int longestStart = 0;
        for (int i = 1; i < minutes.size(); i++) {
            final int start = minutes.get(i - 1).getTimestamp();
            final int length = (minutes.get(i).getTimestamp() - start) / 60 - 1;
            if (length > 0) {
                gaps++;
                missing += length;
                if (length > longest) {
                    longest = length;
                    longestStart = start + 60;
                }
            }
        }
        final String text = String.format(
                Locale.ROOT, "%d since %s, %d gaps", minutes.size(), formatSeconds(minutes.get(0).getTimestamp()), gaps
        );
        return gaps == 0 ? text : text + String.format(
                Locale.ROOT, " with %d minutes, the longest has %d from %s", missing, longest, formatSeconds(longestStart)
        );
    }

    /** @return null if the minutes don't begin at the start of the day, or if the band did not count */
    @Nullable
    static String describeSteps(final List<XiaomiActivitySample> minutes, final int from, final int to, @Nullable final Integer total) {
        if (total == null || total <= 0 || minutes.isEmpty() || minutes.get(0).getTimestamp() > from) {
            return null;
        }
        int sum = 0;
        for (final XiaomiActivitySample minute : minutes) {
            if (minute.getTimestamp() >= from && minute.getTimestamp() < to) {
                sum += Math.max(0, minute.getSteps());
            }
        }
        return String.format(
                Locale.ROOT, "the minutes have %+d compared with the total of the band at %s (%+.1f %%)",
                sum - total, formatSeconds(to), 100f * (sum - total) / total
        );
    }

    /** What the levels of the intensity have in common. The meaning of 4 and 5 is not known. */
    static String describeLevels(final List<XiaomiActivitySample> minutes) {
        final TreeMap<Integer, List<Integer>> steps = new TreeMap<>();
        final TreeMap<Integer, List<Integer>> heartRates = new TreeMap<>();
        for (final XiaomiActivitySample minute : minutes) {
            if (minute.getRawIntensity() < 0 || minute.getRawIntensity() % LEVEL_STEP != 0) {
                continue;
            }
            final int level = minute.getRawIntensity() / LEVEL_STEP;
            steps.computeIfAbsent(level, key -> new ArrayList<>()).add(Math.max(0, minute.getSteps()));
            if (minute.getHeartRate() > 30 && minute.getHeartRate() < 250) {
                heartRates.computeIfAbsent(level, key -> new ArrayList<>()).add(minute.getHeartRate());
            }
        }
        final List<Integer> still = heartRates.get(0);
        final List<String> texts = new ArrayList<>();
        for (final Map.Entry<Integer, List<Integer>> level : steps.entrySet()) {
            String text = String.format(
                    Locale.ROOT, "level %d: %d minutes, %d steps a minute", level.getKey(), level.getValue().size(), median(level.getValue())
            );
            final List<Integer> levelHeartRates = heartRates.get(level.getKey());
            if (level.getKey() > 0 && still != null && levelHeartRates != null) {
                text += String.format(Locale.ROOT, ", pulse %+d", median(levelHeartRates) - median(still));
            }
            texts.add(text);
        }
        return String.join("; ", texts);
    }

    private static int median(final List<Integer> values) {
        Collections.sort(values);
        return values.get(values.size() / 2);
    }

    private static String formatSeconds(final int timestamp) {
        return format("yyyy-MM-dd HH:mm:ss", new Date(timestamp * 1000L));
    }

    private static String format(final String pattern, final Date date) {
        return new SimpleDateFormat(pattern, Locale.ROOT).format(date);
    }
}
