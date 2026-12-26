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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.Before;
import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.entities.Reminder;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.Alarm;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.ReminderDetails;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.ReminderInfo;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Reminders;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.WearCommon;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class XiaomiWeeklyRemindersTest extends TestBase {
    private static final int WEEKLY = 5;
    private static final int CREATE = 15;
    private static final int EDIT = 17;

    private final List<XiaomiProto.Command> sent = new ArrayList<>();
    private GBDevice device;
    private XiaomiScheduleService service;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = createDummyGDevice("AA:BB:CC:DD:EE:01");
        DBHelper.getDevice(device, daoSession);

        final XiaomiSupport support = mock(XiaomiSupport.class);
        when(support.getDevice()).thenReturn(device);
        when(support.getContext()).thenReturn(getContext());
        doAnswer(invocation -> {
            sent.add(invocation.getArgument(1));
            return null;
        }).when(support).sendCommand(anyString(), any(XiaomiProto.Command.class));

        service = new XiaomiScheduleService(support);
    }

    private static Reminder weekly(final String id, final String date) {
        final Reminder reminder = new Reminder();
        reminder.setReminderId(id);
        reminder.setMessage("Test");
        reminder.setDate(Date.from(Instant.parse(date)));
        reminder.setRepetition(Reminder.EVERY_WEEK);
        return reminder;
    }

    private void set(final Reminder reminder) {
        final ArrayList<Reminder> reminders = new ArrayList<>();
        reminders.add(reminder);
        service.onSetReminders(reminders);
    }

    /** Wednesday, 2026-12-23 12:00 UTC, with these repeat flags on the watch. */
    private void receiveWednesday(final int repeatFlags) {
        service.handleReminders(Reminders.newBuilder().setMaxReminders(50).addReminder(
                ReminderInfo.newBuilder().setId(1).setReminderDetails(ReminderDetails.newBuilder()
                        .setDate(WearCommon.Date.newBuilder().setYear(2026).setMonth(12).setDay(23))
                        .setTime(WearCommon.Time.newBuilder().setHour(12).setMinute(0).setSecond(0))
                        .setTitle("Test")
                        .setRepeatMode(WEEKLY)
                        .setRepeatFlags(repeatFlags))
        ).build());
    }

    @Test
    public void eachWeekday_hasTheSameFlagAsForAlarms() {
        final int[] expected = {
                Alarm.ALARM_MON, Alarm.ALARM_TUE, Alarm.ALARM_WED, Alarm.ALARM_THU, Alarm.ALARM_FRI, Alarm.ALARM_SAT, Alarm.ALARM_SUN
        };
        for (int i = 0; i < expected.length; i++) {
            sent.clear();
            // The 21st is a Monday
            set(weekly("new", "2026-12-" + (21 + i) + "T12:00:00Z"));

            assertEquals(1, sent.size());
            assertEquals(CREATE, sent.get(0).getSubtype());
            final ReminderDetails details = sent.get(0).getSchedule().getCreateReminder();
            assertEquals(WEEKLY, details.getRepeatMode());
            assertEquals(expected[i], details.getRepeatFlags());
        }
    }

    @Test
    public void reminderWithTheWrongWeekday_isCorrectedOnce() {
        // Older versions sent 3 for Wednesday, which is Monday and Tuesday
        receiveWednesday(3);
        final Reminder reminder = DBHelper.getReminders(device).get(0);
        set(reminder);

        assertEquals(1, sent.size());
        assertEquals(EDIT, sent.get(0).getSubtype());
        assertEquals(Alarm.ALARM_WED, sent.get(0).getSchedule().getEditReminder().getReminderDetails().getRepeatFlags());

        set(reminder);
        assertEquals(1, sent.size());
    }

    @Test
    public void reminderWithTheRightWeekday_isLeftAlone() {
        receiveWednesday(Alarm.ALARM_WED);
        set(DBHelper.getReminders(device).get(0));
        assertEquals(0, sent.size());
    }

    @Test
    public void reminderOnSeveralDays_isLeftAlone() {
        // Gadgetbridge can't show the other days, but must not remove them either
        receiveWednesday(Alarm.ALARM_MON | Alarm.ALARM_WED);
        set(DBHelper.getReminders(device).get(0));
        assertEquals(0, sent.size());
    }
}
