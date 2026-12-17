package com.keenvil.cork.security.backoffice;

import com.keenvil.cork.CommunityIdentifierResolver;
import com.keenvil.cork.CorkAutoConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * Beans of {@link HasBackofficePermission}. Nothing changes for a service that does not use the annotation:
 * the aspect only runs on annotated methods and community-api is only called from there.
 *
 * <p>Properties ({@code keenvil.backoffice-permissions.*}): {@code enabled} (true), {@code community-url}
 * (community-api with its context path), {@code cache-ttl} (60s), {@code timeout} (2s),
 * {@code enforce-admins} (false: ADMIN passes as today without asking community-api). The service credential
 * is the one each service already has: {@code keenvil.service-auth.name} and {@code keenvil.service-auth.token}.
 * </p>
 */
@AutoConfiguration(after = CorkAutoConfiguration.class)
@ConditionalOnProperty(prefix = "keenvil.backoffice-permissions", name = "enabled", havingValue = "true",
    matchIfMissing = true)
@EnableConfigurationProperties(BackofficePermissionProperties.class)
public class BackofficePermissionAutoConfiguration {

  @Bean
  @ConditionalOnMissingBean
  public BackofficePermissionsClient backofficePermissionsClient(final BackofficePermissionProperties properties,
      final Environment environment) {
    String url = properties.communityUrl() == null || properties.communityUrl().isBlank()
        ? environment.resolvePlaceholders(BackofficePermissionProperties.DEFAULT_COMMUNITY_URL)
        : properties.communityUrl();
    String serviceName = environment.getProperty("keenvil.service-auth.name",
        environment.getProperty("spring.application.name", "unknown"));
    String serviceToken = environment.getProperty("keenvil.service-auth.token", "");
    return new RestBackofficePermissionsClient(url, serviceName, serviceToken, properties.timeout());
  }

  @Bean
  @ConditionalOnMissingBean
  public BackofficePermissionService backofficePermissionService(final BackofficePermissionsClient client,
      final BackofficePermissionProperties properties) {
    return new BackofficePermissionService(client, properties.cacheTtl(), properties.enforceAdmins(),
        Clock.systemUTC());
  }

  @Bean
  @ConditionalOnMissingBean
  @ConditionalOnBean(CommunityIdentifierResolver.class)
  public BackofficePermissionAspect backofficePermissionAspect(final BackofficePermissionService service,
      final CommunityIdentifierResolver communityResolver, final ObjectProvider<MeterRegistry> meters) {
    return new BackofficePermissionAspect(service, communityResolver, meters);
  }
}
