# Notes about the Xiaomi Smart Band 9 Active

What is known about the band (model M2435B1, internal name N69, firmware 2.4.152), which bugs in
Gadgetbridge affect it, and how the open questions can be answered. As of 1 January 2027.

**How sure is it?**

- **Seen:** in logs of one real band
- **Code:** read in the code of Gadgetbridge
- **Others:** from the notes of [freeband](https://github.com/pacceka-buddha/freeband), a project for the
  Band 10 Pro. They come from that band and from the official Mi Fitness app, and are not checked here.
- **Mi Fitness:** seen in a log of the official app with this band

Commands, files and everything that is still unknown are in [PROTOCOL.md](PROTOCOL.md).

## Bugs

Most of them are fixed in branches of this fork, see the last column. Which of them
were tested on a real band is in [FORK.md](FORK.md#what-is-different-from-the-official-version).

### Affect this band

| # | Bug | Effect | Source | Fix |
|---|---|---|---|---|
| B1 | The band doesn't send how many alarms it supports. `XiaomiScheduleService.handleAlarms` then stores 0. | The app shows no alarms, so they can't be set from the phone | Seen, Code | `xiaomi-alarm-slots` |
| B2 | The band numbers its alarms 0 to 9. The code expects 1 to 10. | With only B1 fixed, every change would go to the wrong alarm | Seen, Code | `xiaomi-alarm-slots` |
| B3 | The band sends `8/7` when it ignored the first commands after the login. Gadgetbridge ignores this message. | The time is only set after 5 seconds, by the repeat in `xiaomi-ble-v2-tx-window` | Seen | `xiaomi-first-commands`, `xiaomi-first-commands-first` |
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
| B19 | The empty minutes that are still to come are stored, since they are in the file of the current 4 hours | The charts show up to 4 hours of the future, without any movement. The next transfer replaces them. | Checks of the app, 27 December | Fixed in `xiaomi-future-minutes`, works on two bands |
| B20 | Gadgetbridge has one user profile and sends it to all devices: height, weight, date of birth, gender and the maximum heart rate estimated from the age | If several people use bands with the same phone, everything the band calculates from the profile is based on the wrong person, probably calories and heart rate zones | Log of 27 December: the same data for two bands | Fixed in `user-profile-for-each-band` and `user-profile-year`. Works: two bands got two different profiles and confirmed them. |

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

The band keeps the data of each minute, also after it was confirmed: always the last 43 files, which are 125 kB or about
7 days ([more](PROTOCOL.md#what-happens-after-a-confirmation)). Finished sleep files are gone after they
were confirmed, so old nights don't add up. A transfer in the morning is about 180 kB, and 125 kB later on the same day. In the
logs of 27 December, this took 5.5 to 11 seconds with two bands at the same time.
This fork [reads finished files from the phone](FORK.md#shorter-transfers) instead.

### Would it help to compress the files on the phone?

Measured with 64 files of the logs. A file needs at least 4 kB on the phone, whatever its size.

| Files | Size | On the phone | Compressed one by one | On the phone then |
|---|---|---|---|---|
| Data of each minute, 48 files | 139 kB | 197 kB | 23 kB | 197 kB, no difference |
| Summary of the day, 13 files | 1 kB | 53 kB | 1 kB | 53 kB, no difference |
| Sleep, 3 files | 93 kB | 98 kB | 37 kB | About 45 kB |

So only the sleep files would get smaller. All files in one archive for each month would save about two thirds, or 15 MB a year.
But the app reads the single files, for [shorter transfers](FORK.md#shorter-transfers), for workouts and to read
everything again. It is not worth it.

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

**After the transfer,** the band goes back to a slow connection by itself: 56.25 ms, of which it can skip 4. In three cases,
this was 6 to 8 seconds after the last data. In the fourth one, the connection was slow already.

**During the transfer,** the band asks for the fast connection too, but late or not at all. This costs much more time than
everything else (four transfers with two bands at the same time, 27 December):

| Interval | Speed | How long |
|---|---|---|
| 56.25 ms | 103 to 130 kbit/s | The first 3 to 4 seconds of three transfers, and all 11 seconds of one |
| 18.75 ms | 182 to 320 kbit/s | The rest |

So `xiaomi-fast-connection` [asks for the fast one](FORK.md#fast-connection-for-transfers) before a transfer. This works, and
the transfers need up to half the time.

**Sometimes the band still slows down** right after that. In 2 of 8 transfers with the fast connection, it went to 60 ms after
0.4 to 0.5 seconds, and back to 15 ms only 4.6 to 4.7 seconds later. Such a transfer of 125 kB took 6.0 to 6.4 seconds, the
others 3.2 to 4.9. `xiaomi-fast-connection-again` asks for the
fast connection once more then.

**Asking again works:** on 28 December, the app did this in 4 transfers. The connection was fast again 0.7 to 1.4 seconds after
it became slow, instead of 4.6 to 4.7.

**Why it slows down:** a Bluetooth recording of 28 December shows that the band itself asks for 40 to 60 ms, 9.0 seconds after it
asked for a fast connection, if nothing was transferred until then (seen with both bands). If a transfer starts just before,
it gets the slow connection. The band already uses the fastest radio mode (2M) and the longest packets, so there is nothing
more to gain there.

## Not worth a closer look

- The Bluetooth services `cc353442-…`, `00003802-…` and `e49a25f8-…` are also found in other brands' watches or
  speakers, so they are not specific to this band. `0000aa01-…` is unknown.
- Byte 7 of the daily summary should be 0, but has random-looking values. It is probably unused memory. The
  warning "Expected 0 padding" in the log is harmless.

## How to find out more

The open questions, each with a way to answer it, are in [PROTOCOL.md](PROTOCOL.md#what-is-still-unknown).

### Logs of Mi Fitness

Mi Fitness writes its own logs, which are better than a Bluetooth recording. `Transfer.device.log` has every packet,
and `XiaomiFit.device.log` has the key to decrypt them. **Never publish these logs.** They contain the key and the
address of the band, its serial number, and the number of the Xiaomi account.

## Not reviewed

The parsers for workouts, the older protocol versions, watch faces, apps, widgets and firmware updates.
