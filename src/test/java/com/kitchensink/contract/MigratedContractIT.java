package com.kitchensink.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.kitchensink.security.AppUserRepository;
import com.kitchensink.support.MongoContainerConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** The whole application, over real HTTP, with real accounts and a real MongoDB. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
@Import(MongoContainerConfig.class)
class MigratedContractIT extends MemberApiContract {

    @LocalServerPort
    private int port;
    @Autowired
    private AppUserRepository users;

    @Override
    String baseUrl() {
        return "http://localhost:" + port + "/kitchensink";
    }

    @Override
    HttpRequest.Builder authenticate(HttpRequest.Builder request) {
        return request.header("Authorization", basic("admin", "admin-local-only"));
    }

    @Test
    void credentialsAreChecked() throws Exception {
        assertThat(status("/rest/members", basic("viewer", "viewer-local-only"))).isEqualTo(200);
        assertThat(status("/rest/members", basic("viewer", "wrong"))).isEqualTo(401);
        assertThat(status("/rest/members", basic("nobody", "wrong"))).isEqualTo(401);
    }

    @Test
    void passwordsAreStoredHashed() {
        assertThat(users.findById("admin").orElseThrow().passwordHash()).startsWith("{bcrypt}");
    }

    @Test
    void healthIsPublicAndCoversMongo() throws Exception {
        assertThat(status("/actuator/health/readiness", "")).isEqualTo(200);
    }

    private int status(String path, String authorization) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(baseUrl() + path));
        if (!authorization.isEmpty()) {
            request.header("Authorization", authorization);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private static String basic(String username, String password) {
        return "Basic " + Base64.getEncoder()
                .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
    }
}
