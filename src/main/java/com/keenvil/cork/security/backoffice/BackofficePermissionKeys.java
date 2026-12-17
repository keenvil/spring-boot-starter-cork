package com.keenvil.cork.security.backoffice;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Implied keys, the same as {@code IMPLIED} of castleblack ({@code src/constants/adminPermissions.js}):
 * every {@code X_MANAGE} implies {@code X_VIEW}, the communication keys imply {@code CB_COMMS_VIEW} and
 * booking amenities implies seeing them.
 */
public final class BackofficePermissionKeys {

  public static final String ADMIN_RESTRICTED = "CB_ADMIN_RESTRICTED";

  private static final Map<String, List<String>> EXPLICIT = Map.of(
      "CB_COMMS_ARTICLES", List.of("CB_COMMS_VIEW"),
      "CB_COMMS_EVENTS", List.of("CB_COMMS_VIEW"),
      "CB_COMMS_POLLS", List.of("CB_COMMS_VIEW"),
      "CB_COMMS_QUIZZES", List.of("CB_COMMS_VIEW"),
      "CB_AMENITIES_BOOK", List.of("CB_AMENITIES_VIEW"));

  private BackofficePermissionKeys() { }

  /** The granted keys plus the ones they imply. */
  public static Set<String> expand(final Collection<String> keys) {
    Set<String> result = new HashSet<>();
    for (String key : keys) {
      if (key == null) {
        continue;
      }
      result.add(key);
      if (key.endsWith("_MANAGE")) {
        result.add(key.substring(0, key.length() - "_MANAGE".length()) + "_VIEW");
      }
      result.addAll(EXPLICIT.getOrDefault(key, List.of()));
    }
    return result;
  }
}
