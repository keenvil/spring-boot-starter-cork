package com.keenvil.cork.security.backoffice;

/** Reads the effective permissions of an account in a community from community-api. */
public interface BackofficePermissionsClient {

  /**
   * @return the permissions; never {@code null}.
   * @throws RuntimeException when community-api does not answer or answers an error.
   */
  BackofficePermissions fetch(String communityId, Long accountId);
}
