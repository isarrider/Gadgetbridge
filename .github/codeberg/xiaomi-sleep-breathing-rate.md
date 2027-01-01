# Xiaomi: fix the breathing rate during sleep

The breathing rate during sleep was wrong: the app showed the length of each movement as the breathing rate.

It is now calculated from the intervals between the heartbeats, which the device already sends. They get a bit shorter and longer with each breath. Minutes without a clear rate are left out, so there are gaps.

When a night is read again, the wrong values of that night are removed.

Tested with 12 nights from two Smart Band 9 Active (firmware 2.4.152). There was a rate for about half of the minutes. In simulations, the error is less than one breath per minute. It has not been compared with another device. This is an estimate, not for medical use.

---
🤖 Generated with Claude
