/*  Copyright (C) 2023-2024 José Rebelo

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

import android.content.Intent;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TimeZone;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventUpdatePreferences;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.User;
import nodomain.freeyourgadget.gadgetbridge.model.Alarm;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceService;
import nodomain.freeyourgadget.gadgetbridge.model.Reminder;
import nodomain.freeyourgadget.gadgetbridge.model.WorldClock;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.AlarmDelete;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.AlarmDetails;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.AlarmInfo;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.ReminderDelete;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.ReminderDetails;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Reminders;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.ReminderInfo;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Schedule;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.WearCommon;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.WorldClocks;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiPreferences;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

public class XiaomiScheduleService extends AbstractXiaomiService {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiScheduleService.class);

    public static final int COMMAND_TYPE = 17;

    private static final int CMD_ALARMS_GET = 0;
    // The Smart Band 9 Active confirms the usual message that turns off an alarm, but the alarm stays on. It ignores it with the
    // field of the days too, and also if the time changes at once. It doesn't answer at all without the field that says if the
    // alarm is on. These are other ways to turn it off.
    public static final int OFF_USUAL = 0;
    /** The same message, but as the command 3, which nothing else uses. */
    public static final int OFF_OTHER_COMMAND = 1;
    /** Deletes the alarm, and creates it again turned off. */
    public static final int OFF_CREATED_AGAIN = 2;
    /** Deletes the alarm on the band. Only the app still has it, and creates it again once it is turned on. */
    public static final int OFF_ONLY_IN_APP = 3;
    public static final int OFF_FORMS = 4;

    private static final int CMD_ALARMS_CREATE = 1;
    private static final int CMD_ALARMS_EDIT = 2;
    private static final int CMD_ALARMS_EDIT_OTHER = 3;
    private static final int CMD_ALARMS_DELETE = 4;
    private static final int CMD_ALARMS_EDIT_OTHER_ACK = 5;
    private static final int CMD_SCHEDULE_CHANGED = 7;
    private static final int CMD_SLEEP_MODE_GET = 8;
    private static final int CMD_SLEEP_MODE_SET = 9;
    private static final int CMD_WORLD_CLOCKS_GET = 10;
    private static final int CMD_WORLD_CLOCKS_SET = 11;
    private static final int CMD_REMINDERS_GET = 14;
    private static final int CMD_REMINDERS_CREATE = 15;
    private static final int CMD_REMINDERS_EDIT = 17;
    private static final int CMD_REMINDERS_DELETE = 18;

    private static final int REPETITION_ONCE = 0;
    private static final int REPETITION_DAILY = 1;
    private static final int REPETITION_WEEKLY = 5;
    private static final int REPETITION_MONTHLY = 7;
    private static final int REPETITION_YEARLY = 8;

    private static final int ALARM_SMART = 1;
    private static final int ALARM_NORMAL = 2;

    /** For devices that don't report how many alarms they support, such as the Smart Band 9 Active. */
    private static final int DEFAULT_ALARM_SLOTS = 10;

    // Reminders created by this service will have this prefix
    private static final String REMINDER_DB_PREFIX = "xiaomi_";

    private static final Map<String, String> WORLD_CLOCK_CODES = new HashMap<String, String>() {{
        put("Europe/Lisbon", "C173");
        put("Australia/Sydney", "C151");
        // TODO map everything
    }};

    // Map of alarm position to Alarm/Reminder, as returned by the watch, indexed by GB position (0-indexed),
    // does NOT match the ID returned by the watch, but should be offset by firstAlarmId
    private final Map<Integer, Alarm> watchAlarms = new HashMap<>();
    // The ID that the watch uses for its first alarm. 1 on most devices, 0 on the Smart Band 9 Active.
    private int firstAlarmId = 1;
    // Whether the watch always reports all of its alarms, also those that were never set, instead of
    // only the ones that exist. Such an alarm is turned off instead of deleted.
    private boolean fixedAlarmSlots = false;
    private final Map<String, Reminder> watchReminders = new HashMap<>();

    // IDs of the weekly reminders which are not set to the weekday of their date on the watch. Older versions
    // sent wrong ones, so these need to be sent again even if nothing else changed.
    private final Set<String> remindersOnWrongWeekday = new HashSet<>();

    private int pendingAlarmAcks = 0;
    private int pendingReminderAcks = 0;

    public XiaomiScheduleService(final XiaomiSupport support) {
        super(support);
    }

    @Override
    public void handleCommand(final XiaomiProto.Command cmd) {
        switch (cmd.getSubtype()) {
            case CMD_SCHEDULE_CHANGED:
                LOG.debug("Got an empty message, maybe the alarms changed");
                if (getSupport().getBandChecks().onScheduleChanged()) {
                    requestAlarms();
                }
                return;
            case CMD_ALARMS_GET:
                getSupport().getBandChecks().onAlarms(cmd.getSchedule().getAlarms());
                handleAlarms(cmd.getSchedule().getAlarms());
                return;
            case CMD_ALARMS_CREATE:
                if (pendingAlarmAcks > 0) {
                    pendingAlarmAcks--;
                }
                LOG.debug("Got alarms create ack, remaining {}", pendingAlarmAcks);
                if (pendingAlarmAcks <= 0) {
                    LOG.debug("Requesting alarms after all acks");
                    requestAlarms();
                }
                return;
            case CMD_ALARMS_EDIT:
            case CMD_ALARMS_EDIT_OTHER:
            case CMD_ALARMS_DELETE:
            case CMD_ALARMS_EDIT_OTHER_ACK:
                // The Smart Band 9 Active also confirms a change that it ignores
                LOG.debug("Got alarms edit or delete ack {}", cmd.getSubtype());
                return;
            case CMD_SLEEP_MODE_SET:
                LOG.debug("Got sleep mode set ack, status={}", cmd.getStatus());
                return;
            case CMD_WORLD_CLOCKS_GET:
                handleWorldClocks(cmd.getSchedule().getWorldClocks());
                return;
            case CMD_SLEEP_MODE_GET:
                handleSleepModeConfig(cmd.getSchedule().getSleepMode());
                return;
            case CMD_REMINDERS_GET:
                handleReminders(cmd.getSchedule().getReminders());
                return;
            case CMD_REMINDERS_CREATE:
                if (pendingReminderAcks > 0) {
                    pendingReminderAcks--;
                }
                LOG.debug("Got reminders create ack, remaining {}", pendingReminderAcks);
                if (pendingReminderAcks <= 0) {
                    LOG.debug("Requesting reminders after all acks");
                    requestReminders();
                }
                return;
        }

        LOG.warn("Unknown schedule command {}", cmd.getSubtype());
    }

    @Override
    public void initialize() {
        watchAlarms.clear();
        watchReminders.clear();
        pendingAlarmAcks = 0;
        pendingReminderAcks = 0;

        if (getCoordinator().supportsAlarms()) {
            requestAlarms();
        }
        requestReminders();
        requestWorldClocks();
        getSupport().sendCommand("get sleep mode", COMMAND_TYPE, CMD_SLEEP_MODE_GET);
    }

    @Override
    public boolean onSendConfiguration(final String config, final Prefs prefs) {
        switch (config) {
            case DeviceSettingsPreferenceConst.PREF_SLEEP_MODE_SCHEDULE_ENABLED:
            case DeviceSettingsPreferenceConst.PREF_SLEEP_MODE_SCHEDULE_START:
            case DeviceSettingsPreferenceConst.PREF_SLEEP_MODE_SCHEDULE_END:
                setSleepModeConfig();
                return true;
        }

        return false;
    }

    public void requestReminders() {
        getSupport().sendCommand("request reminders", COMMAND_TYPE, CMD_REMINDERS_GET);
    }

    public void handleReminders(final Reminders reminders) {
        LOG.debug("Got {} reminders from the watch", reminders.getReminderCount());

        final GBDeviceEventUpdatePreferences eventUpdatePreferences = new GBDeviceEventUpdatePreferences()
                .withPreference(XiaomiPreferences.PREF_REMINDER_SLOTS, reminders.getMaxReminders());

        getSupport().evaluateGBDeviceEvent(eventUpdatePreferences);

        watchReminders.clear();
        remindersOnWrongWeekday.clear();
        for (final var reminder : reminders.getReminderList()) {
            final var gbReminder = new nodomain.freeyourgadget.gadgetbridge.entities.Reminder();
            gbReminder.setReminderId(REMINDER_DB_PREFIX + reminder.getId());
            gbReminder.setMessage(reminder.getReminderDetails().getTitle());
            gbReminder.setDate(XiaomiPreferences.toDate(reminder.getReminderDetails().getDate(), reminder.getReminderDetails().getTime()));

            switch (reminder.getReminderDetails().getRepeatMode()) {
                case REPETITION_DAILY:
                    gbReminder.setRepetition(Reminder.EVERY_DAY);
                    break;
                case REPETITION_WEEKLY:
                    gbReminder.setRepetition(Reminder.EVERY_WEEK);
                    // TODO support for more than one day in the repeat flags
                    if ((reminder.getReminderDetails().getRepeatFlags() & getWeekdayFlag(gbReminder.getDate())) == 0) {
                        remindersOnWrongWeekday.add(gbReminder.getReminderId());
                    }
                    break;
                case REPETITION_MONTHLY:
                    gbReminder.setRepetition(Reminder.EVERY_MONTH);
                    break;
                case REPETITION_YEARLY:
                    gbReminder.setRepetition(Reminder.EVERY_YEAR);
                    break;
                case REPETITION_ONCE:
                default:
                    gbReminder.setRepetition(Reminder.ONCE);
                    break;
            }

            watchReminders.put(gbReminder.getReminderId(), gbReminder);
        }

        final List<nodomain.freeyourgadget.gadgetbridge.entities.Reminder> dbReminders = DBHelper.getReminders(getSupport().getDevice());

        final Set<String> dbReminderIds = new HashSet<>();

        int numUpdatedReminders = 0;

        // Delete reminders that do not exist on the watch anymore
        for (nodomain.freeyourgadget.gadgetbridge.entities.Reminder reminder : dbReminders) {
            if (!reminder.getReminderId().startsWith(REMINDER_DB_PREFIX)) {
                LOG.debug("Deleting reminder {}", reminder.getReminderId());
                DBHelper.delete(reminder);
                numUpdatedReminders++;
                continue;
            }

            dbReminderIds.add(reminder.getReminderId());
        }

        // Persist unknown reminders
        // We assume that reminders are not modifiable from the watch, unlike alarms
        try (DBHandler db = GBApplication.acquireDB()) {
            final DaoSession daoSession = db.getDaoSession();
            final Device device = DBHelper.getDevice(getSupport().getDevice(), daoSession);
            final User user = DBHelper.getUser(daoSession);

            for (final Reminder watchReminder : watchReminders.values()) {
                final String reminderId = watchReminder.getReminderId();
                if (dbReminderIds.contains(reminderId)) {
                    continue;
                }

                // Reminder not known - persist it to database
                LOG.info("Persisting reminder {}", reminderId);

                final nodomain.freeyourgadget.gadgetbridge.entities.Reminder reminder = new nodomain.freeyourgadget.gadgetbridge.entities.Reminder();
                reminder.setReminderId(watchReminder.getReminderId());
                reminder.setDate(watchReminder.getDate());
                reminder.setMessage(watchReminder.getMessage());
                reminder.setRepetition(watchReminder.getRepetition());
                reminder.setDeviceId(device.getId());
                reminder.setUserId(user.getId());

                DBHelper.store(reminder);

                numUpdatedReminders++;
            }
        } catch (final Exception e) {
            LOG.error("Error accessing database", e);
        }

        if (numUpdatedReminders > 0) {
            final Intent intent = new Intent(DeviceService.ACTION_SAVE_REMINDERS);
            LocalBroadcastManager.getInstance(getSupport().getContext()).sendBroadcast(intent);
        }
    }

    public void onSetReminders(final ArrayList<? extends Reminder> reminders) {
        final List<Integer> remindersToDelete = new ArrayList<>();

        pendingReminderAcks = 0;

        final Set<String> newReminderIds = new HashSet<>();
        for (final Reminder reminder : reminders) {
            newReminderIds.add(reminder.getReminderId());
        }

        for (final Reminder watchReminder : watchReminders.values()) {
            if (!newReminderIds.contains(watchReminder.getReminderId())) {
                final Integer watchId = Integer.parseInt(watchReminder.getReminderId().replace(REMINDER_DB_PREFIX, ""));
                remindersToDelete.add(watchId);
            }
        }

        for (final Integer id : remindersToDelete) {
            watchReminders.remove(REMINDER_DB_PREFIX + id);
        }

        for (final Reminder reminder : reminders) {
            final boolean isCreateReminder;
            if (reminder.getReminderId().startsWith(REMINDER_DB_PREFIX) && watchReminders.containsKey(reminder.getReminderId())) {
                // Update reminder on the watch if needed
                final Reminder watchReminder = watchReminders.get(reminder.getReminderId());
                if (watchReminder != null && remindersEqual(reminder, watchReminder)
                        && !remindersOnWrongWeekday.contains(reminder.getReminderId())) {
                    LOG.debug("Reminder {} is already up-to-date on watch", watchReminder.getReminderId());
                    continue;
                }

                isCreateReminder = (watchReminder == null);
            } else {
                isCreateReminder = true;
            }

            final Calendar reminderTime = GregorianCalendar.getInstance(TimeZone.getTimeZone("UTC"));
            reminderTime.setTimeInMillis(reminder.getDate().getTime());

            final var reminderDetails = ReminderDetails.newBuilder()
                    .setTime(WearCommon.Time.newBuilder()
                            .setHour(reminderTime.get(Calendar.HOUR_OF_DAY))
                            .setMinute(reminderTime.get(Calendar.MINUTE))
                            .setSecond(reminderTime.get(Calendar.SECOND))
                            .setMillisecond(reminderTime.get(Calendar.MILLISECOND))
                            .build())
                    .setDate(WearCommon.Date.newBuilder()
                            .setYear(reminderTime.get(Calendar.YEAR))
                            .setMonth(reminderTime.get(Calendar.MONTH) + 1)
                            .setDay(reminderTime.get(Calendar.DATE))
                            .build())
                    .setTitle(reminder.getMessage());

            switch (reminder.getRepetition()) {
                case Reminder.EVERY_DAY:
                    reminderDetails.setRepeatMode(REPETITION_DAILY);
                    break;
                case Reminder.EVERY_WEEK:
                    reminderDetails.setRepeatMode(REPETITION_WEEKLY);
                    reminderDetails.setRepeatFlags(getWeekdayFlag(reminder.getDate()));
                    break;
                case Reminder.EVERY_MONTH:
                    reminderDetails.setRepeatMode(REPETITION_MONTHLY);
                    break;
                case Reminder.EVERY_YEAR:
                    reminderDetails.setRepeatMode(REPETITION_YEARLY);
                    break;
                case Reminder.ONCE:
                default:
                    reminderDetails.setRepeatMode(REPETITION_ONCE);
                    break;
            }

            final var schedule = Schedule.newBuilder();

            if (!isCreateReminder) {
                // update existing alarm
                LOG.debug("Update reminder {}", reminder.getReminderId());
                watchReminders.put(reminder.getReminderId(), reminder);
                remindersOnWrongWeekday.remove(reminder.getReminderId());
                schedule.setEditReminder(
                        ReminderInfo.newBuilder()
                                .setId(Integer.parseInt(reminder.getReminderId().replace(REMINDER_DB_PREFIX, "")))
                                .setReminderDetails(reminderDetails)
                                .build()
                );
            } else {
                LOG.debug("Create reminder {}", reminder.getReminderId());
                // watchReminders will be updated later, since we don't know the correct ID here
                pendingReminderAcks++;
                schedule.setCreateReminder(reminderDetails);
            }

            getSupport().sendCommand(
                    (isCreateReminder ? "create" : "update") + " reminder " + reminder.getReminderId(),
                    XiaomiProto.Command.newBuilder()
                            .setType(COMMAND_TYPE)
                            .setSubtype(isCreateReminder ? CMD_REMINDERS_CREATE : CMD_REMINDERS_EDIT)
                            .setSchedule(schedule)
                            .build()
            );
        }

        if (!remindersToDelete.isEmpty()) {
            final var reminderDelete = ReminderDelete.newBuilder()
                    .addAllId(remindersToDelete)
                    .build();

            final var schedule = Schedule.newBuilder()
                    .setDeleteReminder(reminderDelete)
                    .build();

            getSupport().sendCommand(
                    "delete " + remindersToDelete.size() + " reminders",
                    XiaomiProto.Command.newBuilder()
                            .setType(COMMAND_TYPE)
                            .setSubtype(CMD_REMINDERS_DELETE)
                            .setSchedule(schedule)
                            .build()
            );
        }
    }

    public void onSetWorldClocks(final ArrayList<? extends WorldClock> clocks) {
        final var worldClocksBuilder = WorldClocks.newBuilder();

        for (final WorldClock clock : clocks) {
            final String clockCode = WORLD_CLOCK_CODES.get(clock.getTimeZoneId());
            if (clockCode != null) {
                worldClocksBuilder.addWorldClock(clockCode);
            } else {
                LOG.warn("Unknown timezone code for {}", clock.getTimeZoneId());
            }
        }

        final var schedule = Schedule.newBuilder()
                .setWorldClocks(worldClocksBuilder.build())
                .build();

        getSupport().sendCommand(
                "send world clocks",
                XiaomiProto.Command.newBuilder()
                        .setType(COMMAND_TYPE)
                        .setSubtype(CMD_WORLD_CLOCKS_SET)
                        .setSchedule(schedule)
                        .build()
        );
    }

    public void requestWorldClocks() {
        getSupport().sendCommand("get world clocks", COMMAND_TYPE, CMD_WORLD_CLOCKS_GET);
    }

    public void handleWorldClocks(final nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.WorldClocks worldClocks) {
        LOG.info("Got {} world clocks: {}", worldClocks.getWorldClockCount(), worldClocks.getWorldClockList());
        // TODO map the world clock codes
    }

    public void onSetAlarms(final ArrayList<? extends Alarm> alarms) {
        final List<Integer> alarmsToDelete = new ArrayList<>();
        // Must be deleted first
        final List<Alarm> alarmsToCreateAgain = new ArrayList<>();
        final int offForm = getOffForm();

        pendingAlarmAcks = 0;

        for (final Alarm alarm : alarms) {
            final Alarm watchAlarm = watchAlarms.get(alarm.getPosition());

            if (alarm.getUnused() && watchAlarm == null) {
                // Disabled on both
                //LOG.debug("Alarm {} is unused on both", alarm.getPosition());
                continue;
            }

            if (alarm.getUnused() && fixedAlarmSlots && offForm < OFF_CREATED_AGAIN) {
                if (watchAlarm.getEnabled()) {
                    LOG.debug("Turn off alarm {} on watch", alarm.getPosition());
                    final nodomain.freeyourgadget.gadgetbridge.entities.Alarm turnedOff = copyOf(watchAlarm);
                    turnedOff.setEnabled(false);
                    watchAlarms.put(alarm.getPosition(), turnedOff);
                    sendAlarm(turnedOff, false);
                }
                continue;
            }

            if (alarm.getUnused()) {
                // Delete from watch
                alarmsToDelete.add(watchAlarm.getPosition() + firstAlarmId); // watch IDs, not GB
                watchAlarms.remove(alarm.getPosition());
                LOG.debug("Delete alarm {} from watch", alarm.getPosition());
                continue;
            }

            if (watchAlarm != null && alarmsEqual(alarm, watchAlarm)) {
                //LOG.debug("Alarm {} is already up-to-date on watch", alarm.getPosition());
                continue;
            }

            if (!alarm.getEnabled() && (offForm == OFF_ONLY_IN_APP || offForm == OFF_CREATED_AGAIN && watchAlarm != null)) {
                if (watchAlarm != null) {
                    LOG.debug("Delete alarm {} from watch, since it is turned off", alarm.getPosition());
                    alarmsToDelete.add(watchAlarm.getPosition() + firstAlarmId);
                    watchAlarms.remove(alarm.getPosition());
                }
                if (offForm == OFF_CREATED_AGAIN) {
                    alarmsToCreateAgain.add(alarm);
                }
                continue;
            }

            if (watchAlarm != null) {
                // update existing alarm
                LOG.debug("Update alarm {}", alarm.getPosition());
                watchAlarms.put(alarm.getPosition(), alarm);
                sendAlarm(alarm, false);
            } else {
                createAlarm(alarm);
            }
        }

        if (!alarmsToDelete.isEmpty()) {
            final var alarmDelete = AlarmDelete.newBuilder()
                    .addAllId(alarmsToDelete)
                    .build();

            final var schedule = Schedule.newBuilder()
                    .setDeleteAlarm(alarmDelete)
                    .build();

            getSupport().sendCommand(
                    "delete " + alarmsToDelete.size() + " unused alarms",
                    XiaomiProto.Command.newBuilder()
                            .setType(COMMAND_TYPE)
                            .setSubtype(CMD_ALARMS_DELETE)
                            .setSchedule(schedule)
                            .build()
            );
        }

        for (final Alarm alarm : alarmsToCreateAgain) {
            createAlarm(alarm);
        }
    }

    private void createAlarm(final Alarm alarm) {
        LOG.debug("Create alarm {}", alarm.getPosition());
        // watchAlarms will be updated later, since we don't know the correct ID here
        pendingAlarmAcks++;
        sendAlarm(alarm, true);
    }

    @VisibleForTesting
    int getOffForm() {
        return XiaomiPreferences.getAlarmOffForm(getSupport().getDevice());
    }

    private void sendAlarm(final Alarm alarm, final boolean create) {
        final boolean otherCommand = !alarm.getEnabled() && getOffForm() == OFF_OTHER_COMMAND;
        final var hourMinute = WearCommon.HourMinute.newBuilder()
                .setHour(alarm.getHour())
                .setMinute(alarm.getMinute())
                .build();

        final var alarmDetails = AlarmDetails.newBuilder()
                .setTime(hourMinute)
                .setEnabled(alarm.getEnabled())
                .setSmart(alarm.getSmartWakeup() ? ALARM_SMART : ALARM_NORMAL);

        switch (alarm.getRepetition()) {
            case Alarm.ALARM_ONCE:
                alarmDetails.setRepeatMode(REPETITION_ONCE);
                break;
            case Alarm.ALARM_DAILY:
                alarmDetails.setRepeatMode(REPETITION_DAILY);
                break;
            default:
                alarmDetails.setRepeatMode(REPETITION_WEEKLY);
                alarmDetails.setRepeatFlags(alarm.getRepetition());
                break;
        }

        final var schedule = Schedule.newBuilder();
        if (create) {
            schedule.setCreateAlarm(alarmDetails);
        } else {
            schedule.setEditAlarm(
                    AlarmInfo.newBuilder()
                            .setId(alarm.getPosition() + firstAlarmId)
                            .setAlarmDetails(alarmDetails)
                            .build()
            );
        }

        getSupport().sendCommand(
                (create ? "create" : "update") + " alarm " + alarm.getPosition(),
                XiaomiProto.Command.newBuilder()
                        .setType(COMMAND_TYPE)
                        .setSubtype(create ? CMD_ALARMS_CREATE : otherCommand ? CMD_ALARMS_EDIT_OTHER : CMD_ALARMS_EDIT)
                        .setSchedule(schedule)
                        .build()
        );
    }

    private static nodomain.freeyourgadget.gadgetbridge.entities.Alarm copyOf(final Alarm alarm) {
        final nodomain.freeyourgadget.gadgetbridge.entities.Alarm copy = new nodomain.freeyourgadget.gadgetbridge.entities.Alarm();
        copy.setPosition(alarm.getPosition());
        copy.setUnused(alarm.getUnused());
        copy.setEnabled(alarm.getEnabled());
        copy.setSmartWakeup(alarm.getSmartWakeup());
        copy.setHour(alarm.getHour());
        copy.setMinute(alarm.getMinute());
        copy.setRepetition(alarm.getRepetition());
        return copy;
    }

    public void requestAlarms() {
        getSupport().sendCommand("get alarms", COMMAND_TYPE, CMD_ALARMS_GET);
    }

    public void handleAlarms(final nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Alarms alarms) {
        LOG.debug("Got {} alarms from the watch", alarms.getAlarmCount());

        final int slots = readAlarms(alarms);

        final GBDeviceEventUpdatePreferences eventUpdatePreferences = new GBDeviceEventUpdatePreferences()
                .withPreference(XiaomiPreferences.PREF_ALARM_SLOTS, slots);

        getSupport().evaluateGBDeviceEvent(eventUpdatePreferences);

        // With the defaults, so that an alarm that was only set on the watch is found as well
        final List<nodomain.freeyourgadget.gadgetbridge.entities.Alarm> dbAlarms = DBHelper.getAlarmsWithDefaults(getSupport().getDevice());
        int numUpdatedAlarms = 0;

        for (final nodomain.freeyourgadget.gadgetbridge.entities.Alarm moved : moveAlarmsOnlyInApp(dbAlarms)) {
            numUpdatedAlarms++;
            DBHelper.store(moved);
        }

        for (nodomain.freeyourgadget.gadgetbridge.entities.Alarm alarm : dbAlarms) {
            final int pos = alarm.getPosition();
            final Alarm updatedAlarm = watchAlarms.get(pos);

            if (needsUpdate(alarm, updatedAlarm)) {
                numUpdatedAlarms++;
                LOG.info("Updating alarm index={}, unused={}", pos, updatedAlarm == null);
                alarm.setUnused(updatedAlarm == null);
                if (updatedAlarm != null) {
                    alarm.setEnabled(updatedAlarm.getEnabled());
                    alarm.setSmartWakeup(updatedAlarm.getSmartWakeup());
                    alarm.setHour(updatedAlarm.getHour());
                    alarm.setMinute(updatedAlarm.getMinute());
                    alarm.setRepetition(updatedAlarm.getRepetition());
                }
                DBHelper.store(alarm);
            }
        }

        if (numUpdatedAlarms > 0) {
            final Intent intent = new Intent(DeviceService.ACTION_SAVE_ALARMS);
            LocalBroadcastManager.getInstance(getSupport().getContext()).sendBroadcast(intent);
        }
    }

    /** Whether the alarm of the app has to be changed to the one of the watch, which is null if there is none. */
    /** Whether the watch doesn't have this alarm because it is turned off. */
    private boolean isOnlyInApp(final Alarm alarm) {
        return getOffForm() == OFF_ONLY_IN_APP && !alarm.getUnused() && !alarm.getEnabled();
    }

    /**
     * The watch chooses the number of a new alarm. It doesn't know the ones that are only in the app, so it can take the number of
     * one of them. Such an alarm then moves to another position, so that it isn't lost.
     *
     * @param dbAlarms all alarms of the app, before they get the values of the watch
     * @return the ones that were changed
     */
    List<nodomain.freeyourgadget.gadgetbridge.entities.Alarm> moveAlarmsOnlyInApp(
            final List<nodomain.freeyourgadget.gadgetbridge.entities.Alarm> dbAlarms) {
        final List<nodomain.freeyourgadget.gadgetbridge.entities.Alarm> moved = new ArrayList<>();
        for (final nodomain.freeyourgadget.gadgetbridge.entities.Alarm alarm : dbAlarms) {
            final Alarm watchAlarm = watchAlarms.get(alarm.getPosition());
            if (watchAlarm == null || !isOnlyInApp(alarm) || isSameTime(alarm, watchAlarm)) {
                continue;
            }
            for (final nodomain.freeyourgadget.gadgetbridge.entities.Alarm other : dbAlarms) {
                // Nothing is lost there: it is unused, or it is the new alarm, which now has the number of this one
                if (!watchAlarms.containsKey(other.getPosition()) && !moved.contains(other) && !isOnlyInApp(other)) {
                    LOG.debug("Move alarm {}, which is only in the app, to {}", alarm.getPosition(), other.getPosition());
                    other.setUnused(false);
                    other.setEnabled(false);
                    other.setHour(alarm.getHour());
                    other.setMinute(alarm.getMinute());
                    other.setRepetition(alarm.getRepetition());
                    other.setSmartWakeup(alarm.getSmartWakeup());
                    other.setTitle(alarm.getTitle());
                    other.setDescription(alarm.getDescription());
                    moved.add(other);
                    break;
                }
            }
        }
        return moved;
    }

    private static boolean isSameTime(final Alarm alarm1, final Alarm alarm2) {
        return alarm1.getHour() == alarm2.getHour() && alarm1.getMinute() == alarm2.getMinute() && alarm1.getRepetition() == alarm2.getRepetition();
    }

    boolean needsUpdate(final Alarm alarm, @Nullable final Alarm watchAlarm) {
        if (watchAlarm == null) {
            return !alarm.getUnused() && !isOnlyInApp(alarm);
        }
        if (fixedAlarmSlots && alarm.getUnused() && !watchAlarm.getEnabled()) {
            // Both mean that there is no alarm
            return false;
        }
        return !alarmsEqual(alarm, watchAlarm);
    }

    /**
     * Takes over the alarms of the watch, and how it numbers them.
     *
     * @return the number of alarms that the watch supports, 0 if unknown
     */
    int readAlarms(final nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.Alarms alarms) {
        // The Smart Band 9 Active leaves out the maximum, but always sends all of its 10 alarms. The
        // ones that were never set are turned off. It numbers them from 0 to 9.
        fixedAlarmSlots = alarms.getMaxAlarms() == 0 && alarms.getAlarmCount() >= DEFAULT_ALARM_SLOTS;
        if (alarms.getAlarmCount() > 0) {
            firstAlarmId = 1;
            for (final var alarm : alarms.getAlarmList()) {
                if (alarm.getId() == 0) {
                    firstAlarmId = 0;
                    break;
                }
            }
        }

        watchAlarms.clear();
        for (final var alarm : alarms.getAlarmList()) {
            final nodomain.freeyourgadget.gadgetbridge.entities.Alarm gbAlarm = new nodomain.freeyourgadget.gadgetbridge.entities.Alarm();
            gbAlarm.setUnused(false); // If the band sent it, it's not unused
            gbAlarm.setPosition(alarm.getId() - firstAlarmId);
            gbAlarm.setEnabled(alarm.getAlarmDetails().getEnabled());
            gbAlarm.setSmartWakeup(alarm.getAlarmDetails().getSmart() == ALARM_SMART);
            gbAlarm.setHour(alarm.getAlarmDetails().getTime().getHour());
            gbAlarm.setMinute(alarm.getAlarmDetails().getTime().getMinute());
            switch (alarm.getAlarmDetails().getRepeatMode()) {
                case REPETITION_ONCE:
                    gbAlarm.setRepetition(Alarm.ALARM_ONCE);
                    break;
                case REPETITION_DAILY:
                    gbAlarm.setRepetition(Alarm.ALARM_DAILY);
                    break;
                case REPETITION_WEEKLY:
                    gbAlarm.setRepetition(alarm.getAlarmDetails().getRepeatFlags());
                    break;
            }

            watchAlarms.put(gbAlarm.getPosition(), gbAlarm);
        }

        if (alarms.getMaxAlarms() > 0) {
            return alarms.getMaxAlarms();
        }
        // A Smart Band 9 Active on which no alarm was ever set sends an empty list, and only this field. Without the slots, the
        // app would not offer any alarm, so there would be no way to set the first one.
        // Without the field too, there is no way to tell whether the watch supports alarms at all.
        return alarms.getAlarmCount() > 0 || alarms.hasUnknown4() ? Math.max(DEFAULT_ALARM_SLOTS, alarms.getAlarmCount()) : 0;
    }

    private boolean alarmsEqual(final Alarm alarm1, final Alarm alarm2) {
        return alarm1.getUnused() == alarm2.getUnused() &&
                alarm1.getEnabled() == alarm2.getEnabled() &&
                alarm1.getSmartWakeup() == alarm2.getSmartWakeup() &&
                alarm1.getHour() == alarm2.getHour() &&
                alarm1.getMinute() == alarm2.getMinute() &&
                alarm1.getRepetition() == alarm2.getRepetition();
    }

    /**
     * The flag for the weekday of a reminder. The same as for alarms: one bit for each day, from 1 for Monday to 64 for
     * Sunday. In UTC, as the date and time that are sent to the watch.
     */
    private static int getWeekdayFlag(final Date date) {
        final Calendar calendar = GregorianCalendar.getInstance(TimeZone.getTimeZone("UTC"));
        calendar.setTime(date);
        return 1 << ((calendar.get(Calendar.DAY_OF_WEEK) + 5) % 7);
    }

    private boolean remindersEqual(final Reminder reminder1, final Reminder reminder2) {
        return Objects.equals(reminder1.getMessage(), reminder2.getMessage()) &&
                // Not the milliseconds, since those in the database can be random: from the time when the reminder was
                // created, or from older versions, which stored the current ones for each reminder from the watch
                reminder1.getDate().getTime() / 1000L == reminder2.getDate().getTime() / 1000L &&
                reminder1.getRepetition() == reminder2.getRepetition();
    }

    private void handleSleepModeConfig(final nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.SleepMode sleepMode) {
        LOG.debug("Got sleep mode config");

        final String start = XiaomiPreferences.prefFromHourMin(sleepMode.getSchedule().getStart());
        final String end = XiaomiPreferences.prefFromHourMin(sleepMode.getSchedule().getEnd());

        final GBDeviceEventUpdatePreferences eventUpdatePreferences = new GBDeviceEventUpdatePreferences()
                .withPreference(XiaomiPreferences.FEAT_SLEEP_MODE_SCHEDULE, true)
                .withPreference("prefs_enable_sleep_time", null)
                .withPreference(DeviceSettingsPreferenceConst.PREF_SLEEP_MODE_SCHEDULE_ENABLED, sleepMode.getEnabled())
                .withPreference(DeviceSettingsPreferenceConst.PREF_SLEEP_MODE_SCHEDULE_START, start)
                .withPreference(DeviceSettingsPreferenceConst.PREF_SLEEP_MODE_SCHEDULE_END, end);

        getSupport().evaluateGBDeviceEvent(eventUpdatePreferences);
    }

    private void setSleepModeConfig() {
        LOG.debug("Set sleep mode config");

        final Prefs prefs = getDevicePrefs();
        final boolean enabled = prefs.getBoolean(DeviceSettingsPreferenceConst.PREF_SLEEP_MODE_SCHEDULE_ENABLED, false);
        final Date start = prefs.getTimePreference(DeviceSettingsPreferenceConst.PREF_SLEEP_MODE_SCHEDULE_START, "22:00");
        final Date end = prefs.getTimePreference(DeviceSettingsPreferenceConst.PREF_SLEEP_MODE_SCHEDULE_END, "06:00");

        final var sleepMode = nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.SleepMode.newBuilder()
                .setEnabled(enabled)
                .setSchedule(nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.SleepModeSchedule.newBuilder()
                        .setUnknown3(0)
                        .setStart(XiaomiPreferences.prefToHourMin(start))
                        .setEnd(XiaomiPreferences.prefToHourMin(end)))
                .build();

        getSupport().sendCommand(
                "set sleep mode",
                XiaomiProto.Command.newBuilder()
                        .setType(COMMAND_TYPE)
                        .setSubtype(CMD_SLEEP_MODE_SET)
                        .setSchedule(Schedule.newBuilder().setSleepMode(sleepMode))
                        .build()
        );
    }
}
