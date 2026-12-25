package nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.bluetooth.BluetoothGattCharacteristic;
import android.os.Looper;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.btle.AbstractBTLESingleDeviceSupport;
import nodomain.freeyourgadget.gadgetbridge.service.btle.TransactionBuilder;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.activity.XiaomiActivityFileFetcher;
import nodomain.freeyourgadget.gadgetbridge.service.devices.xiaomi.services.XiaomiHealthService;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * Drives {@link XiaomiBleProtocolV2} with transaction builders that record what would be written to
 * the band, in the order in which the transactions are queued.
 */
public class XiaomiBleProtocolV2Test extends TestBase {
    /// Reply of a Smart Band 9 Active: tx window 3, send timeout 16000 ms.
    private static final String SESSION_CONFIG = "A5A502001600232F0201030003000902020000800302000300040200803E";
    private static final long SEND_TIMEOUT_MILLIS = 16_000L;

    /// Data packets in the order they were queued.
    private final List<byte[]> written = new ArrayList<>();
    /// Parts of an upload that were reported as sent.
    private final List<Integer> reported = new ArrayList<>();
    private XiaomiSupport xiaomiSupport;
    private XiaomiBleProtocolV2 protocol;

    @Before
    @Override
    public void setUp() throws Exception {
        super.setUp();

        final XiaomiAuthService authService = mock(XiaomiAuthService.class);
        when(authService.encryptV2(any())).thenAnswer(invocation -> invocation.getArgument(0));
        final XiaomiHealthService healthService = mock(XiaomiHealthService.class);
        when(healthService.getActivityFetcher()).thenReturn(mock(XiaomiActivityFileFetcher.class));
        xiaomiSupport = mock(XiaomiSupport.class);
        when(xiaomiSupport.getAuthService()).thenReturn(authService);
        when(xiaomiSupport.getHealthService()).thenReturn(healthService);
        when(xiaomiSupport.getDevice()).thenReturn(mock(GBDevice.class));

        final AbstractBTLESingleDeviceSupport commsSupport = mock(AbstractBTLESingleDeviceSupport.class);
        when(commsSupport.getCharacteristic(any())).thenReturn(mock(BluetoothGattCharacteristic.class));
        when(commsSupport.createTransactionBuilder(anyString()))
                .thenAnswer(invocation -> recordingBuilder(invocation.getArgument(0)));

        final XiaomiBleSupport bleSupport = mock(XiaomiBleSupport.class);
        when(bleSupport.getXiaomiSupport()).thenReturn(xiaomiSupport);
        when(bleSupport.getCommsSupport()).thenReturn(commsSupport);

        protocol = new XiaomiBleProtocolV2(bleSupport);
        Assert.assertTrue(protocol.initializeDevice(recordingBuilder("initialize device")));
    }

    private TransactionBuilder recordingBuilder(final String taskName) {
        final List<byte[]> frames = new ArrayList<>();
        final TransactionBuilder builder = mock(TransactionBuilder.class);
        when(builder.getTaskName()).thenReturn(taskName);
        when(builder.writeChunkedData(any(), any(), anyInt())).thenAnswer(invocation -> {
            frames.add(invocation.getArgument(1));
            return builder;
        });
        doAnswer(invocation -> {
            written.addAll(frames);
            return null;
        }).when(builder).queue();
        return builder;
    }

    private void sendPackets(final int count) {
        for (int i = 0; i < count; i++) {
            final int part = i;
            protocol.sendDataChunk("part " + part, new byte[]{(byte) part}, new XiaomiSendCallback() {
                @Override
                public void onSend() {
                    reported.add(part);
                }

                @Override
                public void onNack() {
                }
            });
        }
    }

    /** Feeds bytes from the band the way the receive buffer does, one packet at a time. */
    private void receive(final String hex) {
        byte[] buffer = GB.hexStringToByteArray(hex);
        while (buffer.length > 0) {
            final AbstractXiaomiSppProtocol.ParseResult result = protocol.processPacket(buffer);
            Assert.assertEquals(AbstractXiaomiSppProtocol.ParseResult.Status.Complete, result.status);
            buffer = Arrays.copyOfRange(buffer, result.packetSize, buffer.length);
        }
    }

    private void receiveAck(final int sequenceNumber) {
        receive(String.format("A5A501%02X00000000", sequenceNumber));
    }

    private void receiveNack(final int expectedSequenceNumber) {
        receive(String.format("A5A500%02X00000000", expectedSequenceNumber));
    }

    private static void waitFor(final long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    /** Asserts the sequence numbers of the packets written since the last call. */
    private void assertWritten(final Integer... sequenceNumbers) {
        final List<Integer> actual = new ArrayList<>();
        for (final byte[] frame : written) {
            actual.add(frame[3] & 0xff);
        }
        Assert.assertEquals(Arrays.asList(sequenceNumbers), actual);
        written.clear();
    }

    @Test
    public void keepsWithinTheWindowOfTheBand() {
        receive(SESSION_CONFIG);

        sendPackets(8);
        assertWritten(0, 1, 2);

        receiveAck(0);
        assertWritten(3);

        // acks are cumulative
        receiveAck(3);
        assertWritten(4, 5, 6);

        receiveAck(6);
        assertWritten(7);
    }

    @Test
    public void sendsRightAwayWithoutAWindowFromTheBand() {
        sendPackets(5);

        assertWritten(0, 1, 2, 3, 4);
    }

    @Test
    public void keepsTheSequenceAcrossTheWrapAround() {
        receive(SESSION_CONFIG);

        sendPackets(300);
        for (int i = 0; i < 300; i++) {
            receiveAck(i & 0xff);
        }

        Assert.assertEquals(300, written.size());
        for (int i = 0; i < 300; i++) {
            Assert.assertEquals(i & 0xff, written.get(i)[3] & 0xff);
        }
    }

    @Test
    public void resendsOncePerGapAfterNacks() {
        receive(SESSION_CONFIG);
        sendPackets(4);
        assertWritten(0, 1, 2);

        // packet 1 got lost: 0 has arrived, which makes room for 3
        receiveNack(1);
        assertWritten(3, 1, 2, 3);

        receiveNack(1);
        assertWritten();
    }

    @Test
    public void resendsAfterTheSendTimeoutOfTheBand() {
        receive(SESSION_CONFIG);
        sendPackets(4);
        assertWritten(0, 1, 2);

        waitFor(SEND_TIMEOUT_MILLIS - 1);
        assertWritten();
        waitFor(1);
        assertWritten(0, 1, 2);

        receiveAck(2);
        assertWritten(3);
        receiveAck(3);
        waitFor(5 * SEND_TIMEOUT_MILLIS);
        assertWritten();
    }

    @Test
    public void sendsNothingAfterTheLinkIsLost() {
        receive(SESSION_CONFIG);
        sendPackets(5);
        assertWritten(0, 1, 2);

        protocol.onDisconnected();

        waitFor(5 * SEND_TIMEOUT_MILLIS);
        receiveAck(2);
        sendPackets(1);
        waitFor(5 * SEND_TIMEOUT_MILLIS);
        assertWritten();
    }

    @Test
    public void reportsAChunkOnceItIsWritten() {
        receive(SESSION_CONFIG);

        sendPackets(5);
        Assert.assertEquals(Arrays.asList(0, 1, 2), reported);

        receiveAck(1);
        Assert.assertEquals(Arrays.asList(0, 1, 2, 3, 4), reported);
    }

    @Test
    public void waitsOnceForTheFirstCommandsAfterTheLogin() {
        protocol.onAuthSuccess();
        waitFor(XiaomiBleProtocolV2.FIRST_COMMANDS_TIMEOUT_MILLIS - 1);
        verify(xiaomiSupport, never()).onFirstCommandsTimeout();

        waitFor(60_000);
        verify(xiaomiSupport, times(1)).onFirstCommandsTimeout();
    }

    @Test
    public void doesNotWaitOnceTheConnectionIsGone() {
        protocol.onAuthSuccess();
        protocol.onDisconnected();

        waitFor(60_000);
        verify(xiaomiSupport, never()).onFirstCommandsTimeout();
    }
}
