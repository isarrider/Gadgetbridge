# Show the last charge and the remaining battery time of a device

The device details now show when the device was last charged, and about how long the battery will last.

- The last charge is shown for devices that send it. This adds it for Xiaomi.
- The remaining time is estimated from the battery levels that are already stored, so it works without support from the device. It appears once the level has dropped at least twice and by 5% in total.
- Only for devices with a single battery. No changes to the database.

Tested with the Xiaomi Smart Band 9 Active, in my own build. Not tested with other brands.

I used AI (Claude) to write this. It includes unit tests.

---
🤖 Generated with Claude
