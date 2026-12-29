# Xiaomi: Allow a separate profile for each device

Gadgetbridge sends the same user profile to all devices. If several people use a device with the same phone, for example children, their devices get the wrong height, weight, age and gender.

The settings of a Xiaomi device now have the page "Person wearing this device". If it is turned on, this device gets its own year of birth, gender, height and weight. Without it, nothing changes.

- The fields start with the values of the app's profile. What is empty is taken from there too.
- The app also uses this profile for the resting calories, the heart rate zones of workouts and the VO₂max ratings of this device.
- The heart rate zones now also work for children under 10. Before, they were calculated with an age of 30.
- The name and the goals stay the same for all devices.

Only Xiaomi devices have the page for now, but `ActivityUser(GBDevice)` can be used for others too. #7751 changes the same command, so one of the two may need a small update.

Tested with two Smart Band 9 Active. I used AI (Claude) to write this. It includes unit tests.

---
🤖 Generated with Claude
