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

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.GenericItem;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;

/**
 * When the device was charged, for its details. The time is kept in the preferences of the device, so that it
 * is still there after a restart of the app. The estimate of the remaining time is not kept, because it is
 * soon wrong without a new battery level.
 */
public final class XiaomiLastCharge {
    @VisibleForTesting
    static final String PREF_LAST_CHARGE = "xiaomi_last_charge";

    private XiaomiLastCharge() {
        // util class
    }

    /** @param remaining the estimated remaining time as text, or null if it is unknown */
    static void update(final GBDevice device, final Context context, final long chargeMillis, @Nullable final String remaining) {
        getPreferences(device).edit().putLong(PREF_LAST_CHARGE, chargeMillis).apply();
        show(device, context, chargeMillis, remaining);
    }

    /** Adds the stored time to the details of a device that was not connected yet since the start of the app. */
    public static void restore(@NonNull final GBDevice device, @NonNull final Context context) {
        final long chargeMillis = getPreferences(device).getLong(PREF_LAST_CHARGE, 0);
        if (chargeMillis > 0) {
            show(device, context, chargeMillis, null);
        }
    }

    private static void show(final GBDevice device, final Context context, final long chargeMillis, @Nullable final String remaining) {
        final String time = DateTimeUtils.formatIsoDateTime(chargeMillis);
        device.addDeviceInfo(new GenericItem(
                context.getString(R.string.battery_last_charged_title),
                remaining != null ? context.getString(R.string.battery_last_charged_and_left, time, remaining) : time
        ));
    }

    private static SharedPreferences getPreferences(final GBDevice device) {
        return GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
    }
}
