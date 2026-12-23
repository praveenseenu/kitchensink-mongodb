# Kitchensink on Spring Boot and MongoDB

The `kitchensink` member registration app from the
[Red Hat JBoss EAP quickstarts](https://github.com/jboss-developer/jboss-eap-quickstarts), migrated
from JBoss EAP, JSF, EJB and JPA to **Spring Boot 4.2, Java 21 and MongoDB 8**.

| Document | Answers |
|----------|---------|
| [Migration](docs/MIGRATION.md) | How and why it was migrated, and what differs from the original |
| [Design](docs/DESIGN.md) | High-level and low-level design, principles and patterns |
| [Large-scale plan](docs/LARGE_SCALE_PLAN.md) | How the same approach would work for a far larger system |

## Run it

You need Git and Docker.

```bash
git clone https://github.com/praveenseenu/kitchensink-mongodb.git
cd kitchensink-mongodb
docker compose up --build
```

This starts the app and a three-node MongoDB replica set, all on your machine. Open
<http://localhost:8080/kitchensink> and sign in:

| Username | Password            | Can do                     |
|----------|---------------------|----------------------------|
| `admin`  | `admin-local-only`  | View and register members  |
| `viewer` | `viewer-local-only` | View members               |

These accounts exist only in the `local` profile, which Compose turns on. Stop with
`docker compose down`; add `-v` to delete the data too.

As `admin`, open **Behind the scenes** to see the migration at work: the steps of a registration, the
newest member as stored, the live query plan, and the indexes and validation rules in MongoDB. The page
is read-only and exists only in the `local` profile, because it shows database internals.

To run the app outside Docker (JDK 21 or later and Maven 3.9 or later):

```bash
docker compose up -d --wait mongo1 mongo2 mongo3
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

### Stop a database node

```bash
docker compose stop mongo1     # another node takes over; the app keeps working
docker compose start mongo1    # it catches up and becomes the primary again
```

### Migrate data from a relational database

```bash
docker compose --profile migration run --rm --build migrate
```

This starts a PostgreSQL database with 500 made-up members in the legacy table layout, copies them to
MongoDB, compares every field, and fails if anything differs. Run it again to copy only what changed.
Details: [docs/MIGRATION.md](docs/MIGRATION.md#moving-the-data).

### Sign in with a company account

```bash
docker compose -f compose.yaml -f compose.oidc.yaml up --build
```

This adds [Keycloak](https://www.keycloak.org) as a stand-in for a company identity provider (OpenID
Connect). The same usernames and passwords work, but they now belong to Keycloak, and the app never sees
them. The REST API then needs an access token instead of a password:

```bash
TOKEN=$(curl -s -u partner-system:partner-local-only -d grant_type=client_credentials \
  http://localhost:8081/realms/kitchensink/protocol/openid-connect/token | sed 's/.*"access_token":"\([^"]*\).*/\1/')
curl -H "Authorization: Bearer $TOKEN" 'http://localhost:8080/kitchensink/rest/v2/members?size=2'
```

To go back, run `docker compose up --remove-orphans`.

## REST API

Every call needs HTTP Basic credentials, or an access token with company sign-in. The one exception: a
browser that is signed in to the web pages can open `GET` links without signing in again.

| Request                       | Role          | Result                                                        |
|-------------------------------|---------------|---------------------------------------------------------------|
| `GET /rest/members`           | USER or ADMIN | All members, by name                                          |
| `GET /rest/members/{id}`      | USER or ADMIN | One member, or 404                                            |
| `POST /rest/members`          | ADMIN         | 200 and an empty body; 400 invalid input; 409 email taken     |
| `GET /rest/v2/members`        | USER or ADMIN | One page: `?size=` up to 100, then `?after=` the `next` value. `?sort=` `id`, `name` or `email`; `-email` reverses |
| `GET /rest/v2/members/{id}`   | USER or ADMIN | One member by `ObjectId`, or 404                              |
| `POST /rest/v2/members`       | ADMIN         | 201, `Location` and the new member; same errors as above      |
| `GET /actuator/health`        | none          | Health; also `/liveness` and `/readiness`                     |

`/rest/members` behaves exactly like the original. New clients should use `/rest/v2/members`.

```bash
curl -u admin:admin-local-only -H 'Content-Type: application/json' \
  -d '{"name":"Jane Doe","email":"jane@mailinator.com","phoneNumber":"2125551234"}' \
  http://localhost:8080/kitchensink/rest/members
```

## Test it

```bash
mvn test      # unit, web and architecture tests; no Docker needed
mvn verify    # also integration and contract tests on a real MongoDB (needs Docker), and the coverage gate
```

The contract tests can also run against the original application, to prove both behave the same:

```bash
mvn verify -Dlegacy.url=http://localhost:18080/kitchensink
```

### Check a legacy class with GenAI

The steps for checking one migrated class are saved as a [Claude Code](https://claude.com/claude-code) skill.
It lists what the legacy class does, writes the missing contract tests, runs them on both applications and
writes a report for a person to review. With the original application running on port 18080:

```text
/migrate-check MemberRegistration ../jboss-eap-quickstarts/kitchensink
```

Instructions: [SKILL.md](.claude/skills/migrate-check/SKILL.md). Example:
[report for MemberRegistration](docs/migrate-check/MemberRegistration.md).

## Configuration

| Environment variable                      | Purpose                                                  |
|-------------------------------------------|----------------------------------------------------------|
| `MONGODB_URI`                             | Connection string. Defaults to a local MongoDB.          |
| `APP_SECURITY_BOOTSTRAPUSERS_0_USERNAME`  | Account to create at startup if it does not exist        |
| `APP_SECURITY_BOOTSTRAPUSERS_0_PASSWORD`  | Its password, 12 to 72 characters                        |
| `APP_SECURITY_BOOTSTRAPUSERS_0_ROLES`     | `USER` or `ADMIN`                                        |
| `COMPANY_ISSUER_URI`                      | Identity provider, with the `oidc` profile               |
| `COMPANY_CLIENT_ID`, `COMPANY_CLIENT_SECRET` | The app's registration at the provider                |

With the `oidc` profile, roles come from a `roles` claim (`USER`, `ADMIN`), and API tokens must be issued
for the audience `kitchensink-api`.

Without the `local` profile no accounts are created unless you configure them. Serve the app over
HTTPS outside your own machine, because Basic credentials are sent with every API call.

## Licence

Apache 2.0, like the original. Validation messages and parts of the interface text come from the
Red Hat quickstart.
