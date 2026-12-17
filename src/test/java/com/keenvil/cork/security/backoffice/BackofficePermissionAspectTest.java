package com.keenvil.cork.security.backoffice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.keenvil.cork.CommunityIdentifierResolver;
import com.keenvil.cork.error.KeenvilApiException;
import com.keenvil.cork.jwt.JwtUser;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class BackofficePermissionAspectTest {

  static class Controller {
    @HasBackofficePermission("CB_UNITS_VIEW")
    public String units() {
      return "ok";
    }

    public String free() {
      return "free";
    }
  }

  @HasBackofficePermission(value = "CB_FINES_VIEW", orRoles = "GUARD")
  static class FinesController {
    public String list() {
      return "fines";
    }
  }

  private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

  @AfterEach
  void clear() {
    SecurityContextHolder.clearContext();
  }

  private <T> T proxy(final T target, final BackofficePermissionsClient client) {
    BackofficePermissionService service =
        new BackofficePermissionService(client, Duration.ofSeconds(60), false, Clock.systemUTC());
    CommunityIdentifierResolver resolver = new CommunityIdentifierResolver() {
      @Override
      public String resolve() {
        return "cargatest";
      }

      @Override
      public String defaultTenant() {
        return "default";
      }
    };
    DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
    factory.registerSingleton("meters", registry);
    AspectJProxyFactory proxyFactory = new AspectJProxyFactory(target);
    proxyFactory.setProxyTargetClass(true);
    proxyFactory.addAspect(new BackofficePermissionAspect(service, resolver,
        factory.getBeanProvider(MeterRegistry.class)));
    return proxyFactory.getProxy();
  }

  private static void login(final String... roles) {
    JwtUser user = new JwtUser(5L, "Ana", "Perez", "1", "ana@example.com", Set.of(roles));
    SecurityContextHolder.getContext().setAuthentication(
        new UsernamePasswordAuthenticationToken(user, null, List.of()));
  }

  private static BackofficePermissionsClient answering(final String... keys) {
    return (community, account) ->
        new BackofficePermissions(account, community, List.of("ASSISTANT"), false, false, true, List.of(keys));
  }

  @Test
  void assistantWithKeyProceedsAndIsCounted() {
    login("ASSISTANT_cargatest_ENABLED");
    Controller controller = proxy(new Controller(), answering("CB_UNITS_MANAGE"));
    assertEquals("ok", controller.units());
    assertEquals(1.0, registry.get(BackofficePermissionAspect.METRIC).tag("result", "allowed").counter().count());
  }

  @Test
  void assistantWithoutKeyGets403() {
    login("ASSISTANT_cargatest_ENABLED");
    Controller controller = proxy(new Controller(), answering("CB_FINES_VIEW"));
    KeenvilApiException.Forbidden e = assertThrows(KeenvilApiException.Forbidden.class, controller::units);
    assertEquals("missingPermission", e.getCode());
  }

  @Test
  void methodsWithoutTheAnnotationAreUntouched() {
    Controller controller = proxy(new Controller(), (c, a) -> {
      throw new AssertionError("must not be called");
    });
    assertEquals("free", controller.free());
  }

  @Test
  void withoutSessionIs401() {
    Controller controller = proxy(new Controller(), answering("CB_UNITS_VIEW"));
    assertThrows(KeenvilApiException.Authorization.class, controller::units);
  }

  @Test
  void classLevelAnnotationWithOrRoles() {
    login("GUARD_cargatest_ENABLED");
    FinesController fines = proxy(new FinesController(), (c, a) -> {
      throw new AssertionError("guards do not ask community");
    });
    assertEquals("fines", fines.list());
  }

  @Test
  void communityDownIs503() {
    login("ASSISTANT_cargatest_ENABLED");
    Controller controller = proxy(new Controller(), (c, a) -> {
      throw new IllegalStateException("down");
    });
    assertThrows(KeenvilApiException.ServiceUnavailable.class, controller::units);
  }
}
