package org.runejs.client.message.outbound.misc;

import org.runejs.client.message.OutboundMessage;

/**
 * Sent once, right after a release build logs in: the release's version, so a server that needs a newer client can
 * tell the player to update. A development build sends nothing. A RuneJS addition to the 435 protocol (opcode 200).
 */
public class ClientReleaseOutboundMessage implements OutboundMessage {
    public final int version;

    public ClientReleaseOutboundMessage(int version) {
        this.version = version;
    }
}
