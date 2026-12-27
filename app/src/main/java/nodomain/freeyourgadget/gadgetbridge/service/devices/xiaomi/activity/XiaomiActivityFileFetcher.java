/*  Copyright (C) 2023-2024 José Rebelo, Yoran Vulker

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateUtils;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.xiaomi.XiaomiCoordinator;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.XiaomiActivityFile;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.btle.BLETypeConversions;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiBandChecks;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiDeviceReport;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiPreferences;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.XiaomiSupport;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services.XiaomiHealthService;
import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.util.TransferDetails;
import nodomain.freeyourgadget.gadgetbridge.util.TransferStats;
import nodomain.freeyourgadget.gadgetbridge.util.notifications.GBProgressNotification;

public class XiaomiActivityFileFetcher {
    private static final Logger LOG = LoggerFactory.getLogger(XiaomiActivityFileFetcher.class);

    /// The most files that Mi Fitness was seen to ask for at once
    @VisibleForTesting
    static final int MAX_FILES_TOGETHER = 45;

    private final XiaomiHealthService mHealthService;

    private final Queue<XiaomiActivityFileId> mFetchQueue = new PriorityQueue<>();
    private ByteArrayOutputStream mBuffer = new ByteArrayOutputStream();
    private boolean isFetching = false;
    private volatile boolean awaitingPastResponse = false;
    private final AtomicBoolean queueHeld = new AtomicBoolean(false);

    /// Size and speed of the running transfer, or of the last one
    private volatile TransferStats stats = new TransferStats();
    /// Each device has its own, since several of them can transfer their data at the same time
    @Nullable
    private volatile GBProgressNotification notification;

    private final Handler timeoutHandler = new Handler(Looper.getMainLooper());

    /// Loaded with the first transfer, since the device is not known before
    @Nullable
    private FinishedActivityFiles finishedFiles;
    /// The files of the running transfer that were read from the phone instead
    private final Set<XiaomiActivityFileId> reusedFiles = new HashSet<>();
    /// Whether the device was asked for a file and did not send all of it yet
    private boolean isWaitingForFile = false;

    /// The files that the device was asked for at once and that did not arrive yet. Empty if it was asked for a single one.
    private final Set<XiaomiActivityFileId> filesTogether = ConcurrentHashMap.newKeySet();
    /// How many files the device still has to send. Can be less than above, if one arrived with errors.
    private volatile int openFilesTogether;
    /// Something went wrong when asking for several files at once, so the rest of the transfer goes one by one
    private volatile boolean onlyOneByOne;

    /// For XiaomiBandChecks
    private int largestRequest;
    private int repeatedFiles;
    private long phoneMillis;

    public XiaomiActivityFileFetcher(final XiaomiHealthService healthService) {
        this.mHealthService = healthService;
    }

    public void dispose() {
        clearTimeout();
        isWaitingForFile = false;
        filesTogether.clear();
        openFilesTogether = 0;
        awaitingPastResponse = false;
        queueHeld.set(false);
        finishNotification();
    }

    @VisibleForTesting
    protected long getCurrentMillis() {
        return System.currentTimeMillis();
    }

    private void clearTimeout() {
        this.timeoutHandler.removeCallbacksAndMessages(null);
    }

    private void setTimeout() {
        // #4305 - Set the timeout in case the watch does not send the file
        this.timeoutHandler.postDelayed(() -> {
            LOG.warn("Timed out waiting for activity file with {} bytes in the buffer", mBuffer.size());
            awaitingPastResponse = false;
            if (!filesTogether.isEmpty()) {
                retryOneByOne();
                return;
            }
            stats.endFile(false);
            triggerNextFetch();
        }, 5000L);
    }

    public void addChunk(final byte[] chunk) {
        clearTimeout();

        final int total = BLETypeConversions.toUint16(chunk, 0);
        final int num = BLETypeConversions.toUint16(chunk, 2);

        if (num == 1) {
            // reset buffer
            mBuffer = new ByteArrayOutputStream();
            if (!filesTogether.isEmpty() && chunk.length >= 4 + 7) {
                // Only now it is known which of the files this is. The device chooses the order.
                stats.cancelFile();
                stats.startFile(getKind(XiaomiActivityFileId.from(Arrays.copyOfRange(chunk, 4, 4 + 7))));
            }
        }

        LOG.debug("Got activity chunk {}/{}", num, total);

        mBuffer.write(chunk, 4, chunk.length - 4);

        stats.addChunk(chunk.length - 4, num, total, SystemClock.elapsedRealtime());

        if (num != total) {
            setTimeout();
            updateNotification();
            return;
        }

        isWaitingForFile = false;
        final byte[] data = mBuffer.toByteArray();
        mBuffer = new ByteArrayOutputStream();

        if (data.length < 13) {
            LOG.warn("Activity data length of {} is too short", data.length);
            onDamagedFile();
            return;
        }

        final int arrCrc32 = CheckSums.getCRC32(data, 0, data.length - 4);
        final int expectedCrc32 = BLETypeConversions.toUint32(data, data.length - 4);

        if (arrCrc32 != expectedCrc32) {
            LOG.warn(
                    "Invalid activity data checksum: got {}, expected {}",
                    String.format("%08X", arrCrc32),
                    String.format("%08X", expectedCrc32)
            );
            onDamagedFile();
            return;
        }

        stats.endFile(true);

        if (data[7] != 0) {
            LOG.warn(
                    "Unexpected activity payload byte {} at position 7 - parsing might fail",
                    String.format("0x%02X", data[7])
            );
        }

        final byte[] fileIdBytes = Arrays.copyOfRange(data, 0, 7);
        final XiaomiActivityFileId fileId = XiaomiActivityFileId.from(fileIdBytes);

        dumpBytesToExternalStorage(fileId, data);
        getFinishedFiles().onReceived(fileId, data, getCurrentMillis());

        handleFile(fileId, data);

        if (filesTogether.isEmpty()) {
            triggerNextFetch();
            return;
        }
        if (filesTogether.remove(fileId)) {
            openFilesTogether--;
        } else {
            // For example if the device sent it twice
            LOG.warn("Got {}, but did not ask for it", fileId);
        }
        onFileTogetherEnded();
    }

    private void onDamagedFile() {
        XiaomiDeviceReport.of(mHealthService.getSupport().getDevice()).onDamagedFile();
        if (filesTogether.isEmpty()) {
            stats.endFile(false);
            // FIXME this may mess up the order.. maybe we should just abort
            triggerNextFetch();
            return;
        }
        // Its ID can be damaged too, so the file that is missing in the end is the one. It gets a second chance then.
        stats.cancelFile();
        openFilesTogether--;
        onFileTogetherEnded();
    }

    /** Waits for the next file of those that the device was asked for at once, or goes on after the last one. */
    private void onFileTogetherEnded() {
        if (filesTogether.isEmpty()) {
            openFilesTogether = 0;
            triggerNextFetch();
        } else if (openFilesTogether <= 0) {
            retryOneByOne();
        } else {
            mBuffer = new ByteArrayOutputStream();
            isWaitingForFile = true;
            setTimeout();
            updateNotification();
        }
    }

    /** Asks again for the files that did not arrive, but in the way that works with all devices. */
    private void retryOneByOne() {
        LOG.warn("{} files did not arrive after asking for several at once, trying again one by one", filesTogether.size());
        onlyOneByOne = true;
        repeatedFiles += filesTogether.size();
        stats.cancelFile();
        mFetchQueue.addAll(filesTogether);
        filesTogether.clear();
        openFilesTogether = 0;
        triggerNextFetch();
    }

    /** Whether the device can be asked for this file together with others. */
    private boolean canFetchTogether(final XiaomiActivityFileId fileId) {
        // The summary of a workout has to be there before the other files of it. The device chooses the order, so
        // these are always fetched one by one.
        return !onlyOneByOne
                && fileId.getType() == XiaomiActivityFileId.Type.ACTIVITY
                && usesFasterTransfers();
    }

    /** Whether to ask for several files at once, and for a faster connection during the transfer. */
    public boolean usesFasterTransfers() {
        final GBDevice device = mHealthService.getSupport().getDevice();
        return device.getDeviceCoordinator() instanceof XiaomiCoordinator coordinator
                && coordinator.supportsFetchingFilesTogether()
                && XiaomiPreferences.fetchFilesTogether(device);
    }

    private FinishedActivityFiles getFinishedFiles() {
        if (finishedFiles == null) {
            finishedFiles = new FinishedActivityFiles(mHealthService.getSupport().getDevice());
        }
        return finishedFiles;
    }

    /** Reads the data of a complete file with a valid checksum, no matter if it comes from the device or from the phone. */
    private void handleFile(final XiaomiActivityFileId fileId, final byte[] data) {
        if (!XiaomiPreferences.keepActivityDataOnDevice(mHealthService.getSupport().getDevice())) {
            LOG.debug("Acking recorded data {}", fileId);
            // TODO is this too early?
            mHealthService.ackRecordedData(fileId);
            checks().onFileConfirmed(fileId);
        }

        final XiaomiActivityParser activityParser = XiaomiActivityParser.create(fileId, mHealthService.getSupport().getContext());
        if (activityParser == null) {
            LOG.warn("Failed to find parser for {}", fileId);
            checks().onFileParsed(fileId, data, false);
            addToReport(fileId, data, XiaomiDeviceReport.FileResult.NO_PARSER, null);
            return;
        }

        boolean success = false;
        Exception exception = null;
        try {
            success = activityParser.parse(mHealthService.getSupport().getContext(), mHealthService.getSupport().getDevice(), fileId, data);
            if (success) {
                LOG.info("Successfully parsed {}", fileId);
            } else if (data != null && data.length <= 16) {
                // Indoor / no-fix placeholder (13-byte GPS_TRACK shell) — parser already logged
                // the no-samples reason. Avoid the WARN-level "Failed to parse".
                LOG.info("Skipped empty placeholder {}", fileId);
            } else {
                LOG.warn("Failed to parse {}", fileId);
            }
        } catch (final Exception ex) {
            LOG.error("Exception while parsing {}", fileId, ex);
            exception = ex;
        }
        checks().onFileParsed(fileId, data, success);
        addToReport(fileId, data, success ? XiaomiDeviceReport.FileResult.READ : XiaomiDeviceReport.FileResult.NOT_READ, exception);
    }

    private void addToReport(final XiaomiActivityFileId fileId, final byte[] data, final XiaomiDeviceReport.FileResult result,
                             @Nullable final Exception exception) {
        XiaomiDeviceReport.of(mHealthService.getSupport().getDevice()).onFile(fileId, data.length, result, exception);
    }

    private XiaomiBandChecks checks() {
        return mHealthService.getSupport().getBandChecks();
    }

    /**
     * Handles the files that the phone already has and that don't change any more, see {@link FinishedActivityFiles}.
     *
     * @return the files that have to be transferred
     */
    private List<XiaomiActivityFileId> reuseFinishedFiles(final List<XiaomiActivityFileId> fileIds) {
        final GBDevice device = mHealthService.getSupport().getDevice();
        // The others delete a file once they know that it arrived, so they don't send it again anyway
        if (!keepsFiles(device) || !XiaomiPreferences.reuseFinishedFiles(device)) {
            return fileIds;
        }

        // This runs on the thread that also receives the data, so a file that arrives meanwhile has to wait
        final boolean wasWaiting = isWaitingForFile;
        if (wasWaiting) {
            clearTimeout();
        }
        final long startMillis = SystemClock.elapsedRealtime();
        final List<XiaomiActivityFileId> remaining = new ArrayList<>();
        for (final XiaomiActivityFileId fileId : fileIds) {
            if (reusedFiles.contains(fileId)) {
                continue;
            }
            final byte[] data = getFinishedFiles().read(fileId, getRawFile(device, fileId), getCurrentMillis());
            if (data == null) {
                remaining.add(fileId);
                continue;
            }
            LOG.debug("Reading {} from the phone", fileId);
            reusedFiles.add(fileId);
            stats.addReusedFile(getLocalDay(fileId), data.length);
            handleFile(fileId, data);
        }
        phoneMillis += SystemClock.elapsedRealtime() - startMillis;
        if (wasWaiting) {
            setTimeout();
        }
        return remaining;
    }

    /** Whether the device keeps its files after a transfer, and sends all of them each time. */
    private static boolean keepsFiles(final GBDevice device) {
        return XiaomiPreferences.keepActivityDataOnDevice(device)
                || ((XiaomiCoordinator) device.getDeviceCoordinator()).keepsActivityDataAfterSync();
    }

    public void setAwaitingPastResponse(final boolean awaiting) {
        this.awaitingPastResponse = awaiting;
    }

    public void signalComplete() {
        mHealthService.getSupport().setFastConnection(false);
        LOG.debug("Nothing more to fetch");
        final boolean wasFetching = isFetching;
        isFetching = false;
        queueHeld.set(false);
        if (wasFetching) {
            mHealthService.getSupport().getDevice().unsetBusyTask();
            GB.signalActivityDataFinish(mHealthService.getSupport().getDevice());
            finishNotification();
            showTransfer();
            mHealthService.getSupport().getDevice().sendDeviceUpdateIntent(mHealthService.getSupport().getContext());
            mHealthService.sendSleepResult();
            mHealthService.getSupport().requestEventLog();
        }
    }

    public void resumeFetching() {
        if (queueHeld.compareAndSet(true, false)) {
            triggerNextFetch();
        }
    }

    public void fetch(final List<XiaomiActivityFileId> fileIds) {
        if (!isFetching) {
            stats = new TransferStats();
            reusedFiles.clear();
            onlyOneByOne = false;
            largestRequest = 0;
            repeatedFiles = 0;
            phoneMillis = 0;
        }

        // #4305 - ensure unique files
        for (final XiaomiActivityFileId fileId : reuseFinishedFiles(fileIds)) {
            if (!mFetchQueue.contains(fileId) && !filesTogether.contains(fileId)) {
                mFetchQueue.add(fileId);
                stats.announce(getKind(fileId), getLocalDay(fileId), SystemClock.elapsedRealtime());
            } else {
                LOG.warn("Ignoring duplicated file {}", fileId);
            }
        }

        if (!isFetching) {
            // Currently not fetching anything, fetch the next
            isFetching = true;
            final XiaomiSupport support = mHealthService.getSupport();
            final Context context = support.getContext();
            final TransferStats currentStats = stats;
            final GBProgressNotification newNotification = new GBProgressNotification(
                    context, GB.NOTIFICATION_CHANNEL_ID_TRANSFER, support.getDevice().getAliasOrName()
            );
            newNotification.start(
                    R.string.busy_task_fetch_activity_data, 0, 0,
                    (progress, size) -> TransferDetails.getProgress(context, currentStats)
            );
            notification = newNotification;
            support.getDevice().setBusyTask(R.string.busy_task_fetch_activity_data, context);
            support.getDevice().sendDeviceUpdateIntent(support.getContext());
            triggerNextFetch();
        }
    }

    private void triggerNextFetch() {
        clearTimeout();
        isWaitingForFile = false;
        mBuffer = new ByteArrayOutputStream();

        final XiaomiActivityFileId fileId = mFetchQueue.poll();

        if (fileId == null) {
            if (awaitingPastResponse) {
                LOG.debug("Queue empty but awaiting past fetch response, holding signal");
                queueHeld.set(true);
                return;
            }
            signalComplete();
            return;
        }

        setTimeout();
        isWaitingForFile = true;

        final List<XiaomiActivityFileId> together = new ArrayList<>();
        if (canFetchTogether(fileId)) {
            together.add(fileId);
            while (together.size() < MAX_FILES_TOGETHER && mFetchQueue.peek() != null && canFetchTogether(mFetchQueue.peek())) {
                together.add(mFetchQueue.poll());
            }
        }

        largestRequest = Math.max(largestRequest, Math.max(1, together.size()));
        if (together.size() > 1) {
            LOG.debug("Triggering next fetch for {} files at once", together.size());
            filesTogether.addAll(together);
            openFilesTogether = together.size();
            mHealthService.requestRecordedData(together);
        } else {
            LOG.debug("Triggering next fetch for: {}", fileId);
            stats.startFile(getKind(fileId));
            mHealthService.requestRecordedData(fileId);
        }

        // Last, so that a problem with the notification can't stop the transfer
        updateNotification();
    }

    /** Files with the same kind usually have about the same size. */
    private static int getKind(final XiaomiActivityFileId fileId) {
        return fileId.getTypeCode() << 16 | fileId.getSubtypeCode() << 8 | fileId.getDetailTypeCode();
    }

    /** Days since the epoch, in the time zone of the phone. */
    private static long getLocalDay(final XiaomiActivityFileId fileId) {
        final long millis = fileId.getTimestamp().getTime();
        return Math.floorDiv(millis + TimeZone.getDefault().getOffset(millis), DateUtils.DAY_IN_MILLIS);
    }

    private void updateNotification() {
        final GBProgressNotification notification = this.notification;
        final TransferStats stats = this.stats;
        final long estimatedBytes = stats.getEstimatedBytes();
        // The files of today are announced first, and those of the past a moment later. Without them, the transfer
        // looks almost finished, and the progress would jump back.
        if (notification == null || awaitingPastResponse || estimatedBytes <= 0) {
            return;
        }
        final long bytes = stats.getBytes();
        // Not 100% before the end, which would remove the notification
        notification.setTotalSize(Math.max(estimatedBytes, bytes + bytes / 100 + 1));
        notification.setTotalProgress(bytes);
    }

    private void finishNotification() {
        final GBProgressNotification notification = this.notification;
        if (notification != null) {
            this.notification = null;
            notification.finish();
        }
    }

    private void showTransfer() {
        final TransferStats stats = this.stats;
        final GBDevice device = mHealthService.getSupport().getDevice();
        LOG.info(
                "Transfer finished: {} files ({} failed) and {} from the phone, from {} days, {} bytes in {} ms, {} bit/s",
                stats.getFiles(), stats.getFailedFiles(), stats.getReusedFiles(), stats.getDays(),
                stats.getBytes(), stats.getDurationMillis(), stats.getBitsPerSecond()
        );
        TransferDetails.show(mHealthService.getSupport().getContext(), device, stats, keepsFiles(device));
        checks().onTransferFinished(stats, largestRequest, repeatedFiles, phoneMillis);
        XiaomiDeviceReport.of(device).onTransfer(stats, largestRequest, repeatedFiles);
    }

    @Nullable
    public static File getRawFile(final GBDevice device, final XiaomiActivityFileId fileId) {
        try {
            final File exportDirectory = device.getDeviceCoordinator().getWritableExportDirectory(device, true);
            final File targetDir = new File(exportDirectory, "rawFetchOperations");
            final File outputFile = fileId.getOutputFile(targetDir);
            if (!outputFile.isFile()) {
                LOG.warn("Raw bytes not a file: {}", outputFile.getAbsolutePath());
            }
            return outputFile;
        } catch (final Exception e) {
            LOG.error("Failed to build path to raw bytes", e);
        }
        return null;
    }

    protected void dumpBytesToExternalStorage(final XiaomiActivityFileId fileId, final byte[] bytes) {
        try {
            final File outputFile = getRawFile(mHealthService.getSupport().getDevice(), fileId);
            if (outputFile == null) {
                throw new IOException("Failed to get output file");
            }
            final File parentFile = outputFile.getParentFile();
            if (parentFile != null) {
                //noinspection ResultOfMethodCallIgnored
                parentFile.mkdirs();
            }

            final OutputStream outputStream = new FileOutputStream(outputFile);
            outputStream.write(bytes);
            outputStream.close();

            registerActivityFile(mHealthService.getSupport().getDevice(), fileId, outputFile);
        } catch (final Exception e) {
            LOG.error("Failed to dump bytes to storage", e);
        }
    }

    /**
     * Insert / update the XIAOMI_ACTIVITY_FILE row pointing at the on-disk raw bytes.
     * Called from both initial fetch (dump) and dev-options reprocess so registry stays
     * in sync with what's on disk after DB import / restore.
     */
    public static void registerActivityFile(final GBDevice gbDevice,
                                            final XiaomiActivityFileId fileId,
                                            final File outputFile) {
        final Date ts = fileId.getTimestamp();
        if (ts == null) {
            LOG.warn("Skipping activity file registration - null timestamp for {}", fileId);
            return;
        }
        try (DBHandler dbh = GBApplication.acquireDB()) {
            final DaoSession session = dbh.getDaoSession();
            final Device dbDevice = DBHelper.getDevice(gbDevice, session);
            final XiaomiActivityFile entry = new XiaomiActivityFile();
            entry.setDeviceId(dbDevice.getId());
            entry.setTimestamp(ts.getTime() / 1000L);
            entry.setType(fileId.getTypeCode());
            entry.setSubtype(fileId.getSubtypeCode());
            entry.setDetailType(fileId.getDetailTypeCode());
            entry.setTimezone(fileId.getTimezone());
            entry.setVersion(fileId.getVersion());
            entry.setFilePath(outputFile.getAbsolutePath());
            session.getXiaomiActivityFileDao().insertOrReplace(entry);
        } catch (final Exception e) {
            LOG.warn("Failed to register XiaomiActivityFile row for {}", fileId, e);
        }
    }
}
