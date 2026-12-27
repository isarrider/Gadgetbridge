/*  Copyright (C) 2026 isarrider

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi;

/**
 * Decides when the first commands after the login have to be sent again.
 * <p>
 * On some connects, the Smart Band 9 Active confirms the packets with the first commands, but ignores
 * the commands. Each time, it also asked for the user profile, about half a second after the login. It
 * never asked for it on the connects where it executed them. So that is when they are repeated.
 * <p>
 * In case a device ignores them without asking, they are also repeated after a while, unless it has
 * answered to them by then.
 */
class XiaomiFirstCommands {
    private boolean answered = false;
    private boolean repeatedOnRequest = false;
    private boolean othersWaiting = false;

    synchronized void onLogin() {
        answered = false;
        repeatedOnRequest = false;
    }

    /** The other commands of the login have to wait until {@link #startOthers()}. */
    synchronized void holdOthers() {
        othersWaiting = true;
    }

    /** @return whether to send the other commands of the login now, which is true only once */
    synchronized boolean startOthers() {
        final boolean start = othersWaiting;
        othersWaiting = false;
        return start;
    }

    /** The connection ended, so there is nothing to send anymore. */
    synchronized void onDisconnect() {
        othersWaiting = false;
    }

    /** The device answered to one of the first commands, so it did not ignore them. */
    synchronized void onAnswered() {
        answered = true;
    }

    /** @return whether to repeat them, now that the device asked for the user profile */
    synchronized boolean onUserProfileRequested() {
        // Only once, so that this can't go on forever if the device asks again after each answer
        if (answered || repeatedOnRequest) {
            return false;
        }
        repeatedOnRequest = true;
        return true;
    }

    /** @return whether to repeat them, now that there was enough time for an answer */
    synchronized boolean onTimeout() {
        return !answered;
    }
}
