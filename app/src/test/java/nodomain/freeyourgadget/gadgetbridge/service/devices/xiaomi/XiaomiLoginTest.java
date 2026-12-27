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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.robolectric.Shadows.shadowOf;

import android.bluetooth.BluetoothAdapter;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

/** The order of the commands after the login. */
public class XiaomiLoginTest extends TestBase {
    private static final String TIME = "2/3";
    private static final String USER_INFO = "8/0";
    private static final String SPO2 = "8/8";
    private static final String HEART_RATE = "8/10";
    private static final List<String> FIRST = List.of(TIME, USER_INFO, SPO2);

    private final List<String> sent = new ArrayList<>();
    private XiaomiSupport support;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        login(DeviceType.MIBAND9ACTIVE);
    }

    private void login(final DeviceType type) {
        final GBDevice device = new GBDevice("AA:BB:CC:DD:EE:01", "Test", "", null, type);
        device.setFirmwareVersion("1");
        DBHelper.getDevice(device, daoSession);
        final XiaomiConnectionSupport connection = mock(XiaomiConnectionSupport.class);
        doAnswer(invocation -> {
            final XiaomiProto.Command command = invocation.getArgument(1);
            sent.add(command.getType() + "/" + command.getSubtype());
            return null;
        }).when(connection).sendCommand(anyString(), any(XiaomiProto.Command.class));
        support = new XiaomiSupport() {
            @Override
            public XiaomiConnectionSupport getConnectionSpecificSupport() {
                return connection;
            }
        };
        support.setContext(device, (BluetoothAdapter) null, getContext());
        sent.clear();
        support.onAuthSuccess();
    }

    private static void waitFor(final long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    @Test
    public void othersWaitForTheAnswer() {
        assertEquals(FIRST, sent);
        support.onUserInfoAnswered();
        assertTrue(sent.contains(HEART_RATE));
        // Nothing twice
        for (final String command : FIRST) {
            assertEquals(command, 1, Collections.frequency(sent, command));
        }

        final int count = sent.size();
        support.onUserInfoAnswered();
        waitFor(2000);
        assertEquals(count, sent.size());
    }

    @Test
    public void ignoredCommandsAreRepeatedBeforeTheOthers() {
        support.onUserProfileRequested();
        assertEquals(FIRST, sent.subList(0, 3));
        assertEquals(FIRST, sent.subList(3, 6));
        assertEquals(1, Collections.frequency(sent, HEART_RATE));
        assertEquals(2, Collections.frequency(sent, USER_INFO));

        final int count = sent.size();
        support.onUserInfoAnswered();
        assertEquals(count, sent.size());
    }

    @Test
    public void withoutAnyAnswer() {
        waitFor(XiaomiSupport.MAX_WAIT_FOR_FIRST_COMMANDS_MILLIS - 100);
        assertEquals(FIRST, sent);
        waitFor(200);
        assertEquals(1, Collections.frequency(sent, HEART_RATE));
    }

    @Test
    public void nothingAfterADisconnect() {
        support.onDisconnect();
        waitFor(2000);
        support.onUserInfoAnswered();
        assertEquals(FIRST, sent);
    }

    @Test
    public void nextLogin() {
        support.onUserInfoAnswered();
        support.onDisconnect();
        sent.clear();
        support.onAuthSuccess();
        assertEquals(FIRST, sent);
        support.onUserInfoAnswered();
        assertEquals(1, Collections.frequency(sent, HEART_RATE));
        assertEquals(1, Collections.frequency(sent, USER_INFO));
    }

    @Test
    public void otherDevicesDontWait() {
        sent.clear();
        login(DeviceType.MIBAND8);
        assertTrue(sent.contains(HEART_RATE));
        assertEquals(1, Collections.frequency(sent, USER_INFO));
        assertFalse(sent.isEmpty());
    }
}
