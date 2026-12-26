# Don't write the password of Xiaomi devices to the log

The password of the device was in the log in readable form: when it was set, and in the raw data of the commands that contain it. Logs are often shared to report bugs.

The detailed log also had it when a device sends its password. This part applies to all devices with a password.

The log still contains the session keys, so this does not make it safe to publish. I did not change that, since they may be needed for debugging.

I used AI (Claude) to find and fix this. The Xiaomi tests pass, including two new ones for this.

---
🤖 Generated with Claude
