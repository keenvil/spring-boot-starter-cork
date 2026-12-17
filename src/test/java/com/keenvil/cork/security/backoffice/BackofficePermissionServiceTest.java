package com.keenvil.cork.security.backoffice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.keenvil.cork.error.KeenvilApiException;
import com.keenvil.cork.jwt.JwtUser;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BackofficePermissionServiceTest {

  private static final String C = "cargatest";
  private static final String[] NONE = {};

  /** Client that answers from a queue and counts calls; an exception in the queue is thrown. */
  static final class FakeClient implements BackofficePermissionsClient {
    final Deque<Object> answers = new ArrayDeque<>();
    int calls;

    @Override
    public BackofficePermissions fetch(final String communityId, final Long accountId) {
      calls++;
      Object next = answers.isEmpty() ? new IllegalStateException("down") : answers.poll();
      if (next instanceof RuntimeException e) {
        throw e;
      }
      return (BackofficePermissions) next;
    }
  }

  /** Clock that can be moved forward. */
  static final class MutableClock extends Clock {
    Instant now = Instant.parse("2026-12-16T12:00:00Z");

    @Override
    public ZoneOffset getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(final java.time.ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }

  private FakeClient client;
  private MutableClock clock;

  @BeforeEach
  void setUp() {
    client = new FakeClient();
    clock = new MutableClock();
  }

  private BackofficePermissionService service(final boolean enforceAdmins) {
    return new BackofficePermissionService(client, Duration.ofSeconds(60), enforceAdmins, clock);
  }

  private static JwtUser user(final String... roles) {
    return new JwtUser(5L, "Ana", "Perez", "1", "ana@example.com", Set.of(roles));
  }

  private static BackofficePermissions perms(final List<String> profiles, final boolean unrestrictedAdmin,
      final boolean restricted, final Boolean enforcement, final String... keys) {
    return new BackofficePermissions(5L, C, profiles, unrestrictedAdmin, restricted, enforcement, List.of(keys));
  }

  private static String[] keys(final String... keys) {
    return keys;
  }

  @Test
  void adminPassesWithoutAskingCommunityByDefault() {
    var decision = service(false).decide(user("ADMIN_cargatest_ENABLED"), C, keys("CB_UNITS_MANAGE"), NONE);
    assertTrue(decision.allowed());
    assertEquals(0, client.calls);
  }

  @Test
  void unrestrictedAdminPassesWhenAdminsAreEnforced() {
    client.answers.add(perms(List.of("ADMIN"), true, false, true));
    assertTrue(service(true).decide(user("ADMIN_cargatest_ENABLED"), C, keys("CB_UNITS_MANAGE"), NONE).allowed());
  }

  @Test
  void restrictedAdminNeedsTheKeyWhenEnforced() {
    client.answers.add(perms(List.of("ADMIN"), false, true, true, "CB_ADMIN_RESTRICTED", "CB_UNITS_VIEW"));
    BackofficePermissionService service = service(true);
    JwtUser admin = user("ADMIN_cargatest_ENABLED");
    assertTrue(service.decide(admin, C, keys("CB_UNITS_VIEW"), NONE).allowed());
    var denied = service.decide(admin, C, keys("CB_UNITS_MANAGE"), NONE);
    assertFalse(denied.allowed());
    assertEquals("missing-key", denied.reason());
  }

  @Test
  void restrictedAdminPassesWhileTheCommunityFlagIsOff() {
    client.answers.add(perms(List.of("ADMIN"), false, true, false, "CB_ADMIN_RESTRICTED"));
    assertTrue(service(true).decide(user("ADMIN_cargatest_ENABLED"), C, keys("CB_FINES_MANAGE"), NONE).allowed());
  }

  @Test
  void assistantIsAlwaysChecked() {
    client.answers.add(perms(List.of("ASSISTANT"), false, false, false, "CB_VEHICLES_VIEW"));
    BackofficePermissionService service = service(false);
    JwtUser assistant = user("ASSISTANT_cargatest_ENABLED");
    assertTrue(service.decide(assistant, C, keys("CB_VEHICLES_VIEW"), NONE).allowed());
    assertFalse(service.decide(assistant, C, keys("CB_FINES_VIEW"), NONE).allowed());
  }

  @Test
  void assistantWithoutKeysIsDenied() {
    client.answers.add(perms(List.of("ASSISTANT"), false, false, true));
    assertFalse(service(false).decide(user("ASSISTANT_cargatest_ENABLED"), C, keys("CB_UNITS_VIEW"), NONE)
        .allowed());
  }

  @Test
  void manageImpliesViewAndAnyKeyIsEnough() {
    client.answers.add(perms(List.of("ASSISTANT"), false, false, true, "CB_PARCELS_MANAGE", "CB_COMMS_POLLS"));
    BackofficePermissionService service = service(false);
    JwtUser assistant = user("ASSISTANT_cargatest_ENABLED");
    assertTrue(service.decide(assistant, C, keys("CB_PARCELS_VIEW"), NONE).allowed());
    assertTrue(service.decide(assistant, C, keys("CB_COMMS_VIEW"), NONE).allowed());
    assertTrue(service.decide(assistant, C, keys("CB_FINES_VIEW", "CB_PARCELS_MANAGE"), NONE).allowed());
    assertFalse(service.decide(assistant, C, keys("CB_COMMS_EVENTS"), NONE).allowed());
  }

  @Test
  void otherCommunityIsDenied() {
    var decision = service(false).decide(user("ASSISTANT_cargatest_ENABLED", "ADMIN_cargatest_ENABLED"),
        "remeros", keys("CB_UNITS_VIEW"), NONE);
    assertFalse(decision.allowed());
    assertEquals("no-backoffice-profile", decision.reason());
    assertEquals(0, client.calls);
  }

  @Test
  void orRolesKeepWorkingAsToday() {
    var decision = service(false).decide(user("GUARD_cargatest_ENABLED"), C, keys("CB_MOVEMENTS_VIEW"),
        new String[] {"GUARD"});
    assertTrue(decision.allowed());
    assertFalse(service(false).decide(user("GUARD_cargatest_ENABLED"), C, keys("CB_MOVEMENTS_VIEW"), NONE)
        .allowed());
    assertEquals(0, client.calls);
  }

  @Test
  void cachesSixtySecondsThenAsksAgain() {
    client.answers.add(perms(List.of("ASSISTANT"), false, false, true, "CB_UNITS_VIEW"));
    client.answers.add(perms(List.of("ASSISTANT"), false, false, true));
    BackofficePermissionService service = service(false);
    JwtUser assistant = user("ASSISTANT_cargatest_ENABLED");
    assertTrue(service.decide(assistant, C, keys("CB_UNITS_VIEW"), NONE).allowed());
    clock.now = clock.now.plusSeconds(59);
    assertTrue(service.decide(assistant, C, keys("CB_UNITS_VIEW"), NONE).allowed());
    assertEquals(1, client.calls);
    clock.now = clock.now.plusSeconds(2);
    assertFalse(service.decide(assistant, C, keys("CB_UNITS_VIEW"), NONE).allowed(), "removed key stops working");
    assertEquals(2, client.calls);
  }

  @Test
  void communityDownWithoutCacheIs503() {
    BackofficePermissionService service = service(false);
    KeenvilApiException.ServiceUnavailable e = assertThrows(KeenvilApiException.ServiceUnavailable.class,
        () -> service.decide(user("ASSISTANT_cargatest_ENABLED"), C, keys("CB_UNITS_VIEW"), NONE));
    assertEquals("permissionsUnavailable", e.getCode());
  }

  @Test
  void communityDownWithValidCacheUsesTheCache() {
    client.answers.add(perms(List.of("ASSISTANT"), false, false, true, "CB_UNITS_VIEW"));
    BackofficePermissionService service = service(false);
    JwtUser assistant = user("ASSISTANT_cargatest_ENABLED");
    assertTrue(service.decide(assistant, C, keys("CB_UNITS_VIEW"), NONE).allowed());
    clock.now = clock.now.plusSeconds(30);
    assertTrue(service.decide(assistant, C, keys("CB_UNITS_VIEW"), NONE).allowed());
    clock.now = clock.now.plusSeconds(31);
    assertThrows(KeenvilApiException.ServiceUnavailable.class,
        () -> service.decide(assistant, C, keys("CB_UNITS_VIEW"), NONE));
  }

  @Test
  void noSessionOrCommunityIsDenied() {
    assertFalse(service(false).decide(null, C, keys("CB_UNITS_VIEW"), NONE).allowed());
    assertFalse(service(false).decide(user("ADMIN_cargatest_ENABLED"), null, keys("CB_UNITS_VIEW"), NONE)
        .allowed());
  }

  @Test
  void expandFollowsCastleblackImplied() {
    Set<String> expanded = BackofficePermissionKeys.expand(List.of("CB_RESIDENTS_MANAGE", "CB_AMENITIES_BOOK",
        "CB_TICKETS_MANAGE", "CB_SUPPORT"));
    assertTrue(expanded.containsAll(List.of("CB_RESIDENTS_MANAGE", "CB_RESIDENTS_VIEW", "CB_AMENITIES_BOOK",
        "CB_AMENITIES_VIEW", "CB_TICKETS_VIEW", "CB_SUPPORT")));
    assertFalse(expanded.contains("CB_AMENITIES_MANAGE"));
  }
}
