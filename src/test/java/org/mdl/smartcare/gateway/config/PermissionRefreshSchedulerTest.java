package org.mdl.smartcare.gateway.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.mdl.smartcare.gateway.service.DatabasePermissionLoaderService;
import org.springframework.boot.context.annotation.UserConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import reactor.core.publisher.Mono;

class PermissionRefreshSchedulerTest {

  private final DatabasePermissionLoaderService loader = mock(DatabasePermissionLoaderService.class);

  @Test
  void refresh_callsTheLoaderOnce() {
    when(loader.refreshPermissions()).thenReturn(Mono.just(true));

    new PermissionRefreshScheduler(loader, 15000).refresh();

    verify(loader, times(1)).refreshPermissions();
  }

  @Test
  void refresh_swallowsAnErrorSoTheScheduleKeepsRunning() {
    when(loader.refreshPermissions()).thenReturn(Mono.error(new IllegalStateException("boom")));

    assertDoesNotThrow(() -> new PermissionRefreshScheduler(loader, 15000).refresh());
  }

  @Test
  void refresh_givesUpOnAHungDatabaseAfterTheTimeout() {
    when(loader.refreshPermissions()).thenReturn(Mono.never());

    assertDoesNotThrow(
        () -> new PermissionRefreshScheduler(loader, 15000, Duration.ofMillis(50)).refresh());
  }

  @Test
  void constructor_rejectsAnIntervalBelowOneSecond() {
    assertThrows(IllegalArgumentException.class, () -> new PermissionRefreshScheduler(loader, 999));
  }

  // --- the on/off switch -------------------------------------------------------------------------

  private ApplicationContextRunner runner() {
    return new ApplicationContextRunner()
        .withBean(DatabasePermissionLoaderService.class, () -> loader)
        .withConfiguration(UserConfigurations.of(PermissionRefreshScheduler.class));
  }

  @Test
  void bean_isPresentByDefault() {
    runner().run(ctx -> org.assertj.core.api.Assertions.assertThat(ctx).hasSingleBean(PermissionRefreshScheduler.class));
  }

  @Test
  void bean_isAbsentWhenDisabled() {
    runner()
        .withPropertyValues("permissions.refresh.enabled=false")
        .run(ctx -> org.assertj.core.api.Assertions.assertThat(ctx).doesNotHaveBean(PermissionRefreshScheduler.class));
    verify(loader, never()).refreshPermissions();
  }

  @Test
  void context_failsToStartWhenTheIntervalIsTooSmall() {
    runner()
        .withPropertyValues("permissions.refresh.interval-ms=10")
        .run(ctx -> org.assertj.core.api.Assertions.assertThat(ctx).hasFailed());
  }
}
