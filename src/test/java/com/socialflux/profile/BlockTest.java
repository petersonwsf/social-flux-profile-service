package com.socialflux.profile;

import com.socialflux.profile.service.BlockMaintenance;
import com.socialflux.profile.support.AbstractProfileTest;
import com.socialflux.profile.support.Http.Response;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bloqueio (cópia local de {@code block.*}): o perfil e a busca de quem tem bloqueio com quem consulta respondem como se o
 * outro não existisse, nos dois sentidos; o próprio perfil e os terceiros não são afetados; desbloquear devolve tudo.
 */
class BlockTest extends AbstractProfileTest {

    @Autowired
    private BlockMaintenance maintenance;

    private static String tag() {
        return "b" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private List<String> usernames(Response response) {
        return response.jsonList().stream().map(m -> (String) m.get("username")).toList();
    }

    private int profileStatus(Account viewer, Account target) {
        return http().get("/api/usuarios?username=" + target.username(), viewer.token()).status();
    }

    @Test
    void blockedUsersCannotOpenEachOthersProfileInEitherDirection() {
        Account ana = createActive(uniqueUsername());
        Account bia = createActive(uniqueUsername());
        Account carol = createActive(uniqueUsername());
        block(ana, bia);

        assertThat(profileStatus(ana, bia)).isEqualTo(404);
        assertThat(profileStatus(bia, ana)).isEqualTo(404);
        assertThat(http().get("/api/usuarios?id=" + bia.id(), ana.token()).status()).isEqualTo(404);
        assertThat(http().get("/api/usuarios?id=" + ana.id(), bia.token()).status()).isEqualTo(404);
        // Terceiros e o próprio perfil não são afetados.
        assertThat(profileStatus(carol, ana)).isEqualTo(200);
        assertThat(profileStatus(carol, bia)).isEqualTo(200);
        assertThat(profileStatus(ana, ana)).isEqualTo(200);
        assertThat(http().get("/api/usuarios/me", ana.token()).status()).isEqualTo(200);
    }

    @Test
    void theBlockedProfileIs404IdenticalToAMissingUser() {
        Account ana = createActive(uniqueUsername());
        Account bia = createActive(uniqueUsername());
        block(ana, bia);

        Response blocked = http().get("/api/usuarios?id=" + bia.id(), ana.token());
        Response missing = http().get("/api/usuarios?id=" + UUID.randomUUID(), ana.token());

        assertThat(blocked.status()).isEqualTo(404);
        assertThat(blocked.body()).isEqualTo(missing.body());
        assertThat(http().get("/api/usuarios?id=" + ana.id(), bia.token()).body()).isEqualTo(missing.body());
    }

    @Test
    void searchHidesTheOtherSideInBothDirectionsButStillFillsTheResults() {
        String tag = tag();
        Account ana = createActive(tag + "ana");
        Account bia = createActive(tag + "bia");
        Account carol = createActive(tag + "carol");
        block(ana, bia);

        assertThat(usernames(http().get("/api/usuarios/search?search=" + tag, ana.token())))
                .containsExactlyInAnyOrder(ana.username(), carol.username());
        assertThat(usernames(http().get("/api/usuarios/search?search=" + tag, bia.token())))
                .containsExactlyInAnyOrder(bia.username(), carol.username());
        assertThat(usernames(http().get("/api/usuarios/search?search=" + tag, carol.token())))
                .containsExactlyInAnyOrder(ana.username(), bia.username(), carol.username());
    }

    @Test
    void theSearchLimitCountsOnlyVisibleResults() {
        String tag = tag();
        Account viewer = createActive(tag + "00");
        Account blocked = createActive(tag + "01");
        block(viewer, blocked);
        for (int i = 2; i < 13; i++) {
            createActive(tag + String.format("%02d", i));
        }

        List<String> found = usernames(http().get("/api/usuarios/search?search=" + tag, viewer.token()));

        assertThat(found).hasSize(10).doesNotContain(blocked.username());
    }

    @Test
    void unblockingRestoresTheProfileAndABlockInTheOtherDirectionStillHides() {
        Account ana = createActive(uniqueUsername());
        Account bia = createActive(uniqueUsername());
        UUID first = block(ana, bia);
        UUID second = block(bia, ana);

        unblock(first, ana, bia);
        assertThat(profileStatus(ana, bia)).as("o bloqueio da bia continua").isEqualTo(404);

        unblock(second, bia, ana);
        assertThat(profileStatus(ana, bia)).isEqualTo(200);
        assertThat(profileStatus(bia, ana)).isEqualTo(200);
    }

    @Test
    void outOfOrderDuplicateAndUnknownEventsAreHandled() {
        Account ana = createActive(uniqueUsername());
        Account bia = createActive(uniqueUsername());
        UUID older = newBlockId();
        UUID newer = newBlockId();

        // removed ANTES do created do mesmo bloqueio: o created atrasado não recria o bloqueio (túmulo)
        blockEvents.handle(blockEventJson(UUID.randomUUID(), "block.removed.v1", older, ana.id(), bia.id(), null));
        blockEvents.handle(blockEventJson(UUID.randomUUID(), "block.created.v1", older, ana.id(), bia.id(), Instant.now()));
        assertThat(profileStatus(ana, bia)).isEqualTo(200);

        // um bloqueio mais novo vale; o created do mais antigo chegando depois não o substitui; o removed do antigo não o derruba
        blockEvents.handle(blockEventJson(UUID.randomUUID(), "block.created.v1", newer, ana.id(), bia.id(), Instant.now()));
        UUID oldest = new UUID(older.getMostSignificantBits() - (1L << 16), older.getLeastSignificantBits());
        blockEvents.handle(blockEventJson(UUID.randomUUID(), "block.created.v1", oldest, ana.id(), bia.id(), Instant.now()));
        blockEvents.handle(blockEventJson(UUID.randomUUID(), "block.removed.v1", oldest, ana.id(), bia.id(), null));
        assertThat(profileStatus(ana, bia)).isEqualTo(404);
        assertThat(jdbc.sql("select block_id from block_edge where blocker_id = :a").param("a", ana.id())
                .query(UUID.class).single()).isEqualTo(newer);

        // mensagem duplicada (mesmo id) e tipo desconhecido: sem efeito nem erro
        String duplicate = blockEventJson(UUID.randomUUID(), "block.removed.v1", newer, ana.id(), bia.id(), null);
        blockEvents.handle(duplicate);
        blockEvents.handle(duplicate);
        blockEvents.handle(blockEventJson(UUID.randomUUID(), "block.surprise.v1", UUID.randomUUID(), ana.id(), bia.id(), null));
        assertThat(profileStatus(ana, bia)).isEqualTo(200);
    }

    @Test
    void theInternalRoutesAreNotAffectedByTheBlock() {
        Account ana = createActive(uniqueUsername());
        Account bia = createActive(uniqueUsername());
        block(ana, bia);

        // Rotas internas (serviço a serviço) não têm "quem consulta": o bloqueio não as afeta.
        assertThat(http().send("GET", "/internal/profiles/" + bia.id(), null, serviceToken("profiles:read")).status())
                .isEqualTo(200);
    }

    @Test
    void deletingAnAccountRemovesItsBlocksAndOldTombstonesArePruned() {
        Account ana = createActive(uniqueUsername());
        Account bia = createActive(uniqueUsername());
        Account carol = createActive(uniqueUsername());
        block(ana, bia);
        block(carol, ana);
        UUID oldTombstone = UUID.randomUUID();
        jdbc.sql("insert into block_removed (block_id, removed_at) values (:id, now() - interval '8 days')")
                .param("id", oldTombstone).update();

        publishAccountEvent("account.deleted.v1", ana.id());

        assertThat(jdbc.sql("select count(*) from block_edge where blocker_id = :id or blocked_id = :id")
                .param("id", ana.id()).query(Long.class).single()).isZero();
        assertThat(maintenance.pruneTombstones()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.sql("select count(*) from block_removed where block_id = :id").param("id", oldTombstone)
                .query(Long.class).single()).isZero();
    }
}
