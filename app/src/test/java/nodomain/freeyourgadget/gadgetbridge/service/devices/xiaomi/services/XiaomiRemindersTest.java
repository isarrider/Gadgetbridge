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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.entities.Reminder;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.ReminderDetails;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.ReminderInfo;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Reminders;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.WearCommon;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiPreferences;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

public class XiaomiRemindersTest extends TestBase {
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

    private static WearCommon.Date.Builder date() {
        return WearCommon.Date.newBuilder().setYear(2026).setMonth(12).setDay(25);
    }

    private static WearCommon.Time.Builder time(final int hour) {
        return WearCommon.Time.newBuilder().setHour(hour).setMinute(24).setSecond(56);
    }

    /** What the watch sends: three reminders with the IDs 1 to 3. */
    private static Reminders fromWatch() {
        final Reminders.Builder reminders = Reminders.newBuilder().setMaxReminders(50);
        for (int id = 1; id <= 3; id++) {
            reminders.addReminder(ReminderInfo.newBuilder().setId(id).setReminderDetails(
                    ReminderDetails.newBuilder().setDate(date()).setTime(time(10 + id)).setTitle("Reminder " + id).setRepeatMode(0)
            ));
        }
        return reminders.build();
    }

    /** Connects twice, as the reminders are stored on the first time and compared with the second one. */
    private ArrayList<Reminder> connectTwice() throws InterruptedException {
        service.handleReminders(fromWatch());
        // The current time must not make a difference
        Thread.sleep(5);
        service.handleReminders(fromWatch());

        final ArrayList<Reminder> reminders = new ArrayList<>(DBHelper.getReminders(device));
        assertEquals(3, reminders.size());
        return reminders;
    }

    @Test
    public void toDate_isExact() {
        // 2026-12-25 12:24:56 UTC
        assertEquals(1_798_201_496_000L, XiaomiPreferences.toDate(date().build(), time(12).build()).getTime());
        assertEquals(1_798_201_496_789L, XiaomiPreferences.toDate(date().build(), time(12).setMillisecond(789).build()).getTime());
    }

    @Test
    public void unchangedReminders_areNotSentAgain() throws Exception {
        service.onSetReminders(connectTwice());
        assertEquals(0, sent.size());
    }

    @Test
    public void onlyTheChangedReminder_isSent() throws Exception {
        final ArrayList<Reminder> reminders = connectTwice();
        for (final Reminder reminder : reminders) {
            if (reminder.getReminderId().equals("xiaomi_2")) {
                reminder.setMessage("Changed");
            }
        }
        service.onSetReminders(reminders);

        assertEquals(1, sent.size());
        assertEquals(EDIT, sent.get(0).getSubtype());
        assertEquals(2, sent.get(0).getSchedule().getEditReminder().getId());
        assertEquals("Changed", sent.get(0).getSchedule().getEditReminder().getReminderDetails().getTitle());
    }

    @Test
    public void aDifferentSecond_isAChange() throws Exception {
        final ArrayList<Reminder> reminders = connectTwice();
        reminders.get(0).setDate(new Date(reminders.get(0).getDate().getTime() + 1000));
        service.onSetReminders(reminders);
        assertEquals(1, sent.size());
    }

    @Test
    public void remindersFromOlderVersions_areNotSentAgain() throws Exception {
        final ArrayList<Reminder> reminders = connectTwice();
        for (final Reminder reminder : reminders) {
            // Stored with the milliseconds of that moment
            reminder.setDate(new Date(reminder.getDate().getTime() / 1000 * 1000 + 321));
        }
        service.onSetReminders(reminders);
        assertEquals(0, sent.size());
    }
}
