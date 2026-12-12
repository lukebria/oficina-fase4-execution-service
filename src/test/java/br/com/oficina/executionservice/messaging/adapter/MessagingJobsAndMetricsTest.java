package br.com.oficina.executionservice.messaging.adapter;

import br.com.oficina.executionservice.messaging.application.OutboxRelay;
import br.com.oficina.executionservice.shared.observability.BusinessMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class MessagingJobsAndMetricsTest {

    @Test
    void jobShouldRunTheRelay() throws Exception {
        var relay = mock(OutboxRelay.class);
        var jobsClass = Class.forName("br.com.oficina.executionservice.messaging.adapter.in.scheduling.MessagingJobs");
        var constructor = jobsClass.getDeclaredConstructor(OutboxRelay.class);
        constructor.setAccessible(true);
        var jobs = constructor.newInstance(relay);
        Method relayOutbox = jobsClass.getDeclaredMethod("relayOutbox");
        relayOutbox.setAccessible(true);

        relayOutbox.invoke(jobs);

        verify(relay).relayBatch();
    }

    @Test
    void metricsShouldCountMessagingEvents() {
        var registry = new SimpleMeterRegistry();
        var metrics = new BusinessMetrics(registry);

        metrics.recordOutboxSent("ExecucaoIniciada");
        metrics.recordOutboxFailure("ExecucaoIniciada", false);
        metrics.recordOutboxFailure("ExecucaoIniciada", true);
        metrics.recordCommandReceived("ExecutarServico", "processed");

        assertThat(registry.counter("messaging.outbox.sent", "type", "ExecucaoIniciada").count()).isEqualTo(1);
        assertThat(registry.counter("messaging.outbox.retry", "type", "ExecucaoIniciada").count()).isEqualTo(1);
        assertThat(registry.counter("messaging.outbox.failed", "type", "ExecucaoIniciada").count()).isEqualTo(1);
        assertThat(registry.counter("messaging.command.received", "type", "ExecutarServico", "outcome", "processed").count())
                .isEqualTo(1);
    }
}
