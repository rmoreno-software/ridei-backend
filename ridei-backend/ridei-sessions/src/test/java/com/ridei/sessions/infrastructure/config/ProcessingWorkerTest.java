package com.ridei.sessions.infrastructure.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ridei.sessions.domain.exception.ExternalServiceUnavailableException;
import com.ridei.sessions.infrastructure.adapter.out.http.UpstreamUnauthorizedException;

class ProcessingWorkerTest {

    @Test
    @DisplayName("END-100 i pla §0.10 — identity o circuits caiguts, o el token de servei rebutjat, es reintenten; la resta s'aparca")
    void classifiesFailures() {
        assertThat(ProcessingWorker.isTransient(new ExternalServiceUnavailableException("The identity service", null))).isTrue();
        assertThat(ProcessingWorker.isTransient(new ExternalServiceUnavailableException("The circuits catalog", null))).isTrue();
        assertThat(ProcessingWorker.isTransient(new UpstreamUnauthorizedException())).isTrue();
        assertThat(ProcessingWorker.isTransient(new IllegalStateException("bug"))).isFalse();
    }
}
