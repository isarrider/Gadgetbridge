# Protocol of the Xiaomi Smart Band 9 Active

How phone and band talk to each other, and [what is still unknown](#what-is-still-unknown). Model M2435B1, internal
name N69, firmware 2.4.152, protocol "BLE V2". As of 27 December 2026. Much of it is the same for other Xiaomi devices,
but that is not checked here. Bugs and measurements are in [BAND-9-ACTIVE.md](BAND-9-ACTIVE.md).

**How sure is it?**

- **Seen:** in logs of Gadgetbridge with real bands
- **Mi Fitness:** seen in a log of the official app with this band
- **Code:** read in the code of Gadgetbridge
- **Others:** from the notes of [freeband](https://github.com/pacceka-buddha/freeband), a project for the Band 10 Pro.
  Not checked here.

## Connection

| Step | What happens |
|---|---|
| 1 | Phone and band agree on the size of the packets, how many of them may be unconfirmed (3 for this band) and the timeout (16 seconds) |
| 2 | Login with `1/26` and `1/27`. Both sides prove that they know the key of the band, and get the keys for the encryption. |
| 3 | The app asks for its first values, for example battery and settings. The band sometimes ignores the first 3 commands, and then sends `8/7`. |

### Packets

| Bytes | Content |
|---|---|
| 0 to 1 | `A5 A5` |
| 2 | Kind of packet: 0 error, 1 confirmation, 2 settings of the connection, 3 data |
| 3 | Number of the packet, 0 to 255 |
| 4 to 5 | Length of the content, low byte first |
| 6 to 7 | CRC16 of the content, low byte first |
| 8 to the end | Content |

The content of a data packet starts with the channel and with 1 (plain) or 2 (encrypted):

| Channel | Content | Encrypted |
|---|---|---|
| 1 | Commands, as Protobuf messages | Yes, except for the login |
| 2 | Files to the band, for example watch faces, and the event log from the band | No |
| 5 | Files with activity data from the band | Yes |

## Commands

A command has a type (field 1), a subtype (field 2) and mostly a field with its content. `8/5` means type 8, subtype 5.
The messages are described in `xiaomi.proto`.

| Command | Direction | Meaning | State | Source |
|---|---|---|---|---|
| `1/17`, `1/18`, `1/19`, `1/25` | Both | Only seen after the band was reset, when Mi Fitness set it up again | ❓ Not examined | Mi Fitness |
| `1/26`, `1/27` | Both | Login | ✅ | Seen |
| `2/1`, `2/2` | Both | Battery, device information | ✅ | Seen |
| `2/3` | To band | Set the time | ✅ | Seen |
| `2/6` | To band | Language | ✅ | Seen |
| `2/9`, `2/21` | Both | Read and set the PIN | ✅ | Seen, Code |
| `2/14`, `2/15` | Both | Various settings | ✅ | Seen, Code |
| `2/17`, `2/18` | Both | Find the phone, find the band | ✅ | Code |
| `2/29`, `2/30` | Both | Order of the screens | ✅ | Code |
| `2/39`, `2/51`, `2/53`, `2/78` | To band | Workout types, widgets, parts of widgets, device status | ⛔ Never answered | Seen |
| `2/43`, `2/44`, `2/45` | Both | Silent mode of the phone | ✅ | Seen, Code |
| `2/67` | To band | Asks for a faster connection, every 5 seconds while the list of watch faces is open or one is installed | 🟡 Not in Gadgetbridge | Mi Fitness, Others |
| `2/80` | To band | Asks for the [event log](#event-log). Type 2 are statistics, others are unknown. | 🟡 In `xiaomi-event-log-request` | Mi Fitness |
| `4/0`, `4/1`, `4/2`, `4/4` | Both | Watch faces: list, choose, delete, install | ✅ | Seen, Code |
| `4/5` | From band | After installing a watch face, probably the result | 🟡 Likely | Mi Fitness |
| `7/…` | Both | Notifications and calls | ✅ | Code |
| `8/0` | Both | User: height, weight, goals and so on | ✅ | Seen |
| `8/1`, `8/2` | Both | List of the files of today, and of all days before | ✅ | Seen |
| `8/3` | To band | Asks for files. Mi Fitness asks for all of them at once, up to 45, and Gadgetbridge did it for one after the other until `xiaomi-request-files-together`. | ✅ | Mi Fitness, Seen |
| `8/4` | To band | Contains one file ID. Mi Fitness sent it in place of `8/3` in all 3 cases in which the list had only one file that had been confirmed before. The band sent it again. | ❓ Likely | Mi Fitness |
| `8/5` | To band | [Confirms](#what-happens-after-a-confirmation) a file | ✅ | Seen |
| `8/7` | From band | Asks for the user profile. Came in all 5 connects in which the first commands were ignored, and in none of the 16 others. On 26 and 27 December, it came in all 12 connects. | ✅ | Seen, Others |
| `8/8` to `8/13` | Both | Settings for SpO₂, heart rate and the reminder to stand up | ✅ | Seen, Code |
| `8/14`, `8/35` | To band | Settings for stress and vitality score | ⛔ Never answered | Seen |
| `8/21`, `8/22`, `8/42`, `8/43` | Both | Goals and their notifications | ✅ | Seen, Code |
| `8/26`, `8/30`, `8/48`, `8/49` | Both | Workout on the band: state, start, position from the phone, values | ✅ Not tested here | Code |
| `8/41` | To band | Writes the sleep result to the band, so that it can show it. Mi Fitness does this after each sync, for all nights that were just received. The time zone is without the daylight saving time. | ⚪ Removed again. The Smart Band 9 Active shows its sleep without it. | Mi Fitness |
| `8/45`, `8/46`, `8/47` | Both | Live values | ✅ | Code |
| `8/51` | To band | Writes the totals of today to the band. For each kind (1 steps, 2 calories, 3 probably active minutes, 4 probably standing): the sum, the length of an interval in minutes (30, or 60 for standing) and the value of each interval. Mi Fitness does this after each transfer. | 🟡 Not in Gadgetbridge | Mi Fitness, Others |
| `8/52` | To band | Writes the best results of workouts to the band | 🟡 Not in Gadgetbridge | Mi Fitness, Others |
| `10/…` | Both | Weather. With `10/3`, the band asks for it. | ✅ | Seen, Code |
| `12/1` | To band | Calendar | ✅ | Code |
| `17/0` to `17/4` | Both | Alarms, numbered 0 to 9: `0` list, `1` create, `2` edit, `4` delete. `3` with the content of an edit was confirmed with an empty status, and the alarm was gone afterwards. A band on which no alarm was ever set sends an empty list with only field 4 = 1 (seen in 15 logs). Another one always sent all 10, with the unused ones turned off. **Tested on 30 December** on a band with an empty list: create, ring, edit (time and days) and delete work. The band turns off a one-time alarm by itself after it rang. It answers `2` with the number of the alarm, also when it ignores the change: **an edit that only turns off the alarm (field 5 = 0) is confirmed, but the alarm stays on.** The same with field 4 (days) = 0 and for a weekly alarm. Without field 5, the band does not answer at all. **A new alarm that is turned off (create with field 5 = 0) is taken**, so deleting and creating it again turns it off. Tested on 31 December on two bands. | ✅ | Seen, Code |
| `17/7` | From band | Always empty. Comes right after the app set the time and the user info, or asked for the SpO₂ settings. **The alarms were the same before and after** in all 4 cases where the app compared them. So it probably only says that the band looked at its schedule again. | 🟡 Likely | Seen, Mi Fitness |
| `17/8`, `17/9` | Both | Sleep mode | ✅ | Seen, Code |
| `17/10`, `17/14` | To band | World clocks, reminders | ⛔ Never answered | Seen |
| `18/0`, `18/1`, `18/2` | Both | Music: the band asks, the phone answers, a button was pressed | ✅ | Seen, Code |
| `20/…` | Both | Apps. This band has none. | ⛔ | Code |
| `21/…` | Both | Contacts | ✅ Not tested here | Code |
| `22/0` | Both | Start of an upload to the band on channel 2 | ✅ | Seen, Code |

✅ known, 🟡 known or likely, but not in the official Gadgetbridge or not tested, ⛔ not supported by this band, ❓ unknown

## Features according to Xiaomi

Mi Fitness has a list of features for each model. The one for this band (`n69gl`), compared with Gadgetbridge:

| State | Features |
|---|---|
| In Gadgetbridge | `watchface`, `notification`, `weather`, `media`, `pressure` (stress), `sao2`, `heart_rate`, `calendar`, `clock`, `launcher`, `take_photo`, `stand_reminder`, `bedtime_clock`, `sms_reply`, `wrist_lock`, `blood_oxygen_monitor` |
| Missing in Gadgetbridge | `curse` (cycle tracking), `miui_clock_alert` (alarms of the phone), `sleep_goal`, `best_spport_data` (`8/52`), `vitality_data` (`8/51`) |
| Not clear | `tile`, `wrist`, `assist_sleep`, `standing`, `vo2max`, `notification_action`, `quiet_mode`, `manual_heartrate` |
| Not possible or not needed | `unlock_phone` (Xiaomi phones), `market`, `guide` |

## Files

### File ID

The lists with `8/1` and `8/2` have **only** these 7 bytes for each file. There is no size and no checksum. So the app
can't know if a file changed without transferring it.

| Bytes | Content |
|---|---|
| 0 to 3 | Start in seconds since 1970, low byte first |
| 4 | Time zone in 15 minutes |
| 5 | Version of the format |
| 6 | Bit 7: 0 activity, 1 workout. Bits 6 to 2: kind. Bits 1 to 0: 0 details, 1 summary, 2 GPS track. |

| Kind of file | Kind | Details | Version | Size |
|---|---|---|---|---|
| [Data of each minute](#data-of-each-minute) | 0 | 0 | 3 | 2.9 kB for 4 hours |
| [Summary of the day](#summary-of-the-day) | 0 | 1 | 4 | 61 bytes |
| [Sleep](#sleep-files) | 8 | 0 | 4 | 2 to 49 kB |
| Values measured by hand, for example the heart rate | 6 | 0 | 1 | 13 bytes, and 6 for each value. 18 files with 1 to 93 values until 1 January. It is gone after it was confirmed. |
| Other workouts | All with bit 7 | 0 to 2 | ❓ | Not recorded yet, for example cycling |
| Workout: [jump rope](#jump-rope) | 14, with bit 7 | 0 and 1 | 5 and 3 | 314 and 120 bytes for 91 seconds |
| Workout: [freestyle](#freestyle) | 8, with bit 7 | 0 and 1 | 3 and 5 | 87 and 79 bytes for 64 seconds. Frisbee (sport 807), bowling (sport 612) and sit-ups (sport 318) use the same files. If there is a connection when a workout ends, the band sends its files right away |
| Workout: running (sport 1) and walking (sport 2), outdoors | 22, with bit 7 | 0 and 1 | 5 and 5 | About 5 bytes for each second, and 195 bytes for the values. Gadgetbridge reads both. Checked with one of each on 1 January: time, distance, pace, speed, steps, step length and cadence fit each other. Not compared with the display of the band |

Each file starts with its ID and one more byte. This is 0 in the data of each minute, `E0` in all sleep files, and different in each
summary of the day (`10`, `D0`, `E0` and so on, always with a 0 at the end). Its meaning is unknown. After this come 1 to 3 bytes that say which values are valid. The last 4 bytes are the
CRC32 of everything before. On channel 5, each packet starts with the number of packets and its own number (2 bytes each).

### What happens after a confirmation

| File | After `8/5` | Source |
|---|---|---|
| Data of each minute | **The band keeps it** and lists it again. All 43 came again after 39 minutes with Gadgetbridge, and the only finished one from the past after 10 seconds with Mi Fitness. | Seen, Mi Fitness |
| Summary of the day | It is gone. A new one of today is made for each transfer. | Seen, Mi Fitness |
| Sleep | A finished night is gone (12 cases). A night that the band marks as not finished comes again, and is finished in a later transfer. | Seen |

**It is most likely a ring buffer:** in all lists of three different bands from December, there were exactly 43 files with data of
each minute, which are 125 kB or 7 days and 4 hours. A band that Mi Fitness read in May had 43, too. So the oldest one
probably has to go for each new one. That one goes and one comes in the same moment was not seen yet. Only times
in which the band is on count: in December, one band still had files from October.

The setting "keep activity data on device" only decides if Gadgetbridge sends `8/5`. For the data of each minute, it
makes no difference with this band.

### Data of each minute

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
  On 30 December, steps and active minutes in the app were the same as on the band.
- **Brisk walks count:** in the logs from December, there was one walk with at least 100 steps in each of 5 minutes. It had
  115 steps a minute, and 4 of its 5 minutes were active. The first one was not.
- **Calories:** the calories in Mi Fitness are the sum of byte 2.
- **How much movement:** it rises from 0 to 3. Of the minutes with 0, 1% had steps, with 1 5%, with 2 22%, and with 3 80%
  (27,287 minutes of two bands in December). During sleep, about 98% were 0.
- **Kind of sport:** the lowest 5 bits of the sport code of the workout that runs, as in `XiaomiWorkoutType`. Running (1) gives 1,
  walking (2) 2, frisbee (807) 7, bowling (612) 4, sit-ups (318) 30. Different sports can have the same value. This is true for all 12
  minutes that the [event log](#event-log) covers. Without a workout, it is 0.
- **"Total calories":** other projects call bits 15 to 10 of bytes 7 to 8 so. But they are only a counter that goes on by
  the active calories of each minute. This was true for 10,319 minutes. The other one was at the end of the data.

With `xiaomi-activity-intensity`, the log has a line for each file that starts with `Daily details from`. It counts
the minutes for each kind of activity and intensity.

**The file of the current 4 hours has all of its 240 minutes from the start.** The ones to come are empty (`0040` and zeros). They must
not be stored, see B19 in [BAND-9-ACTIVE.md](BAND-9-ACTIVE.md#bugs).

### Summary of the day

After the ID and one more byte, 3 bytes say which of the values are valid, upper bit first. In 13 summaries of this band, only
these were ever marked as valid:

| Position | Content | Used by Gadgetbridge |
|---|---|---|
| 0, 1 | Steps, active calories | The app uses the data of each minute |
| 2, 15 | Unknown, always 0 | No |
| 3 | Resting heart rate, in 4 of 13 | Yes |
| 4 to 8 | Highest and lowest heart rate with their times, average | Stored. The charts show values that the app calculates from the data of each minute. |
| 12 | One bit for each hour with standing, always 0 so far | Stored |

The steps are exactly the sum of the minutes. This was checked with 6 summaries of two bands. The summary from
midnight is probably the empty start of the new day, and not the total of the day before.

Stress, SpO₂, training load and recovery time are part of the format, but this band never fills them in.

### Jump rope

Four workouts were recorded on 27 and 28 December. The summary (version 3) could be read before. The details (version 5) start with
`C0 C0 00`, then for each part of the workout:

- 13 bytes: number of records (4), start (4), `FF`, jumps since the start of the workout (4)
- for each active second 3 bytes: pulse (0 until it is known), jumps per minute (2)

A new part starts after a pause. The number of records, the jumps, the pulse and the best jump rate all fit the summary.

### Freestyle

Two workouts were recorded on 28 December. The summary (version 5) could be read before. The details (version 3) start with
`C0 00`, then 9 bytes (number of records, start, `7F`) and 1 byte per active second with the pulse. The number of records and
the lowest, average and highest pulse fit the summary.

### Sleep files

Three nights (version 4) were compared with Mi Fitness:

- The average heart rate and SpO₂ of the values in the file are the ones that Mi Fitness shows.
- The heart rate has one value per minute, but minutes without one are left out, see B14.
- The SpO₂ has one value every 10 minutes. The same values are in the files with the data of each minute, with their
  exact time. In the sleep file, their times are off by up to 11 minutes.
- None of the three had values for snoring. Mi Fitness has a breathing quality for each night. It is not a plain value in
  the file, so Mi Fitness probably calculates it from the intervals between the heartbeats.

#### Packets in the sleep files

After these values, a sleep file has packets that start with `FB FA FC FF`. In two of the three nights, they are more
than 90% of the file. The third night had no packets of type `01`, and Mi Fitness had no breathing quality for it.

| Type | Content | Used by Gadgetbridge | How sure |
|---|---|---|---|
| `00` | **Movement in each second.** 150 bytes for 10 minutes, 2 bits for each second, upper bits first: 2 still, 1 a bit, 0 a lot. There is one about every 606 seconds. Its time is the **end**, not the start. | In `xiaomi-sleep-movement` | Sure: whenever there is no packet `0A`, all 600 values are 2 |
| `01` | **Intervals between the heartbeats**, one byte for each beat, in units of 10 ms. A packet covers 10 minutes and has the time of its start. | In `xiaomi-sleep-breathing-rate` and `xiaomi-sleep-hrv` | Sure: the sum of the intervals of a packet is 592 to 601 seconds |
| `0A` | **Movements** in 10 minutes, 4 bytes for each: start second (byte 0, and as upper bits the upper half of byte 3), length in seconds (byte 1), probably strength (byte 2) | Was taken for the breathing rate, see B16 | Sure for the start: it rises in all 368 cases and is never over 597 |
| `0B` | More about the same movements, 8 bytes for each: start second (byte 0, upper 2 bits of byte 5), then probably the position of the arm | No | Sure for the start: all 327 are also in `0A`. The rest is a guess. |
| `10`, `11` | Summary and sleep stages | Yes | Code |
| `02`, `03` | Fell asleep, woke up. No content. `03` has a flag of 1, 6 or 9 with an unknown meaning. | No | Code |
| `0E` | **Woke up**, if its flag is 3. In 12 nights, 19 of 24 are within 90 seconds of the start of a time awake or the end of the night. By chance, it would be 1 in 200. One with flag 1 usually follows after 4 to 26 minutes, its meaning is unknown. | No | Likely |
| `0C`, `0D`, `12` | At the start of each part of a night. The flags were always 1, 1 and 0, so these are probably settings. | No | Guess |
| `09` | Unknown, with flag 1 or 0. The two bytes for the length are probably flags, since no content follows. | No | Seen, Code |
| `65` | Always `01 02 07 04`, once for each part of a night, also in 12 nights of two bands. Probably a version number, 1.2.7.4. | No | Guess |

The packets `00`, `0A` and `0B` go on for up to 40 minutes after waking up.

**Time of the packets `00`:** compared with the movement in the [data of each minute](#data-of-each-minute), the end of the
packet fits (correlation 0.82 in a night with 32 such minutes) and the start doesn't (0.23). With it, the values also
fit the sleep stages: movement in 18% and 34% of the time awake, 3% in light and 1% in deep sleep. In both nights there
were 27 and 29 separate moments with at least 10 seconds of movement in a minute.

**Time of the packets `01`:** the band leaves out the times awake. Only if the time is the start of a packet, all times
awake in both nights are inside of these gaps. Wrong intervals, which movement causes, also fit best within a
minute of this (correlation 0.12 and 0.25, elsewhere usually below 0.06).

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

## What is still unknown

These are questions about the band, not tests. Nothing in the app depends on them. On 1 January 2027, the ones that could be answered
from the existing logs were answered: 376 files of two bands. What is left needs something new, or is not worth it (🔴).

The app checks some of these [by itself](FORK.md#automatic-checks) and writes the results to the log.

| # | Question | How to find out | Useful? |
|---|---|---|---|
| U1 | ✅ **Mostly answered:** workout files. Jump rope, freestyle, running and walking are known, and can be read. Still open: other sports, such as cycling. | Record another sport (checked by the app: `workouts`). Nice to have. | 🟢 |
| U2 | ✅ **Answered:** the band goes back to the slow connection 6 to 8 seconds after a transfer ([more](BAND-9-ACTIVE.md#how-often-phone-and-band-talk)). | – | – |
| U3 | ✅ **Answered:** a finished night is gone after it was confirmed (12 cases). Nights were listed again 3 times, most likely since they were not finished: 2 nights came in two versions. | – | – |
| U4 | ✅ **Mostly answered:** alarms can be set, changed, turned off and deleted. Still open: does the band report it when an alarm changes? `17/7` probably doesn't mean this. | Change an alarm on the band while it is connected, then the log (checked by the app: `alarms`) | 🟢 |
| U5 | ✅ **Answered:** Gadgetbridge can ask for all files at once. The band also stays on the fast connection if the app asks for it ([measured](FORK.md#fast-connection-for-transfers)). | – | – |
| U6 | ✅ **Mostly answered:** levels 4 and 5 of the intensity never came in 27,287 minutes, not even while running. | A much harder workout. Nice to have. | 🔴 |
| U7 | ✅ **Answered:** "how much movement" of a minute is a scale, see [data of each minute](#data-of-each-minute). | – | – |
| U8 | Codes of the event log, except for the ones above. An alarm that rings seems to have no event of its own (one case). | Do one thing at a time on the band and write down the time | 🟡 |
| U9 | Is `8/4` really a request for a single file, and what is different from `8/3`? | More logs of Mi Fitness | 🟡 |
| U10 | Field 5 in `8/1`: Mi Fitness sends 2, Gadgetbridge 0 | Send 2 and compare the lists | 🟡 |
| U11 | `8/51`: are the kinds 3 and 4 active minutes and standing? | Compare with the band after a sync with Mi Fitness | 🟡 |
| U12 | Sleep packets `0A` and `0B`: strength of a movement, position of the arm | Lie still in known positions | 🔴 |
| U13 | Sleep packet `09`, flag 1 of `0E`, and the flags of `03`. The others are mostly clear now, see [packets in the sleep files](#packets-in-the-sleep-files). | Compare more nights | 🔴 |
| U14 | Values for snoring. No night had any. | A night with snoring | 🔴 |
| U15 | How Mi Fitness calculates the breathing quality | Compare many nights. It would stay a guess. | 🔴 |
| U16 | Data of each minute: energy status, and the extra byte. Always 0 in 27,287 more minutes, so this band most likely never uses them. | – | 🔴 |
| U17 | Set up after a reset: `1/17`, `1/18`, `1/19`, `1/25` | Logs of Mi Fitness exist. Not needed, since Gadgetbridge uses the key of Mi Fitness. | 🔴 |
| U18 | Features in Xiaomi's list that are "not clear", see [above](#features-according-to-xiaomi) | Look for them on the band | 🔴 |
| U19 | Which calories the band shows | Compare the calories of a day in the app with the number on the band | 🟡 |
| U20 | Other types of `2/80` than 2 | Logs of Mi Fitness | 🔴 |
| U21 | Bluetooth service `0000aa01-…` | – | 🔴 |
| U22 | The byte after the ID of summaries of the day. In 80 of them, its upper half had all 16 values about equally often. It is not a simple checksum and does not follow from the time, so it is probably left over from memory. | – | 🔴 |
| U23 | Why does the band ignore the first commands on some connects? On 23 December it was 4 of 23, and on 26 and 27 December 12 of 12, with two different bands. | Not needed anymore: `xiaomi-first-commands-first` sends them before all others, so that repeating them takes about 0.4 seconds and not 2 (checked by the app: `first commands`) | 🔴 |
| U24 | What do the bits of the ability value (field 2 of the answer `1/27` at the login) mean? This band sends `0x4613C` and no second or third value. The Mi Band 10 Pro has all of these bits and 18 more, and sends three values, according to [#7752](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7752). | Compare the values of many models. The device report could contain them. | 🟡 |

🟢 helps the app, 🟡 nice to know, 🔴 little use
