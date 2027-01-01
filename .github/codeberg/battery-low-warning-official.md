# Keep the low battery notification if the level is reported again

The low battery notification disappeared when the device reported the same level again, for example after the next sync.

If the level has not dropped, the app removes the notification unless a battery still needs one. That check only looked for a full battery, not for a low one. Now it looks for both, so the notification stays until the device is charging or above the threshold.

Found by reading the code. Checked with unit tests, but not seen on a device yet.

I used AI (Claude) to write this. It includes unit tests.

---
🤖 Generated with Claude
