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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.google.protobuf.InvalidProtocolBufferException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import nodomain.freeyourgadget.gadgetbridge.BuildConfig;
import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.HeartRate;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.SpO2;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * FOR THIS FORK ONLY: tests if the app can change the settings for the heart rate and SpO₂, without the user.
 * <p>
 * It changes two alerts the same way as the settings page does, reads them back, and then sends the old settings exactly as the
 * band reported them. The connection can end at any time, so the old settings are stored before anything is changed. They are
 * sent after the next connection if the band still has the ones of the test.
 * <p>
 * The values in between can't cause an alert too easily: the highest limit for the heart rate, and the lowest for SpO₂.
 */
final class XiaomiSettingsTest {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiSettingsTest.class);

    private static final String PREF_TESTED_VERSION = "xiaomi_tests_settings_version";
    private static final String PREF_OLD_SETTINGS = "xiaomi_tests_settings_old";

    /// Two values of each list in the settings, since the test needs a different one than now
    private static final int[] HEART_RATE_LIMITS = {150, 140};
    private static final int[] SPO2_LIMITS = {80, 85};

    enum Outcome {WORKED, PROBLEM, ENDED}

    /** What the band has reported. */
    record Settings(HeartRate heartRate, SpO2 spo2) {
        int getHeartRateLimit() {
            return heartRate.getAlarmHighEnabled() ? heartRate.getAlarmHighThreshold() : 0;
        }

        int getSpo2Limit() {
            return spo2.getAlarmLow().getAlarmLowEnabled() ? spo2.getAlarmLow().getAlarmLowThreshold() : 0;
        }

        /** Whether everything except for the two limits is the same. */
        boolean isSameExceptLimits(final Settings other) {
            return withoutLimit(heartRate).equals(withoutLimit(other.heartRate)) && withoutLimit(spo2).equals(withoutLimit(other.spo2));
        }

        /** The limit of an alert that is off doesn't matter, and the band may keep another one than the app has sent. */
        boolean isSame(final Settings other) {
            return isSameExceptLimits(other) && getHeartRateLimit() == other.getHeartRateLimit() && getSpo2Limit() == other.getSpo2Limit();
        }

        private static HeartRate withoutLimit(final HeartRate settings) {
            final HeartRate.Builder builder = settings.toBuilder().clearAlarmHighEnabled().clearAlarmHighThreshold();
            if (!settings.getHeartRateAlarmLow().getAlarmLowEnabled()) {
                builder.clearHeartRateAlarmLow();
            }
            return builder.build();
        }

        private static SpO2 withoutLimit(final SpO2 settings) {
            return settings.toBuilder().clearAlarmLow().build();
        }
    }

    /** All methods are called on the test thread. */
    interface Band {
        boolean isConnected();

        /** During a transfer, the app ignores all changes of settings. */
        boolean isBusy();

        /** Asks the band for its settings. The answer comes later, see {@link #getReceived()}. */
        void request();

        /** @return the latest answer since the last call of {@link #request()}, or null as long as one of them is missing */
        @Nullable
        Settings getReceived();

        /** The same way as the settings page of the app. */
        void change(int heartRateLimit, int spo2Limit);

        /** Sends them exactly as they are. */
        void send(Settings settings);

        @Nullable
        Settings getOld();

        /** They have to be stored when this returns, since the app can end at any time. */
        void setOld(@Nullable Settings settings);
    }

    private static final class EndedException extends Exception {
        EndedException(final String reason) {
            super(reason);
        }
    }

    private final Band band;
    /// Divides all waiting times, for the unit test
    private final int speed;
    private final List<String> problems = new ArrayList<>();
    private String endReason = "";
    private Outcome outcome = Outcome.ENDED;

    XiaomiSettingsTest(final Band band, final int speed) {
        this.band = band;
        this.speed = speed;
    }

    Outcome getOutcome() {
        return outcome;
    }

    String getProblem() {
        return String.join(". ", problems);
    }

    String getEndReason() {
        return endReason;
    }

    /** Blocks for some seconds, so it needs its own thread. */
    void run() {
        note("started");
        try {
            restoreAfterLastTest();
            test();
            outcome = problems.isEmpty() ? Outcome.WORKED : Outcome.PROBLEM;
        } catch (final EndedException e) {
            endReason = e.getMessage();
            note("ended: " + endReason);
        } catch (final InterruptedException e) {
            note("stopped");
        } catch (final RuntimeException e) {
            LOG.error("SELFTEST SETTINGS failed", e);
            problems.add("Error in the app: " + e);
            outcome = Outcome.PROBLEM;
        }
        note("finished: " + outcome);
    }

    private void test() throws InterruptedException, EndedException {
        final Settings old = read();
        final int heartRateLimit = getOther(HEART_RATE_LIMITS, old.getHeartRateLimit());
        final int spo2Limit = getOther(SPO2_LIMITS, old.getSpo2Limit());

        band.setOld(old);
        try {
            waitForTransfer();
            band.change(heartRateLimit, spo2Limit);
            final Settings changed = read();
            check(changed.getHeartRateLimit() == heartRateLimit, "The app can change the heart rate alert", "The app can't change the heart rate alert");
            check(changed.getSpo2Limit() == spo2Limit, "The app can change the SpO₂ alert", "The app can't change the SpO₂ alert");
            check(changed.isSameExceptLimits(old), "All other settings are the same", "This also changed other settings");
        } finally {
            // Also if something went wrong before. Without a connection, it happens after the next one.
            if (band.isConnected()) {
                band.send(old);
            }
        }
        if (read().isSame(old)) {
            check(true, "The old settings are back", "");
            band.setOld(null);
        } else {
            check(false, "", "The old settings are not back. Please check the alerts for heart rate and SpO₂");
        }
    }

    /** The connection ended before the last test could send the old settings. */
    private void restoreAfterLastTest() throws InterruptedException, EndedException {
        final Settings old = band.getOld();
        if (old == null) {
            return;
        }
        final Settings now = read();
        // If it is another value, the user has changed it since then
        final boolean heartRate = now.getHeartRateLimit() == getOther(HEART_RATE_LIMITS, old.getHeartRateLimit());
        final boolean spo2 = now.getSpo2Limit() == getOther(SPO2_LIMITS, old.getSpo2Limit());
        if (heartRate || spo2) {
            note("Sending the old settings of the last test");
            final Settings wanted = new Settings(heartRate ? old.heartRate : now.heartRate, spo2 ? old.spo2 : now.spo2);
            waitForTransfer();
            band.send(wanted);
            if (!read().isSame(wanted)) {
                throw new EndedException("The settings from before the last test are not back. Please check the alerts for heart rate and SpO₂.");
            }
        }
        band.setOld(null);
    }

    private static int getOther(final int[] limits, final int current) {
        return limits[0] == current ? limits[1] : limits[0];
    }

    private void waitForTransfer() throws InterruptedException {
        for (int i = 0; i < 1800 && band.isBusy(); i++) {
            sleep(100);
        }
    }

    @NonNull
    private Settings read() throws InterruptedException, EndedException {
        // The band answers in the order of the messages, so this only has to be sent after a change
        sleep(300);
        band.request();
        for (int i = 0; i < 100; i++) {
            if (!band.isConnected()) {
                break;
            }
            final Settings settings = band.getReceived();
            if (settings != null) {
                // The app stores the values right after it got them
                sleep(300);
                return settings;
            }
            sleep(100);
        }
        throw new EndedException(band.isConnected() ? "The band did not send its settings" : "The connection ended too early. It starts again after the next refresh.");
    }

    private void sleep(final long millis) throws InterruptedException {
        Thread.sleep(Math.max(1, millis / speed));
    }

    private void note(final String text) {
        LOG.info("SELFTEST SETTINGS • {}", text);
    }

    private void check(final boolean success, final String ifPassed, final String ifFailed) {
        if (!success) {
            problems.add(ifFailed);
        }
        LOG.info("SELFTEST SETTINGS {} {}", success ? "✓" : "✗", success ? ifPassed : ifFailed);
    }

    // ---- when it runs ----

    /**
     * Only once for each version of the band, since it changes something that matters. After a problem, a new version of the app
     * tries it again.
     */
    static boolean isNeeded(final GBDevice device) {
        final String tested = getPrefs(device).getString(PREF_TESTED_VERSION, "");
        return hasOld(device) || !tested.equals(getVersion(device, true)) && !tested.equals(getVersion(device, false));
    }

    static boolean hasOld(final GBDevice device) {
        return getPrefs(device).contains(PREF_OLD_SETTINGS);
    }

    static void reset(final GBDevice device) {
        getPrefs(device).edit().remove(PREF_TESTED_VERSION).apply();
    }

    private static String getVersion(final GBDevice device, final boolean worked) {
        return (worked ? "" : BuildConfig.GIT_HASH_SHORT + " ") + device.getFirmwareVersion();
    }

    static void run(final GBDevice device) {
        final XiaomiSettingsTest test = new XiaomiSettingsTest(new RealBand(device), 1);
        test.run();
        onFinished(device, test.getOutcome(), test.getProblem(), test.getEndReason());
    }

    @VisibleForTesting
    static void onFinished(final GBDevice device, final Outcome outcome, final String problem, final String reason) {
        switch (outcome) {
            case WORKED -> XiaomiTests.worked(device, XiaomiTests.Test.SETTINGS, "Read back from the band");
            case PROBLEM -> XiaomiTests.problem(device, XiaomiTests.Test.SETTINGS, problem);
            case ENDED -> {
                XiaomiTests.open(device, XiaomiTests.Test.SETTINGS, reason.isEmpty() ? "Ended early, again after the next refresh" : reason);
                return;
            }
        }
        getPrefs(device).edit().putString(PREF_TESTED_VERSION, getVersion(device, outcome == Outcome.WORKED)).apply();
    }

    private static SharedPreferences getPrefs(final GBDevice device) {
        return GBApplication.getDeviceSpecificSharedPrefs(device.getAddress());
    }

    // ---- the old settings ----

    @Nullable
    static Settings loadOld(final GBDevice device) {
        final String stored = getPrefs(device).getString(PREF_OLD_SETTINGS, null);
        if (stored == null) {
            return null;
        }
        try {
            final String[] parts = stored.split(" ", -1);
            return new Settings(HeartRate.parseFrom(GB.hexStringToByteArray(parts[0])), SpO2.parseFrom(GB.hexStringToByteArray(parts[1])));
        } catch (final InvalidProtocolBufferException | RuntimeException e) {
            LOG.error("Failed to read the old settings", e);
            storeOld(device, null);
            return null;
        }
    }

    static void storeOld(final GBDevice device, @Nullable final Settings settings) {
        final SharedPreferences.Editor editor = getPrefs(device).edit();
        if (settings == null) {
            editor.remove(PREF_OLD_SETTINGS);
        } else {
            editor.putString(PREF_OLD_SETTINGS, GB.hexdump(settings.heartRate.toByteArray()) + " " + GB.hexdump(settings.spo2.toByteArray()));
        }
        editor.commit();
    }

    // ---- the band ----

    /// The latest answers, by the address of the band
    private static final Map<String, HeartRate> HEART_RATE = new ConcurrentHashMap<>();
    private static final Map<String, SpO2> SPO2 = new ConcurrentHashMap<>();

    /** Called each time a band has sent these settings. */
    static void onHeartRate(final GBDevice device, final HeartRate settings) {
        HEART_RATE.put(device.getAddress(), settings);
    }

    static void onSpo2(final GBDevice device, final SpO2 settings) {
        SPO2.put(device.getAddress(), settings);
    }

    private static final class RealBand implements Band {
        private final String address;
        private final XiaomiBandAccess access;

        private RealBand(final GBDevice device) {
            this.address = device.getAddress();
            this.access = new XiaomiBandAccess(device);
        }

        @Override
        public boolean isConnected() {
            return access.isConnected();
        }

        @Override
        public boolean isBusy() {
            return access.isBusy();
        }

        @Override
        public void request() {
            HEART_RATE.remove(address);
            SPO2.remove(address);
            new Handler(Looper.getMainLooper()).post(() -> XiaomiSupport.requestSettingsForTest(address));
        }

        @Nullable
        @Override
        public Settings getReceived() {
            final HeartRate heartRate = HEART_RATE.get(address);
            final SpO2 spo2 = SPO2.get(address);
            return heartRate != null && spo2 != null ? new Settings(heartRate, spo2) : null;
        }

        @Override
        public void change(final int heartRateLimit, final int spo2Limit) {
            // At once, since they are read on another thread
            GBApplication.getDeviceSpecificSharedPrefs(address).edit()
                    .putString(DeviceSettingsPreferenceConst.PREF_HEARTRATE_ALERT_HIGH_THRESHOLD, String.valueOf(heartRateLimit))
                    .putString(DeviceSettingsPreferenceConst.PREF_SPO2_LOW_ALERT_THRESHOLD, String.valueOf(spo2Limit))
                    .commit();
            GBApplication.deviceService(access.device()).onSendConfiguration(DeviceSettingsPreferenceConst.PREF_HEARTRATE_ALERT_HIGH_THRESHOLD);
            GBApplication.deviceService(access.device()).onSendConfiguration(DeviceSettingsPreferenceConst.PREF_SPO2_LOW_ALERT_THRESHOLD);
        }

        @Override
        public void send(final Settings settings) {
            new Handler(Looper.getMainLooper()).post(() -> XiaomiSupport.sendSettingsForTest(address, settings.heartRate, settings.spo2));
        }

        @Nullable
        @Override
        public Settings getOld() {
            return loadOld(access.device());
        }

        @Override
        public void setOld(@Nullable final Settings settings) {
            storeOld(access.device(), settings);
        }
    }
}
