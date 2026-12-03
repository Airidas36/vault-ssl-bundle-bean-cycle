# VaultSslBundleAutoConfiguration bean cycle reproducer

Minimal reproducer for a startup failure caused by `VaultSslBundleAutoConfiguration`
(new in spring-cloud-vault-config 5.1.0) when Vault is enabled **and** OTLP tracing export is configured.

## Versions

- Spring Boot 4.2.0
- Spring Cloud 2026.0.0 (spring-cloud-vault-config 5.1.0, spring-cloud-gateway 5.1.0)
- Java 21+

## Run

No running Vault server or OTLP collector is required.

```shell
./gradlew test
```

or start the app directly:

```shell
./gradlew bootRun
```

Startup fails with:

```
The dependencies of some of the beans in the application context form a cycle:

   nettyReactiveWebServerFactory
      ↓
   reactiveWebServerFactoryCustomizer
┌─────┐
|  sslBundleRegistry                       (SslAutoConfiguration)
↑     ↓
|  vaultSslBundleRegistrar                 (VaultSslBundleAutoConfiguration)
↑     ↓
|  certificateContainer                    (VaultSslBundleAutoConfiguration)
↑     ↓
|  VaultAutoConfiguration
↑     ↓
|  observationVaultRestTemplateCustomizer  (VaultObservationAutoConfiguration)
↑     ↓
|  observationRegistry
↑     ↓
|  ... OpenTelemetry tracer / SDK / span processors / exporters ...
↑     ↓
|  otlpHttpSpanExporter
↑     ↓
|  otlpTracingConnectionDetails            (-> SslBundles)
└─────┘
```

## Tests

`VaultSslBundleCycleTest` covers:

| Test | Setup | Result |
|---|---|---|
| `vaultEnabledAndOtlpTracingConfigured_failsWithBeanCycle` | defaults from `application.yaml` | fails with the cycle |
| `otlpTracingExportDisabled_starts` | `management.tracing.export.otlp.enabled=false` | starts |
| `vaultDisabled_starts` | `spring.cloud.vault.enabled=false` | starts |
| `vaultSslBundleAutoConfigurationExcluded_starts` | `spring.autoconfigure.exclude=...VaultSslBundleAutoConfiguration` | starts |

## Notes

- **Why the gateway starter is needed.** Whether the cycle appears depends on the order auto-configurations are processed in:
  - `VaultObservationAutoConfiguration#observationVaultRestTemplateCustomizer` is guarded by
    `@ConditionalOnSingleCandidate(ObservationRegistry.class)`, but `VaultObservationAutoConfiguration` declares no
    `@AutoConfigureAfter(ObservationAutoConfiguration.class)`.
  - Without the gateway, `VaultObservationAutoConfiguration` happens to be processed **before**
    `ObservationAutoConfiguration`. The condition finds no `ObservationRegistry` definition, the customizer is not
    registered, the Vault -> `ObservationRegistry` edge is missing, and there is no cycle.
    Side effect: the Vault `RestTemplate` silently isn't instrumented.
  - `GatewayMetricsAutoConfiguration` is `@AutoConfigureAfter(ObservationAutoConfiguration)` and
    `@AutoConfigureBefore(HttpHandlerAutoConfiguration)`, and `HttpHandlerAutoConfiguration` has a very high
    precedence (`@AutoConfigureOrder(HIGHEST_PRECEDENCE + 10)`). This pulls `ObservationAutoConfiguration` ahead of
    the Vault auto-configurations, the condition matches, and the cycle closes.
  - Verified by replacing the gateway starter with an empty auto-configuration declaring only
    `@AutoConfiguration(after = ObservationAutoConfiguration.class, before = HttpHandlerAutoConfiguration.class)`:
    the cycle reproduces.
- So any library that orders something after `ObservationAutoConfiguration` and before an early
  auto-configuration can trigger this. If `VaultObservationAutoConfiguration` were ordered correctly
  after `ObservationAutoConfiguration`, the cycle would happen whenever Vault and OTLP tracing are both enabled.
- Behind a corporate proxy, use a Maven mirror: `./gradlew test -PmirrorRepoUrl=https://<your-mirror>/repo`.


