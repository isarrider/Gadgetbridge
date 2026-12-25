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
| [Size, speed and remaining time of transfers](#size-speed-and-remaining-time-of-transfers) | `xiaomi-transfer-progress` | Planned |
| [Last charge and remaining battery time](#last-charge-and-remaining-battery-time) | `xiaomi-battery-details` | Planned |
| [Device details as a table](#device-details-as-a-table) | `device-details-layout` | Planned |
| [Remember open device details](#remember-open-device-details) | `device-details-remember` | Planned |
| [Device details open by default](#device-details-open-by-default) | `device-details-default` | Stays in this fork |
| [Workflows to build and sync](#workflows) | `master` | Stays in this fork |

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

- While activity data is transferred, the notification shows the number of files, the size, the speed and
  the remaining time. The band doesn't announce the size of its files, so the total size and the remaining
  time are estimates.
- After the transfer, the device details show "Last transfer" and "Stored on device". These numbers are
  measured. They are gone after a restart of the app, until the next transfer.
- Applies to all Xiaomi devices that send their activity data this way, not only to the Band 9 Active.

### Last charge and remaining battery time

- The device details show when the last charge ended. The band sends this time with every battery level,
  but not while it is charging.
- Next to it is an estimate of the remaining time, for example "about 6 days left". It uses the levels that
  the app stored since the last charge. It appears after the level has dropped by 5 percent, because the
  band doesn't say how full it was after the charge.
- Only for Xiaomi devices that send the time of the last charge. Not tested on a real band yet.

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

Both are started by hand in the [Actions](https://github.com/isarrider/Gadgetbridge/actions) tab, with the
dropdown on `master`.

| Workflow | What it does |
|---|---|
| [Sync upstream](https://github.com/isarrider/Gadgetbridge/actions/workflows/sync-upstream.yml) | Merges the official `master` from Codeberg into `master`. It never force-pushes, and changes nothing if there is a conflict. Other branches are not updated. |
| [Build APK](https://github.com/isarrider/Gadgetbridge/actions/workflows/build-apk.yml) | Builds the branch that is entered in the text field. For the app with all changes, enter `nightly-with-band-fix`. The APK is under "Artifacts" on the page of the run. It is a plain APK, not a zip. |

"Build APK" does not run the unit tests.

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
| Keeps its activity files after they are confirmed, and sends them again each time | 43 of 46 files came again after 39 minutes |
| Writes a file of about 2.9 kB for every 4 hours | Log of a full transfer |
| Probably has room for about 46 files or 130 kB, which is about 7 days | The number of files stayed at 46 although new data was added. The band does not report its capacity. |
| Sends the time when the last charge ended | Charging at 3 to 4 percent at 14:20, the time sent later was 15:25 |
| Doesn't send body energy, although the app has a chart for it | Not in the list of values at the start of its files with data for every minute |
| Sends the lowest, highest and average heart rate of the day | The app stores them, but shows its own values instead, which it calculates from the heart rate of every minute |
| Transmits with at most 12 dBm, which is about 16 mW | [Manual](https://manuals.plus/xiaomi/9-active-smart-band-manual). Not known if it uses less when the phone is close. |
| Transfers with 84 to 182 kbit/s | Two transfers of about 130 kB, in 12 and 6 seconds |

### Not understood yet

| Data | What is known |
|---|---|
| A 16-bit value for every minute | Not read by Gadgetbridge. Had only 3 values (`0x0000`, `0x6000`, `0x6800`), each for hours or days. The band was hardly worn at that time, so it needs a log from days with it on the wrist. |
| An 8-bit value for every minute | Always 0 in the same log |
| A byte in the daily summary that Gadgetbridge expects to be 0 | Has different values, which causes the warning "Expected 0 padding" in the log |
| Four Bluetooth services: `0000aa01`, `00003802`, `cc353442`, `e49a25f8` (first part of the UUID) | Offered by the band, not used by Gadgetbridge |

### Why the app still transfers all files each time

Skipping the files that the app already has would save about 4 seconds. This was not done on purpose, because
data could be lost:

- A file has its full size before its 4 hours are over. The file that started at 09:00 already had all its
  minutes until 13:00 when it was sent at 11:05. If it was skipped after that, the rest would be missing.
- Fetching everything again repairs files that were not saved correctly the first time.

If it is added one day: only skip files that were fetched again at least 24 hours after their end, that were
saved without an error, and whose minutes are really in the database. Never skip sleep, workouts and daily
totals, because it is not known how these files behave.

## Branches

| Branch | Purpose |
|---|---|
| `master` | Official `master`, plus the workflows and this file |
| `nightly-with-band-fix` | Everything combined. The app is built from it. |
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
