package com.socialflux.profile.events;

import com.socialflux.events.EventQueues;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Filas de consumo deste serviço. O exchange {@code topic} compartilhado ({@code socialflux.events}) e a fila de
 * mensagens mortas são declarados pela biblioteca {@code socialflux-events}; aqui só as filas do profile e as ligações.
 * <p>Routing keys = tipo do evento (ex.: {@code profile.updated.v1}, {@code account.registered.v1}).
 */
@Configuration
@ConditionalOnProperty(prefix = "socialflux.events", name = "enabled", havingValue = "true")
public class Amqp {

    public static final String ACCOUNT_QUEUE = "profile-service.account-events";
    public static final String BLOCK_QUEUE = "profile-service.block-events";

    /** Eventos da conta (cadastro/exclusão) publicados pelo authentication_service. */
    @Bean
    Queue accountQueue() {
        return EventQueues.durable(ACCOUNT_QUEUE);
    }

    @Bean
    Binding accountBinding(@Qualifier("accountQueue") Queue accountQueue,
                           @Qualifier(EventQueues.EXCHANGE_BEAN) TopicExchange exchange) {
        return EventQueues.bind(accountQueue, exchange, "account.#");
    }

    /** Bloqueios entre usuários (criar/desfazer) publicados pelo social_graph_service: escondem o perfil e a busca. */
    @Bean
    Queue blockQueue() {
        return EventQueues.durable(BLOCK_QUEUE);
    }

    @Bean
    Binding blockBinding(@Qualifier("blockQueue") Queue blockQueue,
                         @Qualifier(EventQueues.EXCHANGE_BEAN) TopicExchange exchange) {
        return EventQueues.bind(blockQueue, exchange, "block.#");
    }

}
