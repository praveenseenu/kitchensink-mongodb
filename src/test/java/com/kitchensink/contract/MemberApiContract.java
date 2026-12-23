package com.kitchensink.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * What API clients rely on, written against plain HTTP so the same tests run on the legacy
 * application ({@link LegacyContractIT}) and on this one ({@link MigratedContractIT}). Behaviour that
 * was changed on purpose is not here; see docs/MIGRATION.md.
 */
abstract class MemberApiContract {

    private static final JsonMapper JSON = new JsonMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    /** Address of the application, including the context path. */
    abstract String baseUrl();

    HttpRequest.Builder authenticate(HttpRequest.Builder request) {
        return request;
    }

    @Test
    void registeringReturns200WithEmptyBodyAndTheMemberCanBeRead() throws Exception {
        String email = uniqueEmail();

        HttpResponse<String> created = post(member("Jane Doe", email));

        assertThat(created.statusCode()).isEqualTo(200);
        assertThat(created.body()).isEmpty();
        JsonNode listed = findByEmail(email);
        assertThat(listed.propertyNames()).containsExactlyInAnyOrder("id", "name", "email", "phoneNumber");
        assertThat(listed.get("id").isIntegralNumber()).isTrue();
        assertThat(JSON.readTree(get("/rest/members/" + listed.get("id")).body())).isEqualTo(listed);
    }

    @Test
    void membersAreListedByName() throws Exception {
        post(member("Zed", uniqueEmail()));
        post(member("Abe", uniqueEmail()));

        assertThat(JSON.readTree(get("/rest/members").body()).valueStream().map(m -> m.get("name").asString()))
                .isSorted();
    }

    @Test
    void duplicateEmailIsAConflict() throws Exception {
        String member = member("Jane Doe", uniqueEmail());
        post(member);

        HttpResponse<String> duplicate = post(member);

        assertThat(duplicate.statusCode()).isEqualTo(409);
        assertThat(JSON.readTree(duplicate.body())).isEqualTo(JSON.readTree("{\"email\":\"Email taken\"}"));
    }

    @Test
    void emailsDifferingOnlyInCaseAreDifferent() throws Exception {
        String email = uniqueEmail();

        assertThat(post(member("Jane Doe", email)).statusCode()).isEqualTo(200);
        assertThat(post(member("Jane Doe", email.toUpperCase())).statusCode()).isEqualTo(200);
    }

    @Test
    void missingFieldsAreReportedPerField() throws Exception {
        HttpResponse<String> response = post("{}");

        assertThat(response.statusCode()).isEqualTo(400);
        // Only the field names: a missing email breaks two rules, and the legacy app reports either
        // message at random.
        assertThat(JSON.readTree(response.body()).propertyNames())
                .containsExactlyInAnyOrder("name", "email", "phoneNumber");
    }

    @Test
    void invalidFieldsAreReportedPerField() throws Exception {
        HttpResponse<String> response = post("""
                {"name":"J4ne","email":"nope","phoneNumber":"123"}""");

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(response.body())).isEqualTo(JSON.readTree("""
                {"name":"must contain only letters and spaces",
                 "email":"must be a well-formed email address",
                 "phoneNumber":"size must be between 10 and 12"}"""));
    }

    @Test
    void unknownPropertiesAreIgnored() throws Exception {
        String withExtra = member("Jane Doe", uniqueEmail()).replace("}", ",\"extra\":1}");

        assertThat(post(withExtra).statusCode()).isEqualTo(200);
    }

    @Test
    void unknownMembersAreNotFound() throws Exception {
        assertThat(get("/rest/members/999999999").statusCode()).isEqualTo(404);
        assertThat(get("/rest/members/abc").statusCode()).isEqualTo(404);
    }

    @Test
    void onlyJsonIsAccepted() throws Exception {
        assertThat(send(request("/rest/members").header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString("hi"))).statusCode()).isEqualTo(415);
    }

    @Test
    void valuesAreStoredExactlyAsSent() throws Exception {
        String email = uniqueEmail();

        assertThat(post(member(" Zoë <b>O'Neil</b> ", email)).statusCode()).isEqualTo(200);

        assertThat(findByEmail(email).get("name").asString()).isEqualTo(" Zoë <b>O'Neil</b> ");
    }

    @Test
    void rejectedRegistrationsLeaveNothingBehind() throws Exception {
        String email = uniqueEmail();

        assertThat(post(member("J4ne", email)).statusCode()).isEqualTo(400);
        assertThat(get("/rest/members").body()).doesNotContain(email);

        // The email is still free, and a second attempt with it does not replace the member.
        assertThat(post(member("First", email)).statusCode()).isEqualTo(200);
        assertThat(post(member("Second", email)).statusCode()).isEqualTo(409);
        assertThat(findByEmail(email).get("name").asString()).isEqualTo("First");
    }

    @Test
    void laterMembersGetHigherIds() throws Exception {
        String first = uniqueEmail();
        String second = uniqueEmail();
        post(member("Jane Doe", first));
        post(member("Jane Doe", second));

        assertThat(findByEmail(second).get("id").asLong()).isGreaterThan(findByEmail(first).get("id").asLong());
    }

    @Test
    void lengthLimitsAreInclusive() throws Exception {
        assertThat(post(member("a".repeat(25), uniqueEmail())).statusCode()).isEqualTo(200);
        assertThat(post(member("a".repeat(26), uniqueEmail())).statusCode()).isEqualTo(400);
        assertThat(post(memberWithPhone("1".repeat(10))).statusCode()).isEqualTo(200);
        assertThat(post(memberWithPhone("1".repeat(12))).statusCode()).isEqualTo(200);
        assertThat(post(memberWithPhone("1".repeat(9))).statusCode()).isEqualTo(400);
        assertThat(post(memberWithPhone("1".repeat(13))).statusCode()).isEqualTo(400);
    }

    private JsonNode findByEmail(String email) throws Exception {
        return JSON.readTree(get("/rest/members").body()).valueStream()
                .filter(m -> m.get("email").asString().equals(email)).findFirst().orElseThrow();
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send(request(path).GET());
    }

    private HttpResponse<String> post(String json) throws Exception {
        return send(request("/rest/members").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)));
    }

    private HttpRequest.Builder request(String path) {
        return authenticate(HttpRequest.newBuilder(URI.create(baseUrl() + path)).header("Accept-Language", "en"));
    }

    private static HttpResponse<String> send(HttpRequest.Builder request) throws Exception {
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String member(String name, String email) {
        return """
                {"name":"%s","email":"%s","phoneNumber":"2125551234"}""".formatted(name, email);
    }

    private static String memberWithPhone(String phoneNumber) {
        return member("Jane Doe", uniqueEmail()).replace("2125551234", phoneNumber);
    }

    private static String uniqueEmail() {
        return "contract" + ThreadLocalRandom.current().nextLong(Long.MAX_VALUE) + "@mailinator.com";
    }
}
