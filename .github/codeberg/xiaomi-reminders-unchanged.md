# Xiaomi: don't send unchanged reminders again

When a reminder was added, changed or deleted, all others were sent to the watch again. Their dates never matched the ones from the watch, because these got the milliseconds of the current time.

The date is exact now, and the comparison ignores milliseconds, since the ones in the database can be random.

Not tested on a device, because my Smart Band 9 Active has no reminders. The new tests fail without the fix, and all Xiaomi tests pass with it.

I used AI (Claude) to find and fix this.

---
🤖 Generated with Claude
