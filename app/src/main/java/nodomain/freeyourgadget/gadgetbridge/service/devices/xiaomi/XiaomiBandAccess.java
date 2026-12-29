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

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.ConcurrentModificationException;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiManualSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiSleepSessionProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.Alarm;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiManualSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.RecordedDataTypes;
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession;

/** FOR THIS FORK ONLY: the access of {@link XiaomiBandFeatureTest} to the band and to the stored data. */
final class XiaomiBandAccess implements XiaomiBandFeatureTest.Band {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiBandAccess.class);
    private static final long HOUR_MILLIS = 60 * 60 * 1000L;

    /// Only used on one thread
    private GBDevice device;
    private final String address;

    XiaomiBandAccess(final GBDevice device) {
        this.device = device;
        this.address = device.getAddress();
    }

    @NonNull
    @Override
    public String getAddress() {
        return address;
    }

    /**
     * The device manager replaces the devices, so look it up again each time. It does so on the main
     * thread, and the list can change or be empty while it is read here. Then the last one has to do.
     */
    private GBDevice device() {
        try {
            for (final GBDevice candidate : GBApplication.app().getDeviceManager().getDevices()) {
                if (address.equals(candidate.getAddress())) {
                    device = candidate;
                    break;
                }
            }
        } catch (final ConcurrentModificationException e) {
            LOG.debug("Device list changed while reading it");
        }
        return device;
    }

    @Override
    public void connect() {
        GBApplication.deviceService(device()).connect();
    }

    @Override
    public void sync() {
        GBApplication.deviceService(device()).onFetchRecordedData(RecordedDataTypes.TYPE_SYNC);
    }

    @Override
    public boolean isConnected() {
        // Before it is initialized, it ignores all requests
        return device().isInitialized();
    }

    @Override
    public boolean isBusy() {
        return device().isBusy();
    }

    @NonNull
    @Override
    public List<XiaomiBandFeatureTest.TestAlarm> getAlarms() {
        final List<XiaomiBandFeatureTest.TestAlarm> alarms = new ArrayList<>();
        for (final Alarm alarm : DBHelper.getAlarmsWithDefaults(device())) {
            alarms.add(new XiaomiBandFeatureTest.TestAlarm(alarm.getPosition(), alarm.getHour(), alarm.getMinute(),
                    alarm.getEnabled(), alarm.getUnused(), alarm.getRepetition(), alarm.getSmartWakeup()));
        }
        return alarms;
    }

    @Override
    public void setAlarms(final List<XiaomiBandFeatureTest.TestAlarm> alarms) {
        final ArrayList<Alarm> stored = new ArrayList<>(DBHelper.getAlarmsWithDefaults(device()));
        for (final Alarm alarm : stored) {
            for (final XiaomiBandFeatureTest.TestAlarm wanted : alarms) {
                if (wanted.position == alarm.getPosition()) {
                    alarm.setHour(wanted.hour);
                    alarm.setMinute(wanted.minute);
                    alarm.setEnabled(wanted.enabled);
                    alarm.setUnused(wanted.unused);
                    alarm.setRepetition(wanted.repetition);
                    alarm.setSmartWakeup(wanted.smartWakeup);
                    DBHelper.store(alarm);
                }
            }
        }
        GBApplication.deviceService(device()).onSetAlarms(stored);
    }

    @Override
    public void requestAlarms() {
        new Handler(Looper.getMainLooper()).post(() -> XiaomiSupport.requestAlarmsForTest(address));
    }

    @Nullable
    @Override
    public XiaomiBandFeatureTest.Night getLastNight() {
        final long now = System.currentTimeMillis();
        try (DBHandler db = GBApplication.acquireDB()) {
            SleepSession longest = null;
            for (final SleepSession session : new XiaomiSleepSessionProvider(device(), db.getDaoSession())
                    .getSleepSessions((int) ((now - 48 * HOUR_MILLIS) / 1000L), (int) (now / 1000L))) {
                if (session.getEndTime() < now - 24 * HOUR_MILLIS) {
                    continue;
                }
                if (longest == null || session.getEndTime() - session.getStartTime() > longest.getEndTime() - longest.getStartTime()) {
                    longest = session;
                }
            }
            if (longest == null) {
                return null;
            }
            final long start = longest.getStartTime();
            final long end = longest.getEndTime();
            final XiaomiManualSampleProvider vitals = new XiaomiManualSampleProvider(device(), db.getDaoSession());
            return new XiaomiBandFeatureTest.Night(
                    start,
                    end,
                    vitals.getSleepValues(XiaomiManualSampleProvider.TYPE_SLEEP_HR, start, end).size(),
                    vitals.getSleepValues(XiaomiManualSampleProvider.TYPE_SLEEP_SPO2, start, end).size(),
                    end > startOfDay()
            );
        } catch (final Exception e) {
            throw new IllegalStateException("Failed to read the sleep", e);
        }
    }

    private static long startOfDay() {
        final Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        return calendar.getTimeInMillis();
    }

    private List<XiaomiActivitySample> getMinutes(final long fromMillis, final long toMillis) {
        try (DBHandler db = GBApplication.acquireDB()) {
            return new ArrayList<>(new XiaomiSampleProvider(device(), db.getDaoSession())
                    .getAllActivitySamples((int) (fromMillis / 60_000L * 60), (int) (toMillis / 1000L)));
        } catch (final Exception e) {
            throw new IllegalStateException("Failed to read the minutes", e);
        }
    }

    @NonNull
    @Override
    public XiaomiBandFeatureTest.Day getToday() {
        int activeMinutes = 0;
        int steps = 0;
        for (final XiaomiActivitySample sample : getMinutes(startOfDay(), System.currentTimeMillis())) {
            activeMinutes += sample.getRawIntensity() >= 60 ? 1 : 0;
            steps += Math.max(0, sample.getSteps());
        }
        return new XiaomiBandFeatureTest.Day(activeMinutes, steps);
    }

    @Override
    public boolean isSleepSentToBand() {
        return XiaomiPreferences.sendSleepResult(device());
    }

    @Override
    public void setSleepSentToBand(final boolean enabled) {
        GBApplication.getDeviceSpecificSharedPrefs(device().getAddress()).edit()
                .putBoolean(XiaomiPreferences.PREF_SEND_SLEEP_RESULT, enabled)
                .apply();
    }

    @NonNull
    @Override
    public List<XiaomiBandFeatureTest.TestAlarm> getLeftAlarms() {
        return XiaomiAlarmSlotTest.getLeftAlarms(device());
    }

    @Override
    public void setLeftAlarms(final List<XiaomiBandFeatureTest.TestAlarm> alarms) {
        XiaomiAlarmSlotTest.setLeftAlarms(device(), alarms);
    }

    /** @return when the heart rate was last measured by hand, or null */
    @Nullable
    static Long getLastHandMeasurement(final GBDevice device) {
        try (DBHandler db = GBApplication.acquireDB()) {
            final XiaomiManualSample sample = new XiaomiManualSampleProvider(device, db.getDaoSession())
                    .getLatestSample(XiaomiManualSampleProvider.TYPE_HR);
            return sample != null ? sample.getTimestamp() : null;
        } catch (final Exception e) {
            LOG.error("Failed to read the heart rate", e);
            return null;
        }
    }
}
