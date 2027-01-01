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

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import org.json.JSONArray;
import org.json.JSONException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import nodomain.freeyourgadget.gadgetbridge.BuildConfig;
import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Part;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.TestAlarm;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * FOR THIS FORK ONLY: tests the alarms without the user, once for each version of the app and of the band. It also starts
 * {@link XiaomiSettingsTest}, so that only one of them runs at a time.
 * <p>
 * The connection can end at any time. So the alarms of a test are remembered before they are sent, and deleted after the next
 * connection if they are still there. This is also true for the test that rings.
 */
public final class XiaomiAlarmSlotTest {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiAlarmSlotTest.class);

    private static final String PREF_TESTED_VERSION = "xiaomi_tests_alarm_version";
    private static final String PREF_LEFT_ALARMS = "xiaomi_tests_alarm_left";
    /** The event log comes right after the files. */
    private static final long DELAY_MILLIS = 1_500;

    /** The bands that wait for their test, since there can only be one at a time. Only used on the main thread. */
    private static final Set<String> WAITING = new LinkedHashSet<>();
    /** The name of the band that is tested now, or null */
    @Nullable
    private static volatile String testedBand = null;

    private XiaomiAlarmSlotTest() {
    }

    /** Called after each transfer. */
    static void onTransferFinished(final GBDevice device) {
        if (!XiaomiTests.isSupported(device)) {
            return;
        }
        if (isNeeded(device)) {
            startLater(device);
        }
    }

    private static boolean isNeeded(final GBDevice device) {
        return isAlarmTestNeeded(device) || XiaomiSettingsTest.isNeeded(device);
    }

    private static boolean isAlarmTestNeeded(final GBDevice device) {
        final boolean isTested = getVersion(device).equals(getPrefs(device).getString(PREF_TESTED_VERSION, null));
        return !isTested || !getLeftAlarms(device).isEmpty();
    }

    /** @return the name of the band that is tested now, or null */
    @Nullable
    public static String getTestedBand() {
        return testedBand;
    }

    /** Called each time the band has sent its alarms. */
    static void onAlarms(final GBDevice device) {
        if (!getLeftAlarms(device).isEmpty() && !XiaomiBandFeatureTest.isRunning()) {
            startLater(device);
        }
    }

    /** Called each time the band has sent its settings. */
    static void onSettings(final GBDevice device) {
        if (XiaomiSettingsTest.hasOld(device) && testedBand == null) {
            startLater(device);
        }
    }

    static void reset(final GBDevice device) {
        getPrefs(device).edit().remove(PREF_TESTED_VERSION).apply();
    }

    private static void startLater(final GBDevice device) {
        final Handler handler = new Handler(Looper.getMainLooper());
        handler.post(() -> {
            if (WAITING.add(device.getAddress())) {
                handler.postDelayed(() -> startOrWait(handler, device), DELAY_MILLIS);
            }
        });
    }

    private static void startOrWait(final Handler handler, final GBDevice device) {
        // It is not worth to start a connection, it comes again after the next transfer
        if (!device.isInitialized() || !isNeeded(device)) {
            WAITING.remove(device.getAddress());
            return;
        }
        if (XiaomiBandFeatureTest.isRunning() || testedBand != null) {
            // Another band, or a test that the user has started
            handler.postDelayed(() -> startOrWait(handler, device), DELAY_MILLIS);
            return;
        }
        WAITING.remove(device.getAddress());
        final String name = device.getAliasOrName();
        testedBand = name;
        XiaomiTests.notifyChanged();
        GB.toast("Testing " + name + ". Please leave Bluetooth on until it is finished.", Toast.LENGTH_LONG, GB.INFO);

        new Thread(() -> {
            try {
                if (XiaomiSettingsTest.isNeeded(device)) {
                    XiaomiSettingsTest.run(device);
                }
                if (isAlarmTestNeeded(device)) {
                    final XiaomiBandFeatureTest test = new XiaomiBandFeatureTest(new NoUi(), new XiaomiBandAccess(device), Part.ALARM_SLOT);
                    final String version = getVersion(device);
                    test.run();
                    onFinished(device, test.getOutcome(), test.getProblem(), test.getEndReason(), version);
                }
            } finally {
                // Something is left if one of them could not be finished
                final boolean endedEarly = isNeeded(device);
                handler.post(() -> {
                    testedBand = null;
                    XiaomiTests.notifyChanged();
                    final String result = endedEarly ? " ended too early" : " is finished";
                    GB.toast("The test of " + name + result + (WAITING.isEmpty() ? "." : ". The next band follows."), Toast.LENGTH_LONG, GB.INFO);
                });
            }
        }, "band-test").start();
    }

    @VisibleForTesting
    static void onFinished(final GBDevice device, final XiaomiBandFeatureTest.Outcome outcome, final String problem, final String reason,
                           final String version) {
        switch (outcome) {
            case WORKED -> XiaomiTests.worked(device, XiaomiTests.Test.ALARM_SLOT, "Read back from the band");
            case PROBLEM -> XiaomiTests.problem(device, XiaomiTests.Test.ALARM_SLOT, problem);
            case ENDED -> {
                // For example since the connection ended
                XiaomiTests.open(device, XiaomiTests.Test.ALARM_SLOT, reason.isEmpty() ? "Ended early, again after the next refresh" : reason);
                return;
            }
        }
        getPrefs(device).edit().putString(PREF_TESTED_VERSION, version).apply();
    }

    @VisibleForTesting
    static String getVersion(final GBDevice device) {
        return BuildConfig.GIT_HASH_SHORT + " " + device.getFirmwareVersion();
    }

    // The alarm that may still be on the band

    @NonNull
    static List<TestAlarm> getLeftAlarms(final GBDevice device) {
        final List<TestAlarm> alarms = new ArrayList<>();
        try {
            final JSONArray json = new JSONArray(getPrefs(device).getString(PREF_LEFT_ALARMS, "[]"));
            for (int i = 0; i < json.length(); i++) {
                final JSONArray alarm = json.getJSONArray(i);
                alarms.add(new TestAlarm(alarm.getInt(0), alarm.getInt(1), alarm.getInt(2), true, false, 0, false));
            }
        } catch (final JSONException e) {
            LOG.error("Failed to read the alarms", e);
        }
        return alarms;
    }

    /** They are stored at once, since the app can end at any time. */
    static void setLeftAlarms(final GBDevice device, final List<TestAlarm> alarms) {
        final JSONArray json = new JSONArray();
        for (final TestAlarm alarm : alarms) {
            json.put(new JSONArray().put(alarm.position).put(alarm.hour).put(alarm.minute));
        }
        getPrefs(device).edit().putString(PREF_LEFT_ALARMS, json.toString()).commit();
    }

    private static SharedPreferences getPrefs(final GBDevice device) {
        return GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
    }

    /** This test never asks. */
    private static final class NoUi implements XiaomiBandFeatureTest.Ui {
        @Override
        public void status(final String text) {
        }

        @Override
        public int ask(@NonNull final String title, @NonNull final String message, final String... buttons) throws InterruptedException {
            throw new InterruptedException("Nobody to ask");
        }

        @Override
        public Integer askNumber(@NonNull final String title, @NonNull final String message) throws InterruptedException {
            throw new InterruptedException("Nobody to ask");
        }
    }
}
