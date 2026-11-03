package fi.mstahv.sensorhub.keys;

import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import fi.mstahv.sensorhub.protocol.DeviceMeasurement;
import fi.mstahv.sensorhub.protocol.PacketDecoder;
import fi.mstahv.sensorhub.protocol.SealedPacket;

/**
 * Turns a datagram into a measurement, deciding first whether to believe it.
 *
 * <p>Three rules, applied before anything is stored:
 *
 * <ol>
 * <li><b>A sealed packet must open</b> under the device's current key or its
 * pending one. One that opens under the pending key is the new firmware's first
 * word: the key becomes current and the old firmware's packets stop opening.
 * <li><b>It must be newer than the last one accepted</b> — by epoch, then by
 * sequence — or it is a recording being played back.
 * <li><b>A device that seals does not get to stop.</b> Once it has a current
 * key, plain packets under its identifier are refused; otherwise anybody could
 * simply send a version 2 packet in its name, and the sealing would protect
 * nothing. A plain rebuild forgets the keys, which is how a device returns to
 * plain packets legitimately.
 * </ol>
 *
 * <p>Every refusal is an {@link IllegalArgumentException}, the same as a
 * malformed packet: the receiver logs it as an invalid packet, and that is all a
 * forged or replayed one deserves.
 */
@Service
public class PacketOpener {

    private final DeviceKeyRepository keys;

    PacketOpener(DeviceKeyRepository keys) {
        this.keys = keys;
    }

    /**
     * @throws IllegalArgumentException if the packet is malformed, cannot be
     *         opened, is a replay, or is a plain packet from a sealing device
     */
    @Transactional
    public DeviceMeasurement open(byte[] data, int length, Instant receivedAt) {
        if (length > 0 && Byte.toUnsignedInt(data[0]) == SealedPacket.VERSION) {
            return openSealed(data, length, receivedAt);
        }
        DeviceMeasurement plain = PacketDecoder.decode(data, length, receivedAt);
        keys.findByDeviceId(DeviceKeys.normalise(plain.deviceId()))
                .filter(row -> row.getCurrentKey() != null)
                .ifPresent(row -> {
                    throw new IllegalArgumentException("Plain packet for " + plain.deviceId()
                            + ", which seals its packets; refused");
                });
        return plain;
    }

    private DeviceMeasurement openSealed(byte[] data, int length, Instant receivedAt) {
        SealedPacket.Header header = SealedPacket.header(data, length);
        DeviceKey row = keys.findByDeviceId(DeviceKeys.normalise(header.deviceId()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Sealed packet for " + header.deviceId() + ", which has no key"));

        byte[] body = row.getCurrentKey() == null ? null
                : SealedPacket.open(row.getCurrentKey(), data, length);
        if (body != null) {
            if (!isNewer(header, row)) {
                throw new IllegalArgumentException("Replayed packet for " + header.deviceId()
                        + ": epoch " + header.epoch() + " sequence " + header.sequence()
                        + " is not after epoch " + row.getLastEpoch()
                        + " sequence " + row.getLastSequence());
            }
        } else {
            body = row.getPendingKey() == null ? null
                    : SealedPacket.open(row.getPendingKey(), data, length);
            if (body == null) {
                throw new IllegalArgumentException("Sealed packet for " + header.deviceId()
                        + " does not open with its key");
            }
            /*
               The newest build has reported. Its epochs start again from wherever
               its flash says, so the old key's counters mean nothing to it.
            */
            row.promotePending(receivedAt);
        }

        DeviceMeasurement measurement =
                PacketDecoder.decodeBody(header.deviceId(), header.sequence(), body, receivedAt);
        row.accepted(header.epoch(), header.sequence());
        return measurement;
    }

    /** Strictly after the last accepted packet: by epoch first, then by sequence. */
    static boolean isNewer(SealedPacket.Header header, DeviceKey row) {
        if (row.getLastEpoch() == null) {
            return true;
        }
        if (header.epoch() != row.getLastEpoch()) {
            return header.epoch() > row.getLastEpoch();
        }
        return header.sequence() > row.getLastSequence();
    }
}
