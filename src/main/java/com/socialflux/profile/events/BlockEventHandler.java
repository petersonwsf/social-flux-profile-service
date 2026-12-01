package com.socialflux.profile.events;

import com.socialflux.events.EventEnvelope;
import com.socialflux.events.Inbox;
import com.socialflux.profile.service.BlockSyncService;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Reage aos eventos {@code block.*} do social_graph_service. Idempotente (inbox) e tolerante a tipos desconhecidos. */
@Component
public class BlockEventHandler {

    private final BlockSyncService blocks;
    private final Inbox inbox;
    private final JsonMapper mapper;

    public BlockEventHandler(BlockSyncService blocks, Inbox inbox, JsonMapper mapper) {
        this.blocks = blocks;
        this.inbox = inbox;
        this.mapper = mapper;
    }

    public void handle(String json) {
        EventEnvelope event = EventEnvelope.parse(mapper, json);
        inbox.once(event, () -> blocks.apply(event));
    }
}
