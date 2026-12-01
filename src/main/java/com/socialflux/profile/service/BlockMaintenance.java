package com.socialflux.profile.service;

import com.socialflux.events.logging.CorrelationId;
import com.socialflux.profile.domain.BlockEdgeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** Poda, a cada hora, os túmulos de bloqueios desfeitos com mais de 7 dias (um {@code created} atrasado não chega mais tarde que isso). */
@Component
public class BlockMaintenance {

    private static final Logger log = LoggerFactory.getLogger(BlockMaintenance.class);
    static final Duration TOMBSTONE_RETENTION = Duration.ofDays(7);

    private final BlockEdgeRepository blocks;
    private final Clock clock;

    public BlockMaintenance(BlockEdgeRepository blocks, Clock clock) {
        this.blocks = blocks;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT10M")
    public void runScheduled() {
        try (CorrelationId.Scope ignored = CorrelationId.open(null)) {   // cada rodada ganha o próprio id nos logs
            int removed = pruneTombstones();
            if (removed > 0) {
                log.info("Rotina 'poda de túmulos de bloqueio' removeu {} registro(s)", removed);
            }
        } catch (RuntimeException e) {
            log.warn("Rotina de manutenção 'poda de túmulos de bloqueio' falhou (tentará de novo na próxima rodada): {}", e.toString());
        }
    }

    public int pruneTombstones() {
        return blocks.pruneRemovedBefore(OffsetDateTime.ofInstant(clock.instant().minus(TOMBSTONE_RETENTION), ZoneOffset.UTC));
    }
}
