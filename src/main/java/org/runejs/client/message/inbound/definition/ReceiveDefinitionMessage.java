package org.runejs.client.message.inbound.definition;

import org.runejs.client.message.InboundMessage;

/**
 * A definition the server sends while the game runs: an item (or later an NPC or an object) that is not in the cache
 * this client loaded, or one that has changed. The data is the same opcode stream the cache file would hold.
 */
public class ReceiveDefinitionMessage implements InboundMessage {
    /** What kind of definition: {@link #ITEM}. */
    public final int type;
    public final int id;
    public final byte[] data;

    public static final int ITEM = 0;

    public ReceiveDefinitionMessage(int type, int id, byte[] data) {
        this.type = type;
        this.id = id;
        this.data = data;
    }
}
