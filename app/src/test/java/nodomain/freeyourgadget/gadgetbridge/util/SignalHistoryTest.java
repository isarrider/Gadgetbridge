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
package nodomain.freeyourgadget.gadgetbridge.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;

import org.junit.Test;
import org.robolectric.Robolectric;

import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.SignalStrengthActivity;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.ItemWithDetails;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class SignalHistoryTest extends TestBase {
    private static final long START = 1_798_200_000_000L;

    private final GBDevice device = new GBDevice("00:11:22:33:44:77", "Band", null, null, DeviceType.MIBAND9ACTIVE);

    private void add(final int index, final int signal) {
        SignalHistory.add(getContext(), device, new SignalHistory.Entry(START + index * 60_000L, signal, signal - 3, signal + 2, 200));
    }

    private String getShown(final GBDevice device) {
        final ItemWithDetails shown = device.getDeviceInfo(getContext().getString(R.string.signal_strength_title));
        return shown == null ? null : shown.getDetails();
    }

    @Test
    public void showsTheLastOne() {
        assertNull(getShown(device));
        add(0, -80);
        add(1, -58);
        assertTrue(getShown(device), getShown(device).startsWith("-58 dBm (good), "));

        // After a restart of the app
        final GBDevice restarted = new GBDevice(device.getAddress(), "Band", null, null, DeviceType.MIBAND9ACTIVE);
        SignalHistory.restore(getContext(), restarted);
        assertEquals(getShown(device), getShown(restarted));
    }

    @Test
    public void ratings() {
        assertEquals(R.string.signal_strength_good, SignalHistory.getRating(-70));
        assertEquals(R.string.signal_strength_medium, SignalHistory.getRating(-71));
        assertEquals(R.string.signal_strength_medium, SignalHistory.getRating(-85));
        assertEquals(R.string.signal_strength_weak, SignalHistory.getRating(-86));
    }

    @Test
    public void keepsOnlyTheNewest() {
        for (int i = 0; i < SignalHistory.MAX_ENTRIES + 5; i++) {
            add(i, -60);
        }
        final List<SignalHistory.Entry> entries = SignalHistory.load(device);
        assertEquals(SignalHistory.MAX_ENTRIES, entries.size());
        assertEquals(START + 5 * 60_000L, entries.get(0).timestampMillis());
        assertEquals(new SignalHistory.Entry(START + 5 * 60_000L, -60, -63, -58, 200), entries.get(0));
    }

    @Test
    public void nearest() {
        assertNull(SignalHistory.getNearest(List.of(), START));
        add(0, -60);
        add(10, -70);
        final List<SignalHistory.Entry> entries = SignalHistory.load(device);
        assertEquals(-60, SignalHistory.getNearest(entries, START + 4 * 60_000L).average());
        assertEquals(-70, SignalHistory.getNearest(entries, START + 99 * 60_000L).average());
    }

    @Test
    public void damagedData() {
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit().putString(SignalHistory.PREF_SIGNAL_HISTORY, "[[1,2").commit();
        assertTrue(SignalHistory.load(device).isEmpty());
        add(0, -60);
        assertEquals(1, SignalHistory.load(device).size());
    }

    /** With no, one and two transfers. */
    @Test
    public void chartOpens() {
        for (int i = 0; i < 3; i++) {
            final Intent intent = new Intent(getContext(), SignalStrengthActivity.class).putExtra(GBDevice.EXTRA_DEVICE, device);
            Robolectric.buildActivity(SignalStrengthActivity.class, intent).setup().pause().stop().destroy();
            add(i, -60 - i);
        }
    }
}
