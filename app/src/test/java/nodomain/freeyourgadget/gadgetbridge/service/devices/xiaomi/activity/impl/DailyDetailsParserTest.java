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

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Date;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class DailyDetailsParserTest {
    /** Of a real Smart Band 9 Active. */
    private static final byte[] HEADER = GB.hexStringToByteArray("BEECC0FCC0");
    private static final Date START = new Date(1_766_649_600_000L);

    private final DailyDetailsStats stats = new DailyDetailsStats();

    private List<XiaomiActivitySample> decode(final String... minutes) {
        final ByteBuffer buf = ByteBuffer.wrap(GB.hexStringToByteArray(String.join("", minutes)));
        return DailyDetailsParser.decode(3, HEADER, buf.order(ByteOrder.LITTLE_ENDIAN), START, stats);
    }

    @Test
    public void realMinutes() {
        final List<XiaomiActivitySample> samples = decode(
                // 2 kcal of activity type 2, without steps
                "004082000000000068000000",
                // 14 steps, 7 metres
                "0E4000000700000000000000"
        );
        assertEquals(2, samples.size());

        assertEquals(START.getTime() / 1000, samples.get(0).getTimestamp());
        assertEquals(0, samples.get(0).getSteps());
        assertEquals(2, samples.get(0).getActiveCalories());
        assertEquals(0, samples.get(0).getRawIntensity());

        assertEquals(START.getTime() / 1000 + 60, samples.get(1).getTimestamp());
        assertEquals(14, samples.get(1).getSteps());
        assertEquals(700, samples.get(1).getDistanceCm());

        assertEquals(
                "minutes by activity type {0=1, 2=1}, by intensity {0=2}, by total calories {0=1, 26=1}, "
                        + "sum of total calories 26 (unknown unit)",
                stats.toString()
        );
    }

    @Test
    public void allFieldsAtTheirPlace() {
        // Made up: 100 steps, 5 kcal, intensity 4 with sport 1, 80 m, heart rate 120, SpO₂ 97, stress 30
        final XiaomiActivitySample sample = decode("6440" + "45" + "81" + "5000" + "78" + "0068" + "61" + "1E" + "00").get(0);
        assertEquals(100, sample.getSteps());
        assertEquals(5, sample.getActiveCalories());
        assertEquals(80, sample.getRawIntensity());
        assertEquals(8000, sample.getDistanceCm());
        assertEquals(120, sample.getHeartRate());
        assertEquals(97, (int) sample.getSpo2());
        assertEquals(30, (int) sample.getStress());
    }

    @Test
    public void activeFromMediumIntensity() {
        // The levels 0, 2, 3, 5, and 7, which means that there is none
        final List<XiaomiActivitySample> samples = decode(
                "004000000000000000000000",
                "004000400000000000000000",
                "004000600000000000000000",
                "004000A00000000000000000",
                "004000E00000000000000000"
        );
        assertEquals(0, samples.get(0).getRawIntensity());
        assertEquals(40, samples.get(1).getRawIntensity());
        assertEquals(60, samples.get(2).getRawIntensity());
        assertEquals(100, samples.get(3).getRawIntensity());
        assertEquals(0, samples.get(4).getRawIntensity());
        assertEquals(2, DailyDetailsParser.countActiveMinutes(samples));
    }
}
