package br.com.oficina.executionservice.messaging.domain;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxMessageTest {
    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");

    private OutboxMessage pending() {
        return OutboxMessage.pending(UUID.randomUUID(), Destination.OS_SAGA_REPLIES, "GerarOrcamento",
                UUID.randomUUID(), "grupo", "corr", null, "{}", NOW);
    }

    @Test
    void pendingShouldBeReadyImmediately() {
        var message = pending();

        assertThat(message.getMessageId()).isNotNull();
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(message.getAttempts()).isZero();
        assertThat(message.getNextAttemptAt()).isEqualTo(NOW);
        assertThat(message.getCreatedAt()).isEqualTo(NOW);
        assertThat(message.getSentAt()).isNull();
    }

    @Test
    void markSentShouldRecordAttemptAndKeepLastErrorAsHistory() {
        var message = pending();
        message.registerFailure("timeout", NOW, 10);

        message.markSent(NOW.plusSeconds(5));

        assertThat(message.getStatus()).isEqualTo(OutboxStatus.SENT);
        assertThat(message.getSentAt()).isEqualTo(NOW.plusSeconds(5));
        assertThat(message.getAttempts()).isEqualTo(2);
        assertThat(message.getLastError()).isEqualTo("timeout");
    }

    @Test
    void registerFailureShouldScheduleRetryWithExponentialBackoff() {
        var message = pending();

        message.registerFailure("erro 1", NOW, 10);
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(message.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(2));

        message.registerFailure("erro 2", NOW, 10);
        assertThat(message.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(4));
        assertThat(message.getLastError()).isEqualTo("erro 2");
    }

    @Test
    void registerFailureShouldGiveUpAtMaxAttempts() {
        var message = pending();

        message.registerFailure("erro", NOW, 2);
        message.registerFailure("erro", NOW, 2);

        assertThat(message.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(message.getAttempts()).isEqualTo(2);
    }

    @Test
    void registerFailureShouldTruncateLongErrors() {
        var message = pending();

        message.registerFailure("x".repeat(5000), NOW, 10);

        assertThat(message.getLastError()).hasSize(2000);
    }

    @Test
    void backoffShouldBeCappedAtFiveMinutes() {
        assertThat(OutboxMessage.backoff(1)).isEqualTo(Duration.ofSeconds(2));
        assertThat(OutboxMessage.backoff(8)).isEqualTo(Duration.ofSeconds(256));
        assertThat(OutboxMessage.backoff(9)).isEqualTo(Duration.ofMinutes(5));
        assertThat(OutboxMessage.backoff(500)).isEqualTo(Duration.ofMinutes(5));
    }
}
