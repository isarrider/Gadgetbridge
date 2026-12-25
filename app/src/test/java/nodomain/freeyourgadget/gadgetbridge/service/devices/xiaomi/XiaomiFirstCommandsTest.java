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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

public class XiaomiFirstCommandsTest {
    private final XiaomiFirstCommands firstCommands = new XiaomiFirstCommands();

    @Before
    public void setUp() {
        firstCommands.onLogin();
    }

    @Test
    public void executed_nothingToRepeat() {
        firstCommands.onAnswered();
        assertFalse(firstCommands.onTimeout());
    }

    @Test
    public void ignored_repeatedAsSoonAsTheDeviceAsks() {
        assertTrue(firstCommands.onUserProfileRequested());
        firstCommands.onAnswered();
        assertFalse(firstCommands.onTimeout());
    }

    @Test
    public void ignoredTwice_repeatedAgainAfterTheTimeout() {
        assertTrue(firstCommands.onUserProfileRequested());
        assertTrue(firstCommands.onTimeout());
    }

    @Test
    public void ignoredWithoutAsking_repeatedAfterTheTimeout() {
        assertTrue(firstCommands.onTimeout());
    }

    @Test
    public void asksAgain_repeatedOnlyOnce() {
        assertTrue(firstCommands.onUserProfileRequested());
        assertFalse(firstCommands.onUserProfileRequested());
    }

    @Test
    public void asksAfterTheAnswer_nothingToRepeat() {
        firstCommands.onAnswered();
        assertFalse(firstCommands.onUserProfileRequested());
    }

    @Test
    public void nextLogin_startsAgain() {
        firstCommands.onAnswered();
        firstCommands.onLogin();
        assertTrue(firstCommands.onUserProfileRequested());
    }
}
