# About this fork

This is Alex's ([isarrider](https://github.com/isarrider)) personal copy of
[Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge). It exists to build and test changes
for the **Xiaomi Smart Band 9 Active** before they go to the official project.

It is not an official Gadgetbridge repository. For the app itself, its documentation and its issue
tracker, go to the [official project](https://codeberg.org/Freeyourgadget/Gadgetbridge).

## What is different from the official version

Each change has its own branch, based on the official `master`.

| Change | Branch | Official project |
|---|---|---|
| [Battery level and time after connecting](#battery-level-and-time-after-connecting) | `xiaomi-ble-v2-tx-window` | Submitted as [#7718](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7718) |
| [Size, speed and remaining time of transfers](#size-speed-and-remaining-time-of-transfers) | `transfer-details`, `general-battery-transfer-details` | Submitted as [#7746](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7746) |
| [Last charge and remaining battery time](#last-charge-and-remaining-battery-time) | `battery-last-charge`, `battery-page-tiles`, `general-battery-transfer-details` | Submitted as [#7745](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7745). Moved to the battery page on 1 January 2027, as the official project asked. |
| Low battery warning stays until the device is charged. Before, it disappeared when the same level was reported again. | `battery-low-warning`, for the official project `battery-low-warning-official` | Submitted as [#7829](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7829). Checked with unit tests, not seen on a device yet |
| [Alarms](#alarms) | `xiaomi-alarm-slots` | [#7809](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7809), open |
| [Time right after connecting](#time-right-after-connecting) | `xiaomi-first-commands` | Planned, as part of #7718 |
| [Heart rate and SpO₂ during sleep](#heart-rate-and-spo-during-sleep) | `xiaomi-sleep-heart-rate-spo2` (for the official project), `xiaomi-sleep-vitals`, `xiaomi-sleep-value-times` | Prepared, but probably not worth it, see below |
| [Breathing rate and heart rate variability during sleep](#breathing-rate-and-heart-rate-variability-during-sleep) | `xiaomi-sleep-breathing-rate`, `xiaomi-sleep-hrv`, together in `sleep-heartbeats` | Works in 12 nights from two bands. Breathing rate submitted as [#7820](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7820), open |
| [Movement during sleep](#movement-during-sleep) | `xiaomi-sleep-movement` | Works: the band sent the data in 12 nights, and the chart was checked with made-up data. |
| [Settings for SpO₂ and alerts](#settings-for-spo-and-alerts) | `xiaomi-settings-without-stress` | Prepared. The app tests it by itself at the next refresh, see [Tests](#tests) |
| [Shorter transfers](#shorter-transfers) | `reuse-finished-files`, `xiaomi-duplicate-files` | Works: many files are read from the phone at each refresh. The second one is part of `xiaomi-faster-transfers-official`. |
| [Faster transfers](#faster-transfers) | `xiaomi-request-files-together`, for the official project `xiaomi-faster-transfers-official` (also has the fast connection and the duplicate files) | Works with two bands. The version for the official project is ready, but not sent. |
| [Fast connection for transfers](#fast-connection-for-transfers) | `xiaomi-fast-connection`, `xiaomi-fast-connection-again` | Works with two bands |
| [Active minutes](#active-minutes) | `xiaomi-active-minutes-official` (for the official project), `xiaomi-activity-intensity`, `xiaomi-unknown-minute-value` | Works. Submitted as [#7799](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7799) |
| [Small fixes](#small-fixes) | `xiaomi-small-fixes`, `xiaomi-manual-heart-rate`, `xiaomi-password-not-in-log` | Partly submitted: heart rates measured by hand as [#7735](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7735), password in the log as [#7739](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7739). Hidden charts prepared in `band-9-active-empty-charts`. |
| [Reminders](#reminders) | `xiaomi-reminders-unchanged`, `xiaomi-weekly-reminders` | Partly submitted: unchanged reminders as [#7743](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7743). The weekday can only be tested on a watch with reminders, and there is none here. |
| [Event log](#event-log) | `xiaomi-event-log`, `xiaomi-event-log-request` | Not decided |
| Sleep on the band | `xiaomi-sleep-result`, `xiaomi-sleep-result-timezone`, removed in `remove-send-sleep` | Removed on 30 December, since the band shows its sleep without the app |
| [Guided test](#tests) | `xiaomi-band-feature-test`, `xiaomi-band-test-choose-band` | Stays in this fork |
| [Automatic checks](#automatic-checks) | `xiaomi-band-checks`, `xiaomi-more-checks` | Stays in this fork |
| [Device report](#device-report) | `xiaomi-device-report`, `device-report-upstream` | Sent to the official project: [#7757](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7757) |
| First commands before all others | `xiaomi-first-commands-first` | Works on two bands: the time is set after 0.6 seconds instead of 2 to 3 |
| No empty minutes of the future | `xiaomi-future-minutes`, `xiaomi-future-minutes-upstream` | Works on two bands. Submitted as [#7764](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7764) |
| Log line for the remaining battery time | `battery-estimate-log` | Stays in this fork |
| Signal strength of each transfer in the log | `xiaomi-signal-strength` | Stays in this fork. Works on two bands. |
| Signal strength in the device details and in a chart | `signal-strength-chart` | Stays in this fork. Works. The chart was checked with made-up data. |
| Recording a workout in the Band test | `band-test-workout` | Not needed anymore, replaced by the [Tests tab](#tests) |
| Alarms in the Band test without questions, brisk walks as an automatic check | `alarm-check-automatic`, `walk-check` | Stay in this fork. Work. |
| [Updates](#updates) | `fork-updater`, `fork-updater-built-in`, `publish-builds` | Stays in this fork. Tested on 30 December: the check at the start and the one from the menu both work. |
| Test of the settings for heart rate and SpO₂ | `settings-test` | Stays in this fork. Not run on a band yet. |
| Tab with all tests of the band | `tests-tab` | Stays in this fork. Works. It replaces the Band test. |
| Alarms if there is none on the band yet | `alarms-empty-list` | Tested on 30 December, works. Belongs to `xiaomi-alarm-slots`, since without it the app offers no alarm at all on such a band. |
| Turning off an alarm | `alarm-off-forms`, `alarm-off-delete`, `alarm-off-default` | Tested on 31 December, works on both bands. The band ignores the usual message, so the app deletes the alarm and creates it again turned off. Belongs to `xiaomi-alarm-slots`. |
| Fixes of the tests: steps, distance, sleep, alarms | `tests-tab-fixes` | Stays in this fork |
| A separate profile for each band | `user-profile-for-each-band`, `user-profile-year`, for the official project `user-profile-year-official` | Works on two bands. Submitted as [#7783](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7783) |
| Curves of jump rope workouts | `xiaomi-jump-rope-v5` (also for the official project) | Works |
| Pulse curve of freestyle workouts | `xiaomi-freestyle-v3-heart-rate` (also for the official project) | Works |
| Year of birth instead of a date in "About you" | `about-you-year` | Stays in this fork, other devices may use the exact birthday. Checked with made-up data. |
| Save the log to a file | `debug-save-log`, `save-log-to-file` | Works. **In the official version** since 31 December 2026: [#7765](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7765) |
| The last transfer is still shown after the app was closed | `xiaomi-remember-last-transfer` | Not offered yet, belongs to #7746 |
| Dates like 2026-12-25 13:24:56 in the device details | `xiaomi-iso-times` | Stays in this fork |
| [Device details as a table](#device-details-as-a-table) | `device-details-table` | **In the official version** since 1 January 2027: [#7740](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7740) |
| [Remember open device details](#remember-open-device-details) | `device-details-remember` | Planned |
| [Device details open by default](#device-details-open-by-default) | `device-details-default` | Stays in this fork |
| [Workflows to build and sync](#workflows) | `master` | Stays in this fork |

**Tests:** on 1 January 2027, all tests in the [Tests tab](#tests) have worked on at least one band. The only
one that is still open was added after that: if the app can change the alerts for heart rate and SpO₂. It runs by itself at the
next refresh. The signal chart, the movement in the sleep chart and the year of birth were checked in pictures with made-up data.

The app is built from `nightly-with-band-fix`. It contains all of the changes above, with
`device-details-default` in place of `device-details-remember`: the two are the same, except for what is
shown before the user has chosen.

### Battery level and time after connecting

After connecting a Smart Band 9 Active, the battery level stayed empty and the time was not set.

- The band accepts only 3 unconfirmed packets at a time and says so when it connects. Gadgetbridge sent
  about 27 commands at once, and the band answered none of them. The app now waits for confirmations.
- On some connects, the band confirms the first commands but never answers them. "Set time" is the very
  first one. These commands are now repeated after 5 seconds.
- Packets that are still waiting when the connection is lost are discarded.

### Size, speed and remaining time of transfers

- While activity data is transferred, the notification shows the number of files, the size, the speed and the remaining
  time. Each device has its own notification with its name. The band doesn't announce the size of its files, so the
  total size and the remaining time are estimates.
- After the transfer, the device details show "Last transfer", with the time at the end. These numbers are measured.
- "Stored on device" is only shown for devices that keep their data after a transfer and send all of it again each time.
  This is known for the Smart Band 9 Active. It also applies if "Keep activity data on device" is on.
- The calculation and the texts are the same for all devices (`TransferStats`, `TransferDetails`). So far, only Xiaomi
  devices use them, because each brand has its own code for the transfer.

### Signal strength

The details of a device show how strong the phone received it during the last transfer, for example "-58 dBm (good)". From
-70 dBm it is good, and below -85 dBm it is weak. These limits are common values for Bluetooth, not measured with a band.

Device settings > "Signal strength" opens a chart with the signal and the speed of the last 300 transfers.

It is only measured during a transfer with the [fast connection](#fast-connection-for-transfers), every half second. It is
not how strong the band transmits, which the band doesn't tell. Small transfers are slower whatever the signal is, so only
compare transfers of a similar size.

### Last charge and remaining battery time

**On the battery page** (tap on the battery level of a device), for all devices and each of their batteries. This is the version
for the official project:

- **Last charged:** when the stored level last went up. If the phone was not connected while charging, this is when it connected again.
- **Remaining time:** for example "about 6 days", from the levels of up to 90 days. It starts at the first drop after the
  charge, since the device may still be on the charger before that. It appears when the level has dropped by more than 5 percent,
  and is hidden while charging.

**In the device details**, only in this fork:

- **Last charged:** the exact time, for all devices that send it: Xiaomi, Amazfit and older Mi Bands. Only seen on the Smart
  Band 9 Active so far. It sends the time with every battery level, but not while it is charging.
- **Remaining battery time:** the same calculation as on the battery page, for devices with a single battery.
- Also only in this fork:
  - The last charge and the last transfer are kept after a restart of the app, in the settings of the device. The
    remaining time comes back with the next battery level.
  - Times look like `2026-12-25 13:24:56`, and don't follow the language of the phone.

### Alarms

The app showed no alarms for the Smart Band 9 Active, because the band doesn't say how many it supports, and because
it counts them from 0 instead of 1. All 10 alarms can now be set from the phone. There are two kinds of bands:

- One always sends 10 alarms, with the unused ones turned off. There, the app turns off a deleted alarm.
- One sends an empty list as long as it has no alarms. There, the app creates and deletes them. Tested on 30 December:
  setting, ringing, changing and deleting work.

**Turning off:** the band confirms the usual message, but leaves the alarm on. So the app deletes the alarm and creates it
again turned off. Tested on 31 December on two bands of the second kind, for one-time and weekly alarms. The first kind is
handled the same way, not tested.

### Time right after connecting

On some connects, the band ignores the first commands, including "set time". It then asks for the user profile.
The app now uses this as a sign to repeat the first commands at once, instead of after 5 seconds. Contains
`xiaomi-ble-v2-tx-window`.

### Heart rate and SpO₂ during sleep

The values in the sleep files were skipped. Now they are read. The averages were only used for the
sleep that was sent to the band, which was removed again.

The band leaves out minutes without a heart rate and doesn't say which ones. So the heart rate of the sleep file is only
used for single minutes in nights without gaps. In all other nights, the chart has a value every 10 minutes, as before.
The SpO₂ is only added where the band sent no value within 15 minutes. Snoring is not shown, because the meaning of its
values is unknown.

**There is little to see of this on the Smart Band 9 Active:** all three nights that were checked had gaps, and their SpO₂
was also in the data of each minute. So a pull request to the official project would not bring much.

### Breathing rate and heart rate variability during sleep

During sleep, the band sends the intervals between single heartbeats. They were stored, but not used.

- **Breathing rate:** the app showed the length of movements as the breathing rate. Now it is calculated from the
  heartbeats. Minutes without a clear rate are left out. The wrong values disappear when a night is read again.
- **Heart rate variability (HRV):** new, in the existing chart of the app. It needs about a week of nights before the
  chart can say what is normal.

The single heartbeats are no longer stored, since nothing else uses them and they need a lot of space
(`sleep-without-single-heartbeats`, stays in this fork).

Both probably need the breathing score. It can be turned on in the [settings](#settings-for-spo-and-alerts), or on the band:
Sleep > Set > Breathing score. They are estimates and not meant for
medical use. How it works is in [PROTOCOL.md](PROTOCOL.md#packets-in-the-sleep-files).

### Movement during sleep

The band records for each second of the night if somebody moved. The app ignored this. Now the sleep chart has:

- **Movement:** a button above the chart, like the ones for heart rate and SpO₂. It shows the seconds with movement in each
  minute.
- **Restless Moments:** how often somebody moved for at least 10 seconds of a minute while asleep. Minutes that follow
  each other count once. In two real nights, there were 27 and 29. The limit of 10 seconds is a choice of this fork.

It also needs the breathing score: a night without it had this data only for the time after waking up. Nights that are
already on the phone can be read again in the developer settings of the device. The format is in
[PROTOCOL.md](PROTOCOL.md#packets-in-the-sleep-files).

### Settings for SpO₂ and alerts

The settings for the breathing score, SpO₂ all day and its alert, and the alerts for a high or low heart rate were missing
with the Smart Band 9 Active. They were only shown if a device also reports settings for stress, which this band doesn't.
Now only the stress settings are hidden.

### Active minutes

The app reads how intense each minute was, from 0 (quiet) to 5 (severe), and shows the minutes with level 3 or more
as "Active minutes" in the device details. The activity chart uses the intensity too, and the active time that the
app calculates can be a little higher than before. The number of active minutes was compared with 20 files in a log of the
official app, and was the same in all of them.

### Small fixes

- Heart rates measured by hand are shown in the charts.
- One calendar event without a title no longer stops the sync of all others.
- At most 50 calendar events are synced. It was 51.
- The PIN of the band is no longer written to the log. With the branch `xiaomi-log-pin-option`, it is also left out of
  the raw messages in the log, which the first version of this fix missed.
- For a forgotten PIN: device settings > Developer settings > "Write the password to the log". It is off by default.
  Turning it on writes the PIN that the app has stored. **Don't share the log after that.**
- Charts for body energy, vitality score and training load are hidden for the Smart Band 9 Active, which doesn't send
  this data.

### Reminders

These two fixes are for other Xiaomi watches. The Smart Band 9 Active has no reminders: it never answers when the app
asks for them. So they are only checked by unit tests, not on a device.

- When one reminder was changed, all others were sent to the watch again.
- Weekly reminders were sent for the wrong day, except for Monday and Tuesday. This assumes that the watch reads the
  weekdays of reminders like the ones of alarms, with one bit for each day.

### Event log

The band sends a list of what happened on it. It is saved as a CSV file in the folder `eventLogs` of the device, and
the device details show the number of events and the date of the latest one. After each transfer, the app
asks for the events since the last time, with the same request as the official app. The band then no longer has them, so
the app doesn't ask if "Do not archive activity data" is on.

**The CSV files say when the band was used. Don't share them publicly.**

### Updates

The app offers new builds of this fork. If there is one, a green dot is on the menu button and on "Check for updates" in the
side menu. Tapping it shows what is new, and "Download" opens the APK in the browser. "Skip this build" hides the dot until the
next one. It checks at most every 6 hours when the app is opened, and right away from the menu.

**Internet access:** the official app has none, but this build needs it for the check, so it has the permission. To keep the data
safe, the build only trusts `api.github.com`, the server with the list of builds. Other web requests of the app fail, and unencrypted
ones are blocked. The other features that can use the internet still need the add-on app of the official project, as before. Nothing
about you or your devices is sent, but GitHub sees the IP address of the phone, as with every website. This lock works for the
normal web functions of Android. It is a safety net, not a wall: code that opens its own connections could get around it.

"Build APK" publishes each build of `nightly-with-band-fix` as a pre-release with the tag `build-<version code>`, which
**everybody can download**. The version code is the number of commits. What is new are the titles of the merged pull requests.

### Tests

The tab "Tests" lists everything that is worth testing on a real Smart Band 9 Active, one list for each band. It replaces the
"Band test" of the debug menu. It is only there if such a band was added, and can be hidden in the settings, next to the main
screens.

| Group | Tests | What to do |
|---|---|---|
| Just do it, the app notices | Record a new sport, refresh from another room, measure the heart rate on the band | Do it at any time, then refresh |
| Needs your answer | Alarms, steps and active minutes | Tap Start and answer. The question also comes as a notification. |
| Runs by itself | Answer after connecting, alarms (set, change, delete), settings (alerts for heart rate and SpO₂), transfer speed, signal, lost connections, missing minutes, steps, sleep values, event log, brisk walks, workouts, battery use | Nothing, checked at each refresh |

- **Worked, not needed anymore:** the first two groups have to work once, with any of the bands. What runs by itself has to
  work on 3 days, and separately for each band. The app still watches it, and shows it as a problem if it fails later.
- **Refresh from another room:** needs one transfer with -75 dBm or less. Next to the phone, it was -22 to -63 dBm.
- **Test again:** tap on a test to see what it does, and to start from the beginning.
- **Share log:** at the top of the tab. The log has the state of each test, in the lines that start with `Test`. They have no
  health values, names or addresses, but the rest of the log does, so **never publish it**.

The tests of the alarms only use free alarms, so the own ones stay as they are. The one that runs by itself sets an alarm for the
next day after a refresh, and deletes it about 15 seconds later. A message shows when it starts and when it is finished, so
leave Bluetooth on until then. Two bands are tested one after the other. It is repeated after an update of the app or the band. If the
connection ends in between, the alarm is deleted after the next connection.

After that, the app also tests the settings. It sets the alert for a high heart rate to 150 and the one for low SpO₂ to 80 %, the
same way as the settings page does (140 and 85 % if these were set already). It reads both back, checks that nothing else has
changed, and sends the old settings. They are stored before, so if the connection ends in between, they come back after the next
connection, unless they were changed by hand since then. This is done only once for each band and version of its software. After
a problem, a new version of the app tries it again.

### Device details as a table

The details of a device are below its name instead of above it, with readable names on the left and the
values on the right. Tapping a value copies it. Applies to all devices.

### Remember open device details

"Toggle details" in the menu of a device is remembered for each device, also after a restart. The details
are closed until the user opens them.

### Device details open by default

The same, but the details are open until the user closes them. They contain the serial number and the
Bluetooth address, so **cover these before sharing a screenshot**. This is why this variant is not meant
for the official version.

## Workflows

They are started by hand in the [Actions](https://github.com/isarrider/Gadgetbridge/actions) tab, with the
dropdown on `master`.

| Workflow | What it does |
|---|---|
| [Sync upstream](https://github.com/isarrider/Gadgetbridge/actions/workflows/sync-upstream.yml) | Merges the official `master` from Codeberg into `master`. It never force-pushes, and changes nothing if there is a conflict. Other branches are not updated. |
| [Build APK](https://github.com/isarrider/Gadgetbridge/actions/workflows/build-apk.yml) | Builds the branch that is entered in the text field. For the app with all changes, enter `nightly-with-band-fix`. The APK is under "Artifacts" on the page of the run. It is a plain APK, not a zip. |
| [Codeberg PR](https://github.com/isarrider/Gadgetbridge/actions/workflows/codeberg-pr.yml) | Copies a finished branch to the fork on Codeberg, and opens a pull request for the official project. See below. |

"Build APK" does not run the unit tests.

### Codeberg PR

- The branch must be based on the official version, without the workflows and notes of this fork.
- The title and the text are in `.github/codeberg/<branch>.md` on `master`. The first line is the title. A line that
  starts with `[tested]` is only used if "I have tested this on my band" is ticked.
- "Check only" shows the text and the changes, and sends nothing to Codeberg.
- It never replaces a branch on Codeberg, and doesn't open a second pull request for the same branch.
- It needs the secret `CODEBERG_TOKEN`: an access token of Codeberg with the permission "repository: Read and write".

## The app

- **Variant:** the "No Pebble provider" nightly, app ID `nodomain.freeyourgadget.gadgetbridge.nightly_nopebble`.
  It installs next to the regular Gadgetbridge. Connect the band in only one of the two apps at a time.
- **Signature:** signed with this fork's own key, not with the key of the Gadgetbridge team. New builds
  install over older ones and keep the data. To change to the official nightly of the same variant, this
  app has to be uninstalled first. Export the data before that: menu > Data management > Export zip.
- **Updates:** the app does not update itself.

## Findings about the Smart Band 9 Active

From logs of one band with firmware 2.4.152, in December 2026. They may not hold for other firmware.

| Finding | Based on |
|---|---|
| Sends at most 3 unconfirmed packets, with a timeout of 16 seconds | Announced by the band |
| Ignored the first three commands in 5 of 21 connects: 2 after an app start, 2 after being out of range, 1 after a regular disconnect | Logs of 21 connects |
| Keeps the files with data of each minute after they are confirmed, and sends them again each time. Summaries of the day are gone then. | All 43 came again after 39 minutes. Two finished summaries didn't. |
| Writes a file of about 2.9 kB for every 4 hours | Log of a full transfer |
| Has room for 43 files with data of each minute (125 kB), which is about 7 days. Most likely a ring buffer. | The same number in all lists of three bands, see [PROTOCOL.md](PROTOCOL.md#what-happens-after-a-confirmation). The band does not report its capacity. |
| Sends the time when the last charge ended | Charging at 3 to 4 percent at 14:20, the time sent later was 15:25 |
| Doesn't send body energy, although the app has a chart for it | Not in the list of values at the start of its files with data for every minute |
| Sends the lowest, highest and average heart rate of the day | The app stores them, but shows its own values instead, which it calculates from the heart rate of every minute |
| Transmits with at most 12 dBm, which is about 16 mW | [Manual](https://manuals.plus/xiaomi/9-active-smart-band-manual). Probably 10 mW or less. It does not support LE Power Control, so the phone cannot make it use less when it is close, see [Transmission power](BAND-9-ACTIVE.md#transmission-power). |
| Uses the faster mode of Bluetooth LE with 2 Mbit/s | 7 connects in logs of the official app, 1 in a Bluetooth log |
| Transfers with 84 to 182 kbit/s | Two transfers of about 130 kB, in 12 and 6 seconds |

### Several bands at once

A refresh asks all connected devices, and their transfers run at the same time. Read in the code, not tested with
several bands.

- Each device has its own connection, its own thread, its own folder and its own entries in the database. Only one can
  write to the database at a time, the others wait.
- One transfer used about 17% of the time on air (calculated from a Bluetooth log), so there is room for others.
- Each Xiaomi device has its own notification for the progress, with its name. Before, they shared one.
- The dashboard adds up the steps of all devices. Whoever wears two at once should choose one of them in the settings
  of the dashboard, "Devices to include".

More findings and a list of known bugs are in [BAND-9-ACTIVE.md](BAND-9-ACTIVE.md). The commands, the files and a list of
everything that is still unknown are in [PROTOCOL.md](PROTOCOL.md).

### Shorter transfers

The Smart Band 9 Active keeps its files and sends them again each time. This is about 125 kB
each time, and takes some seconds ([how much data](BAND-9-ACTIVE.md#how-much-data-the-band-creates)).

Files that don't change any more are read from the phone instead. They are then handled exactly like received ones. So
nothing is missing in the database, also after an older backup was restored. A file has to meet all of these conditions:

- It has the data of each minute, or sleep. Everything else is small and is always transferred.
- It was received at least twice, with at least a day in between, and was the same each time. This matters, because the
  file of the current 4 hours already has its full size before they are over.
- It is between 1 and 30 days old. A band that was empty can start with a wrong date, and could use the same one again.
- The last transfer of it was less than a week ago. So each file still comes from the band once a week.
- The file on the phone has the right ID, size and checksum.

If anything is different, the file is transferred as before. It can be turned off in the developer settings of the
device: "Shorter transfers".

### Faster transfers

The app asked for one file, waited for it, and then asked for the next one. In the logs, this took 125 to 262 ms for each file.
Now it asks for all files at once, as Mi Fitness does. In the first test with two bands, all 182 files
arrived, with up to 41 at once, and none had to be repeated. The speed was 133 to 201 kbit/s, after 113 and 182 kbit/s before. That is
less than hoped, because the connection itself was slow most of the time, see [below](#fast-connection-for-transfers).

- It is only used for the Smart Band 9 Active, where Mi Fitness was seen doing it.
- If a file is damaged or does not arrive, the app asks for it again on its own, in the old way.
- Workouts are still fetched one by one, since their summary has to come first.
- It can be turned off in the developer settings of the device: "Faster transfers".

### Fast connection for transfers

A Bluetooth connection can be fast or save power. The band mostly used the slow one during a transfer, which halves the
speed ([measured](BAND-9-ACTIVE.md#how-often-phone-and-band-talk)). Now the app asks for the fast one before a transfer, and
goes back to the normal one after it. If a transfer never ends, it goes back after 2 minutes.

It belongs to the setting "Faster transfers". The band goes along with it: in three transfers of
two bands on 27 December, the interval stayed at 15 ms until the end.

| Same data | Before | With the fast connection |
|---|---|---|
| 183 kB, with a night | 11.0 seconds (133 kbit/s) | 5.8 seconds (252 kbit/s) |
| 125 kB | 5.5 seconds (181 kbit/s) | 3.8 and 4.6 seconds (262 and 218 kbit/s) |

About 10 seconds after the transfer, the band was back at a slow connection (60 ms, can skip 4).

### Automatic checks

The app answers some of the [open questions](PROTOCOL.md#what-is-still-unknown) by itself. The results are remembered and
written to the log after each transfer, so a single log is enough. All of these lines contain "Band check".

| Check | What it finds out | What is needed |
|---|---|---|
| `files` | Which files the band offers again after they were confirmed, and if the oldest one goes for a new one | Two transfers |
| `speed` | How long each transfer took, and if files had to be repeated | Nothing |
| `connection` | How long the connection stays fast after a transfer. This uses a callback that Android doesn't document. It works with Android 17 on the phone that was used here. | Bluetooth stays on for 10 minutes |
| `alarms` | If `17/7` means that the alarms changed, and what changed | Change an alarm on the band while it is connected |
| `sleep` | For how many minutes of a night there are a breathing rate, HRV and movement | The breathing score is on |
| `workouts` | Format of the files, and if the app could read them | Record a workout |
| `battery` | How many percent an hour the band needs, for each combination of breathing score, SpO₂ all day and heart rate interval. It starts again after each charge. | Nothing, but a day or more is better |
| `lost connections` | How long the band was connected, how often this ended, and why | Nothing |
| `data` | If minutes are missing, and if the steps fit the total of the band | Nothing |
| `intensity` | Steps and pulse for each level of the intensity, to find out what 4 and 5 mean. The pulse is only the difference to level 0. | Some sport |
| `walks` | If brisk walks count as active minutes. A walk is brisk with at least 100 steps in each of at least 5 minutes in a row. | A brisk walk, at any time |
| `first commands` | How often the band ignores the first commands, and when it answers | Nothing |

The lines contain numbers, times and alarms, but no health values, names or addresses. The rest of the log does, so
**never publish it**.

### Device report

Debug menu, "Device report". It shows what a Xiaomi device supports and what the app does not understand yet, and can be shared or
copied. It works for all Xiaomi devices in the app, not only for the Smart Band 9 Active, but was only made with this one.

A log has health data, addresses and names, so nobody should publish it. The report is built the other way round: nothing
is removed from it, because nothing personal gets in. A test checks this.

| In the report | Not in the report |
|---|---|
| App, Android version, type, model and firmware of the device | Names, Bluetooth address, serial number, keys |
| Which commands were sent and answered, and the numbers of the fields in the answers | The content of the fields, and how often a command was used |
| Kinds of files, their rounded size, and if the app could read them. This includes the kinds of workouts. | Dates, and the exact size, which would show how long a night was |
| The last 5 transfers, with rounded size and time | When they were |
| Where in the code an error happened | The message of the error, since it can contain data |

It starts again when the device gets another firmware. The tab [Tests](#tests) is something else, but the report gets
more complete with it, since the test uses more functions.

## Branches

| Branch | Purpose |
|---|---|
| `master` | Official `master`, plus the workflows and this file |
| `nightly-with-band-fix` | Everything combined. The app is built from it. |
| `nightly-test-all` | Not needed anymore. It was used to build the first app with the changes from "Alarms" to "Sleep on the band". |
| The branches in the table at the top | One change each |
| `band-self-test` | Test only: a menu entry that tests connecting, battery, time and lost connections on a real band. It sets a wrong time on purpose. |
| `check-xiaomi-tests`, `check-transfer-tests` | Test only: run the Xiaomi unit tests on GitHub |
| `github-actions-build`, `sync-upstream-workflow`, `build-apk-version-code`, `build-apk-nopebble` | Already merged into `master` |
| All others | Copied from the official repository when this fork was imported. Not updated. |

## AI disclosure

The changes in this fork, including this file, were written with Claude (Anthropic). Alex tested the
battery and time fix and the transfer display on a real band. For contributions to the official project, its
[rules for AI-assisted contributions](CONTRIBUTING.md#ai-assisted-contributions) apply.

## License

Same as Gadgetbridge: see [LICENSE](LICENSE) and [LICENSE.artwork](LICENSE.artwork).
