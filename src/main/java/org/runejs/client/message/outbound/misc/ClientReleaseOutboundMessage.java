package org.runejs.client.message.outbound.misc;

import org.runejs.client.message.OutboundMessage;

/**
 * Sent once, right after logging in: the release's version, so a server that needs a newer client can tell the player
 * to update, and the client's feature bits, so a server sends only packets the client can read. Every build sends it
 * (a development build with version 0). A RuneJS addition to the 435 protocol (opcode 200).
 */
public class ClientReleaseOutboundMessage implements OutboundMessage {
    /** The release version in the low 16 bits (0 for a development build), {@code Configuration.FEATURES} above. */
    public final int version;

    public ClientReleaseOutboundMessage(int version) {
        this.version = version;
    }
}
