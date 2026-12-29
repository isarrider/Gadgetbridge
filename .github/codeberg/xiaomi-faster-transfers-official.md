# Xiaomi: Faster transfer of activity data

Until now, the app waits for each activity file before it asks for the next one. Mi Fitness asks for all of them at once, up to 45 in the log I have.

- The app now does the same, and asks for a fast connection until the transfer is over (at most 2 minutes).
- If a file is missing or damaged, the app asks for it again on its own, and gets the rest one by one as before.
- Workouts are still transferred one by one, since their summary has to be there first.
- Two IDs of the same file now count as equal. Without this, the existing check for duplicate files never found any.

With two Smart Band 9 Active, about 130 kB took 6 to 12 seconds before, and now mostly 3 to 5. Sometimes the band slows down the connection itself, then it takes about 6.

It is only used for the Smart Band 9 Active, and can be turned off in the developer settings of the device. Other devices can be added with `supportsFetchingFilesTogether()`.

It changes the same code as #7746, so I will update the one that is merged later.

I tested this as part of my own build, which has more changes. I used AI (Claude) to write this. It includes unit tests.

---
🤖 Generated with Claude
