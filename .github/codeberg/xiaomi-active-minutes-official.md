# Xiaomi: Read the intensity of each minute and show the active minutes

The daily details file has an intensity level for each minute, from 0 to 5, which was skipped so far. It is now stored as the intensity of the sample.

The official app counts a minute as active from level 3. The active minutes of today are now shown in the device details after a transfer.

Tested with the Smart Band 9 Active: steps and active minutes were the same as on the band. Other Xiaomi devices use the same file, but I could not test them.

This changes the same file as #7764. I can update this one when that is merged.

I used AI (Claude) to write this. It includes unit tests.

---
🤖 Generated with Claude
