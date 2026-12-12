package net.messeb.tablewise.infrastructure.fallback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.messeb.tablewise.domain.reservation.Channel;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import net.messeb.tablewise.domain.reservation.RiskScore;
import net.messeb.tablewise.application.port.NoShowRiskModel;
import net.messeb.tablewise.infrastructure.fallback.CapabilityRegistry.CapabilityStatus;
import net.messeb.tablewise.infrastructure.fallback.CapabilityRegistry.Provider;
import java.time.Clock;
import org.junit.jupiter.api.Test;

class FallbackProxyTest {

    private static final NoShowRiskFactors FEATURES = new NoShowRiskFactors(2, 10, 19, 3, Channel.WEB, 0, 0);
    private final CapabilityRegistry registry = new CapabilityRegistry(Clock.systemUTC());
    private final NoShowRiskModel local = f -> RiskScore.of(0.1);
    private final NoShowRiskModel failing = f -> {
        throw new IllegalStateException("endpoint down");
    };

    @Test
    void usesPrimaryWhenItWorks() {
        NoShowRiskModel proxy = FallbackProxy.create(NoShowRiskModel.class, Capability.RISK_SCORING, f -> RiskScore.of(0.9), local, true, registry);

        assertThat(proxy.score(FEATURES).probability()).isEqualTo(0.9);
        assertThat(status().lastProvider()).isEqualTo(Provider.DATABRICKS);
        assertThat(status().databricksCalls()).isEqualTo(1);
    }

    @Test
    void fallsBackToLocalAndRecordsTheError() {
        NoShowRiskModel proxy = FallbackProxy.create(NoShowRiskModel.class, Capability.RISK_SCORING, failing, local, true, registry);

        assertThat(proxy.score(FEATURES).probability()).isEqualTo(0.1);
        assertThat(status().fallbacks()).isEqualTo(1);
        assertThat(status().lastProvider()).isEqualTo(Provider.LOCAL);
        assertThat(status().lastError()).contains("endpoint down");
    }

    @Test
    void propagatesErrorWhenFallbackIsDisabled() {
        NoShowRiskModel proxy = FallbackProxy.create(NoShowRiskModel.class, Capability.RISK_SCORING, failing, local, false, registry);

        assertThatThrownBy(() -> proxy.score(FEATURES).probability()).hasMessage("endpoint down");
        assertThat(status().fallbacks()).isZero();
    }

    @Test
    void usesLocalOnlyWithoutPrimary() {
        NoShowRiskModel proxy = FallbackProxy.create(NoShowRiskModel.class, Capability.RISK_SCORING, null, local, true, registry);

        assertThat(proxy.score(FEATURES).probability()).isEqualTo(0.1);
        assertThat(status().localCalls()).isEqualTo(1);
        assertThat(proxy.toString()).contains("NoShowRiskModel");
    }

    private CapabilityStatus status() {
        return registry.snapshot().stream().filter(s -> s.capability() == Capability.RISK_SCORING).findFirst().orElseThrow();
    }
}
