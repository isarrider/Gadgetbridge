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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.User;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiDailySummarySample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;

public class XiaomiDataChecksTest extends TestBase {
    private static final int DAY = (int) (DateTimeUtils.dayStart(new Date(1_798_200_000_000L)).getTime() / 1000);

    private static XiaomiActivitySample minute(final int minute, final int level, final int steps, final int heartRate) {
        final XiaomiActivitySample sample = new XiaomiActivitySample();
        sample.setTimestamp(DAY + minute * 60);
        sample.setRawIntensity(level * 20);
        sample.setSteps(steps);
        sample.setHeartRate(heartRate);
        return sample;
    }

    private static List<XiaomiActivitySample> minutes(final int from, final int to, final int steps) {
        final List<XiaomiActivitySample> minutes = new ArrayList<>();
        for (int i = from; i < to; i++) {
            minutes.add(minute(i, 0, steps, 60));
        }
        return minutes;
    }

    private static XiaomiDailySummarySample summary(final int second, final Integer steps) {
        final XiaomiDailySummarySample summary = new XiaomiDailySummarySample();
        summary.setTimestamp((DAY + second) * 1000L);
        summary.setSteps(steps);
        return summary;
    }

    @Test
    public void gaps() {
        final List<XiaomiActivitySample> minutes = minutes(0, 10, 0);
        assertTrue(XiaomiDataChecks.describeGaps(minutes).startsWith("10 since "));
        assertTrue(XiaomiDataChecks.describeGaps(minutes).endsWith(", 0 gaps"));
        minutes.addAll(minutes(12, 15, 0));
        minutes.addAll(minutes(20, 21, 0));
        final String text = XiaomiDataChecks.describeGaps(minutes);
        assertTrue(text, text.contains("14 since "));
        assertTrue(text, text.contains(", 2 gaps with 7 minutes, the longest has 5 from "));
        assertTrue(text, text.endsWith(" 00:15:00"));
    }

    @Test
    public void steps() {
        final List<XiaomiActivitySample> minutes = minutes(0, 24 * 60 + 10, 1);
        // The final summary comes just after midnight, and belongs to the day before
        final Map<String, String> results = XiaomiDataChecks.checkData(minutes, List.of(summary(24 * 3600 + 1, 1450), summary(3600, 60)));
        assertEquals(2, results.size());
        final String text = new ArrayList<>(results.values()).get(1);
        // The first minute of the next day has started when the band wrote it
        assertTrue(text, text.startsWith("the minutes have -9 compared with"));
        assertTrue(text, text.endsWith("(-0.6 %)"));
    }

    @Test
    public void stepsAreNotCompared() {
        final List<XiaomiActivitySample> minutes = minutes(10, 100, 1);
        assertNull(XiaomiDataChecks.describeSteps(minutes, DAY, DAY + 3600, 100));
        assertNull(XiaomiDataChecks.describeSteps(minutes, DAY + 600, DAY + 3600, 0));
        assertNull(XiaomiDataChecks.describeSteps(minutes, DAY + 600, DAY + 3600, null));
    }

    @Test
    public void levels() {
        final List<XiaomiActivitySample> minutes = minutes(0, 5, 0);
        minutes.add(minute(5, 3, 90, 95));
        minutes.add(minute(6, 3, 100, 100));
        minutes.add(minute(7, 3, 110, 105));
        // No heart rate
        minutes.add(minute(8, 4, 120, 255));
        assertEquals(
                "level 0: 5 minutes, 0 steps a minute; level 3: 3 minutes, 100 steps a minute, pulse +40; level 4: 1 minutes, 120 steps a minute",
                XiaomiDataChecks.describeLevels(minutes)
        );
    }

    /** From a real log: the minute of the total went on, which was a lot compared with the 302 steps of the morning. */
    @Test
    public void totalInTheMiddleOfAMinute() {
        final List<XiaomiActivitySample> minutes = new ArrayList<>();
        minutes.add(minute(0, 1, 302, 80));
        minutes.add(minute(1, 1, 0, 80));
        minutes.add(minute(2, 1, 0, 80));
        minutes.add(minute(3, 1, 42, 80));
        assertEquals(0, XiaomiDataChecks.getWorstStepDifference(minutes, List.of(summary(3 * 60 + 14, 302))), 0);
        assertEquals(0, XiaomiDataChecks.getWorstStepDifference(minutes, List.of(summary(3 * 60 + 14, 344))), 0);
        assertEquals(0.5, XiaomiDataChecks.getWorstStepDifference(minutes, List.of(summary(3 * 60 + 14, 688))), 0);
        assertEquals(0.51, XiaomiDataChecks.getWorstStepDifference(minutes, List.of(summary(3 * 60 + 14, 200))), 0.001);
    }

    @Test
    public void walks() {
        final List<XiaomiActivitySample> minutes = minutes(0, 5, 0);
        assertEquals("no brisk walk of 5 minutes yet", XiaomiDataChecks.describeWalks(minutes));
        // Too short
        for (int i = 5; i < 9; i++) {
            minutes.add(minute(i, 3, 110, 100));
        }
        assertEquals("no brisk walk of 5 minutes yet", XiaomiDataChecks.describeWalks(minutes));
        // There are minutes missing in between, so this is another one
        for (int i = 20; i < 26; i++) {
            minutes.add(minute(i, i == 20 ? 0 : 3, 100, 100));
        }
        minutes.add(minute(26, 0, 99, 80));
        // Enough steps, but not active
        for (int i = 27; i < 32; i++) {
            minutes.add(minute(i, 1, 120, 80));
        }
        final String text = XiaomiDataChecks.describeWalks(minutes);
        assertTrue(text, text.startsWith("1 of 2 brisk walks count as active minutes. Latest: "));
        assertTrue(text, text.contains(" 00:20:00 with 5 of 6 minutes active; "));
        assertTrue(text, text.endsWith(" 00:27:00 with 0 of 5 minutes active"));
    }

    @Test
    public void fromTheDatabase() {
        final GBDevice gbDevice = createDummyGDevice("AA:BB:CC:DD:EE:01");
        final Map<String, String> results = new HashMap<>();
        XiaomiDataChecks.run(gbDevice, (check, start, rest) -> results.put(check + " " + start, rest));
        assertTrue(results.isEmpty());

        final Device device = DBHelper.getDevice(gbDevice, daoSession);
        final User user = DBHelper.getUser(daoSession);
        final int now = (int) (System.currentTimeMillis() / 1000) / 60 * 60;
        // The last one is too old
        for (final int secondsAgo : new int[]{60, 120, 8 * 24 * 3600}) {
            final XiaomiActivitySample sample = minute(0, 1, 5, 70);
            sample.setTimestamp(now - secondsAgo);
            sample.setDeviceId(device.getId());
            sample.setUserId(user.getId());
            daoSession.getXiaomiActivitySampleDao().insert(sample);
        }
        XiaomiDataChecks.run(gbDevice, (check, start, rest) -> results.put(check + " " + start, rest));
        assertEquals(3, results.size());
        assertEquals("no brisk walk of 5 minutes yet", results.get("walks last 7 days: "));
        assertTrue(results.get("data minutes: "), results.get("data minutes: ").startsWith("2 since "));
        assertEquals("level 1: 2 minutes, 5 steps a minute", results.get("intensity last 7 days: "));
    }
}
