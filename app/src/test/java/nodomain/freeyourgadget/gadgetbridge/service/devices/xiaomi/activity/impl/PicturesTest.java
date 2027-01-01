package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.impl;

import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Random;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.AboutUserPreferencesActivity;
import nodomain.freeyourgadget.gadgetbridge.activities.SignalStrengthActivity;
import nodomain.freeyourgadget.gadgetbridge.activities.charts.ChartsHost;
import nodomain.freeyourgadget.gadgetbridge.activities.charts.SleepDailyFragment;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.SignalHistory;

/** Draws screens with made-up data. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w412dp-h915dp-xhdpi")
public class PicturesTest extends TestBase {
    private static GBDevice band;
    private static int wakeup;

    private static void idle() throws Exception {
        for (int i = 0; i < 30; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(100);
        }
    }

    private static void save(final View view, final String name, final int height) throws Exception {
        idle();
        view.measure(View.MeasureSpec.makeMeasureSpec(824, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 824, height);
        idle();
        final Bitmap bitmap = Bitmap.createBitmap(824, height, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xffffffff);
        view.draw(canvas);
        try (FileOutputStream out = new FileOutputStream("/tmp/pic-" + name + ".png")) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private GBDevice band() {
        band = new GBDevice("00:11:22:33:44:81", "Band 1", null, null, DeviceType.MIBAND9ACTIVE);
        return band;
    }

    @Test
    public void signal() throws Exception {
        band();
        final Random random = new Random(3);
        final long now = System.currentTimeMillis();
        for (int i = 40; i > 0; i--) {
            final int average = i % 7 == 0 ? -78 - random.nextInt(6) : -40 - random.nextInt(25);
            SignalHistory.add(getContext(), band, new SignalHistory.Entry(now - i * 9_000_000L, average, average - 6, average + 5,
                    Math.max(40, 220 + average + random.nextInt(40))));
        }
        final Intent intent = new Intent(getContext(), SignalStrengthActivity.class).putExtra(GBDevice.EXTRA_DEVICE, band);
        final SignalStrengthActivity activity = Robolectric.buildActivity(SignalStrengthActivity.class, intent).setup().get();
        save(activity.findViewById(android.R.id.content), "1signal", 1300);
    }

    public static class Host extends AppCompatActivity implements ChartsHost {
        private Date start = new Date((wakeup - 12 * 3600) * 1000L);
        private Date end = new Date((wakeup + 4 * 3600) * 1000L);

        @Override
        protected void onCreate(final Bundle state) {
            setTheme(R.style.GadgetbridgeTheme);
            super.onCreate(state);
        }

        @Override public GBDevice getDevice() { return band; }
        @Override public void setStartDate(final Date date) { start = date; }
        @Override public void setEndDate(final Date date) { end = date; }
        @Override public Date getStartDate() { return start; }
        @Override public Date getEndDate() { return end; }
        @Override public void setDateInfo(final String dateInfo) { }
        @Override public void setLoading(final boolean loading) { }
        @Override public ViewGroup getDateBar() { return new FrameLayout(this); }
        @Override public void enableSwipeRefresh(final boolean enable) { }
        @Override public void showChart(final String chartName) { }
    }

    @Test
    public void sleep() throws Exception {
        band();
        band.setFirmwareVersion("2.4.152");
        DBHelper.getDevice(band, daoSession);
        // The night before today, from 22:00 to 6:00
        final int midnight = (int) (new Date(new Date().getYear(), new Date().getMonth(), new Date().getDate()).getTime() / 1000L);
        final int bed = midnight - 2 * 3600;
        wakeup = midnight + 6 * 3600;
        final int[][] stages = {{1, 25}, {2, 50}, {1, 30}, {3, 15}, {1, 60}, {2, 40}, {3, 25}, {0, 8}, {1, 70}, {3, 35}, {1, 62}, {3, 30}, {1, 30}};
        final ByteBuffer data = ByteBuffer.allocate(stages.length * 2);
        for (final int[] stage : stages) {
            data.putShort((short) (stage[0] << 12 | stage[1]));
        }
        final List<byte[]> packets = new ArrayList<>();
        packets.add(SleepTestData.packet(17, bed, data.array()));
        final Random random = new Random(5);
        for (int i = 0; i < 48; i++) {
            final int length = i == 25 ? 300 : random.nextInt(3) == 0 ? 5 + random.nextInt(50) : 0;
            final int from = random.nextInt(600 - length);
            packets.add(SleepTestData.packet(0, (bed + (i + 1) * 600L) * 1_000_000_000L, SleepMovementTest.packet(0, from, from + length)));
        }
        final byte[] file = SleepTestData.file(bed, wakeup, packets.toArray(new byte[0][]));
        new SleepDetailsParser().parse(getContext(), band, XiaomiActivityFileId.from(Arrays.copyOf(file, 7)), file);
        GBApplication.getDeviceSpecificSharedPrefs(band.getAddress()).edit().putBoolean("feat_sleep_breathing_score", true).commit();

        Shadows.shadowOf(getContext().getPackageManager()).addActivityIfNotPresent(new ComponentName(getContext(), Host.class));
        org.robolectric.shadows.ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        final Host host = Robolectric.buildActivity(Host.class).setup().get();
        final Fragment fragment = new SleepDailyFragment();
        host.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
        save(fragment.requireView(), "2sleep", 2200);
        final ChipGroup chips = fragment.requireView().findViewById(R.id.sleep_chart_overlay_group);
        final StringBuilder names = new StringBuilder();
        for (int i = 0; i < chips.getChildCount(); i++) {
            final Chip chip = (Chip) chips.getChildAt(i);
            names.append(chip.getText()).append("; ");
            if ("Movement".contentEquals(chip.getText())) {
                chip.performClick();
            }
        }
        System.out.println("CHIPS " + names);
        save(fragment.requireView(), "3movement", 2200);
    }

    @Test
    public void year() throws Exception {
        final AboutUserPreferencesActivity activity = Robolectric.buildActivity(AboutUserPreferencesActivity.class).setup().get();
        save(activity.findViewById(android.R.id.content), "4about", 1400);
        for (final Fragment fragment : activity.getSupportFragmentManager().getFragments()) {
            if (fragment instanceof PreferenceFragmentCompat settings) {
                final Preference year = settings.findPreference("activity_user_date_of_birth");
                settings.onDisplayPreferenceDialog(year);
                idle();
                for (final Fragment dialog : settings.getParentFragmentManager().getFragments()) {
                    if (dialog instanceof DialogFragment d && d.getDialog() != null) {
                        save(d.getDialog().getWindow().getDecorView(), "5year", 420);
                    }
                }
            }
        }
    }
}
