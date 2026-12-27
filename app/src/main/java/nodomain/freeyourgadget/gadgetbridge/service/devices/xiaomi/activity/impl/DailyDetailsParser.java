/*  Copyright (C) 2023-2024 José Rebelo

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.impl;

import android.content.Context;
import android.widget.Toast;

import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceCoordinator;
import nodomain.freeyourgadget.gadgetbridge.devices.SampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.User;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivitySample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample;
import nodomain.freeyourgadget.gadgetbridge.model.GenericItem;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileId;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityParser;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

public class DailyDetailsParser extends XiaomiActivityParser {
    private static final Logger LOG = LoggerFactory.getLogger(DailyDetailsParser.class);

    /** The levels go from 0 (quiet) to 5 (severe). The official app counts a minute as active from here. */
    static final int MIN_ACTIVE_INTENSITY = 3;
    private static final int MAX_INTENSITY = 5;

    /** From 0 to 100, which is the scale of {@link nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiSampleProvider}. */
    static int toRawIntensity(final int intensity) {
        // Some devices use 7 when there is no level
        return intensity <= MAX_INTENSITY ? intensity * 100 / MAX_INTENSITY : 0;
    }

    /**
     * Shows the active minutes in the details of the device, if the samples are from today. They can be
     * compared with the number on the device.
     */
    private static void showActiveMinutes(final Context context,
                                          final GBDevice gbDevice,
                                          final SampleProvider<XiaomiActivitySample> sampleProvider,
                                          final List<XiaomiActivitySample> samples) {
        final int startOfDay = (int) (DateTimeUtils.dayStart(new Date()).getTime() / 1000L);
        if (samples.isEmpty() || samples.get(samples.size() - 1).getTimestamp() < startOfDay) {
            return;
        }

        final int now = (int) (System.currentTimeMillis() / 1000L);
        final int activeMinutes = countActiveMinutes(sampleProvider.getAllActivitySamples(startOfDay, now));
        gbDevice.addDeviceInfo(new GenericItem(
                context.getString(R.string.xiaomi_active_minutes_title),
                context.getString(
                        R.string.xiaomi_active_minutes_value,
                        activeMinutes,
                        DateTimeUtils.formatIsoDate(startOfDay * 1000L)
                )
        ));
    }

    static int countActiveMinutes(final List<XiaomiActivitySample> samples) {
        int activeMinutes = 0;
        for (final XiaomiActivitySample sample : samples) {
            if (sample.getRawIntensity() >= toRawIntensity(MIN_ACTIVE_INTENSITY)) {
                activeMinutes++;
            }
        }
        return activeMinutes;
    }

    @Override
    public boolean parse(final Context context, final GBDevice gbDevice, final XiaomiActivityFileId fileId, final byte[] bytes) {
        final int version = fileId.getVersion();
        final int headerSize;
        switch (version) {
            case 1:
            case 2:
                headerSize = 4;
                break;
            case 3:
                headerSize = 5;
                break;
            case 4:
                headerSize = 6;
                break;
            default:
                LOG.warn("Unable to parse daily details version {}", fileId.getVersion());
                return false;
        }

        final ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        buf.limit(buf.limit() - 4); // discard crc at the end
        buf.get(new byte[7]); // skip fileId bytes
        final byte fileIdPadding = buf.get();
        if (fileIdPadding != 0) {
            LOG.warn("Expected 0 padding after fileId, got {} - parsing might fail", fileIdPadding);
        }

        final byte[] header = new byte[headerSize];
        buf.get(header);

        LOG.debug("Daily Details Header: {}", GB.lazyHexdump(header));

        final DailyDetailsStats stats = new DailyDetailsStats();
        final List<XiaomiActivitySample> samples = decode(version, header, buf, fileId.getTimestamp(), stats);
        LOG.info("Daily details from {}: {}", fileId.getTimestamp(), stats);
        removeFutureMinutes(samples, (int) (System.currentTimeMillis() / 1000L));

        // save all the samples that we got
        try (DBHandler handler = GBApplication.acquireDB()) {
            final DaoSession session = handler.getDaoSession();

            final DeviceCoordinator coordinator = gbDevice.getDeviceCoordinator();
            final SampleProvider<XiaomiActivitySample> sampleProvider = (SampleProvider<XiaomiActivitySample>) coordinator.getSampleProvider(gbDevice, session);
            final Device device = DBHelper.getDevice(gbDevice, session);
            final User user = DBHelper.getUser(session);

            for (final XiaomiActivitySample sample : samples) {
                sample.setDevice(device);
                sample.setUser(user);
                sample.setProvider(sampleProvider);
            }
            sampleProvider.addGBActivitySamples(samples);

            showActiveMinutes(context, gbDevice, sampleProvider, samples);

            return true;
        } catch (final Exception e) {
            GB.toast(context, "Error saving activity samples", Toast.LENGTH_LONG, GB.ERROR);
            LOG.error("Error saving activity samples", e);
            return false;
        }
    }

    /**
     * The file of the current 4 hours has all of its 240 minutes from the start, and the ones to come are empty. They would
     * look as if somebody did not move then.
     * <p>
     * A minute with a value is kept, whatever its time is. The clock of the device could be wrong, and many devices delete
     * their data after the transfer.
     */
    static void removeFutureMinutes(final List<XiaomiActivitySample> samples, final int nowSeconds) {
        while (!samples.isEmpty()) {
            final XiaomiActivitySample last = samples.get(samples.size() - 1);
            if (last.getTimestamp() <= nowSeconds || !isEmpty(last)) {
                return;
            }
            samples.remove(samples.size() - 1);
        }
    }

    private static boolean isEmpty(final XiaomiActivitySample sample) {
        return sample.getSteps() <= 0
                && sample.getRawIntensity() <= 0
                && sample.getActiveCalories() <= 0
                && sample.getDistanceCm() <= 0
                && isEmpty(sample.getHeartRate())
                && isEmpty(sample.getSpo2())
                && isEmpty(sample.getStress());
    }

    /** Both 0 and 255 mean that there is no value. */
    private static boolean isEmpty(@Nullable final Integer value) {
        return value == null || value <= 0 || value == 255;
    }

    /** Reads all minutes until the end of the buffer. */
    static List<XiaomiActivitySample> decode(final int version,
                                             final byte[] header,
                                             final ByteBuffer buf,
                                             final Date start,
                                             final DailyDetailsStats stats) {
        final XiaomiComplexActivityParser complexParser = new XiaomiComplexActivityParser(header, buf);

        final Calendar timestamp = Calendar.getInstance();
        timestamp.setTime(start);

        final List<XiaomiActivitySample> samples = new ArrayList<>();
        while (buf.position() < buf.limit()) {
            complexParser.reset();

            final XiaomiActivitySample sample = new XiaomiActivitySample();
            sample.setTimestamp((int) (timestamp.getTimeInMillis() / 1000));
            sample.setActiveCalories(ActivitySample.NOT_MEASURED);
            sample.setDistanceCm(ActivitySample.NOT_MEASURED);
            sample.setEnergy(ActivitySample.NOT_MEASURED);

            int includeExtraEntry = 0;
            if (complexParser.nextGroup(16)) {
                // TODO what's the first bit?

                if (complexParser.hasSecond()) {
                    includeExtraEntry = complexParser.get(1, 1);
                }
                if (complexParser.hasThird()) {
                    sample.setSteps(complexParser.get(2, 14));
                }
            }

            if (complexParser.nextGroup(8)) {
                if (complexParser.hasFirst()) {
                    // TODO activity type, the meaning of the values is unknown
                    stats.addActivityType(complexParser.get(0, 2));
                }
                if (complexParser.hasSecond()) {
                    sample.setActiveCalories(complexParser.get(2, 6));
                }
            }

            if (complexParser.nextGroup(8)) {
                if (complexParser.hasFirst()) {
                    // The other 5 bits are the type of the sport
                    final int intensity = complexParser.get(0, 3);
                    stats.addIntensity(intensity);
                    sample.setRawIntensity(toRawIntensity(intensity));
                }
            }

            if (complexParser.nextGroup(16)) {
                if (complexParser.hasFirst()) {
                    sample.setDistanceCm(complexParser.get(0, 16) * 100);
                }
            }

            if (complexParser.nextGroup(8)) {
                if (complexParser.hasFirst()) {
                    // hr, 8 bits
                    sample.setHeartRate(complexParser.get(0, 8));
                }
            }

            if (complexParser.nextGroup(8)) {
                if (complexParser.hasFirst()) {
                    // energy, 8 bits
                    sample.setEnergy(complexParser.get(0, 8));
                }
            }

            if (complexParser.nextGroup(16)) {
                // The first 6 bits are a counter that goes on by the active calories of each minute and
                // starts again at 64, so there is nothing new in it. Others call it the total calories.
                // The other bits are the energy status (2 bits) and its value (8 bits). Both were always 0.
            }

            if (version >= 3) {
                if (complexParser.nextGroup(8)) {
                    if (complexParser.hasFirst()) {
                        // spo2, 8 bits
                        sample.setSpo2(complexParser.get(0, 8));
                    }
                }
                if (complexParser.nextGroup(8)) {
                    if (complexParser.hasFirst()) {
                        // stress, 8 bits
                        final int stress = complexParser.get(0, 8);
                        if (stress != 255) {
                            sample.setStress(stress);
                        }
                    }
                }
            }

            if (includeExtraEntry == 1) {
                // From feedback in #4625, looks like a byte will always be present
                buf.get();
            }

            if (version >= 4) {
                // TODO: light value (short)
                complexParser.nextGroup(16);

                // TODO: body momentum (short)
                complexParser.nextGroup(16);
            }

            samples.add(sample);

            timestamp.add(Calendar.MINUTE, 1);
        }

        return samples;
    }
}
