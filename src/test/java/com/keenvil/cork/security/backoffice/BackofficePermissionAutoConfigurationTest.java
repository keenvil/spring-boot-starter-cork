package com.keenvil.cork.security.backoffice;

import static org.assertj.core.api.Assertions.assertThat;

import com.keenvil.cork.CommunityIdentifierResolver;
import com.keenvil.cork.multitenancy.RequestAttributeCommunityResolver;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class BackofficePermissionAutoConfigurationTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(BackofficePermissionAutoConfiguration.class))
      .withBean(CommunityIdentifierResolver.class, RequestAttributeCommunityResolver::new);

  @Test
  void startsWithoutAnyProperty() {
    runner.run(context -> {
      assertThat(context).hasNotFailed();
      assertThat(context).hasSingleBean(BackofficePermissionAspect.class);
      assertThat(context).hasSingleBean(BackofficePermissionService.class);
    });
  }

  @Test
  void readsItsProperties() {
    runner.withPropertyValues("community.hostname=community-api.community-api", "services.discovery.port=8087",
        "keenvil.backoffice-permissions.cache-ttl=30s")
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context.getBean(BackofficePermissionProperties.class).cacheTtl()).hasSeconds(30);
        });
  }

  @Test
  void canBeTurnedOff() {
    runner.withPropertyValues("keenvil.backoffice-permissions.enabled=false")
        .run(context -> assertThat(context).doesNotHaveBean(BackofficePermissionAspect.class));
  }
}
