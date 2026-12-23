# Kitchensink on Spring Boot and MongoDB

The `kitchensink` member registration app from the
[Red Hat JBoss EAP quickstarts](https://github.com/jboss-developer/jboss-eap-quickstarts), migrated
from JBoss EAP, JSF, EJB and JPA to **Spring Boot 4.2, Java 21 and MongoDB 8**.

How and why it was migrated: [docs/MIGRATION.md](docs/MIGRATION.md).

## Run it

You need Git and Docker.

```bash
git clone https://github.com/praveenseenu/kitchensink-mongodb.git
cd kitchensink-mongodb
docker compose up --build
```

Open <http://localhost:8080/kitchensink> and sign in:

| Username | Password            | Can do                     |
|----------|---------------------|----------------------------|
| `admin`  | `admin-local-only`  | View and register members  |
| `viewer` | `viewer-local-only` | View members               |

These accounts exist only in the `local` profile, which Compose turns on. Stop with
`docker compose down`; add `-v` to delete the data too.

To run the app outside Docker (JDK 21 or later and Maven 3.9 or later):

```bash
docker compose up -d mongo
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

## REST API

Every call needs HTTP Basic credentials.

| Request                       | Role          | Result                                                        |
|-------------------------------|---------------|---------------------------------------------------------------|
| `GET /rest/members`           | USER or ADMIN | All members, by name                                          |
| `GET /rest/members/{id}`      | USER or ADMIN | One member, or 404                                            |
| `POST /rest/members`          | ADMIN         | 200 and an empty body; 400 invalid input; 409 email taken     |
| `GET /actuator/health`        | none          | Health; also `/liveness` and `/readiness`                     |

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

## Configuration

| Environment variable                      | Purpose                                                  |
|-------------------------------------------|----------------------------------------------------------|
| `MONGODB_URI`                             | Connection string. Defaults to a local MongoDB.          |
| `APP_SECURITY_BOOTSTRAPUSERS_0_USERNAME`  | Account to create at startup if it does not exist        |
| `APP_SECURITY_BOOTSTRAPUSERS_0_PASSWORD`  | Its password, 12 to 72 characters                        |
| `APP_SECURITY_BOOTSTRAPUSERS_0_ROLES`     | `USER` or `ADMIN`                                        |

Without the `local` profile no accounts are created unless you configure them. Serve the app over
HTTPS outside your own machine, because Basic credentials are sent with every API call.

## Licence

Apache 2.0, like the original. Validation messages and parts of the interface text come from the
Red Hat quickstart.
