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
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiSystem;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class XiaomiPasswordLogTest {
    private static XiaomiProto.Command password(final int subtype, final XiaomiSystem.Password.Builder password) {
        return XiaomiProto.Command.newBuilder()
                .setType(XiaomiSystemService.COMMAND_TYPE)
                .setSubtype(subtype)
                .setSystem(XiaomiSystem.System.newBuilder().setPassword(password))
                .build();
    }

    private static String log(final XiaomiProto.Command command) {
        return XiaomiSystemService.forLog(command, command.toByteArray()).toString();
    }

    @Test
    public void passwordIsLeftOut() {
        final String secret = GB.hexdump("482913".getBytes(StandardCharsets.UTF_8));
        for (final int subtype : new int[]{XiaomiSystemService.CMD_PASSWORD_GET, XiaomiSystemService.CMD_PASSWORD_SET}) {
            final String line = log(password(subtype, XiaomiSystem.Password.newBuilder().setState(2).setPassword("482913")));
            assertFalse(line, line.contains(secret));
            assertFalse(line, line.contains("482913"));
        }
    }

    @Test
    public void everythingElseIsKept() {
        final XiaomiProto.Command noPassword = password(XiaomiSystemService.CMD_PASSWORD_GET, XiaomiSystem.Password.newBuilder().setState(1));
        assertEquals(GB.hexdump(noPassword.toByteArray()), log(noPassword));

        final XiaomiProto.Command battery = XiaomiProto.Command.newBuilder().setType(2).setSubtype(1).build();
        assertEquals("08021001", log(battery));
    }
}
