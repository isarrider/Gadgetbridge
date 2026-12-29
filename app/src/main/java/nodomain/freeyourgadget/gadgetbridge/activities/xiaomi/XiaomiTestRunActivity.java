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

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.NonNull;

import com.google.android.material.button.MaterialButton;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractGBActivity;
import nodomain.freeyourgadget.gadgetbridge.databinding.ActivityXiaomiTestRunBinding;
import nodomain.freeyourgadget.gadgetbridge.databinding.ItemXiaomiTestBinding;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandFeatureTest;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiTestRunner;

/** FOR THIS FORK ONLY: shows the {@link XiaomiTestRunner}. The test goes on if this screen is closed. */
public class XiaomiTestRunActivity extends AbstractGBActivity {
    private ActivityXiaomiTestRunBinding binding;
    private XiaomiTestRunner runner;
    /** The one that is shown, so that a number that was typed in is not lost */
    private XiaomiTestRunner.Question shownQuestion;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        runner = XiaomiTestRunner.getCurrent();
        if (runner == null) {
            // The app was restarted
            finish();
            return;
        }
        binding = ActivityXiaomiTestRunBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        setTitle(runner.getTest().title + ", " + runner.getDevice().getAliasOrName());
        binding.testNumberOk.setOnClickListener(view -> {
            try {
                runner.answer(Integer.parseInt(String.valueOf(binding.testNumber.getText()).trim()));
            } catch (final NumberFormatException e) {
                binding.testNumber.setError("Type in a number");
            }
        });
        binding.testNumberSkip.setOnClickListener(view -> runner.answer(null));
        binding.testClose.setOnClickListener(view -> finish());
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (runner != null) {
            runner.setListener(this::update);
        }
    }

    @Override
    protected void onStop() {
        if (runner != null) {
            runner.setListener(null);
        }
        super.onStop();
    }

    @Override
    public boolean onCreateOptionsMenu(final Menu menu) {
        if (runner != null && runner.getOutcome() == null) {
            menu.add("Stop").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull final MenuItem item) {
        if ("Stop".contentEquals(String.valueOf(item.getTitle()))) {
            runner.stop();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void update() {
        showCard();
        showSteps();
        binding.testClose.setVisibility(runner.getOutcome() != null ? View.VISIBLE : View.GONE);
        binding.testFooter.setVisibility(runner.getOutcome() == null ? View.VISIBLE : View.GONE);
        binding.testFooter.setText((runner.getPart() == XiaomiBandFeatureTest.Part.ALARMS
                ? "The test only uses free alarms, so your own ones stay as they are. " : "")
                + "You can leave this screen. A notification asks you when there is a question.");
        invalidateOptionsMenu();
    }

    private void showCard() {
        final XiaomiTestRunner.Question question = runner.getQuestion();
        if (question != null && question == shownQuestion) {
            return;
        }
        shownQuestion = question;
        binding.testButtons.removeAllViews();
        binding.testNumberLayout.setVisibility(question != null && question.isNumber() ? View.VISIBLE : View.GONE);
        final String message;
        if (question != null) {
            binding.testTitle.setText(question.title());
            message = question.message();
            for (int i = 0; i < question.buttons().length; i++) {
                addButton(question.buttons()[i], i);
            }
            binding.testNumber.setText("");
        } else if (runner.getOutcome() != null) {
            binding.testTitle.setText(switch (runner.getOutcome()) {
                case WORKED -> "It worked. This test is not needed anymore.";
                case PROBLEM -> "There is a problem";
                case ENDED -> "The test ended without a result";
            });
            message = switch (runner.getOutcome()) {
                case WORKED -> "";
                case PROBLEM -> runner.getProblem() + ". Please share the log.";
                case ENDED -> runner.getStatus();
            };
        } else {
            binding.testTitle.setText("Please wait");
            message = runner.getStatus();
        }
        binding.testMessage.setText(message);
        binding.testMessage.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void addButton(final String text, final int index) {
        final MaterialButton button = (MaterialButton) getLayoutInflater().inflate(
                index == 0 ? R.layout.item_xiaomi_test_answer : R.layout.item_xiaomi_test_answer_other, binding.testButtons, false);
        button.setText(text);
        button.setOnClickListener(view -> runner.answer(index));
        binding.testButtons.addView(button);
    }

    private void showSteps() {
        binding.testSteps.removeAllViews();
        for (int i = 0; i < runner.getPart().steps.size(); i++) {
            final ItemXiaomiTestBinding step = ItemXiaomiTestBinding.inflate(getLayoutInflater(), binding.testSteps, true);
            final boolean isDone = i < runner.getStep() || runner.getOutcome() == XiaomiBandFeatureTest.Outcome.WORKED;
            final boolean isCurrent = !isDone && i == runner.getStep() && runner.getOutcome() == null;
            step.testName.setText(runner.getPart().steps.get(i));
            step.testDetail.setVisibility(View.GONE);
            step.testStart.setVisibility(View.GONE);
            step.testDuration.setText(isDone ? "Done" : !isCurrent ? "" : runner.getQuestion() != null ? "Your answer" : "Now");
            step.testIcon.setImageResource(isDone ? R.drawable.ic_done : isCurrent ? R.drawable.ic_hourglass_empty : R.drawable.ic_circle);
            step.getRoot().setClickable(false);
        }
    }
}
