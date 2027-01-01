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
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Calendar;
import java.util.Locale;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.devices.BatteryLevelProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.BatteryLevel;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.BatteryState;
import nodomain.freeyourgadget.gadgetbridge.model.GenericItem;

/**
 * Shows in the details of a device when it was charged, and how long its battery will last.
 * <p>
 * Only for devices with a single battery, as the details don't say which battery they belong to.
 */
public final class BatteryDetails {
    private static final Logger LOG = LoggerFactory.getLogger(BatteryDetails.class);

    /** Older levels are not used, even if the last charge is not known. */
    private static final long MAX_HISTORY_MILLIS = 30 * DateUtils.DAY_IN_MILLIS;

    static final String PREF_LAST_CHARGE = "last_charge";
    /** From the time when this was only for Xiaomi. */
    private static final String PREF_LAST_CHARGE_OLD = "xiaomi_last_charge";

    private BatteryDetails() {
        // util class
    }

    public static boolean isSupported(@NonNull final GBDevice device) {
        return device.getDeviceCoordinator().getBatteryCount(device) == 1;
    }

    public static boolean isCharging(@NonNull final GBDevice device) {
        final BatteryState state = device.getBatteryState(0);
        return state == BatteryState.BATTERY_CHARGING || state == BatteryState.BATTERY_CHARGING_FULL;
    }

    /**
     * Some devices use the current time if the device sent none, and some send nonsense if they were never charged.
     *
     * @return whether this can be the time of the last charge
     */
    static boolean isPlausible(@Nullable final Calendar lastCharge, final long nowMillis) {
        if (lastCharge == null) {
            return false;
        }
        final long ageMillis = nowMillis - lastCharge.getTimeInMillis();
        return ageMillis > DateUtils.MINUTE_IN_MILLIS && ageMillis < DateUtils.YEAR_IN_MILLIS;
    }

    /** Shows the time of the last charge, if the device sent it. */
    public static void showLastCharge(@NonNull final Context context,
                                      @NonNull final GBDevice device,
                                      @Nullable final Calendar lastCharge) {
        if (!isPlausible(lastCharge, System.currentTimeMillis())) {
            return;
        }
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit()
                .putLong(PREF_LAST_CHARGE, lastCharge.getTimeInMillis())
                .apply();
        showLastCharge(context, device, lastCharge.getTimeInMillis());
    }

    private static void showLastCharge(final Context context, final GBDevice device, final long lastChargeMillis) {
        device.addDeviceInfo(new GenericItem(
                context.getString(R.string.battery_last_charged_title),
                DateTimeUtils.formatIsoDateTime(lastChargeMillis)
        ));
    }

    /**
     * Shows the last known charge of a device that was not connected yet since the start of the app. The remaining time
     * is not stored, because it is soon wrong without a new battery level.
     */
    public static void restore(@NonNull final Context context, @NonNull final GBDevice device) {
        final SharedPreferences prefs = GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
        final long lastChargeMillis = prefs.getLong(PREF_LAST_CHARGE, prefs.getLong(PREF_LAST_CHARGE_OLD, 0));
        if (lastChargeMillis > 0) {
            showLastCharge(context, device, lastChargeMillis);
        }
    }

    /**
     * Reads the levels since the last charge from the database. If the device didn't send when that was, the levels
     * tell it, since they went up.
     *
     * @return the time until the battery is empty, or -1 if unknown
     */
    public static long estimateRemainingMillis(@NonNull final GBDevice device,
                                               @NonNull final DaoSession session,
                                               @Nullable final Calendar lastCharge,
                                               final long nowMillis) {
        long from = nowMillis - MAX_HISTORY_MILLIS;
        if (isPlausible(lastCharge, nowMillis)) {
            from = Math.max(from, lastCharge.getTimeInMillis());
        }

        final BatteryEstimate estimate = new BatteryEstimate();
        for (final BatteryLevel sample : new BatteryLevelProvider(device, session).getAllSamples(0, from, nowMillis)) {
            if (sample.getLevel() >= 0 && sample.getLevel() <= 100) {
                estimate.add(sample.getTimestamp() * 1000L, sample.getLevel());
            }
        }
        final long remainingMillis = estimate.getRemainingMillis(nowMillis);
        final String address = device.getAddress();
        LOG.debug("Battery estimate of {}: {}. {}", address.substring(Math.max(0, address.length() - 2)), estimate,
                remainingMillis < 0 ? "Not enough to know the remaining time" : String.format(Locale.ROOT, "%.1f days left", remainingMillis / (double) DateUtils.DAY_IN_MILLIS));
        return remainingMillis;
    }

    /** @param remainingMillis the time until the battery is empty, or -1 to show none */
    public static void showRemaining(@NonNull final Context context,
                                     @NonNull final GBDevice device,
                                     final long remainingMillis) {
        final String title = context.getString(R.string.battery_remaining_title);
        if (remainingMillis < 0) {
            device.removeDeviceInfo(title);
            return;
        }

        final int hours = (int) (remainingMillis / DateUtils.HOUR_IN_MILLIS);
        final int days = Math.round(hours / 24f);
        // Days are too coarse for the last two days
        final String remaining = hours >= 48
                ? context.getResources().getQuantityString(R.plurals.battery_about_days, days, days)
                : context.getResources().getQuantityString(R.plurals.battery_about_hours, hours, hours);
        device.addDeviceInfo(new GenericItem(title, remaining));
    }
}
