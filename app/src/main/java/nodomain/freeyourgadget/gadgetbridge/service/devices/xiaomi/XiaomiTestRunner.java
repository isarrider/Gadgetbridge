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

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import java.util.concurrent.CountDownLatch;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.xiaomi.XiaomiTestRunActivity;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Outcome;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest.Part;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * FOR THIS FORK ONLY: runs one of the {@link XiaomiTests} that ask the user. It goes on without its screen, and asks with a
 * notification then.
 * <p>
 * All fields that the screen shows are only used on the main thread.
 */
public final class XiaomiTestRunner implements XiaomiBandFeatureTest.Ui {
    private static final int NOTIFICATION_ID = 7043;

    /** @param isNumber whether to type in a number instead of tapping on one of the buttons */
    public record Question(String title, String message, boolean isNumber, String[] buttons) {
    }

    @Nullable
    private static XiaomiTestRunner current;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Context context;
    private final GBDevice device;
    private final XiaomiTests.Test test;
    private final Part part;
    private final XiaomiBandFeatureTest bandTest;
    private Thread thread;

    private String status = "";
    private int step = -1;
    @Nullable
    private Question question;
    /** Or null as long as it runs */
    @Nullable
    private Outcome outcome;
    @Nullable
    private Runnable listener;

    // Between the threads, for the question that waits
    private volatile CountDownLatch answered;
    @Nullable
    private volatile Integer answer;

    private XiaomiTestRunner(final Context context, final GBDevice device, final XiaomiTests.Test test, final Part part) {
        this.context = context.getApplicationContext();
        this.device = device;
        this.test = test;
        this.part = part;
        this.bandTest = new XiaomiBandFeatureTest(this, new XiaomiBandAccess(device), part);
    }

    /** @return false if another one is running */
    public static boolean start(final Context context, final GBDevice device, final XiaomiTests.Test test) {
        if (XiaomiBandFeatureTest.isRunning() || current != null && current.outcome == null) {
            return false;
        }
        final Part part = switch (test) {
            case ALARM_RINGS -> Part.ALARMS;
            case NUMBERS -> Part.DAY;
            case SLEEP_SHOWN -> Part.SLEEP_ON_BAND;
            default -> throw new IllegalArgumentException(test + " can't be started");
        };
        current = new XiaomiTestRunner(context, device, test, part);
        current.thread = new Thread(current::run, "band-test");
        current.thread.start();
        return true;
    }

    /** @return the running one, or the last one, or null */
    @Nullable
    public static XiaomiTestRunner getCurrent() {
        return current;
    }

    private void run() {
        bandTest.run();
        final Outcome result = bandTest.getOutcome();
        switch (result) {
            case WORKED -> XiaomiTests.worked(device, test, "Confirmed by you");
            case PROBLEM -> XiaomiTests.problem(device, test, bandTest.getProblem());
            case ENDED -> {
                // The result before, if there was one, still counts
            }
        }
        handler.post(() -> {
            outcome = result;
            question = null;
            GB.removeNotification(NOTIFICATION_ID, context);
            onChanged();
        });
    }

    public void stop() {
        thread.interrupt();
    }

    // Called by the screen

    /** @param listener called on the main thread after each change, or null if the screen is gone */
    public void setListener(@Nullable final Runnable listener) {
        this.listener = listener;
        if (listener != null) {
            GB.removeNotification(NOTIFICATION_ID, context);
            listener.run();
        } else if (question != null) {
            showNotification();
        }
    }

    /** @param value the index of the button, or the number, or null if a number was skipped */
    public void answer(@Nullable final Integer value) {
        if (question == null) {
            return;
        }
        question = null;
        answer = value;
        answered.countDown();
        onChanged();
    }

    public GBDevice getDevice() {
        return device;
    }

    public XiaomiTests.Test getTest() {
        return test;
    }

    public Part getPart() {
        return part;
    }

    public String getStatus() {
        return status;
    }

    /** @return the index of the current step, or -1 before the first one */
    public int getStep() {
        return step;
    }

    @Nullable
    public Question getQuestion() {
        return question;
    }

    @Nullable
    public Outcome getOutcome() {
        return outcome;
    }

    public String getProblem() {
        return bandTest.getProblem();
    }

    private void onChanged() {
        if (listener != null) {
            listener.run();
        }
    }

    // Called by the test, on its own thread

    @Override
    public void status(final String text) {
        handler.post(() -> {
            status = text;
            onChanged();
        });
    }

    @Override
    public void step(final int index) {
        handler.post(() -> {
            step = index;
            onChanged();
        });
    }

    @Override
    public int ask(final String title, final String message, final String... buttons) throws InterruptedException {
        final Integer index = ask(new Question(title, message, false, buttons));
        return index != null ? index : 0;
    }

    @Nullable
    @Override
    public Integer askNumber(final String title, final String message) throws InterruptedException {
        return ask(new Question(title, message, true, new String[0]));
    }

    @Nullable
    private Integer ask(@NonNull final Question newQuestion) throws InterruptedException {
        answered = new CountDownLatch(1);
        handler.post(() -> {
            question = newQuestion;
            if (listener == null) {
                showNotification();
            }
            onChanged();
        });
        answered.await();
        return answer;
    }

    private void showNotification() {
        final Intent intent = new Intent(context, XiaomiTestRunActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        final Notification notification = new NotificationCompat.Builder(context, GB.NOTIFICATION_CHANNEL_HIGH_PRIORITY_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(question.title)
                .setContentText(test.title)
                .setContentIntent(PendingIntent.getActivity(
                        context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build();
        GB.notify(NOTIFICATION_ID, notification, context);
    }
}
