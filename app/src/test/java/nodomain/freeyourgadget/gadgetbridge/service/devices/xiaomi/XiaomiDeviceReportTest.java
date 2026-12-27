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

import com.google.protobuf.ByteString;

import org.junit.Before;
import org.junit.Test;

import java.util.Date;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.TransferStats;

public class XiaomiDeviceReportTest extends TestBase {
    private static final String ADDRESS = "AA:BB:CC:DD:EE:01";
    private static final String SECRET = "Secretname";

    private GBDevice device;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();
        XiaomiDeviceReport.forgetAll();
        device = new GBDevice(ADDRESS, SECRET, SECRET, null, DeviceType.MIBAND9ACTIVE);
        device.setFirmwareVersion("2.4.152");
        device.setModel("M2435B1");
    }

    private XiaomiDeviceReport report() {
        return XiaomiDeviceReport.of(device);
    }

    private String text() {
        return report().toText(device);
    }

    private static XiaomiActivityFileId file(final int type, final int subtype) {
        return new XiaomiActivityFileId(new Date(1_798_200_000_000L), 4, type, subtype, 0, 3);
    }

    /** A command with a text in field 1 of the message in field 4. */
    private static byte[] command(final String text) {
        final byte[] message = ByteString.copyFromUtf8("\n" + (char) text.length() + text).toByteArray();
        final byte[] command = new byte[6 + message.length];
        command[0] = 0x08;
        command[1] = 0x02;
        command[2] = 0x10;
        command[3] = 0x01;
        command[4] = 0x22;
        command[5] = (byte) message.length;
        System.arraycopy(message, 0, command, 6, message.length);
        return command;
    }

    @Test
    public void testDataIsACommand() throws Exception {
        final XiaomiProto.Command command = XiaomiProto.Command.parseFrom(command(SECRET));
        assertEquals(2, command.getType());
        assertEquals(1, command.getSubtype());
    }

    @Test
    public void commands() {
        report().onProtocol("BLE V2");
        report().onCommandSent(2, 1);
        report().onCommandReceived(2, 1, 0, command("x"));
        report().onCommandSent(8, 14);
        report().onCommandReceived(17, 7, null, new byte[]{0x08, 0x11, 0x10, 0x07, (byte) 0x9A, 0x01, 0x00});
        final String text = text();
        assertTrue(text, text.contains("Device: MIBAND9ACTIVE, model M2435B1, firmware 2.4.152\n"));
        assertTrue(text, text.contains("Connection: BLE V2\n"));
        assertTrue(text, text.contains("\n2/1: 4.1, status [0]\n"));
        assertTrue(text, text.contains("\n17/7: no content, not asked for\n"));
        assertTrue(text, text.contains("Sent without an answer: 8/14\n"));
    }

    @Test
    public void files() {
        report().onFile(file(0, 0), 2897, XiaomiDeviceReport.FileResult.READ, null);
        report().onFile(file(0, 8), 31_000, XiaomiDeviceReport.FileResult.READ, null);
        report().onFile(file(0, 8), 58_000, XiaomiDeviceReport.FileResult.NOT_READ, new IllegalStateException(SECRET));
        report().onFile(file(1, 30), 900, XiaomiDeviceReport.FileResult.NO_PARSER, null);
        final String text = text();
        assertTrue(text, text.contains("\n0/0/0 v3: up to 5 kB, read\n"));
        assertTrue(text, text.contains("\n0/8/0 v3: up to 50 or 100 kB, read, not read\n"));
        assertTrue(text, text.contains("\n1/30/0 v3: up to 1 kB, unknown kind\n"));
        assertTrue(text, text.contains("\n0/8/0 v3: IllegalStateException in XiaomiDeviceReportTest.files:"));
    }

    /** People will publish this. */
    @Test
    public void nothingPersonal() {
        GBApplication.getDeviceSpecificSharedPrefs(ADDRESS).edit()
                .putBoolean("feat_spo2", true)
                .putBoolean("feat_stress", false)
                .putString("feat_text", SECRET)
                .putString("authkey", SECRET)
                .commit();
        device.setModel(SECRET + " " + SECRET);
        report().onCommandReceived(2, 2, null, command(SECRET));
        report().onCommandReceived(2, 2, null, SECRET.getBytes());
        report().onFile(file(0, 0), 10, XiaomiDeviceReport.FileResult.NOT_READ, new RuntimeException(SECRET, new RuntimeException(SECRET)));
        report().onTransfer(new TransferStats(), 1, 0);
        final String stored = GBApplication.getDeviceSpecificSharedPrefs(ADDRESS).getString("xiaomi_device_report", "");
        final String text = text();
        for (final String result : new String[]{text, stored}) {
            assertFalse(result, result.isEmpty());
            assertFalse(result, result.contains(SECRET));
            assertFalse(result, result.contains(ADDRESS));
            // The day of the file. The version of the app has the year too.
            assertFalse(result, result.contains("2026-12"));
            assertFalse(result, result.contains("17982"));
        }
        assertTrue(text, text.contains("model unknown"));
        assertTrue(text, text.contains("\nFeatures: spo2\n"));
        // The text in the message must not be read as if it had fields itself
        assertTrue(text, text.contains("\n2/2: 4.1, not asked for\n"));
    }

    @Test
    public void isStored() {
        report().onProtocol("BLE V2");
        report().onCommandSent(2, 1);
        report().onCommandReceived(2, 1, 0, command("x"));
        report().onFile(file(0, 0), 2897, XiaomiDeviceReport.FileResult.READ, null);
        report().onDamagedFile();
        report().onConnectionInterval(15);
        report().onTransfer(new TransferStats(), 41, 1);
        final String before = text();
        XiaomiDeviceReport.forgetAll();
        assertEquals(before, text());
        assertTrue(before, before.contains("intervals in ms: 18.75\n"));
    }

    @Test
    public void startsAgainWithNewFirmware() {
        assertTrue(report().isEmpty());
        report().onCommandSent(2, 1);
        assertFalse(report().isEmpty());
        device.setFirmwareVersion("2.4.153");
        assertTrue(report().isEmpty());
    }
}
