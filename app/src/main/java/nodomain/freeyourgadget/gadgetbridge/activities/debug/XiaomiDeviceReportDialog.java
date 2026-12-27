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
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiCoordinator;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiDeviceReport;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/** Shows a {@link XiaomiDeviceReport}, so that people see all of it before they share it. */
final class XiaomiDeviceReportDialog {
    private XiaomiDeviceReportDialog() {
    }

    static void start(final Activity activity) {
        final List<GBDevice> devices = new ArrayList<>();
        for (final GBDevice device : GBApplication.app().getDeviceManager().getDevices()) {
            if (device.getDeviceCoordinator() instanceof XiaomiCoordinator) {
                devices.add(device);
            }
        }
        if (devices.isEmpty()) {
            showMessage(activity, R.string.device_report_no_device);
            return;
        }
        if (devices.size() == 1) {
            show(activity, devices.get(0));
            return;
        }
        final String[] names = new String[devices.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = devices.get(i).getAliasOrName();
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.device_report_title)
                .setItems(names, (dialog, which) -> show(activity, devices.get(which)))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void show(final Activity activity, final GBDevice device) {
        final XiaomiDeviceReport report = XiaomiDeviceReport.of(device);
        if (report.isEmpty()) {
            showMessage(activity, R.string.device_report_empty);
            return;
        }
        final String text = report.toText(device);
        final AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.device_report_title)
                .setMessage(activity.getString(R.string.device_report_explanation) + "\n\n" + text)
                .setPositiveButton(R.string.share, (d, which) -> share(activity, text))
                .setNeutralButton(R.string.copy_to_clipboard, (d, which) -> copy(activity, text))
                .setNegativeButton(R.string.cancel, null)
                .show();
        final TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) {
            message.setTextIsSelectable(true);
        }
    }

    private static void showMessage(final Activity activity, final int message) {
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.device_report_title)
                .setMessage(message)
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    private static void share(final Activity activity, final String text) {
        final Intent intent = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, "Gadgetbridge device report")
                .putExtra(Intent.EXTRA_TEXT, text);
        activity.startActivity(Intent.createChooser(intent, activity.getString(R.string.device_report_title)));
    }

    private static void copy(final Activity activity, final String text) {
        final ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("Gadgetbridge device report", text));
        GB.toast(activity, activity.getString(R.string.copied_to_clipboard), android.widget.Toast.LENGTH_SHORT, GB.INFO);
    }
}
