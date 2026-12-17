package com.keenvil.cork.security.backoffice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RestBackofficePermissionsClientTest {

  private HttpServer server;
  private final AtomicReference<String> path = new AtomicReference<>();
  private final AtomicReference<String> serviceName = new AtomicReference<>();
  private final AtomicReference<String> serviceToken = new AtomicReference<>();
  private volatile int status = 200;
  private volatile String body = "{\"accountId\":5,\"communityId\":\"cargatest\",\"profiles\":[\"ASSISTANT\"],"
      + "\"unrestrictedAdmin\":false,\"restricted\":false,\"permissions\":[\"CB_UNITS_VIEW\"],\"extra\":1}";

  @BeforeEach
  void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      path.set(exchange.getRequestURI().getPath());
      serviceName.set(exchange.getRequestHeaders().getFirst("X-Service-Name"));
      serviceToken.set(exchange.getRequestHeaders().getFirst("X-Service-Token"));
      byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(status, bytes.length);
      exchange.getResponseBody().write(bytes);
      exchange.close();
    });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  private String base() {
    return "http://127.0.0.1:" + server.getAddress().getPort() + "/community";
  }

  @Test
  void readsTheContractWithTheServiceCredential() {
    BackofficePermissions p = new RestBackofficePermissionsClient(base(), "townhall-api", "secret",
        Duration.ofSeconds(2)).fetch("cargatest", 5L);
    assertEquals("/community/c/cargatest/internal/permissions/5", path.get());
    assertEquals("townhall-api", serviceName.get());
    assertEquals("secret", serviceToken.get());
    assertEquals(5L, p.accountId());
    assertEquals(List.of("ASSISTANT"), p.profiles());
    assertEquals(List.of("CB_UNITS_VIEW"), p.permissions());
    assertNull(p.enforcementEnabled());
    assertFalse(p.enforced());
  }

  @Test
  void withoutTokenNoCredentialIsSent() {
    new RestBackofficePermissionsClient(base(), "townhall-api", "", Duration.ofSeconds(2)).fetch("cargatest", 5L);
    assertNull(serviceName.get());
    assertNull(serviceToken.get());
  }

  @Test
  void errorStatusThrows() {
    status = 401;
    body = "[]";
    assertThrows(RuntimeException.class, () -> new RestBackofficePermissionsClient(base(), "x", "y",
        Duration.ofSeconds(2)).fetch("cargatest", 5L));
  }

  @Test
  void enforcementFlagIsRead() {
    body = "{\"accountId\":5,\"communityId\":\"cargatest\",\"profiles\":[\"ADMIN\"],\"unrestrictedAdmin\":false,"
        + "\"restricted\":true,\"enforcementEnabled\":true,\"permissions\":[]}";
    BackofficePermissions p = new RestBackofficePermissionsClient(base(), "x", "y", Duration.ofSeconds(2))
        .fetch("cargatest", 5L);
    assertTrue(p.enforced());
    assertTrue(p.restricted());
  }
}
