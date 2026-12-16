package org.runejs.client.net.codec.runejs435.decoder.audio;

import org.runejs.client.message.inbound.audio.PlayQuickSongInboundMessage;
import org.runejs.client.net.PacketBuffer;
import org.runejs.client.net.codec.MessageDecoder;

/**
 * Decodes the PlayQuickSong message: a jingle from the jingle archive, and how long it plays (ms) before the client
 * goes back to the song it was playing. The layout is the 435 client's own: the length as a big-endian medium, then
 * the jingle id as a big-endian short.
 */
public class PlayQuickSongMessageDecoder implements MessageDecoder<PlayQuickSongInboundMessage> {
    @Override
    public PlayQuickSongInboundMessage decode(PacketBuffer buffer) {
        int songTimeout = buffer.getMediumBE();
        int songId = buffer.getUnsignedShortBE();
        if (songId == 65535)
            songId = -1;

        return new PlayQuickSongInboundMessage(songId, songTimeout);
    }
}
