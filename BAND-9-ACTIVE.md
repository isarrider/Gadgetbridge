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
| B4 | `SleepDetailsParser` reads heart rate, SpO₂ and snoring during sleep, and throws them away | These values are missing in the app. The band's own sleep files were not seen yet. | Code | `xiaomi-sleep-vitals`, except for snoring |
| B5 | Heart rates measured by hand are stored, but no screen reads them | They are never shown | Code | `xiaomi-small-fixes` |
| B6 | An event without a title makes `XiaomiCalendarService.syncCalendar` fail (`setTitle(null)`) | No calendar event reaches the band, if calendar sync is on | Code | `xiaomi-small-fixes` |
| B8 | The charts for body energy, vitality score and training load are always offered | They stay empty, the band doesn't send this data | Seen, Code | `xiaomi-small-fixes` |
| B9 | The PIN of the band is written to the log in plain text (`setPassword`) | It is in every log that is shared | Code | `xiaomi-small-fixes` |
| B10 | A file with a wrong checksum counts as received in the transfer display | The number of missing files can be too low. From `xiaomi-transfer-progress`. | Code | Open |

B7 was a mistake: the live view was said to stop after a lost connection. The app asks for live data again every
second while the view is open, so it goes on by itself.

### Affect other Xiaomi devices

| # | Bug | Effect | Source | Fix |
|---|---|---|---|---|
| B11 | Weekly reminders send the number of the weekday (3 for Wednesday) where alarms use one bit for each day (4) | Wednesday would become Monday and Tuesday. Only Monday and Tuesday are right. | Code, not tested on a device | Open |
| B12 | `XiaomiPreferences.toDate` keeps the milliseconds of the current time | Unchanged reminders are sent again each time | Code, reproduced | Open |
| B13 | The calendar sync sends 51 events instead of 50 | Probably none | Code, reproduced | `xiaomi-small-fixes` |

## Commands

| Command | Direction | Meaning | Source |
|---|---|---|---|
| `8/7` | Band to phone | Asks for the user profile. Came in all 5 connects in which the first commands were ignored, and in none of the 16 others. | Seen, Others |
| `18/0`, `10/3` | Band to phone | Ask for the music and the weather. Came in the same 5 connects. | Seen |
| `2/80` | Phone to band | Asks for the event log, see below. In `xiaomi-event-log-request`. | Mi Fitness |
| `8/51` | Phone to band | Writes the steps and calories of today to the band, for each half hour. Mi Fitness does this after each transfer. | Mi Fitness, Others |
| `8/52` | Phone to band | Writes the best results of workouts to the band | Mi Fitness, Others |
| `2/67` | Phone to band | Asks for a faster connection, every 5 seconds while the list of watch faces is open or one is installed | Mi Fitness, Others |
| `17/7` | Band to phone | Unknown. Follows one of these: set time, set user info, get SpO₂ settings. | Seen |
| `8/14`, `2/78`, `17/14`, `17/10`, `2/39`, `2/51`, `2/53`, `8/35` | Phone to band | Never answered: stress settings, device status, reminders, world clocks, workout types, widgets, widget parts, vitality score | Seen |
| `8/41` | Phone to band | Writes the sleep result to the band, so that it can show it. Mi Fitness does this after each sync. In `xiaomi-sleep-result`, off by default. | Others |

Xiaomi's own list of features for this band has no vitality score, training load, body energy, all-day stress, world
clocks or widgets. The Smart Band 9 Pro has some of them. So it is right that the band never answers to these.

## Data for each minute

One file covers 4 hours and always has its full size, even before the 4 hours are over. A minute has 12 bytes:

| Bytes | Content | Used by Gadgetbridge | Source |
|---|---|---|---|
| 0 to 1 | Bit 14: extra byte follows. Bits 13 to 0: steps | Yes | Code |
| 2 | Bits 7 to 6: kind of activity. Bits 5 to 0: active calories | Calories only | Others, Code |
| 3 | Bits 7 to 5: **intensity**, 0 quiet, 1 light, 2 low, 3 medium, 4 high, 5 severe. Bits 4 to 0: kind of sport | In `xiaomi-activity-intensity`: intensity | Others |
| 4 to 5 | Distance in metres | Yes | Code |
| 6 | Heart rate | Yes | Code |
| 7 to 8 | Bits 15 to 10: **total calories**. Bits 9 to 8: energy status. Bits 7 to 0: its value | In `xiaomi-activity-intensity`: total calories, only in the log | Others |
| 9 | SpO₂ | Yes | Code |
| 10 | Stress | Yes | Code |
| 11 | Extra byte, always 0 so far | No | Seen |

Bytes 3 and 7 to 8 were called "unknown value 2" and "unknown value 1" before. Bytes 7 to 8 had the values
`0x6000`, `0x6800` and `0x0000`, which would be 24, 26 and 0 total calories. That is too much for a minute, so
the unit must be smaller than 1 kcal. Mi Fitness counts a minute as active if its intensity is 3 to 5.

With `xiaomi-activity-intensity`, the log has a line for each file that starts with `Daily details from`. It counts
the minutes for each kind of activity, intensity and total calories, and helps with E1 to E4.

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
| E1 | Log of a transfer after a day and a night with the band on, with rough times for sleep, walks and taking it off | Intensity, total calories, kind of activity, version of the sleep file |
| E2 | Walk slowly for 5 minutes, briskly for 5 minutes, then sit still for 5 minutes. Transfer after 4 hours. | Levels of the intensity |
| E3 | Change the weight in the app by 20 kg, wait a few minutes, change it back | If bytes 7 to 8 are the total calories, the value at rest changes |
| E4 | Compare the sum of a day with the numbers on the band | Unit of the total calories |
| E5 | Do one thing at a time on the band and write down the time | Unknown events of the event log |
| E6 | Done: Mi Fitness asks for new events with `2/80` | How to get new events |
| E7 | Set an alarm on the band, then read the list again | What the fields of an alarm mean |

### Logs of Mi Fitness

Mi Fitness writes its own logs, which are better than a Bluetooth recording. `Transfer.device.log` has every packet,
and `XiaomiFit.device.log` has the key to decrypt them. **Never publish these logs.** They contain the key and the
address of the band, its serial number, and the number of the Xiaomi account.

## Not reviewed

The parsers for workouts, the older protocol versions, watch faces, apps, widgets and firmware updates.
