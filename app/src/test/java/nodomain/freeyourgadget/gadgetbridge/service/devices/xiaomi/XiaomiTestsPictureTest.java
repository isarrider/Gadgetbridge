package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;

import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.SettingsActivity;
import nodomain.freeyourgadget.gadgetbridge.activities.xiaomi.XiaomiTestRunActivity;
import nodomain.freeyourgadget.gadgetbridge.activities.xiaomi.XiaomiTestsFragment;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w412dp-h915dp-xhdpi")
public class XiaomiTestsPictureTest extends TestBase {
    private static void save(final View view, final String name) throws Exception {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        view.measure(View.MeasureSpec.makeMeasureSpec(824, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 824, 2000);
        final Bitmap bitmap = Bitmap.createBitmap(824, 2000, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xffffffff);
        view.draw(canvas);
        try (FileOutputStream out = new FileOutputStream("/tmp/pic-" + name + ".png")) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    @Test
    public void draw() throws Exception {
        final GBDevice band = new GBDevice("00:11:22:33:44:81", "Band 1", null, null, DeviceType.MIBAND9ACTIVE);
        final GBDevice other = new GBDevice("00:11:22:33:44:82", "Band 2", null, null, DeviceType.MIBAND9ACTIVE);
        XiaomiTests.worked(band, XiaomiTests.Test.HAND_MEASURED, "Arrived");
        XiaomiTests.worked(band, XiaomiTests.Test.ALARM_SLOT, "Read back from the band");
        XiaomiTests.worked(band, XiaomiTests.Test.SPEED, "126 kbit/s, no file repeated");
        XiaomiTests.worked(band, XiaomiTests.Test.SIGNAL, "-58 dBm, good");
        XiaomiTests.problem(band, XiaomiTests.Test.MISSING, "12 in 7 days. Was the band off?");
        final AppCompatActivity activity = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        final XiaomiTestsFragment fragment = new XiaomiTestsFragment();
        activity.getSupportFragmentManager().beginTransaction().add(android.R.id.content, fragment).commitNow();
        fragment.show(List.of(band, other), band);
        save(fragment.requireView(), "1closed");
        fragment.requireView().findViewById(R.id.tests_by_itself_header).performClick();
        fragment.requireView().findViewById(R.id.tests_finished_header).performClick();
        fragment.show(List.of(band, other), band);
        save(fragment.requireView(), "2open");

        XiaomiTestRunner.start(getContext(), band, XiaomiTests.Test.ALARM_RINGS);
        final XiaomiTestRunner runner = XiaomiTestRunner.getCurrent();
        final Thread asking = new Thread(() -> {
            try {
                runner.step(3);
                runner.ask("Did the band ring at 21:14?", "", "Yes", "No");
            } catch (final InterruptedException ignored) {
            }
        });
        asking.start();
        Thread.sleep(500);
        final XiaomiTestRunActivity screen = Robolectric.buildActivity(XiaomiTestRunActivity.class).setup().get();
        save(screen.findViewById(android.R.id.content), "3question");
        asking.interrupt();
        runner.stop();
    }
}
