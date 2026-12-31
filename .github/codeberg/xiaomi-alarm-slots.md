# Xiaomi: make alarms work on the Smart Band 9 Active

Alarms could not be set from the app on this band:
- It doesn't report how many alarms it supports, so the app showed none. The app now uses 10.
- It numbers alarms from 0 instead of 1.
- It confirms an edit that turns off an alarm, but the alarm stays on. The app now deletes the alarm and creates it again turned off.

Watches that report a maximum still get the same messages for turning off and deleting alarms.

Tested on two bands with firmware 2.4.152: set, change, turn off, turn on and delete. Ringing was tested on one. Not tested: a band that already has all 10 alarms.

---
🤖 Generated with Claude
