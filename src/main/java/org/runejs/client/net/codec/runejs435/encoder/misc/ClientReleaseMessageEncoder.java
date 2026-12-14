package org.runejs.client.net.codec.runejs435.encoder.misc;

import org.runejs.client.message.outbound.misc.ClientReleaseOutboundMessage;
import org.runejs.client.net.OutgoingPackets;
import org.runejs.client.net.PacketBuffer;
import org.runejs.client.net.codec.MessageEncoder;

public class ClientReleaseMessageEncoder implements MessageEncoder<ClientReleaseOutboundMessage> {
    @Override
    public PacketBuffer encode(ClientReleaseOutboundMessage message) {
        PacketBuffer buffer = OutgoingPackets.openFixedSizePacket(4, 200);

        buffer.putIntBE(message.version);

        return buffer;
    }
}
