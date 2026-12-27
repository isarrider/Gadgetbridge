# Add a device report for Xiaomi devices, without personal data

Logs help a lot with bugs and unknown features, but they contain health data, addresses and names, so many people can't share them. This adds a small report that can be posted in public: Debug → "Device report".

- **In it:** app and Android version, model, firmware, features, which commands were answered and with which field numbers, kinds and rounded sizes of the activity files, and where in the code a parser failed.
- **Not in it:** health data, names, addresses, serial numbers, keys, dates, contents of messages, or how often a command was used. It does show which kinds of workouts were recorded.
- Nothing is filtered out afterwards, because only numbers and names from the code get in. The model and firmware are the only texts from the device, and they are checked. A unit test covers this.
- The user sees the whole text before copying or sharing it. The app sends nothing by itself.

Example from a Smart Band 9 Active (shortened):

```
Device: MIBAND9ACTIVE, model M2435B1, firmware 2.4.152
Connection: BLE V2
Commands from the device (type/subtype: fields):
2/1: 4.2
8/7: 10.6, not asked for
17/7: no content, not asked for
Files (type/subtype/detail version):
0/0/0 v3: up to 5 kB, read
```

It is only for Xiaomi so far. Would this be useful for you, and should other information be in it?

Tested with the Smart Band 9 Active, with a slightly larger version in my own build. I used AI (Claude) to write this. It includes unit tests.

---
🤖 Generated with Claude
