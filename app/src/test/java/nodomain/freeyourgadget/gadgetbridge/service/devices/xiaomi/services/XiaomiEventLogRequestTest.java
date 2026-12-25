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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiCoordinator;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class XiaomiEventLogRequestTest extends TestBase {
    private final XiaomiSupport support = mock(XiaomiSupport.class);
    private final XiaomiCoordinator coordinator = mock(XiaomiCoordinator.class);
    private GBDevice device;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        device = createDummyGDevice("AA:BB:CC:DD:EE:09");
        when(support.getDevice()).thenReturn(device);
        when(support.getCoordinator()).thenReturn(coordinator);
        when(coordinator.supportsEventLog(device)).thenReturn(true);
    }

    @Test
    public void sameBytesAsTheOfficialApp() {
        new XiaomiSystemService(support).requestEventLog();
        final ArgumentCaptor<XiaomiProto.Command> command = ArgumentCaptor.forClass(XiaomiProto.Command.class);
        verify(support).sendCommand(anyString(), command.capture());
        assertEquals("0802105022059203020802", GB.hexdump(command.getValue().toByteArray()));
    }

    @Test
    public void notIfTheDataHasToStayOnTheDevice() {
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit()
                .putBoolean("keep_activity_data_on_device", true).commit();
        new XiaomiSystemService(support).requestEventLog();
        verify(support, never()).sendCommand(anyString(), any(XiaomiProto.Command.class));
    }

    @Test
    public void notForOtherDevices() {
        when(coordinator.supportsEventLog(device)).thenReturn(false);
        new XiaomiSystemService(support).requestEventLog();
        verify(support, never()).sendCommand(anyString(), any(XiaomiProto.Command.class));
    }
}
