package com.keenvil.cork.security.backoffice;

import com.keenvil.cork.error.KeenvilApiException;
import com.keenvil.cork.jwt.JwtUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Decision of {@link HasBackofficePermission}, with a cache of 60 seconds per community and account. */
public class BackofficePermissionService {

  private static final Logger log = LoggerFactory.getLogger(BackofficePermissionService.class);

  /** Result of a check; {@link #reason()} goes to the log and the metric. */
  public record Decision(boolean allowed, String reason) {
    static Decision allow(final String reason) {
      return new Decision(true, reason);
    }

    static Decision deny(final String reason) {
      return new Decision(false, reason);
    }
  }

  private record Entry(BackofficePermissions permissions, Instant expiresAt) { }

  private record Key(String communityId, Long accountId) { }

  private final BackofficePermissionsClient client;
  private final Duration ttl;
  private final boolean enforceAdmins;
  private final Clock clock;
  private final Map<Key, Entry> cache = new ConcurrentHashMap<>();

  public BackofficePermissionService(final BackofficePermissionsClient client, final Duration ttl,
      final boolean enforceAdmins, final Clock clock) {
    this.client = client;
    this.ttl = ttl;
    this.enforceAdmins = enforceAdmins;
    this.clock = clock;
  }

  /**
   * @throws KeenvilApiException.ServiceUnavailable when the permissions are needed, nothing valid is cached
   *     and community-api does not answer.
   */
  public Decision decide(final JwtUser user, final String communityId, final String[] keys,
      final String[] orRoles) {
    if (user == null || user.getUserAccountId() == null) {
      return Decision.deny("no-session");
    }
    if (communityId == null || communityId.isBlank()) {
      return Decision.deny("no-community");
    }
    if (orRoles.length > 0 && user.hasRoleInCommunity(Arrays.asList(orRoles), communityId)) {
      return Decision.allow("role");
    }
    boolean admin = user.hasRoleInCommunity(List.of("ADMIN"), communityId);
    boolean assistant = user.hasRoleInCommunity(List.of("ASSISTANT"), communityId);
    if (!admin && !assistant) {
      return Decision.deny("no-backoffice-profile");
    }
    if (admin && !enforceAdmins) {
      return Decision.allow("admin");
    }
    BackofficePermissions permissions = permissions(communityId, user.getUserAccountId());
    if (admin && permissions.profiles().contains("ADMIN")
        && (permissions.unrestrictedAdmin() || !permissions.enforced())) {
      return Decision.allow("admin");
    }
    Set<String> granted = BackofficePermissionKeys.expand(permissions.permissions());
    for (String key : keys) {
      if (granted.contains(key)) {
        return Decision.allow("key");
      }
    }
    return Decision.deny("missing-key");
  }

  BackofficePermissions permissions(final String communityId, final Long accountId) {
    Key key = new Key(communityId, accountId);
    Instant now = clock.instant();
    Entry cached = cache.get(key);
    if (cached != null && now.isBefore(cached.expiresAt())) {
      return cached.permissions();
    }
    try {
      BackofficePermissions fresh = client.fetch(communityId, accountId);
      cache.put(key, new Entry(fresh, now.plus(ttl)));
      return fresh;
    } catch (RuntimeException e) {
      cache.remove(key);
      log.warn("Backoffice permissions of account [{}] in [{}] not available: {}", accountId, communityId,
          e.toString());
      throw new KeenvilApiException.ServiceUnavailable(
          "Backoffice permissions are not available, retry later.", "permissionsUnavailable");
    }
  }

  /** Forgets everything cached (tests, or after a known change). */
  public void evictAll() {
    cache.clear();
  }
}
