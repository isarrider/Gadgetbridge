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
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample;

public class FutureMinutesTest {
    private static final int START = 1_798_200_000;

    /** A block of 10 minutes without any value. */
    private static List<XiaomiActivitySample> emptyMinutes() {
        final List<XiaomiActivitySample> samples = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            final XiaomiActivitySample sample = new XiaomiActivitySample();
            sample.setTimestamp(START + i * 60);
            sample.setActiveCalories(ActivitySample.NOT_MEASURED);
            sample.setDistanceCm(ActivitySample.NOT_MEASURED);
            sample.setEnergy(i % 2 == 0 ? 0 : ActivitySample.NOT_MEASURED);
            sample.setSpo2(i % 2 == 0 ? 0 : 255);
            samples.add(sample);
        }
        return samples;
    }

    private static int remaining(final List<XiaomiActivitySample> samples, final int nowSeconds) {
        DailyDetailsParser.removeFutureMinutes(samples, nowSeconds);
        return samples.size();
    }

    @Test
    public void emptyMinutesToCome() {
        // The current minute stays
        assertEquals(4, remaining(emptyMinutes(), START + 3 * 60 + 30));
        assertEquals(4, remaining(emptyMinutes(), START + 3 * 60));
    }

    @Test
    public void emptyMinutesOfThePastStay() {
        assertEquals(10, remaining(emptyMinutes(), START + 24 * 60 * 60));
    }

    /** For example with a wrong time zone on the device. */
    @Test
    public void valuesAreNeverRemoved() {
        final List<XiaomiActivitySample> steps = emptyMinutes();
        steps.get(6).setSteps(1);
        assertEquals(7, remaining(steps, START));

        final List<XiaomiActivitySample> heartRate = emptyMinutes();
        heartRate.get(9).setHeartRate(60);
        assertEquals(10, remaining(heartRate, START));

        final List<XiaomiActivitySample> stress = emptyMinutes();
        stress.get(5).setStress(20);
        assertEquals(6, remaining(stress, START));

        final List<XiaomiActivitySample> energy = emptyMinutes();
        energy.get(7).setEnergy(50);
        assertEquals(8, remaining(energy, START));
    }

    @Test
    public void allInTheFuture() {
        final List<XiaomiActivitySample> samples = emptyMinutes();
        assertEquals(0, remaining(samples, START - 1));
        assertTrue(samples.isEmpty());
    }
}
