# Notes about the Xiaomi Smart Band 9 Active

What is known about the band (model M2435B1, internal name N69, firmware 2.4.152), which bugs in
Gadgetbridge affect it, and how the open questions can be answered. As of 25 December 2026.

**How sure is it?**

- **Seen:** in logs of one real band
- **Code:** read in the code of Gadgetbridge
- **Others:** from the notes of [freeband](https://github.com/pacceka-buddha/freeband), a project for the
  Band 10 Pro. They come from that band and from the official Mi Fitness app, and are not checked here.
- **Mi Fitness:** seen in a log of the official app with this band

## Bugs

Most of them are fixed in branches of this fork, see the last column. None of these fixes was tested on a real
band yet.

### Affect this band

| # | Bug | Effect | Source | Fix |
|---|---|---|---|---|
| B1 | The band doesn't send how many alarms it supports. `XiaomiScheduleService.handleAlarms` then stores 0. | The app shows no alarms, so they can't be set from the phone | Seen, Code | `xiaomi-alarm-slots` |
| B2 | The band numbers its alarms 0 to 9. The code expects 1 to 10. | With only B1 fixed, every change would go to the wrong alarm | Seen, Code | `xiaomi-alarm-slots` |
| B3 | The band sends `8/7` when it ignored the first commands after the login. Gadgetbridge ignores this message. | The time is only set after 5 seconds, by the repeat in `xiaomi-ble-v2-tx-window` | Seen | `xiaomi-first-commands` |
| B4 | `SleepDetailsParser` reads heart rate, SpO₂ and snoring during sleep, and throws them away | These values are missing in the app. Seen in 3 sleep files (version 4) of the band. | Code | `xiaomi-sleep-vitals`, except for snoring |
| B5 | Heart rates measured by hand are stored, but no screen reads them | They are never shown | Code | `xiaomi-small-fixes` |
| B6 | An event without a title makes `XiaomiCalendarService.syncCalendar` fail (`setTitle(null)`) | No calendar event reaches the band, if calendar sync is on | Code | `xiaomi-small-fixes` |
| B8 | The charts for body energy, vitality score and training load are always offered | They stay empty, the band doesn't send this data | Seen, Code | `xiaomi-small-fixes` |
| B9 | The PIN of the band is written to the log in plain text (`setPassword`) | It is in every log that is shared | Code | `xiaomi-small-fixes` |
| B14 | The heart rate during sleep was put on the wrong minutes. The sleep file has only the time of the first value, and the band leaves out minutes without a heart rate. In 3 nights, 38, 81 and 99 minutes were missing. | From `xiaomi-sleep-vitals`: values up to 1.5 hours too early at the end of the night. The averages were right. | Mi Fitness | `xiaomi-sleep-value-times` |
| B15 | The sleep result was sent with the daylight saving time | From `xiaomi-sleep-result`: probably one hour off in summer | Mi Fitness | `xiaomi-sleep-result-timezone` |
| B10 | A file with a wrong checksum counts as received in the transfer display | The number of missing files can be too low. From `xiaomi-transfer-progress`. | Code | Fixed in `transfer-details` and `transfer-damaged-files` |
| B16 | `SleepDetailsParser` takes the length of each movement (second byte of the packets `0A`) for the breathing rate | The breathing rate during sleep is wrong, and far too low. Probably also on other Xiaomi devices, since the comments in the code describe the same format for version 5. | Mi Fitness | `xiaomi-sleep-breathing-rate` |
| B17 | `XiaomiCoordinator` only shows the settings page with SpO₂ and alerts if the band answers the request for the stress settings (`FEAT_STRESS`). This band doesn't. | Missing in the app, although the band has them: breathing score, SpO₂ all day and its alert, alerts for a high or low heart rate | Seen, Code | `xiaomi-settings-without-stress` |
| B18 | `XiaomiActivityFileId` has no `equals`, so the check for files that are already in the queue never finds one | A file that the device offers twice is transferred twice. Not seen in the logs so far. | Code, reproduced in a test | `xiaomi-duplicate-files` |

B7 was a mistake: the live view was said to stop after a lost connection. The app asks for live data again every
second while the view is open, so it goes on by itself.

### Affect other Xiaomi devices

| # | Bug | Effect | Source | Fix |
|---|---|---|---|---|
| B11 | Weekly reminders send the number of the weekday (3 for Wednesday) where alarms use one bit for each day (4) | If the watch reads bits, Wednesday would become Monday and Tuesday. Only Monday and Tuesday are right. Doesn't affect this band, it has no reminders. | Code, not tested on a device | Fixed in `xiaomi-weekly-reminders` |
| B12 | `XiaomiPreferences.toDate` keeps the milliseconds of the current time | When one reminder is changed, all others are sent again too. Doesn't affect this band, it has no reminders. | Code, reproduced in a test | Fixed in `xiaomi-reminders-unchanged` |
| B13 | The calendar sync sends 51 events instead of 50 | Probably none | Code, reproduced | `xiaomi-small-fixes` |

## Commands

| Command | Direction | Meaning | Source |
|---|---|---|---|
| `8/7` | Band to phone | Asks for the user profile. Came in all 5 connects in which the first commands were ignored, and in none of the 16 others. | Seen, Others |
| `18/0`, `10/3` | Band to phone | Ask for the music and the weather. Came in the same 5 connects. | Seen |
| `2/80` | Phone to band | Asks for the event log, see below. In `xiaomi-event-log-request`. | Mi Fitness |
| `8/51` | Phone to band | Writes the totals of today to the band. For each kind (1 steps, 2 calories, 3 probably active minutes, 4 probably standing): the sum, the length of an interval in minutes (30, or 60 for standing) and the value of each interval. Mi Fitness does this after each transfer. | Mi Fitness, Others |
| `8/52` | Phone to band | Writes the best results of workouts to the band | Mi Fitness, Others |
| `2/67` | Phone to band | Asks for a faster connection, every 5 seconds while the list of watch faces is open or one is installed | Mi Fitness, Others |
| `17/7` | Band to phone | Always empty. Follows one of these: set time, set user info, get SpO₂ settings. Maybe it says that the alarms changed, E10 answers this. | Seen, Mi Fitness |
| `8/14`, `2/78`, `17/14`, `17/10`, `2/39`, `2/51`, `2/53`, `8/35` | Phone to band | Never answered: stress settings, device status, reminders, world clocks, workout types, widgets, widget parts, vitality score | Seen |
| `8/41` | Phone to band | Writes the sleep result to the band, so that it can show it. Mi Fitness does this after each sync, for all nights that were just received. The time zone is without the daylight saving time. In `xiaomi-sleep-result`, off by default. | Mi Fitness |

Xiaomi's own list of features for this band has no vitality score, training load, body energy, all-day stress, world
clocks or widgets. The Smart Band 9 Pro has some of them. So it is right that the band never answers to these.

### Features according to Xiaomi

Mi Fitness has a list of features for each model. The one for this band (`n69gl`), compared with Gadgetbridge:

| State | Features |
|---|---|
| In Gadgetbridge | `watchface`, `notification`, `weather`, `media`, `pressure` (stress), `sao2`, `heart_rate`, `calendar`, `clock`, `launcher`, `take_photo`, `stand_reminder`, `bedtime_clock`, `sms_reply`, `wrist_lock`, `blood_oxygen_monitor` |
| Missing in Gadgetbridge | `curse` (cycle tracking), `miui_clock_alert` (alarms of the phone), `sleep_goal`, `best_spport_data` (`8/52`), `vitality_data` (`8/51`) |
| Not clear | `tile`, `wrist`, `assist_sleep`, `standing`, `vo2max`, `notification_action`, `quiet_mode`, `manual_heartrate` |
| Not possible or not needed | `unlock_phone` (Xiaomi phones), `market`, `guide` |

## How much data the band creates

Measured in the files of the logs:

| Data | Size | How often |
|---|---|---|
| Each minute: steps, heart rate, calories and so on | 2.9 kB for each 4 hours, 17.4 kB for a full day. Always the same, also if the band is not worn. | 6 files a day |
| Sleep with the intervals between the heartbeats | About 5 kB for each hour of sleep, 42 and 49 kB in two nights | 1 file a night |
| Sleep without them | About 2 kB in one night | 1 file a night |
| Summary of the day | 61 bytes | About 1 a day |

So it is **about 60 kB for a day and a night, or about 20 kB without the heartbeats**. The original files need about 22 MB
per year and band on the phone, or 7 MB.

The band had data from 8 to 9 days in all logs. These are days with data, and not the last ones: in December, there were
still files from the beginning of October. Since it sends all of them each time, a transfer after 9 nights with heartbeats
would be about 600 kB. At 110 to 190 kbit/s, this takes 25 to 45 seconds. This is calculated, not measured.
This fork [reads finished files from the phone](FORK.md#shorter-transfers) instead.

## Data for each minute

One file covers 4 hours and always has its full size, even before the 4 hours are over. A minute has 12 bytes:

| Bytes | Content | Used by Gadgetbridge | Source |
|---|---|---|---|
| 0 to 1 | Bit 14: extra byte follows. Bits 13 to 0: steps | Yes | Code |
| 2 | Bits 7 to 6: **how much movement**, 0 still, 1 and 2 some, 3 walking. Bits 5 to 0: active calories | Calories only | Mi Fitness, Code |
| 3 | Bits 7 to 5: **intensity**, 0 quiet, 1 light, 2 low, 3 medium, 4 high, 5 severe. Bits 4 to 0: kind of sport | In `xiaomi-activity-intensity`: intensity | Mi Fitness |
| 4 to 5 | Distance in metres | Yes | Code |
| 6 | Heart rate | Yes | Code |
| 7 to 8 | Bits 15 to 10: **counter of the active calories**, starts again at 64. Bits 9 to 8: energy status, bits 7 to 0: its value, both always 0 so far | No, nothing new in it | Mi Fitness |
| 9 | SpO₂ | Yes | Code |
| 10 | Stress | Yes | Code |
| 11 | Extra byte, always 0 so far | No | Seen |

Bytes 3 and 7 to 8 were called "unknown value 2" and "unknown value 1" before. The rest was compared with a log of Mi
Fitness from May 2026, with 10,320 minutes of this band:

- **Active minutes:** Mi Fitness counts a minute as active if its intensity is 3 or more. All 20 files with active
  minutes have the same number of them in Mi Fitness. Only the levels 0 to 3 occurred.
- **Calories:** the calories in Mi Fitness are the sum of byte 2.
- **How much movement:** of the minutes with 3, 93% had steps, 78 on average. During sleep, about 98% were 0.
- **Kind of sport:** always 0 so far, since there was no workout.
- **"Total calories":** other projects call bits 15 to 10 of bytes 7 to 8 so. But they are only a counter that goes on by
  the active calories of each minute. This was true for 10,319 minutes. The other one was at the end of the data.

With `xiaomi-activity-intensity`, the log has a line for each file that starts with `Daily details from`. It counts
the minutes for each kind of activity and intensity.

## Sleep files

Three nights (version 4) were compared with Mi Fitness:

- The average heart rate and SpO₂ of the values in the file are the ones that Mi Fitness shows.
- The heart rate has one value per minute, but minutes without one are left out, see B14.
- The SpO₂ has one value every 10 minutes. The same values are in the files with the data of each minute, with their
  exact time. In the sleep file, their times are off by up to 11 minutes.
- None of the three had values for snoring. Mi Fitness has a breathing quality for each night. It is not a plain value in
  the file, so Mi Fitness probably calculates it from the intervals between the heartbeats.

### Packets in the sleep files

After these values, a sleep file has packets that start with `FB FA FC FF`. In two of the three nights, they are more
than 90% of the file. The third night had no packets of type `01`, and Mi Fitness had no breathing quality for it.

| Type | Content | Used by Gadgetbridge | How sure |
|---|---|---|---|
| `00` | **Movement in each second.** 150 bytes for 10 minutes, 2 bits for each second, upper bits first: 2 still, 1 a bit, 0 a lot. | No | Sure: whenever there is no packet `0A`, all 600 values are 2 |
| `01` | **Intervals between the heartbeats**, one byte for each beat, in units of 10 ms. A packet covers 10 minutes and has the time of its start. | In `xiaomi-sleep-breathing-rate` and `xiaomi-sleep-hrv` | Sure: the sum of the intervals of a packet is 592 to 601 seconds |
| `0A` | **Movements** in 10 minutes, 4 bytes for each: start second (byte 0, and as upper bits the upper half of byte 3), length in seconds (byte 1), probably strength (byte 2) | Was taken for the breathing rate, see B16 | Sure for the start: it rises in all 368 cases and is never over 597 |
| `0B` | More about the same movements, 8 bytes for each: start second (byte 0, upper 2 bits of byte 5), then probably the position of the arm | No | Sure for the start: all 327 are also in `0A`. The rest is a guess. |
| `10`, `11` | Summary and sleep stages | Yes | Code |

The packets `00`, `0A` and `0B` go on for up to 40 minutes after waking up.

**Time of the packets `01`:** the band leaves out the times awake. Only if the time is the start of a packet, all times
awake in both nights are inside of these gaps.

**Resolution:** all intervals are multiples of 40 ms, so the sensor probably takes 25 values per second. Rounding the
time of each heartbeat adds 40² / 2 = 800 ms² to the mean square of the differences, which is 28 ms in the RMSSD. In
simulated heartbeats, the result is right within about 2 ms after subtracting this, from an RMSSD of 10 ms on. No window
of the real nights was below 28 ms before, which fits.

**Breathing rate:** the heart beats a bit faster while breathing in, so the intervals go up and down with each breath.
A window of 64 seconds is only used if one frequency has at least 40% of these changes, and if a minute nearby has about
the same rate. In simulations, the error is less than one breath per minute. In the real nights, this gives a rate for a
third to a half of the minutes. With the same heartbeats in random order, there were only 0 and 2 values.

**Setting:** the breathing score was on (field 9 of `8/10`). It is likely, but not checked, that the band sends the
intervals only then. Xiaomi says that it
[needs noticeably more battery](https://www.mi.com/uk/support/faq/details/KA-517407/).

**Space:** the official app stores every heartbeat in `HeartPulseSample`, about 30,000 in a night, but nothing in the app
reads them. This is estimated to need 160 to 375 MB per year and band. This fork no longer does it. The original files are
kept, so the heartbeats can be read again.

## Transmission power

| Question | Answer | Source |
|---|---|---|
| How much at most? | 12 dBm, about 16 mW | [Manual](https://manuals.plus/xiaomi/9-active-smart-band-manual) |
| How much really? | Not known exactly, probably 10 dBm (10 mW) or less. A device with more than 10 dBm belongs to LE Power Class 1, and the band doesn't list this feature. It doesn't announce its power either. | Snoop |
| Is it adapted to the distance? | Not with the Bluetooth feature for this. The band doesn't support LE Power Control, although the phone (Pixel 8 Pro) does. So the phone can't ask it to use less or more. The chip could still change its power by itself, but nothing points to this. | Snoop |
| How fast is the radio? | 2 Mbit/s (LE 2M), with an MTU of 247 and up to 251 bytes in a packet. This needs about half the time on air of 1 Mbit/s. | Mi Fitness, Snoop |
| How much energy does a transfer need? | Very little. 189 kB were 0.8 seconds on air. With 16 mW, this is about 0.013 J. The full battery has about 4000 J. The chip itself needs more than it transmits, but this doesn't change the result. | Calculated |

"Snoop" is a Bluetooth HCI snoop log of one connect with Gadgetbridge, from December 2026.

Mi Fitness has three signal levels for this band, -43, -52 and -63 dBm, probably to unlock a Xiaomi phone when the band
is close. Fixed levels like these fit better to a fixed power, but this is no proof.

### What the band supports

From its answer to "LE Read Remote Features". The chip is from Actions (Zhuhai) Technology and has Bluetooth 5.3.

| Feature | Band | Meaning |
|---|---|---|
| LE 2M | Yes | Used |
| Longer packets | Yes | Used |
| LE Coded (long range) | Yes | Not used by Gadgetbridge |
| Extended and periodic advertising | Yes | Not needed |
| LE Audio streams | Yes | A feature of the chip. The band has no use for it. |
| LE Power Class 1 (more than 10 dBm) | No | See above |
| LE Power Control | No | See above |

### How often phone and band talk

| When | Interval | Requested by |
|---|---|---|
| Start of the connection | 18.75 ms | Phone |
| About 2 seconds later | 48.75 ms. Without data, the band can skip 5 of them, so it listens about every 0.3 seconds. | Phone |
| Before the transfer | 18.75 ms, without skipping | Band, it asked for 7.5 to 18.75 ms |

The band itself asks for the fast connection, so it needs no request from the app. It was still fast 5 seconds after the
last data. Then the log ended, because Bluetooth was turned off. If the band never goes back to the slow connection, this
would cost more battery than all transfers. E9 answers this.

## Event log

With each full transfer, the band also sends a CSV file on the data channel, for example
`N69_eventdata_20261223111005_2.4.152R.csv`. Gadgetbridge ignores it, except with `xiaomi-event-log`.
Xiaomi says that its bands
[record charging, usage, power consumption and restarts](https://i02.appmifile.com/471_operatorx_operatorx_xm/10/09/2025/f4cab889cf16c714dc27f8102d34dc66.pdf)
and that Mi Fitness uploads this. With Gadgetbridge, it is not uploaded.

Without a request, the band sends the same old events with each transfer. Mi Fitness asks for new ones: after each
transfer, it sends `2/80` with type 2 (statistics), which is `08 02 10 50 22 05 92 03 02 08 02`. About 6 seconds later,
the band sends the events since the last request. A second request right after it brings a file without any events, so
the events are gone from the band then. There is no confirmation. This is from a log of Mi Fitness 3.24.0i with this
band and the same firmware (2.4.152).

`xiaomi-event-log-request` does the same. The first version, `xiaomi-event-log`, sent `2/81` instead, which was a wrong
guess. Two files within a second can have the same name, and one of them can be empty.

The format of the file:

| Part | Content |
|---|---|
| Start of each packet, 6 bytes | `00`, flags, number of packets and number of this packet (2 bytes each, low byte first) |
| Only in the first packet | Length of the name, the name, 5 unknown bytes (`40 FF FF FF FF`) |
| Then | The lines, filled up with zeros |
| Last 4 bytes | CRC32 of everything except for the 6 bytes at the start of each packet |

Each line is `group,event,time,values`:

| Event | Meaning | How sure |
|---|---|---|
| `2,35` | The band was in use: start and seconds. Almost all other events that need a tap are inside one of these. | Quite sure |
| `3,1` and `3,2` | Workout started and ended, with its length. The codes are the ones from `XiaomiWorkoutType`. | Sure |
| `3,18` | A watch face was shown: seconds and its number | Likely |
| `3,5` | A measurement by hand | Guess |
| All others | Unknown | |

## Not worth a closer look

- The Bluetooth services `cc353442-…`, `00003802-…` and `e49a25f8-…` are also found in other brands' watches or
  speakers, so they are not specific to this band. `0000aa01-…` is unknown.
- Byte 7 of the daily summary should be 0, but has random-looking values. It is probably unused memory. The
  warning "Expected 0 padding" in the log is harmless.

## How to find out more

| # | Experiment | Answers |
|---|---|---|
| E1 | Log of a transfer after a day and a night with the band on, with rough times for sleep, walks and taking it off | The difference between 1 and 2 in "how much movement" |
| E2 | Walk slowly for 5 minutes, briskly for 5 minutes, then sit still for 5 minutes. Transfer after 4 hours. | Levels 4 and 5 of the intensity |
| E3 | Not needed anymore | The "total calories" are a counter |
| E4 | Done for Mi Fitness. Still open: compare the calories of a day with the number on the band | Which calories the band shows |
| E5 | Do one thing at a time on the band and write down the time | Unknown events of the event log |
| E6 | Done: Mi Fitness asks for new events with `2/80` | How to get new events |
| E7 | Set an alarm on the band, then read the list again | What the fields of an alarm mean |
| E8 | Done, see [What the band supports](#what-the-band-supports) | LE Power Control is not supported |
| E10 | Change an alarm on the band while it is connected, then look for `17/7` in the log | If the app could show changed alarms right away |
| E9 | Snoop log of a connect, with Bluetooth left on for 10 minutes after the transfer | If the band goes back to the slow connection |

### Logs of Mi Fitness

Mi Fitness writes its own logs, which are better than a Bluetooth recording. `Transfer.device.log` has every packet,
and `XiaomiFit.device.log` has the key to decrypt them. **Never publish these logs.** They contain the key and the
address of the band, its serial number, and the number of the Xiaomi account.

## Not reviewed

The parsers for workouts, the older protocol versions, watch faces, apps, widgets and firmware updates.
