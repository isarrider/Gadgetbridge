# Gadgetbridge, isarrider's fork

This is my personal copy of [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge), an Android app for smart
watches and fitness bands that works without the app and the account of the manufacturer. I use it to build and test changes
for the **Xiaomi Smart Band 9 Active**, and offer the useful ones to the official project.

It is not an official Gadgetbridge repository. For everything else, please go to the
[official project](https://codeberg.org/Freeyourgadget/Gadgetbridge).

## What I changed

The most important changes. **The full list, with the state of each one, is in
[FORK.md](https://github.com/isarrider/Gadgetbridge/blob/master/FORK.md).**

| Change | Official project |
|---|---|
| Device details as a table | ✅ Included, [#7740](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7740) |
| Save the log to a file | ✅ Included, [#7765](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7765) |
| Battery level and time right after connecting | Offered, [#7718](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7718) |
| Last charge and remaining battery time | Offered, [#7745](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7745) |
| Size, speed and remaining time of transfers | Offered, [#7746](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7746) |
| Report of what a Xiaomi device supports | Offered, [#7757](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7757) |
| Active minutes | Offered, [#7799](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7799) |
| Alarms on the Smart Band 9 Active | Offered, [#7809](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7809) |
| Correct breathing rate during sleep | Offered, [#7820](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/7820) |
| Faster transfers | Not yet |
| Heart rate variability and movement during sleep | Not yet |
| Signal strength with a chart | Only here |
| Tests tab, and updates from inside the app | Only here |

The changes are in the branch
[`nightly-with-band-fix`](https://github.com/isarrider/Gadgetbridge/tree/nightly-with-band-fix), not in `master`.

## More

- [Builds of the app](https://github.com/isarrider/Gadgetbridge/releases), for testing
- [What I found out about the Smart Band 9 Active](https://github.com/isarrider/Gadgetbridge/blob/master/BAND-9-ACTIVE.md)
- [How the band talks to the phone](https://github.com/isarrider/Gadgetbridge/blob/master/PROTOCOL.md)
- [The original README of Gadgetbridge](https://github.com/isarrider/Gadgetbridge/blob/master/README.md)

The changes are written with the help of AI (Claude). The license is the one of Gadgetbridge, see
[LICENSE](https://github.com/isarrider/Gadgetbridge/blob/master/LICENSE).
