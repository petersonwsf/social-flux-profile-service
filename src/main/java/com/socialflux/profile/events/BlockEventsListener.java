package com.socialflux.profile.events;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/** Listener da fila de bloqueios: só converte a mensagem em texto e delega ao {@link BlockEventHandler}. */
@Component
@ConditionalOnProperty(prefix = "socialflux.events", name = "enabled", havingValue = "true")
public class BlockEventsListener {

    private final BlockEventHandler handler;

    public BlockEventsListener(BlockEventHandler handler) {
        this.handler = handler;
    }

    @RabbitListener(queues = Amqp.BLOCK_QUEUE)
    void onMessage(Message message) {
        handler.handle(new String(message.getBody(), StandardCharsets.UTF_8));
    }
}
