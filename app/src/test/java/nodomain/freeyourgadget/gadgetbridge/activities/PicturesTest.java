package nodomain.freeyourgadget.gadgetbridge.activities;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import org.junit.Test;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.BatteryLevelProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.BatteryLevel;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.BatteryState;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w412dp-h915dp-xhdpi")
public class PicturesTest extends TestBase {
    private static void idle() throws Exception {
        for (int i = 0; i < 20; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(100);
        }
    }

    private void draw(final String name, final String address, final boolean charged, final BatteryState state) throws Exception {
        org.robolectric.shadows.ShadowPausedAsyncTask.overrideExecutor(Runnable::run);
        final GBDevice device = new GBDevice(address, "Band 1", null, null, DeviceType.MIBAND5);
        DBHelper.getDevice(device, daoSession);
        final long now = System.currentTimeMillis() / 1000;
        int level = charged ? 30 : 60;
        for (int hours = 300; hours >= 0; hours -= 3) {
            if (charged && hours == 150) {
                level = 100;
            } else if (hours % 6 == 0) {
                level--;
            }
            final BatteryLevel sample = new BatteryLevel();
            sample.setTimestamp((int) (now - hours * 3600L));
            sample.setBatteryIndex(0);
            sample.setLevel(level);
            new BatteryLevelProvider(device, daoSession).persistSamples(sample, getContext());
        }
        device.setBatteryLevel(level, 0);
        device.setBatteryState(state, 0);
        final Intent intent = new Intent(getContext(), BatteryInfoActivity.class).putExtra(GBDevice.EXTRA_DEVICE, device);
        final View view = Robolectric.buildActivity(BatteryInfoActivity.class, intent).setup().get().findViewById(android.R.id.content);
        for (int i = 0; i < 2; i++) {
            idle();
            view.measure(View.MeasureSpec.makeMeasureSpec(824, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1500, View.MeasureSpec.EXACTLY));
            view.layout(0, 0, 824, 1500);
        }
        final Bitmap bitmap = Bitmap.createBitmap(824, 1500, Bitmap.Config.ARGB_8888);
        final Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(0xffffffff);
        view.draw(canvas);
        try (FileOutputStream out = new FileOutputStream("/tmp/pic-" + name + ".png")) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    @Test
    public void both() throws Exception {
        draw("1both", "00:11:22:33:44:81", true, BatteryState.BATTERY_NORMAL);
    }

    @Test
    public void charging() throws Exception {
        draw("2charging", "00:11:22:33:44:82", true, BatteryState.BATTERY_CHARGING);
    }

    @Test
    public void neverCharged() throws Exception {
        draw("3never", "00:11:22:33:44:83", false, BatteryState.BATTERY_NORMAL);
    }
}
