package org.runejs.client.message.handler.rs435.definition;

import org.runejs.client.cache.def.ItemDefinition;
import org.runejs.client.message.handler.MessageHandler;
import org.runejs.client.message.inbound.definition.ReceiveDefinitionMessage;

/**
 * Keeps a definition the server sent, so it is used instead of the cache's from now on, and drops whatever was drawn
 * from the old one.
 */
public class ReceiveDefinitionMessageHandler implements MessageHandler<ReceiveDefinitionMessage> {
    @Override
    public void handle(ReceiveDefinitionMessage message) {
        if (message.type == ReceiveDefinitionMessage.ITEM) {
            ItemDefinition.override(message.id, message.data);
        }
    }
}
