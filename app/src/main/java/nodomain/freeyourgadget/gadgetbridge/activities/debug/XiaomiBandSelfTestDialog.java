package nodomain.freeyourgadget.gadgetbridge.activities.debug;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.view.WindowManager;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ConcurrentModificationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.RecordedDataTypes;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandSelfTest;

/** TEST BRANCH ONLY: the screens of {@link XiaomiBandSelfTest}. */
public final class XiaomiBandSelfTestDialog implements XiaomiBandSelfTest.App {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiBandSelfTestDialog.class);
    private static final String TITLE = "Band self-test";

    private final Activity activity;
    /// Only used on the test thread after the start
    private GBDevice device;
    private Thread thread;
    /// Only used on the main thread
    private AlertDialog statusDialog;

    private XiaomiBandSelfTestDialog(final Activity activity, final GBDevice device) {
        this.activity = activity;
        this.device = device;
    }

    public static void start(final Activity activity, final Runnable shareLog) {
        GBDevice device = null;
        for (final GBDevice candidate : GBApplication.app().getDeviceManager().getDevices()) {
            if (candidate.getType() == DeviceType.MIBAND9ACTIVE) {
                device = candidate;
            }
        }

        final String problem;
        if (device == null) {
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

        final XiaomiBandSelfTestDialog test = new XiaomiBandSelfTestDialog(activity, device);
        new MaterialAlertDialogBuilder(activity)
                .setTitle(TITLE)
                .setMessage("Takes about 7 minutes. The band is disconnected and connected several times, "
                        + "and you are asked what its clock shows.\n\n"
                        + "The clock is up to 14 minutes off during the test, so don't start it during a workout. "
                        + "The right time is set at the end.\n\n"
                        + "Disconnect the band in your other Gadgetbridge first, and keep this screen open.")
                .setPositiveButton("Start", (dialog, which) -> test.launch(shareLog))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launch(final Runnable shareLog) {
        // The dialogs belong to this activity, so it must neither rotate nor go to sleep
        activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LOCKED);
        activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        thread = new Thread(() -> {
            final String result = new XiaomiBandSelfTest(this).run();
            onScreen(() -> {
                closeStatus();
                activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
                new MaterialAlertDialogBuilder(activity)
                        .setTitle(TITLE)
                        .setMessage(result)
                        .setCancelable(false)
                        .setPositiveButton("Share log", (dialog, which) -> shareLog.run())
                        .setNegativeButton("Close", null)
                        .show();
            });
        }, "band-self-test");
        thread.start();
    }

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

    /**
     * The device manager replaces the devices, so look it up again each time. It does so on the main
     * thread, and the list can change or be empty while it is read here. Then the last one has to do.
     */
    private GBDevice device() {
        try {
            for (final GBDevice candidate : GBApplication.app().getDeviceManager().getDevices()) {
                if (device.getAddress().equals(candidate.getAddress())) {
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
    public void refresh() {
        GBApplication.deviceService(device()).onFetchRecordedData(RecordedDataTypes.TYPE_SYNC);
    }

    @Override
    public boolean isConnected() {
        return device().isConnected();
    }

    @Override
    public boolean isBusy() {
        return device().isBusy();
    }

    @Override
    public void status(final String text) {
        onScreen(() -> {
            if (statusDialog == null) {
                statusDialog = new MaterialAlertDialogBuilder(activity)
                        .setTitle(TITLE)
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
    public boolean ask(final String title, final String message, final String yes, final String no) throws InterruptedException {
        final CountDownLatch answered = new CountDownLatch(1);
        final AtomicBoolean answer = new AtomicBoolean(false);
        final boolean shown = onScreen(() -> new MaterialAlertDialogBuilder(activity)
                .setTitle(title)
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton(yes, (dialog, which) -> {
                    answer.set(true);
                    answered.countDown();
                })
                .setNegativeButton(no, (dialog, which) -> answered.countDown())
                .show());
        if (!shown) {
            throw new InterruptedException("The screen was closed");
        }
        answered.await();
        return answer.get();
    }
}
