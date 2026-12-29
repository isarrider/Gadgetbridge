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
package nodomain.freeyourgadget.gadgetbridge.activities;

import android.os.Bundle;
import android.view.View;

import androidx.core.content.ContextCompat;

import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.charts.battery.BatteryChartData;
import nodomain.freeyourgadget.gadgetbridge.activities.charts.mpchart.ChartSelection;
import nodomain.freeyourgadget.gadgetbridge.activities.charts.spec.ChartSpec;
import nodomain.freeyourgadget.gadgetbridge.databinding.ActivitySignalStrengthBinding;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;
import nodomain.freeyourgadget.gadgetbridge.util.SignalHistory;

/** A chart of the signal strength and the speed of the last transfers of a device, see {@link SignalHistory}. */
public class SignalStrengthActivity extends AbstractGBActivity {
    private static final long HALF_HOUR_SECONDS = 30 * 60L;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final ActivitySignalStrengthBinding binding = ActivitySignalStrengthBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        final GBDevice device = getIntent().getParcelableExtra(GBDevice.EXTRA_DEVICE);
        if (device == null) {
            finish();
            return;
        }
        binding.signalStrengthDevice.setText(device.getAliasOrName());

        final List<SignalHistory.Entry> entries = SignalHistory.load(device);
        binding.signalStrengthEmpty.setVisibility(entries.isEmpty() ? View.VISIBLE : View.GONE);
        binding.signalStrengthChart.setVisibility(entries.isEmpty() ? View.GONE : View.VISIBLE);
        if (entries.isEmpty()) {
            return;
        }

        final int signalColor = ContextCompat.getColor(this, R.color.chart_battery_voltage);
        final int speedColor = ContextCompat.getColor(this, R.color.chart_battery_temperature);
        final ChartSpec spec = getSpec(entries, signalColor, speedColor);
        binding.signalStrengthChart.setZoomable(true);
        binding.signalStrengthChart.dismissSelectionOnTapOutside(binding.getRoot());
        binding.signalStrengthChart.setSelectionContent(x -> getSelection(entries, x, signalColor, speedColor));
        binding.signalStrengthChart.setSpec(spec);
        binding.signalStrengthLegend.setSeries(spec.getSeries());
    }

    private ChartSpec getSpec(final List<SignalHistory.Entry> entries, final int signalColor, final int speedColor) {
        final long[] seconds = new long[entries.size()];
        final double[] signal = new double[entries.size()];
        final double[] speed = new double[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            seconds[i] = entries.get(i).timestampMillis() / 1000L;
            signal[i] = entries.get(i).average();
            speed[i] = entries.get(i).kbitPerSecond();
        }
        // Also if there is only one, and so that no point is at the edge
        final long margin = Math.max(HALF_HOUR_SECONDS, (seconds[seconds.length - 1] - seconds[0]) / 50);
        return BatteryChartData.spec(seconds[0] - margin, seconds[seconds.length - 1] + margin, List.of(
                new BatteryChartData.Metric("signal", getString(R.string.signal_strength_chart_signal), signalColor,
                        seconds, signal, 20, null, null, value -> String.valueOf(Math.round(value))),
                new BatteryChartData.Metric("speed", getString(R.string.signal_strength_chart_speed), speedColor,
                        seconds, speed, 50, null, null, value -> String.valueOf(Math.max(0, Math.round(value))))
        ));
    }

    private ChartSelection getSelection(final List<SignalHistory.Entry> entries, final double x, final int signalColor, final int speedColor) {
        final SignalHistory.Entry entry = SignalHistory.getNearest(entries, Math.round(x) * 1000L);
        final String title = DateTimeUtils.formatIsoDateTime(entry.timestampMillis());
        final String signal = getString(R.string.signal_strength_chart_signal_value, entry.average(), entry.min(), entry.max());
        final String speed = getString(R.string.signal_strength_chart_speed_value, entry.kbitPerSecond());
        return new ChartSelection(
                title,
                List.of(new ChartSelection.Row(signalColor, signal), new ChartSelection.Row(speedColor, speed)),
                title + ". " + signal + ". " + speed + "."
        );
    }
}
