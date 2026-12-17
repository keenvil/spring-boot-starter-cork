package com.keenvil.cork.security.backoffice;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * {@link BackofficePermissionsClient} over HTTP, with the service credential ({@code X-Service-Name} and
 * {@code X-Service-Token}) that community-api checks on {@code /internal}. Without a token the header is
 * not sent and community-api rejects the call: the check then answers 503, never "allowed".
 */
public class RestBackofficePermissionsClient implements BackofficePermissionsClient {

  static final String SERVICE_NAME = "X-Service-Name";
  static final String SERVICE_TOKEN = "X-Service-Token";

  private final RestClient rest;

  public RestBackofficePermissionsClient(final String baseUrl, final String serviceName,
      final String serviceToken, final Duration timeout) {
    HttpClient http = HttpClient.newBuilder().connectTimeout(timeout).build();
    JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(timeout);
    RestClient.Builder builder = RestClient.builder().baseUrl(baseUrl).requestFactory(factory);
    if (serviceToken != null && !serviceToken.isBlank()) {
      builder.defaultHeader(SERVICE_NAME, serviceName).defaultHeader(SERVICE_TOKEN, serviceToken);
    }
    this.rest = builder.build();
  }

  @Override
  public BackofficePermissions fetch(final String communityId, final Long accountId) {
    BackofficePermissions body = rest.get()
        .uri("/c/{community}/internal/permissions/{account}", communityId, accountId)
        .retrieve()
        .body(BackofficePermissions.class);
    if (body == null) {
      throw new IllegalStateException("community-api answered an empty body");
    }
    return body;
  }
}
