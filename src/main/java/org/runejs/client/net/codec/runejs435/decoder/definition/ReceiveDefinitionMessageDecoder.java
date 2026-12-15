package org.runejs.client.net.codec.runejs435.decoder.definition;

import org.runejs.client.message.inbound.definition.ReceiveDefinitionMessage;
import org.runejs.client.net.IncomingPackets;
import org.runejs.client.net.PacketBuffer;
import org.runejs.client.net.codec.MessageDecoder;

/**
 * Decodes {@link ReceiveDefinitionMessage}s: a type byte, an unsigned short id, then the definition's bytes to the
 * end of the packet.
 */
public class ReceiveDefinitionMessageDecoder implements MessageDecoder<ReceiveDefinitionMessage> {
    @Override
    public ReceiveDefinitionMessage decode(PacketBuffer buffer) {
        int type = buffer.getUnsignedByte();
        int id = buffer.getUnsignedShortBE();
        byte[] data = new byte[IncomingPackets.incomingPacketSize - 3];
        buffer.getBytes(data.length, 0, data);
        return new ReceiveDefinitionMessage(type, id, data);
    }
}
