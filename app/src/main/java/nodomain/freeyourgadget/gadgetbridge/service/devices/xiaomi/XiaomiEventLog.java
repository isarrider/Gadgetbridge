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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import nodomain.freeyourgadget.gadgetbridge.service.btle.BLETypeConversions;
import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;

/**
 * A list of what happened on the device, which it sends by itself during a full sync. It is a CSV
 * file with the group, the event, the time in seconds, and values that depend on the event.
 */
public class XiaomiEventLog {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiEventLog.class);

    private final String name;
    private final byte[] content;

    private XiaomiEventLog(final String name, final byte[] content) {
        this.name = name;
        this.content = content;
    }

    /** @return the name from the device, but only with characters that are safe for a file */
    @NonNull
    public String getFileName() {
        final String safe = name.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("^\\.+", "");
        return safe.isEmpty() ? "eventdata.csv" : safe;
    }

    @NonNull
    public byte[] getContent() {
        return content;
    }

    public int countEvents() {
        int count = 0;
        for (final String line : lines()) {
            if (!line.trim().isEmpty()) {
                count++;
            }
        }
        return count;
    }

    /** @return the time of the newest event, in seconds since the epoch, or 0 if there is none */
    public long getLatestEventTimestamp() {
        long latest = 0;
        for (final String line : lines()) {
            final String[] fields = line.split(",");
            if (fields.length < 3) {
                continue;
            }
            try {
                latest = Math.max(latest, Long.parseLong(fields[2].trim()));
            } catch (final NumberFormatException e) {
                LOG.warn("Event without a valid time");
            }
        }
        return latest;
    }

    private String[] lines() {
        return new String(content, StandardCharsets.UTF_8).split("\n");
    }

    /**
     * Puts the parts together. Each one starts with 6 bytes: 0, flags, the number of parts and the
     * number of this part. In the first one follow the length of the name, the name, and 5 unknown
     * bytes. The last one ends with the CRC32 of everything after those 6 bytes.
     */
    public static class Receiver {
        private static final int PART_HEADER_SIZE = 6;
        private static final int UNKNOWN_SIZE = 5;
        private static final int CRC_SIZE = 4;

        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private int expectedPart = 1;

        public void reset() {
            buffer.reset();
            expectedPart = 1;
        }

        /** @return the list, once its last part is there and the checksum is right */
        @Nullable
        public XiaomiEventLog addPart(final byte[] part) {
            if (part.length <= PART_HEADER_SIZE || part[0] != 0) {
                LOG.warn("Unknown data of {} bytes", part.length);
                reset();
                return null;
            }

            final int total = BLETypeConversions.toUint16(part, 2);
            final int current = BLETypeConversions.toUint16(part, 4);
            LOG.debug("Got part {}/{}", current, total);

            if (current == 1) {
                reset();
            }
            if (current != expectedPart || current > total) {
                LOG.warn("Got part {}, but expected {}", current, expectedPart);
                reset();
                return null;
            }

            buffer.write(part, PART_HEADER_SIZE, part.length - PART_HEADER_SIZE);
            expectedPart++;
            if (current < total) {
                return null;
            }

            final byte[] data = buffer.toByteArray();
            reset();
            return parse(data);
        }

        @Nullable
        private static XiaomiEventLog parse(final byte[] data) {
            final int contentStart = 1 + (data[0] & 0xff) + UNKNOWN_SIZE;
            final int contentEnd = data.length - CRC_SIZE;
            if (contentEnd < contentStart) {
                LOG.warn("Only {} bytes, which is too short", data.length);
                return null;
            }

            final int crc = CheckSums.getCRC32(data, 0, contentEnd);
            final int expectedCrc = BLETypeConversions.toUint32(data, contentEnd);
            if (crc != expectedCrc) {
                LOG.warn("Wrong checksum");
                return null;
            }

            // The rest is filled with zeros
            int end = contentEnd;
            while (end > contentStart && data[end - 1] == 0) {
                end--;
            }

            return new XiaomiEventLog(
                    new String(data, 1, data[0] & 0xff, StandardCharsets.UTF_8),
                    Arrays.copyOfRange(data, contentStart, end)
            );
        }
    }
}
