# <img src="/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="50"/> Gadgetbridge, isarrider's fork

[![Newest build](https://img.shields.io/github/v/release/isarrider/Gadgetbridge?include_prereleases&label=newest%20build&color=brightgreen)](https://github.com/isarrider/Gadgetbridge/releases)
[![Build APK](https://github.com/isarrider/Gadgetbridge/actions/workflows/build-apk.yml/badge.svg)](https://github.com/isarrider/Gadgetbridge/actions/workflows/build-apk.yml)
[![License](https://img.shields.io/badge/license-AGPL--3.0-blue)](https://github.com/isarrider/Gadgetbridge/blob/master/LICENSE)
[![Official project](https://img.shields.io/badge/official%20project-Codeberg-2185D0)](https://codeberg.org/Freeyourgadget/Gadgetbridge)

This is my personal copy of [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge), an Android app for smart watches and fitness bands that works without the app
and the account of the manufacturer. I use it to build and test changes for the **Xiaomi Smart Band 9 Active**, and offer the
useful ones to the official project. It is not an official Gadgetbridge repository.

**All changes together: about 10,200 lines of code and 6,400 lines of tests.**

**[Download](https://github.com/isarrider/Gadgetbridge/releases)** · **[How the changes work](https://github.com/isarrider/Gadgetbridge/blob/master/FORK.md)** · **[Notes about the band](https://github.com/isarrider/Gadgetbridge/blob/master/BAND-9-ACTIVE.md)** · **[Protocol of the band](https://github.com/isarrider/Gadgetbridge/blob/master/PROTOCOL.md)** · **[Official README](https://github.com/isarrider/Gadgetbridge/blob/master/README.md)**

<img src="/.github/codeberg/device-details-table.png" width="480" alt="Device details as a table, with last charge, last transfer and stored data"/>

## Pull requests to the official project

🟢 merged · 🟡 open, not merged yet · 🔵 ready, but not offered yet · ⚪ could be offered · 🔒 only useful in this fork

**Offered: 2 merged, 13 open**

| Status | PR | What | Lines of code | Lines of tests | Merged | Branch |
| --- | --- | --- | --- | --- | --- | --- |
| 🟡 open | [#7829](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7829) | The low battery warning stays if the device reports the same level again | 🟢 12 | 75 | – | [`battery-low-warning-official`](https://github.com/isarrider/Gadgetbridge/tree/battery-low-warning-official) |
| 🟡 open | [#7820](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7820) | Correct breathing rate during sleep, calculated from the intervals between the heartbeats | 🟢 370 | 390 | – | [`xiaomi-sleep-breathing-rate`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-sleep-breathing-rate) |
| 🟡 open | [#7809](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7809) | Alarms on the Smart Band 9 Active: set, change, turn off and delete | 🟢 180 | 240 | – | [`xiaomi-alarm-slots`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-alarm-slots) |
| 🟡 open | [#7799](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7799) | Active minutes, and the intensity of each minute | 🟢 100 | 90 | – | [`xiaomi-active-minutes-official`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-active-minutes-official) |
| 🟡 open | [#7783](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7783) | A separate profile for each device, with the year of birth instead of a date | 🟢 170 | 150 | – | [`user-profile-year-official`](https://github.com/isarrider/Gadgetbridge/tree/user-profile-year-official) |
| 🟡 open | [#7764](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7764) | No empty minutes of the future in the charts | 🟢 36 | 90 | – | [`xiaomi-future-minutes-upstream`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-future-minutes-upstream) |
| 🟡 open | [#7757](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7757) | Report of what a Xiaomi device supports, for developers, without personal data | 🟢 560 | 170 | – | [`device-report-upstream`](https://github.com/isarrider/Gadgetbridge/tree/device-report-upstream) |
| 🟡 open | [#7746](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7746) | Size, speed and remaining time of transfers | 🟢 420 | 450 | – | [`transfer-details`](https://github.com/isarrider/Gadgetbridge/tree/transfer-details) |
| 🟡 open | [#7745](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7745) | Last charge and remaining battery time, on the battery page | 🟢 230 | 140 | – | [`battery-last-charge`](https://github.com/isarrider/Gadgetbridge/tree/battery-last-charge) |
| 🟡 open | [#7743](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7743) | Unchanged reminders are not sent again | 🟢 5 | 150 | – | [`xiaomi-reminders-unchanged`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-reminders-unchanged) |
| 🟡 open | [#7739](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7739) | The password of the device is no longer written to the log | 🟢 24 | 60 | – | [`xiaomi-password-not-in-log`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-password-not-in-log) |
| 🟡 open | [#7735](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7735) | Heart rates measured by hand are shown in the charts | 🟢 31 | 90 | – | [`xiaomi-manual-heart-rate`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-manual-heart-rate) |
| 🟡 open | [#7718](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7718) | Battery level and time right after connecting: waits until the device can take the next message | 🟢 380 | 260 | – | [`xiaomi-ble-v2-tx-window`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-ble-v2-tx-window) |
| 🟢 merged | [#7740](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7740) | Device details as a table below the name | 🟢 120 | – | 2027-01-01 | [`device-details-table`](https://github.com/isarrider/Gadgetbridge/tree/device-details-table) |
| 🟢 merged | [#7765](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7765) | Debug menu: save the log to a file | 🟢 60 | – | 2026-12-31 | [`save-log-to-file`](https://github.com/isarrider/Gadgetbridge/tree/save-log-to-file) |

**Not offered: 8 ready, 7 could be, 10 only useful here**

| | Change | What | Lines of code | Lines of tests | Can be offered | Branch |
| --- | --- | --- | --- | --- | --- | --- |
| 🔵 | Faster transfers | Several files requested at once, a fast Bluetooth connection during the transfer, and duplicate files recognized | 🟢 220 | 360 | after a reply on #7746 | [`xiaomi-faster-transfers-official`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-faster-transfers-official) |
| 🔵 | Curves of jump rope workouts | – | 🟢 26 | 33 | yes | [`xiaomi-jump-rope-v5`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-jump-rope-v5) |
| 🔵 | Heart rate curve of freestyle workouts | Also for frisbee, bowling and sit-ups | 🟢 17 | 24 | yes | [`xiaomi-freestyle-v3-heart-rate`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-freestyle-v3-heart-rate) |
| 🔵 | Heart rate variability during sleep | From the intervals between the heartbeats | 🟢 150 | 200 | after #7820 | [`xiaomi-sleep-hrv`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-sleep-hrv) |
| 🔵 | Time set 0.6 seconds after connecting | Time and battery are sent before all other messages | 🟢 170 | 230 | after #7718 | [`xiaomi-first-commands-first`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-first-commands-first) |
| 🔵 | Settings for SpO₂ and alerts | They were missing on devices without stress settings | 🟢 7 | 110 | after its test on a band | [`xiaomi-settings-without-stress`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-settings-without-stress) |
| 🔵 | Right day for weekly reminders | For other Xiaomi watches, as the band has no reminders | 🟢 23 | 130 | only testable on a watch with reminders | [`xiaomi-weekly-reminders`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-weekly-reminders) |
| 🔵 | Empty charts hidden | Body energy, vitality score and training load, which the band does not send | 🟢 16 | – | yes | [`band-9-active-empty-charts`](https://github.com/isarrider/Gadgetbridge/tree/band-9-active-empty-charts) |
| ⚪ | Movement during sleep | In the sleep chart, with the restless moments | 🟢 240 | 210 | after #7820 | [`xiaomi-sleep-movement`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-sleep-movement) |
| ⚪ | No second transfer of finished files | The band sends the files of several days again with each refresh | 🟢 360 | 350 | not decided | [`reuse-finished-files`](https://github.com/isarrider/Gadgetbridge/tree/reuse-finished-files) |
| ⚪ | Last transfer remembered | Its size, speed and time are still shown after the app was closed | 🟢 160 | 100 | after #7746 | [`xiaomi-remember-last-transfer`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-remember-last-transfer) |
| ⚪ | Event log | What the band reports, such as charging and workouts | 🟢 310 | 300 | not decided | [`xiaomi-event-log`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-event-log) |
| ⚪ | Option to write the PIN to the log | For a forgotten PIN. Off by default | 🟢 60 | 60 | not decided | [`xiaomi-log-pin-option`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-log-pin-option) |
| ⚪ | Two fixes of the calendar | An event without a title no longer stops the others, and at most 50 events are sent instead of 51 | 🟢 20 | – | brings little | [`xiaomi-small-fixes`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-small-fixes) |
| ⚪ | Heart rate and SpO₂ during sleep | Read from the sleep files | 🟢 260 | 240 | probably not worth it | [`xiaomi-sleep-heart-rate-spo2`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-sleep-heart-rate-spo2) |
| 🔒 | Tests tab | All tests of the band in one place. Most run by themselves | 🔴 3,500 | 910 | – | [`tests-tab`](https://github.com/isarrider/Gadgetbridge/tree/tests-tab) |
| 🔒 | Automatic checks | Steps, speed, missing minutes, battery and more, after each refresh | 🟢 940 | 440 | – | [`xiaomi-band-checks`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-band-checks) |
| 🔒 | Updates from inside the app | A green dot shows a new build of this fork | 🟢 390 | 80 | – | [`fork-updater-built-in`](https://github.com/isarrider/Gadgetbridge/tree/fork-updater-built-in) |
| 🔒 | Signal strength | In the device details, in a chart and in the log | 🟢 390 | 130 | – | [`signal-strength-chart`](https://github.com/isarrider/Gadgetbridge/tree/signal-strength-chart) |
| 🔒 | Year of birth in "About you" | Instead of a date. Other devices may use the exact birthday | 🟢 90 | 90 | – | [`about-you-year`](https://github.com/isarrider/Gadgetbridge/tree/about-you-year) |
| 🔒 | Dates like 2026-12-25 13:24:56 | In the device details, instead of the format of the phone | 🟢 19 | 70 | – | [`xiaomi-iso-times`](https://github.com/isarrider/Gadgetbridge/tree/xiaomi-iso-times) |
| 🔒 | Log line for the remaining battery time | – | 🟢 40 | 14 | – | [`battery-estimate-log`](https://github.com/isarrider/Gadgetbridge/tree/battery-estimate-log) |
| 🔒 | Single heartbeats are not stored | They need a lot of space, and nothing uses them | 🟢 9 | 110 | – | [`sleep-without-single-heartbeats`](https://github.com/isarrider/Gadgetbridge/tree/sleep-without-single-heartbeats) |
| 🔒 | Device details open by default | They contain the serial number, so better not for everybody | 🟢 16 | – | – | [`device-details-default`](https://github.com/isarrider/Gadgetbridge/tree/device-details-default) |
| 🔒 | Workflows on GitHub | Build and publish the app, follow the official project, send pull requests to Codeberg | 🟢 400 | – | – | [`master`](https://github.com/isarrider/Gadgetbridge/tree/master) |

State of 1 January 2027. The lines are those added, rounded, with texts and layouts, but without documentation. 🟢 small,
🟡 medium (from 1,000), 🔴 large (from 2,500). The sum is the whole difference between the app and the official version, so it
is not exactly the sum of the rows. Some changes have more branches than the one in the table,
[FORK.md](https://github.com/isarrider/Gadgetbridge/blob/master/FORK.md) has all of them.

Everything in the tables except for the workflows is in the branch [`nightly-with-band-fix`](https://github.com/isarrider/Gadgetbridge/tree/nightly-with-band-fix), from which the app is
built. `master` only follows the official project, plus the notes and the workflows.

## About the code

The changes are written with the help of AI (Claude). The license is the one of Gadgetbridge, see
[LICENSE](https://github.com/isarrider/Gadgetbridge/blob/master/LICENSE).
