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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.entities.Alarm;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.AlarmDetails;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.AlarmInfo;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Alarms;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.WearCommon;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;

public class XiaomiAlarmsTest {
    private static final int CREATE = 1;
    private static final int EDIT = 2;
    private static final int DELETE = 4;

    private final List<XiaomiProto.Command> sent = new ArrayList<>();
    private XiaomiScheduleService service;
    private int offForm = XiaomiScheduleService.OFF_USUAL;

    @Before
    public void setUp() {
        final XiaomiSupport support = mock(XiaomiSupport.class);
        doAnswer(invocation -> {
            sent.add(invocation.getArgument(1));
            return null;
        }).when(support).sendCommand(anyString(), any(XiaomiProto.Command.class));
        service = new XiaomiScheduleService(support) {
            @Override
            int getOffForm() {
                return offForm;
            }
        };
    }

    /** What a real Smart Band 9 Active sends: ten alarms that are turned off, with the IDs 0 to 9, and no maximum. */
    private static Alarms band9Active(final int enabledId) {
        final Alarms.Builder alarms = Alarms.newBuilder().setUnknown4(1);
        for (int id = 0; id < 10; id++) {
            alarms.addAlarm(watchAlarm(id, 7, 26, id == enabledId));
        }
        return alarms.build();
    }

    private static AlarmInfo.Builder watchAlarm(final int id, final int hour, final int minute, final boolean enabled) {
        return AlarmInfo.newBuilder().setId(id).setAlarmDetails(AlarmDetails.newBuilder()
                .setTime(WearCommon.HourMinute.newBuilder().setHour(hour).setMinute(minute))
                .setRepeatMode(0).setRepeatFlags(0).setEnabled(enabled).setSmart(2));
    }

    private static Alarm alarm(final int position, final int hour, final boolean unused) {
        final Alarm alarm = new Alarm();
        alarm.setPosition(position);
        alarm.setHour(hour);
        alarm.setMinute(26);
        alarm.setEnabled(!unused);
        alarm.setUnused(unused);
        return alarm;
    }

    private void set(final Alarm changed) {
        final ArrayList<Alarm> alarms = new ArrayList<>();
        for (int position = 0; position < 10; position++) {
            alarms.add(changed.getPosition() == position ? changed : alarm(position, 6, true));
        }
        service.onSetAlarms(alarms);
    }

    @Test
    public void band9Active_hasTenAlarms() {
        assertEquals(10, service.readAlarms(band9Active(-1)));
    }

    @Test
    public void band9Active_setsTheFirstAlarm() {
        service.readAlarms(band9Active(-1));
        set(alarm(0, 8, false));

        assertEquals(1, sent.size());
        assertEquals(EDIT, sent.get(0).getSubtype());
        final AlarmInfo edited = sent.get(0).getSchedule().getEditAlarm();
        assertEquals(0, edited.getId());
        assertEquals(8, edited.getAlarmDetails().getTime().getHour());
        assertTrue(edited.getAlarmDetails().getEnabled());
    }

    @Test
    public void band9Active_setsTheLastAlarm() {
        service.readAlarms(band9Active(-1));
        set(alarm(9, 8, false));

        assertEquals(1, sent.size());
        assertEquals(9, sent.get(0).getSchedule().getEditAlarm().getId());
    }

    @Test
    public void band9Active_turnsOffInsteadOfDeleting() {
        service.readAlarms(band9Active(3));
        set(alarm(3, 7, true));

        assertEquals(1, sent.size());
        assertEquals(EDIT, sent.get(0).getSubtype());
        final AlarmInfo edited = sent.get(0).getSchedule().getEditAlarm();
        assertEquals(3, edited.getId());
        assertFalse(edited.getAlarmDetails().getEnabled());

        // Already off now
        sent.clear();
        set(alarm(3, 7, true));
        assertTrue(sent.isEmpty());
    }

    @Test
    public void band9Active_alarmsThatAreOffStayHidden() {
        service.readAlarms(band9Active(3));
        assertFalse(service.needsUpdate(alarm(2, 6, true), alarm(2, 7, false, false)));
        assertTrue(service.needsUpdate(alarm(3, 6, true), alarm(3, 7, false, true)));
    }

    private static Alarm alarm(final int position, final int hour, final boolean unused, final boolean enabled) {
        final Alarm alarm = alarm(position, hour, unused);
        alarm.setEnabled(enabled);
        return alarm;
    }

    /** All other devices report their maximum and start with the ID 1. */
    @Test
    public void otherDevices_areNotChanged() {
        assertEquals(8, service.readAlarms(Alarms.newBuilder()
                .setMaxAlarms(8)
                .addAlarm(watchAlarm(1, 7, 26, true))
                .addAlarm(watchAlarm(3, 9, 26, true))
                .build()));

        final ArrayList<Alarm> alarms = new ArrayList<>();
        alarms.add(alarm(0, 8, false));
        alarms.add(alarm(1, 10, false));
        alarms.add(alarm(2, 9, true));
        service.onSetAlarms(alarms);

        assertEquals(3, sent.size());
        assertEquals(EDIT, sent.get(0).getSubtype());
        assertEquals(1, sent.get(0).getSchedule().getEditAlarm().getId());
        assertEquals(CREATE, sent.get(1).getSubtype());
        assertEquals(10, sent.get(1).getSchedule().getCreateAlarm().getTime().getHour());
        assertEquals(DELETE, sent.get(2).getSubtype());
        assertEquals(3, sent.get(2).getSchedule().getDeleteAlarm().getId(0));
    }

    private static Alarm off(final int position, final int hour) {
        final Alarm alarm = alarm(position, hour, false);
        alarm.setEnabled(false);
        return alarm;
    }

    private List<Integer> subtypes() {
        final List<Integer> subtypes = new ArrayList<>();
        for (final XiaomiProto.Command command : sent) {
            subtypes.add(command.getSubtype());
        }
        return subtypes;
    }

    private void readOne(final int hour) {
        service.readAlarms(Alarms.newBuilder().addAlarm(watchAlarm(0, hour, 26, true)).setUnknown4(1).build());
        sent.clear();
    }

    @Test
    public void turnOff_usual() {
        readOne(7);
        set(off(0, 7));
        assertEquals(List.of(EDIT), subtypes());
        assertFalse(sent.get(0).getSchedule().getEditAlarm().getAlarmDetails().getEnabled());
    }

    @Test
    public void turnOff_otherCommand() {
        offForm = XiaomiScheduleService.OFF_OTHER_COMMAND;
        readOne(7);
        set(off(0, 7));
        assertEquals(List.of(3), subtypes());
        assertFalse(sent.get(0).getSchedule().getEditAlarm().getAlarmDetails().getEnabled());

        // Everything else stays as usual
        sent.clear();
        set(alarm(0, 8, false));
        assertEquals(List.of(EDIT), subtypes());
    }

    @Test
    public void turnOff_createdAgain() {
        offForm = XiaomiScheduleService.OFF_CREATED_AGAIN;
        readOne(7);
        set(off(0, 7));
        assertEquals(List.of(DELETE, CREATE), subtypes());
        assertEquals(List.of(0), sent.get(0).getSchedule().getDeleteAlarm().getIdList());
        assertFalse(sent.get(1).getSchedule().getCreateAlarm().getEnabled());
    }

    @Test
    public void turnOff_onlyInApp() {
        offForm = XiaomiScheduleService.OFF_ONLY_IN_APP;
        readOne(7);
        set(off(0, 7));
        assertEquals(List.of(DELETE), subtypes());

        // The band has none now, but the app keeps it
        assertFalse(service.needsUpdate(off(0, 7), null));
        assertTrue(service.needsUpdate(alarm(0, 7, false), null));
        sent.clear();
        set(off(0, 7));
        assertTrue(sent.isEmpty());

        set(alarm(0, 7, false));
        assertEquals(List.of(CREATE), subtypes());
        assertTrue(sent.get(0).getSchedule().getCreateAlarm().getEnabled());
    }

    @Test
    public void turnOff_onlyInApp_deletesFixedOnes() {
        offForm = XiaomiScheduleService.OFF_ONLY_IN_APP;
        service.readAlarms(band9Active(3));
        sent.clear();
        final ArrayList<Alarm> alarms = new ArrayList<>();
        alarms.add(alarm(3, 7, true));
        service.onSetAlarms(alarms);
        assertEquals(List.of(DELETE), subtypes());
        assertEquals(List.of(3), sent.get(0).getSchedule().getDeleteAlarm().getIdList());
    }

    /** The alarm at 7 is only in the app. The one at 9 is new, and the band gives it the number of the other one. */
    @Test
    public void onlyInApp_isNotLostIfTheBandTakesItsNumber() {
        offForm = XiaomiScheduleService.OFF_ONLY_IN_APP;
        readOne(9);
        final Alarm kept = off(0, 7);
        final Alarm created = alarm(1, 9, false);
        final Alarm unused = alarm(2, 6, true);

        assertEquals(List.of(created), service.moveAlarmsOnlyInApp(List.of(kept, created, unused)));
        assertEquals(7, created.getHour());
        assertFalse(created.getEnabled());
        assertFalse(created.getUnused());
        // The first one gets the values of the band after this
        assertTrue(service.needsUpdate(kept, alarm(0, 9, false)));
        assertFalse(service.needsUpdate(created, null));
        assertTrue(unused.getUnused());
    }

    @Test
    public void onlyInApp_doesNotMoveIfItIsTurnedOnOnTheBand() {
        offForm = XiaomiScheduleService.OFF_ONLY_IN_APP;
        readOne(7);
        assertTrue(service.moveAlarmsOnlyInApp(List.of(off(0, 7), alarm(1, 6, true))).isEmpty());
    }

    @Test
    public void usual_neverMovesAlarms() {
        readOne(9);
        assertTrue(service.moveAlarmsOnlyInApp(List.of(off(0, 7), alarm(1, 6, true))).isEmpty());
        assertTrue(service.needsUpdate(off(0, 7), null));
    }

    /** The answer of a band on which no alarm was ever set. */
    @Test
    public void band9Active_firstAlarmIsCreated() throws Exception {
        assertEquals(10, service.readAlarms(Alarms.parseFrom(new byte[]{0x20, 0x01})));

        final ArrayList<Alarm> alarms = new ArrayList<>();
        alarms.add(alarm(0, 8, false));
        alarms.add(alarm(1, 9, true));
        service.onSetAlarms(alarms);
        assertEquals(1, sent.size());
        assertEquals(CREATE, sent.get(0).getSubtype());
    }

    @Test
    public void unknownWithoutMaximumAndAlarms() {
        assertEquals(0, service.readAlarms(Alarms.getDefaultInstance()));
    }
}
