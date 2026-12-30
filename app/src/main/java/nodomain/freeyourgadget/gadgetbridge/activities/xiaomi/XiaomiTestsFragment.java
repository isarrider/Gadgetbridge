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
package nodomain.freeyourgadget.gadgetbridge.activities.xiaomi;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.databinding.FragmentXiaomiTestsBinding;
import nodomain.freeyourgadget.gadgetbridge.databinding.ItemXiaomiTestBinding;
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceManager;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.RecordedDataTypes;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiAlarmSlotTest;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTestRunner;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTests;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTests.Group;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTests.Result;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTests.State;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTests.Test;
import nodomain.freeyourgadget.gadgetbridge.update.ForkUpdateChecker;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.util.LogFileSharer;

/** FOR THIS FORK ONLY: the tab with all {@link XiaomiTests}: what is left to do, what runs by itself, and what is finished. */
public class XiaomiTestsFragment extends Fragment {
    private static final String STATE_BAND = "band";
    private static final String STATE_BY_ITSELF_OPEN = "by_itself_open";
    private static final String STATE_FINISHED_OPEN = "finished_open";

    private LogFileSharer logFileSharer;
    private FragmentXiaomiTestsBinding binding;
    /** Of the band that the user selected, or null for the first one */
    @Nullable
    private String selectedAddress;
    private boolean byItselfOpen;
    private boolean finishedOpen;

    private final Runnable update = this::update;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            // A transfer changes many of them at once
            if (binding != null) {
                binding.getRoot().removeCallbacks(update);
                binding.getRoot().postDelayed(update, 200);
            }
        }
    };

    private final MenuProvider menuProvider = new MenuProvider() {
        @Override
        public void onCreateMenu(@NonNull final Menu menu, @NonNull final MenuInflater inflater) {
            inflater.inflate(R.menu.xiaomi_tests_menu, menu);
        }

        @Override
        public boolean onMenuItemSelected(@NonNull final MenuItem item) {
            if (item.getItemId() == R.id.xiaomi_tests_share_log) {
                if (GBApplication.getPrefs().getBoolean("log_to_file", false)) {
                    logFileSharer.showWarning();
                } else {
                    GB.toast(requireContext(), "There is no log. Turn on \"Write log files\" in the debug menu.", Toast.LENGTH_LONG, GB.INFO);
                }
                return true;
            }
            return false;
        }
    };

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        logFileSharer = new LogFileSharer(this);
        if (savedInstanceState != null) {
            selectedAddress = savedInstanceState.getString(STATE_BAND);
            byItselfOpen = savedInstanceState.getBoolean(STATE_BY_ITSELF_OPEN);
            finishedOpen = savedInstanceState.getBoolean(STATE_FINISHED_OPEN);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_BAND, selectedAddress);
        outState.putBoolean(STATE_BY_ITSELF_OPEN, byItselfOpen);
        outState.putBoolean(STATE_FINISHED_OPEN, finishedOpen);
    }

    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater, @Nullable final ViewGroup container, @Nullable final Bundle savedInstanceState) {
        binding = FragmentXiaomiTestsBinding.inflate(inflater, container, false);
        binding.testsByItselfHeader.setOnClickListener(view -> {
            byItselfOpen = !byItselfOpen;
            update();
        });
        binding.testsFinishedHeader.setOnClickListener(view -> {
            finishedOpen = !finishedOpen;
            update();
        });
        binding.testsRunAgain.setOnClickListener(view -> runAgain());
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull final View view, @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        requireActivity().addMenuProvider(menuProvider, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
        final IntentFilter filter = new IntentFilter(XiaomiTests.ACTION_CHANGED);
        filter.addAction(DeviceManager.ACTION_DEVICES_CHANGED);
        LocalBroadcastManager.getInstance(requireContext()).registerReceiver(receiver, filter);
    }

    @Override
    public void onResume() {
        super.onResume();
        update();
    }

    @Override
    public void onDestroyView() {
        LocalBroadcastManager.getInstance(requireContext()).unregisterReceiver(receiver);
        binding.getRoot().removeCallbacks(update);
        binding = null;
        super.onDestroyView();
    }

    /** @return all bands with tests, the connected ones first */
    @NonNull
    private static List<GBDevice> getBands() {
        final List<GBDevice> bands = new ArrayList<>();
        final List<GBDevice> others = new ArrayList<>();
        for (final GBDevice device : GBApplication.app().getDeviceManager().getDevices()) {
            if (XiaomiTests.isSupported(device)) {
                (device.isInitialized() ? bands : others).add(device);
            }
        }
        bands.addAll(others);
        return bands;
    }

    @Nullable
    private GBDevice getSelected(final List<GBDevice> bands) {
        for (final GBDevice band : bands) {
            if (band.getAddress().equals(selectedAddress)) {
                return band;
            }
        }
        if (bands.isEmpty()) {
            return null;
        }
        // A connected one, as long as the user has not selected another one
        return bands.get(0);
    }

    private void update() {
        final List<GBDevice> bands = getBands();
        final GBDevice device = getSelected(bands);
        if (binding != null && device != null) {
            show(bands, device);
        }
    }

    @VisibleForTesting
    public void show(final List<GBDevice> bands, final GBDevice device) {
        showBands(bands, device);

        final List<Result> problems = new ArrayList<>();
        final List<Result> finished = new ArrayList<>();
        final Map<Group, List<Result>> open = new EnumMap<>(Group.class);
        for (final Group group : Group.values()) {
            open.put(group, new ArrayList<>());
        }
        int worked = 0;
        int byItselfWorked = 0;
        for (final Test test : Test.values()) {
            final Result result = XiaomiTests.get(device, bands, test);
            worked += result.state() == State.WORKED ? 1 : 0;
            if (result.state() == State.PROBLEM) {
                problems.add(result);
            } else if (result.isFinished()) {
                finished.add(result);
            } else {
                open.get(test.group).add(result);
                byItselfWorked += result.state() == State.WORKED ? 1 : 0;
            }
        }

        final List<Result> byItself = open.get(Group.BY_ITSELF);
        final int left = open.get(Group.DO).size() + open.get(Group.ASK).size();
        binding.testsTitle.setText(left == 0 ? "Nothing left for you to do" : left + (left == 1 ? " test" : " tests") + " left for you");
        binding.testsProgress.setMax(Test.values().length);
        binding.testsProgress.setProgress(worked);
        binding.testsSummary.setText(worked + " of " + Test.values().length + " worked. "
                + (finished.isEmpty() ? "" : finished.size() + (finished.size() == 1 ? " is" : " are") + " not needed anymore.")
                + getStatus());

        showList(binding.testsProblemsHeader, binding.testsProblems, problems, bands, device);
        showList(binding.testsDoHeader, binding.testsDo, open.get(Group.DO), bands, device);
        showList(binding.testsAskHeader, binding.testsAsk, open.get(Group.ASK), bands, device);

        binding.testsByItselfHeader.setText("Runs by itself: " + byItselfWorked + " worked so far, " + (byItself.size() - byItselfWorked) + " waiting");
        showOpen(binding.testsByItselfHeader, byItselfOpen);
        showList(binding.testsByItselfHeader, binding.testsByItself, byItself, bands, device);
        binding.testsByItself.setVisibility(byItselfOpen && !byItself.isEmpty() ? View.VISIBLE : View.GONE);

        binding.testsFinishedHeader.setText("Worked, not needed anymore: " + finished.size());
        showOpen(binding.testsFinishedHeader, finishedOpen);
        showList(binding.testsFinishedHeader, binding.testsFinished, finished, bands, device);
        binding.testsFinished.setVisibility(finishedOpen && !finished.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** What the user should know before sharing the log: which build runs, and whether a test still needs the connection. */
    private String getStatus() {
        final long newer = ForkUpdateChecker.getAvailable(requireContext());
        final String testedBand = XiaomiAlarmSlotTest.getTestedBand();
        return "\nBuild " + ForkUpdateChecker.INSTANCE.getInstalled(requireContext()) + "."
                + (newer == 0 ? "" : " Build " + newer + " is available, please install it before testing.")
                + (testedBand == null ? "" : "\nTesting the alarms of " + testedBand + " now, please leave Bluetooth on.");
    }

    private static void showOpen(final MaterialButton header, final boolean isOpen) {
        header.setIconResource(isOpen ? R.drawable.ic_expand_less : R.drawable.ic_expand_more);
        header.setContentDescription(header.getText() + (isOpen ? ", open" : ", closed"));
    }

    private void showBands(final List<GBDevice> bands, final GBDevice selected) {
        binding.testsBands.removeAllViews();
        if (bands.size() < 2) {
            return;
        }
        for (final GBDevice band : bands) {
            final Chip chip = new Chip(requireContext());
            chip.setText(band.getAliasOrName());
            chip.setCheckable(true);
            chip.setChecked(band.getAddress().equals(selected.getAddress()));
            chip.setOnClickListener(view -> {
                selectedAddress = band.getAddress();
                update();
            });
            binding.testsBands.addView(chip);
        }
    }

    private void showList(final View header, final LinearLayout list, final List<Result> results, final List<GBDevice> bands, final GBDevice device) {
        header.setVisibility(results.isEmpty() ? View.GONE : View.VISIBLE);
        list.setVisibility(results.isEmpty() ? View.GONE : View.VISIBLE);
        list.removeAllViews();
        for (final Result result : results) {
            final Test test = result.test();
            final ItemXiaomiTestBinding item = ItemXiaomiTestBinding.inflate(getLayoutInflater(), list, true);
            item.testName.setText(test.title);
            item.testIcon.setImageResource(getIcon(result));
            item.testIcon.setImageTintList(ColorStateList.valueOf(getColor(result.state())));
            final boolean canStart = test.group == Group.ASK && !result.isFinished();
            if (result.isFinished()) {
                item.testDetail.setText(result.getText() + ", " + DateTimeUtils.formatDate(new Date(result.timestampMillis())));
            } else {
                // The button is where the duration would be
                item.testDetail.setText(canStart && result.state() == State.OPEN ? test.duration + ". " + result.getText() : result.getText());
            }
            item.testStart.setVisibility(canStart ? View.VISIBLE : View.GONE);
            item.testStart.setContentDescription("Start: " + test.title);
            item.testStart.setOnClickListener(view -> start(device, test));
            item.testDuration.setText(test.duration == null || result.state() != State.OPEN || canStart ? "" : test.duration);
            item.getRoot().setOnClickListener(view -> showDetails(result, bands, device));
        }
    }

    private static int getIcon(final Result result) {
        return switch (result.state()) {
            case OPEN -> result.test().group == Group.BY_ITSELF ? R.drawable.ic_access_time : R.drawable.ic_circle;
            case WORKED -> R.drawable.ic_done;
            case PROBLEM -> R.drawable.ic_warning;
        };
    }

    private int getColor(final State state) {
        return switch (state) {
            case OPEN -> getThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant);
            case WORKED -> requireContext().getColor(MaterialColors.isColorLight(getThemeColor(com.google.android.material.R.attr.colorSurface))
                    ? R.color.xiaomi_test_worked_light : R.color.xiaomi_test_worked_dark);
            case PROBLEM -> getThemeColor(androidx.appcompat.R.attr.colorError);
        };
    }

    private int getThemeColor(final int attribute) {
        return MaterialColors.getColor(requireContext(), attribute, 0);
    }

    private void showDetails(final Result result, final List<GBDevice> bands, final GBDevice device) {
        final Test test = result.test();
        String message = test.explanation + "\n\n" + result.getText();
        if (result.state() == State.PROBLEM) {
            message += "\n\nPlease share the log.";
        } else if (result.isFinished()) {
            message += "\n\nThis is not needed anymore." + (test.group == Group.BY_ITSELF ? " The app still watches it, and tells you if it fails." : "");
        }
        final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(test.title)
                .setMessage(message)
                .setPositiveButton("Close", null);
        if (result.state() != State.OPEN) {
            builder.setNeutralButton("Test again", (dialog, which) -> XiaomiTests.reset(device, bands, test));
        }
        builder.show();
    }

    private void start(final GBDevice device, final Test test) {
        final XiaomiTestRunner current = XiaomiTestRunner.getCurrent();
        final boolean isRunning = current != null && current.getOutcome() == null;
        if (!isRunning && !XiaomiTestRunner.start(requireContext(), device, test)) {
            GB.toast(requireContext(), "The app is testing the alarms right now. Try it again in half a minute.", Toast.LENGTH_LONG, GB.INFO);
            return;
        }
        // If another one is running, this shows it
        startActivity(new Intent(requireContext(), XiaomiTestRunActivity.class));
    }

    /** Everything that runs by itself does so after a transfer. */
    private void runAgain() {
        final GBDevice device = getSelected(getBands());
        if (device == null || !device.isInitialized()) {
            GB.toast(requireContext(), "Connect the band first", Toast.LENGTH_LONG, GB.INFO);
            return;
        }
        XiaomiTests.repeatAlarms(device);
        GBApplication.deviceService(device).onFetchRecordedData(RecordedDataTypes.TYPE_SYNC);
        GB.toast(requireContext(), "Refreshing " + device.getAliasOrName(), Toast.LENGTH_SHORT, GB.INFO);
    }
}
