package org.mdl.smartcare.gateway.config;

import java.time.Duration;
import org.mdl.smartcare.gateway.service.DatabasePermissionLoaderService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Re-reads {@code api_permissions} on a fixed delay so that a change made by the admin console (or by
 * SQL) reaches every gateway replica without a restart. Each replica runs its own timer, so any number
 * of replicas converge within one interval; nothing is pushed between pods.
 *
 * <p>Settings: {@code permissions.refresh.enabled} (default true) and {@code
 * permissions.refresh.interval-ms} (default 15000, minimum 1000). The request path never touches the
 * database: it keeps reading the in-memory rules this timer swaps.
 */
@Component
@EnableScheduling
@ConditionalOnProperty(
    prefix = "permissions.refresh",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
public class PermissionRefreshScheduler {

  static final long MIN_INTERVAL_MS = 1000;
  private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);
  private static final Logger logger = LoggerFactory.getLogger(PermissionRefreshScheduler.class);

  private final DatabasePermissionLoaderService loader;
  private final Duration timeout;

  @Autowired
  public PermissionRefreshScheduler(
      DatabasePermissionLoaderService loader,
      @Value("${permissions.refresh.interval-ms:15000}") long intervalMs) {
    this(loader, intervalMs, DEFAULT_TIMEOUT);
  }

  PermissionRefreshScheduler(
      DatabasePermissionLoaderService loader, long intervalMs, Duration timeout) {
    if (intervalMs < MIN_INTERVAL_MS) {
      throw new IllegalArgumentException(
          "permissions.refresh.interval-ms must be at least " + MIN_INTERVAL_MS + " (was " + intervalMs + ")");
    }
    this.loader = loader;
    this.timeout = timeout;
    logger.info("Permission refresh enabled: re-reading api_permissions every {} ms", intervalMs);
  }

  /**
   * Fixed delay, so a slow database cannot stack runs. The first run waits one interval because the
   * startup load already happened on ApplicationReadyEvent. Blocking is fine here: this is the
   * scheduler thread, not an event-loop thread.
   */
  @Scheduled(
      fixedDelayString = "${permissions.refresh.interval-ms:15000}",
      initialDelayString = "${permissions.refresh.interval-ms:15000}")
  public void refresh() {
    try {
      loader.refreshPermissions().block(timeout);
    } catch (RuntimeException e) {
      // refreshPermissions() already absorbs database errors; this catches a timeout or anything
      // unexpected so one bad tick never stops the schedule.
      logger.warn("Permission refresh tick failed: {}", e.toString());
    }
  }
}
