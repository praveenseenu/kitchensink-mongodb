# How kitchensink was migrated

## Approach

The app is small, but it was treated as one slice of a larger system. Each phase produces something
that can be checked before the next one starts.

| Phase | Work | Check before moving on |
|-------|------|------------------------|
| 1. Baseline | Ran the original on WildFly and recorded its responses, including for bad input | Behaviour is known, not assumed |
| 2. Safety net | Wrote contract tests over plain HTTP | They pass on the **legacy** app |
| 3. Scaffold | Spring Boot project, Docker, CI, coverage gate | Builds and starts |
| 4. Data | Document model, indexes, schema rules, id generation | Integration tests on a real MongoDB |
| 5. Logic and API | Service, REST controller, error handling | The same contract tests pass on the **new** app |
| 6. User interface | JSF page rebuilt in Thymeleaf | Web tests and a manual check |
| 7. Hardening | Security, health checks, outage behaviour | Security tests; MongoDB stopped and restarted |

The baseline was recorded before any new code. In this small app the contract tests were then written
alongside the new code and run against both versions; on a larger system they should come first.

On a larger codebase, phases 4 to 6 repeat for each business capability behind a routing layer (the
strangler fig pattern), so old and new run side by side and each slice can be rolled back.

## What replaced what

| Legacy | Now | Why |
|--------|-----|-----|
| WAR on JBoss EAP | Executable jar in a container | No application server to run or patch |
| `Member` JPA entity | `Member` document and `MemberRegistrationRequest` input | Clients can no longer set fields such as `id` |
| `EntityManager`, Criteria API | `MemberRepository` (Spring Data MongoDB) | Queries derived from method names |
| `@GeneratedValue` sequence | `MemberIdGenerator`, atomic `$inc` on a counter document | Keeps numeric ids in URLs |
| `@UniqueConstraint` | Unique index on `email` | Enforced by the database, as before |
| Table DDL (`hbm2ddl`) | `MemberCollectionInitializer`: indexes and `$jsonSchema` | Rules hold for every writer |
| `@Stateless` EJB | `MemberService` | One document per write, so no transaction is needed |
| CDI event refreshing the list | Redirect after a successful post | The next page load reads fresh data |
| JAX-RS resource | `MemberRestController`, `RestExceptionHandler` | Error handling moves out of the endpoint |
| JSF page and `MemberController` | Thymeleaf page and `MemberPageController` | Server-rendered as before, without view state |
| `KitchensinkMessages`, `faces-config.xml` | `messages*.properties`, `WebConfig` | Still English, French and Spanish |
| `import.sql` | `DemoDataInitializer` (`local` profile only) | No demo data in production |

## Data model

```js
// members
{ _id: Long(1), name: "Jane Doe", email: "jane@mailinator.com", phoneNumber: "2125551234" }
// counters
{ _id: "members", value: Long(1) }
// users
{ _id: "admin", passwordHash: "{bcrypt}...", roles: ["ADMIN"] }
```

- `uk_members_email` `{ email: 1 }`, unique: enforces one registration per email.
- `ix_members_name_id` `{ name: 1, _id: 1 }`: returns the list already sorted.

### Decisions

**Numeric ids instead of `ObjectId`.** Ids appear in public URLs, and other systems may have stored
them. The cost is one extra write per registration, and one counter document that all registrations
share. If registration volume made that a bottleneck, the options are reserving ids in blocks or
moving to `ObjectId` in a new API version.

**Uniqueness is checked twice.** The service looks first, to give a friendly answer cheaply. Two
simultaneous requests can both pass that check, so the unique index decides, and its error becomes
the same 409. A test sends 20 simultaneous registrations to prove it.

**`insert`, not `save`.** In Spring Data, `save` on a document that already has an id is an upsert
and could overwrite a member.

**Validation in the app and in the database.** The app gives useful messages; `$jsonSchema` protects
the data from scripts and other services.

**Two security filter chains.** The API is stateless with HTTP Basic. The web pages use form login, a
session and CSRF protection.

## Intentional differences from the legacy app

| Situation | Legacy | Now |
|-----------|--------|-----|
| Any access | Open to everyone | Login required; only ADMIN can register |
| Malformed JSON | 500 | 400 |
| Client sends an `id` | 400 that exposes a Java class name | `id` is ignored |
| Same email twice at the same instant | Often a 400 that exposes a transaction error | 409 "Email taken" |
| A field breaks two rules | Either message, at random | Always the same message |
| API error language | English in the recorded run, even with `Accept-Language: fr` | Follows `Accept-Language` |
| 404 and 415 responses | Empty body | JSON body |
| Database down | Not tested | 503 within seconds; readiness fails, liveness does not |

## Known limits

- `GET /rest/members` returns everyone, as before. Large collections need paging, which changes the API.
- Emails are still case-sensitive, as before. Changing that needs a check for existing clashes and an
  index with a case-insensitive collation.
- No login rate limiting. Production should use an identity provider (OIDC) rather than Basic.
- Sessions are held in memory, so several instances need sticky sessions or Spring Session.
- The legacy database was in memory with one seed row, so there was no data to move.

## Use of GenAI

This migration was done with Claude Code: analysing the legacy code, probing its behaviour, and
drafting code, tests and documentation. Generated work was not trusted on sight. The contract tests
had to pass on the original app before they counted as evidence for the new one, and bugs were
introduced on purpose (no unique index, open API, changed message) to confirm that tests failed.
