package com.keenvil.cork.security.backoffice;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/**
 * Effective backoffice permissions of an account in a community, as answered by community-api
 * {@code GET /c/{id}/internal/permissions/{accountId}}. This record is the only place that knows the contract.
 *
 * @param accountId account.
 * @param communityId community.
 * @param profiles enabled profile types of the account in the community (ADMIN, ASSISTANT...).
 * @param unrestrictedAdmin ADMIN without the {@code CB_ADMIN_RESTRICTED} mark.
 * @param restricted ADMIN with the mark.
 * @param enforcementEnabled {@code permissions_enforcement_enabled} of the community; {@code null} (field
 *     absent) counts as off.
 * @param permissions granted {@code CB_*} keys, without the implied ones.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record BackofficePermissions(Long accountId, String communityId, List<String> profiles,
    boolean unrestrictedAdmin, boolean restricted, Boolean enforcementEnabled, List<String> permissions) {

  public BackofficePermissions {
    profiles = profiles == null ? List.of() : List.copyOf(profiles);
    permissions = permissions == null ? List.of() : List.copyOf(permissions);
  }

  boolean enforced() {
    return Boolean.TRUE.equals(enforcementEnabled);
  }
}
