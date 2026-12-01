package com.socialflux.profile.service;

import com.socialflux.events.EventEnvelope;
import com.socialflux.profile.domain.BlockEdgeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * Mantém a cópia local dos bloqueios a partir de {@code block.created.v1} e {@code block.removed.v1}, publicados pelo
 * social_graph_service. Quem tem bloqueio com quem consulta (em qualquer sentido) não aparece na busca nem tem o perfil
 * aberto: a resposta é o mesmo 404 de "não existe". Os eventos podem chegar fora de ordem: cada bloqueio tem um
 * {@code blockId} UUIDv7 próprio, um {@code removed} deixa um túmulo que barra o {@code created} atrasado do mesmo bloqueio e
 * só vale o bloqueio mais novo do par.
 */
@Service
public class BlockSyncService {

    public static final String BLOCK_CREATED = "block.created.v1";
    public static final String BLOCK_REMOVED = "block.removed.v1";

    private static final Logger log = LoggerFactory.getLogger(BlockSyncService.class);

    private final BlockEdgeRepository blocks;
    private final Clock clock;

    public BlockSyncService(BlockEdgeRepository blocks, Clock clock) {
        this.blocks = blocks;
        this.clock = clock;
    }

    @Transactional
    public void apply(EventEnvelope event) {
        switch (event.type()) {
            case BLOCK_CREATED -> created(event);
            case BLOCK_REMOVED -> removed(event);
            default -> log.debug("Evento ignorado: {}", event.type());
        }
    }

    private void created(EventEnvelope event) {
        JsonNode data = event.data();
        UUID blockId = uuid(data, "blockId", event.aggregateId());
        if (blocks.isRemoved(blockId)) {
            log.debug("Bloqueio {} ignorado: já foi desfeito (created atrasado)", blockId);
            return;
        }
        JsonNode createdAt = data.path("createdAt");
        OffsetDateTime at = createdAt.isMissingNode() || createdAt.isNull()
                ? now() : OffsetDateTime.ofInstant(Instant.parse(createdAt.asString()), ZoneOffset.UTC);
        blocks.upsert(blockId, uuid(data, "blockerId", null), uuid(data, "blockedId", null), at);
        log.info("Bloqueio {} aplicado na cópia local", blockId);
    }

    private void removed(EventEnvelope event) {
        JsonNode data = event.data();
        UUID blockId = uuid(data, "blockId", event.aggregateId());
        blocks.deleteIfBlock(blockId, uuid(data, "blockerId", null), uuid(data, "blockedId", null));
        blocks.markRemoved(blockId, now());
        log.info("Bloqueio {} removido da cópia local", blockId);
    }

    private OffsetDateTime now() {
        return OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static UUID uuid(JsonNode data, String field, UUID fallback) {
        JsonNode node = data.path(field);
        if (node.isMissingNode() || node.isNull()) {
            if (fallback != null) {
                return fallback;
            }
            throw new IllegalArgumentException("Evento de bloqueio sem o campo obrigatório '" + field + "'");
        }
        return UUID.fromString(node.asString());
    }
}
