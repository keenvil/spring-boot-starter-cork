package com.keenvil.cork.security.backoffice;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code keenvil.backoffice-permissions.*}.
 *
 * @param enabled registers the check (default true; it only acts on annotated endpoints).
 * @param communityUrl community-api with its context path; empty = built from {@code community.hostname},
 *     {@code services.discovery.*} and {@code community.context}, as the Feign clients do.
 * @param cacheTtl how long a community answer is trusted (default 60s): a removed key stops working after it.
 * @param timeout connect and read timeout of the call to community-api (default 2s).
 * @param enforceAdmins false (default): ADMIN passes as today without asking community-api; true: restricted
 *     ADMIN of communities with {@code permissions_enforcement_enabled} need the key (etapa 4).
 */
@ConfigurationProperties(prefix = "keenvil.backoffice-permissions")
public record BackofficePermissionProperties(Boolean enabled, String communityUrl, Duration cacheTtl,
    Duration timeout, boolean enforceAdmins) {

  static final String DEFAULT_COMMUNITY_URL = "${services.discovery.protocol:http}://"
      + "${community.hostname:community-api.community-api}:${services.discovery.port:8080}"
      + "${community.context:/community}";

  public BackofficePermissionProperties {
    enabled = enabled == null || enabled;
    cacheTtl = cacheTtl == null ? Duration.ofSeconds(60) : cacheTtl;
    timeout = timeout == null ? Duration.ofSeconds(2) : timeout;
  }
}
