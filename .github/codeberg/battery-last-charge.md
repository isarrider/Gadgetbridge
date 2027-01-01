# Show the last charge and the remaining battery time of a device

The battery page now shows when the device was last charged, and about how long the battery will last.

- Both are calculated from the battery levels that are already stored, so this works without support from the device, and for each battery of a device.
- The last charge is the time when the level last went up.
- The remaining time appears once the level has dropped by more than 5% since the last charge. It is hidden while charging.
- No changes to the database.

The remaining time was tested on a phone with the levels of a Xiaomi Smart Band 9 Active, in my own build. The last charge was only tested with unit tests and made-up data so far. Not tested with other brands.

I used AI (Claude) to write this. It includes unit tests.

---
🤖 Generated with Claude
