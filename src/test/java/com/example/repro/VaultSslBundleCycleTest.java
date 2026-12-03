package com.example.repro;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanCurrentlyInCreationException;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * Starts the application with the defaults from application.yaml (Vault enabled + OTLP tracing endpoint set)
 * and with variations that show which combination triggers the cycle.
 */
class VaultSslBundleCycleTest {

    @Test
    void vaultEnabledAndOtlpTracingConfigured_failsWithBeanCycle() {
        assertThatThrownBy(VaultSslBundleCycleTest::start)
            .hasRootCauseInstanceOf(BeanCurrentlyInCreationException.class)
            .hasStackTraceContaining("sslBundleRegistry");
    }

    @Test
    void otlpTracingExportDisabled_starts() {
        assertStarts("--management.tracing.export.otlp.enabled=false");
    }

    @Test
    void vaultDisabled_starts() {
        assertStarts("--spring.cloud.vault.enabled=false");
    }

    @Test
    void vaultSslBundleAutoConfigurationExcluded_starts() {
        assertStarts("--spring.autoconfigure.exclude="
            + "org.springframework.cloud.vault.ssl.VaultSslBundleAutoConfiguration");
    }

    private static void assertStarts(String... args) {
        try (ConfigurableApplicationContext context = start(args)) {
            assertThat(context.isRunning()).isTrue();
        }
    }

    private static ConfigurableApplicationContext start(String... args) {
        String[] allArgs = new String[args.length + 1];
        allArgs[0] = "--server.port=0";
        System.arraycopy(args, 0, allArgs, 1, args.length);
        return new SpringApplicationBuilder(ReproApplication.class).run(allArgs);
    }
}