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
package nodomain.freeyourgadget.gadgetbridge.activities.debug;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.RecordedDataTypes;
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Part;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiPreferences;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;

/** FOR THIS FORK ONLY: the screens of {@link XiaomiBandFeatureTest}, and its access to the band. */
public final class XiaomiBandFeatureTestDialog implements XiaomiBandFeatureTest.Ui, XiaomiBandFeatureTest.Band {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiBandFeatureTestDialog.class);
    private static final String TITLE = "Band test";
    private static final long HOUR_MILLIS = 60 * 60 * 1000L;

    private final Activity activity;
    /// Only used on the test thread after the start
    private GBDevice device;
    private final String address;
    /// Has the name of the band, if there is more than one
    private final String title;
    private Thread thread;
    /// Only used on the main thread
    private AlertDialog statusDialog;

    private XiaomiBandFeatureTestDialog(final Activity activity, final GBDevice device, final String title) {
        this.activity = activity;
        this.device = device;
        this.address = device.getAddress();
        this.title = title;
    }

    // ---- before and after the test ----

    public static void start(final Activity activity, final Runnable shareLog) {
        final List<GBDevice> bands = new ArrayList<>();
        for (final GBDevice candidate : GBApplication.app().getDeviceManager().getDevices()) {
            if (candidate.getType() == DeviceType.MIBAND9ACTIVE) {
                bands.add(candidate);
            }
        }

        final String problem;
        if (bands.isEmpty()) {
            problem = "There is no Xiaomi Smart Band 9 Active in this app.";
        } else if (!GBApplication.getPrefs().getBoolean("log_to_file", false)) {
            problem = "Please turn on \"Write log files\" first.";
        } else {
            problem = null;
        }
        if (problem != null) {
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(TITLE)
                    .setMessage(problem)
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }

        new MaterialAlertDialogBuilder(activity)
                .setTitle(TITLE)
                .setMessage("Tests the new features step by step. You can choose the parts, skip questions, and repeat single parts later.\n\n"
                        + "Wear the band and keep this screen open. Disconnect the band in other apps first. "
                        + "Other devices can stay connected, the test leaves them alone.\n\n"
                        + "Two parts change something for a short time: your alarms, and the time of the band. Both are restored "
                        + "at the end, but don't start it right before you need an alarm.")
                .setPositiveButton("Next", (dialog, which) -> chooseBand(activity, bands, shareLog))
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Only asks if there is more than one. */
    private static void chooseBand(final Activity activity, final List<GBDevice> bands, final Runnable shareLog) {
        if (bands.size() == 1) {
            new XiaomiBandFeatureTestDialog(activity, bands.get(0), TITLE).chooseParts(shareLog);
            return;
        }

        final String[] names = new String[bands.size()];
        for (int i = 0; i < names.length; i++) {
            final GBDevice band = bands.get(i);
            names[i] = band.getAliasOrName() + (band.isInitialized() ? " (connected)" : " (not connected)");
        }
        // No message here, it would hide the list
        new MaterialAlertDialogBuilder(activity)
                .setTitle("Which band do you want to test?")
                .setItems(names, (dialog, which) -> {
                    final GBDevice band = bands.get(which);
                    // With the name, so that nobody looks at the wrong band
                    new XiaomiBandFeatureTestDialog(activity, band, TITLE + ": " + band.getAliasOrName()).chooseParts(shareLog);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void chooseParts(final Runnable shareLog) {
        final Part[] parts = Part.values();
        final String[] names = new String[parts.length];
        final boolean[] checked = new boolean[parts.length];
        for (int i = 0; i < parts.length; i++) {
            names[i] = parts[i].number + ". " + parts[i].title + " (" + parts[i].duration + ")";
            checked[i] = parts[i].selected;
        }
        // No message here, it would hide the list
        new MaterialAlertDialogBuilder(activity)
                .setTitle("What do you want to test?")
                .setMultiChoiceItems(names, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Start", (dialog, which) -> {
                    final Set<Part> chosen = EnumSet.noneOf(Part.class);
                    for (int i = 0; i < parts.length; i++) {
                        if (checked[i]) {
                            chosen.add(parts[i]);
                        }
                    }
                    if (!chosen.isEmpty()) {
                        launch(chosen, shareLog);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launch(final Set<Part> parts, final Runnable shareLog) {
        // The dialogs belong to this activity, so it must neither rotate nor go to sleep
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LOCKED);
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        thread = new Thread(() -> {
            final String result = new XiaomiBandFeatureTest(this, this, parts).run();
            onScreen(() -> {
                closeStatus();
                activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                new MaterialAlertDialogBuilder(activity)
                        .setTitle(title)
                        .setMessage(result)
                        .setCancelable(false)
                        .setPositiveButton("Share log", (dialog, which) -> shareLog.run())
                        .setNegativeButton("Close", null)
                        .show();
            });
        }, "band-feature-test");
        thread.start();
    }

    // ---- Ui ----

    /** @return false if the screen is gone */
    private boolean onScreen(final Runnable runnable) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return false;
        }
        activity.runOnUiThread(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                runnable.run();
            }
        });
        return true;
    }

    private void closeStatus() {
        if (statusDialog != null) {
            statusDialog.dismiss();
            statusDialog = null;
        }
    }

    @Override
    public void status(final String text) {
        onScreen(() -> {
            if (statusDialog == null) {
                statusDialog = new MaterialAlertDialogBuilder(activity)
                        .setTitle(title)
                        .setMessage(text)
                        .setCancelable(false)
                        .setNegativeButton("Stop", (dialog, which) -> {
                            statusDialog = null;
                            thread.interrupt();
                        })
                        .show();
            } else {
                statusDialog.setMessage(text);
            }
        });
    }

    @Override
    public int ask(final String title, final String message, final String... buttons) throws InterruptedException {
        final CountDownLatch answered = new CountDownLatch(1);
        final AtomicInteger answer = new AtomicInteger();
        showQuestion(answered, () -> {
            final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                    .setTitle(title)
                    .setMessage(message)
                    .setCancelable(false)
                    .setPositiveButton(buttons[0], (dialog, which) -> {
                        answer.set(0);
                        answered.countDown();
                    });
            if (buttons.length > 1) {
                builder.setNegativeButton(buttons[1], (dialog, which) -> {
                    answer.set(1);
                    answered.countDown();
                });
            }
            if (buttons.length > 2) {
                builder.setNeutralButton(buttons[2], (dialog, which) -> {
                    answer.set(2);
                    answered.countDown();
                });
            }
            builder.show();
        });
        LOG.debug("SELFTEST question '{}' answered with '{}'", title, buttons[answer.get()]);
        return answer.get();
    }

    @Nullable
    @Override
    public Integer askNumber(final String title, final String message) throws InterruptedException {
        final CountDownLatch answered = new CountDownLatch(1);
        final AtomicReference<Integer> answer = new AtomicReference<>();
        showQuestion(answered, () -> {
            final EditText input = new EditText(activity);
            input.setInputType(InputType.TYPE_CLASS_NUMBER);
            final FrameLayout layout = new FrameLayout(activity);
            final int padding = (int) (24 * activity.getResources().getDisplayMetrics().density);
            layout.setPadding(padding, 0, padding, 0);
            layout.addView(input);
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(title)
                    .setMessage(message)
                    .setView(layout)
                    .setCancelable(false)
                    .setPositiveButton("OK", (dialog, which) -> {
                        try {
                            answer.set(Integer.parseInt(input.getText().toString().trim()));
                        } catch (final NumberFormatException e) {
                            LOG.debug("No number entered");
                        }
                        answered.countDown();
                    })
                    .setNegativeButton("Skip", (dialog, which) -> answered.countDown())
                    .show();
        });
        return answer.get();
    }

    private void showQuestion(final CountDownLatch answered, final Runnable show) throws InterruptedException {
        if (!onScreen(show)) {
            throw new InterruptedException("The screen was closed");
        }
        answered.await();
    }

    // ---- Band ----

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
    public void disconnect() {
        GBApplication.deviceService(device()).disconnect();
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

    @Override
    public int getAlarmSlots() {
        return device().getDeviceCoordinator().getAlarmSlotCount(device());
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
        int activeCalories = 0;
        for (final XiaomiActivitySample sample : getMinutes(startOfDay(), System.currentTimeMillis())) {
            activeMinutes += sample.getRawIntensity() >= 60 ? 1 : 0;
            steps += Math.max(0, sample.getSteps());
            activeCalories += Math.max(0, sample.getActiveCalories());
        }
        // The provider returns calories, not kilocalories
        return new XiaomiBandFeatureTest.Day(activeMinutes, steps, activeCalories / 1000);
    }

    @NonNull
    @Override
    public Map<Integer, Integer> getIntensities(final long fromMillis, final long toMillis) {
        final Map<Integer, Integer> intensities = new TreeMap<>();
        for (final XiaomiActivitySample sample : getMinutes(fromMillis, toMillis)) {
            intensities.merge(sample.getRawIntensity(), 1, Integer::sum);
        }
        return Collections.unmodifiableMap(intensities);
    }

    @Nullable
    @Override
    public Integer getHandMeasuredHeartRate(final long sinceMillis) {
        try (DBHandler db = GBApplication.acquireDB()) {
            final XiaomiManualSample sample = new XiaomiManualSampleProvider(device(), db.getDaoSession())
                    .getLatestSample(XiaomiManualSampleProvider.TYPE_HR);
            return sample != null && sample.getTimestamp() >= sinceMillis ? sample.getValue() : null;
        } catch (final Exception e) {
            throw new IllegalStateException("Failed to read the heart rate", e);
        }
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
}
