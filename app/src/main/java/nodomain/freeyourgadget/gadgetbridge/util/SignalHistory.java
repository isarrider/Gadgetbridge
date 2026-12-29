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

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import org.json.JSONArray;
import org.json.JSONException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.GenericItem;

/**
 * How strong the phone received a device during its last transfers, and how fast they were. For the details of the device
 * and for a chart. It is kept in the preferences of the device.
 * <p>
 * This is not how strong the device transmits, which most of them don't tell.
 */
public final class SignalHistory {
    private static final Logger LOG = LoggerFactory.getLogger(SignalHistory.class);

    static final String PREF_SIGNAL_HISTORY = "signal_history";
    /** With a few transfers a day, this is some months. */
    static final int MAX_ENTRIES = 300;
    private static final int MIN_GOOD = -70;
    private static final int MIN_MEDIUM = -85;

    /** One transfer. The signal is in dBm, which is always negative, and closer to 0 is better. */
    public record Entry(long timestampMillis, int average, int min, int max, int kbitPerSecond) {
    }

    private SignalHistory() {
        // util class
    }

    /** Stores a transfer and shows it in the details of the device. */
    public static void add(@NonNull final Context context, @NonNull final GBDevice device, @NonNull final Entry entry) {
        final List<Entry> entries = load(device);
        entries.add(entry);
        final JSONArray json = new JSONArray();
        for (final Entry e : entries.subList(Math.max(0, entries.size() - MAX_ENTRIES), entries.size())) {
            json.put(new JSONArray().put(e.timestampMillis).put(e.average).put(e.min).put(e.max).put(e.kbitPerSecond));
        }
        getPrefs(device).edit().putString(PREF_SIGNAL_HISTORY, json.toString()).apply();
        show(context, device, entry);
    }

    /** @return the oldest one first */
    @NonNull
    public static List<Entry> load(@NonNull final GBDevice device) {
        final List<Entry> entries = new ArrayList<>();
        final String stored = getPrefs(device).getString(PREF_SIGNAL_HISTORY, null);
        if (stored == null) {
            return entries;
        }
        try {
            final JSONArray json = new JSONArray(stored);
            for (int i = 0; i < json.length(); i++) {
                final JSONArray e = json.getJSONArray(i);
                entries.add(new Entry(e.getLong(0), e.getInt(1), e.getInt(2), e.getInt(3), e.getInt(4)));
            }
        } catch (final JSONException e) {
            LOG.warn("Failed to read the signal strength of the last transfers", e);
        }
        return entries;
    }

    /** Shows the last one of a device that was not connected yet since the start of the app. */
    public static void restore(@NonNull final Context context, @NonNull final GBDevice device) {
        final List<Entry> entries = load(device);
        if (!entries.isEmpty()) {
            show(context, device, entries.get(entries.size() - 1));
        }
    }

    private static void show(final Context context, final GBDevice device, final Entry entry) {
        device.addDeviceInfo(new GenericItem(
                context.getString(R.string.signal_strength_title),
                context.getString(
                        R.string.signal_strength_value,
                        entry.average,
                        context.getString(getRating(entry.average)),
                        DateTimeUtils.formatIsoDateTime(entry.timestampMillis)
                )
        ));
    }

    @StringRes
    static int getRating(final int dbm) {
        if (dbm >= MIN_GOOD) {
            return R.string.signal_strength_good;
        }
        return dbm >= MIN_MEDIUM ? R.string.signal_strength_medium : R.string.signal_strength_weak;
    }

    /** @return the one that is the closest to this time, or null if there are none */
    @Nullable
    public static Entry getNearest(@NonNull final List<Entry> entries, final long timestampMillis) {
        Entry nearest = null;
        for (final Entry entry : entries) {
            if (nearest == null || Math.abs(entry.timestampMillis - timestampMillis) < Math.abs(nearest.timestampMillis - timestampMillis)) {
                nearest = entry;
            }
        }
        return nearest;
    }

    private static SharedPreferences getPrefs(final GBDevice device) {
        return GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
    }
}
