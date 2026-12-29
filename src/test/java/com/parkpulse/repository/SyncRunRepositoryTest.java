package com.parkpulse.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.domain.SyncStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class SyncRunRepositoryTest {

    @Autowired
    private SyncRunRepository syncRunRepository;

    @Test
    void shouldQueryLatestRunsBySourceTypeAndStatus() {
        Instant t1 = Instant.parse("2026-12-17T12:00:00Z");
        Instant t2 = Instant.parse("2026-12-17T13:00:00Z");

        SyncRun adRun = new SyncRun(SourceType.AD, t1);
        adRun.finish(SyncStatus.SUCCESS, 100, 0, null, t1.plusSeconds(30));
        syncRunRepository.saveAndFlush(adRun);

        SyncRun dnsRun = new SyncRun(SourceType.DNS, t2);
        syncRunRepository.saveAndFlush(dnsRun);

        assertThat(syncRunRepository.findTop10ByOrderByStartedAtDesc())
                .hasSize(2)
                .extracting(SyncRun::getSourceType)
                .containsExactly(SourceType.DNS, SourceType.AD);
        assertThat(syncRunRepository.findBySourceTypeOrderByStartedAtDesc(SourceType.AD)).hasSize(1);
        assertThat(syncRunRepository.findByStatus(SyncStatus.RUNNING)).hasSize(1);
        assertThat(syncRunRepository.findByStatus(SyncStatus.SUCCESS)).hasSize(1);
    }
}
