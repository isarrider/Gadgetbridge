# Xiaomi: Do not store empty minutes of the future

The daily details file of the current 4 hours already contains all 240 minutes. The ones still to come are empty, but they were stored like measured minutes, so they look like time without movement.

Empty minutes at the end of the file are now left out if they are in the future. Minutes with any value are always kept, for example if the clock of the device is wrong.

Found with the Smart Band 9 Active. I used AI (Claude) to write this. It includes unit tests.

---
🤖 Generated with Claude
