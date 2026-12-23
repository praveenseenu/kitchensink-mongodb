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
| 8. Scale | `ObjectId` and paging, replica set, data migration, company sign-in | New tests; the contract tests still pass unchanged; primary killed under load |

The baseline was recorded before any new code. In this small app the contract tests were then written
alongside the new code and run against both versions; on a larger system they should come first.

On a larger codebase, phases 4 to 6 repeat for each business capability behind a routing layer (the
strangler fig pattern), so old and new run side by side and each slice can be rolled back. The full plan is
in [LARGE_SCALE_PLAN.md](LARGE_SCALE_PLAN.md).

## What replaced what

| Legacy | Now | Why |
|--------|-----|-----|
| WAR on JBoss EAP | Executable jar in a container | No application server to run or patch |
| `Member` JPA entity | `Member` document and `MemberRegistrationRequest` input | Clients can no longer set fields such as `id` |
| `EntityManager`, Criteria API | `MemberRepository` (Spring Data MongoDB) | Queries derived from method names |
| `@GeneratedValue` sequence | `ObjectId`, and `MemberNumbers` for the public number | Existing URLs keep working |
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
{ _id: ObjectId("..."), number: Long(1), name: "Jane Doe", email: "jane@mailinator.com",
  phoneNumber: "2125551234" }    // plus migrated: true if copied from the legacy database
// counters
{ _id: "members", value: Long(50) }
// users
{ _id: "admin", passwordHash: "{bcrypt}...", roles: ["ADMIN"] }
```

- `uk_members_email` `{ email: 1 }`, unique: enforces one registration per email.
- `uk_members_number` `{ number: 1 }`, unique: finds a member by its legacy id.
- `ix_members_name_id` `{ name: 1, _id: 1 }`: returns each page already sorted.

### Decisions

**`ObjectId` as the key, and the old id as `number`.** Any instance can create an `ObjectId` without
asking the database. But legacy ids appear in public URLs, and other systems may have stored them, so
they stay as `number`. `/rest/members` shows it as `id`, exactly as before; `/rest/v2/members` uses the
`ObjectId`. The first version of this app used the number as `_id`; its data is converted at startup.
Stop version 1 before starting version 2, because it cannot read the new documents.

**Numbers are reserved 50 at a time.** Each instance updates the shared counter once per 50
registrations instead of every time. The cost is gaps after a restart, as with a cached SQL sequence.

**Paging continues from the last member seen.** `skip` reads and discards every earlier page. A position
of `(name, _id)` goes straight to the right place in the index, so late pages cost the same as the
first; a test with 2,000 members checks how many documents are read. The cost: you can go to the next or
previous page, but not jump to page 37.

**Sorting happens in MongoDB, from an index.** The list can be sorted by id, name or email because each has
an index in that order, which MongoDB can also read backwards. Sorting by phone number is not offered: it
would need another index, or an in-memory sort of the whole collection.

**Uniqueness is checked twice.** The service looks first, to give a friendly answer cheaply. Two
simultaneous requests can both pass that check, so the unique index decides, and its error becomes
the same 409. A test sends 20 simultaneous registrations to prove it.

**`insert`, not `save`.** In Spring Data, `save` on a document that already has an id is an upsert
and could overwrite a member.

**Validation in the app and in the database.** The app gives useful messages; `$jsonSchema` protects
the data from scripts and other services.

**Two security filter chains.** The API is stateless. The web pages use a session and CSRF protection.
So that the REST links on the page open without a second sign-in, the API accepts the web session too, but
only for `GET`. Writes ignore it, because a browser sends the session cookie even when another site
triggers the request.
Who may do what is defined once; how people sign in is a separate choice, `SignInMethod`:

| | Default | `oidc` profile |
|-|---------|----------------|
| Web pages | Login form, accounts in MongoDB | Company sign-in page (OpenID Connect, with PKCE) |
| API | HTTP Basic | Access token: signature, issuer, expiry and audience are checked |

The default needs no other server, which keeps the demo simple. Production should use `oidc`.

**Three MongoDB nodes.** A write counts once a majority has it, so losing one node loses nothing that was
confirmed. In a local test, members were registered continuously while the primary was stopped, and
again while it was killed. Every confirmed registration was still there. The clean stop caused no errors.
The kill caused one 503, because electing a new primary took longer than the 5 seconds the app waits.

## Moving the data

The legacy quickstart had one row in an in-memory database, so `docker/legacy-db` provides a PostgreSQL
database with the same table and 500 made-up members. The `migration` profile then:

1. **Copies in batches**, in id order. Rows are compared with MongoDB and only differences are written.
2. **Catches up** when run again, using the same code: new, changed and removed rows. It is safe to stop
   and restart at any point.
3. **Compares** every field of every row, writes nothing, and exits with an error if anything differs.

Copied members are marked `migrated: true`. Members registered in the new app are never changed or
removed; if one clashes with a legacy row, the row is reported by id. Rows that break a validation rule
are reported the same way, without printing personal data. If the legacy table is suddenly empty, the
migration stops instead of removing everything.

To switch over: run it once while the old app is live, repeat until little changes, make the old app
read-only, run it a last time, and move traffic once it succeeds. Afterwards the `migration` package can
be deleted; a test ensures nothing depends on it.

Each run reads the whole legacy table. For very large tables, or a switch without a read-only moment, use
change data capture instead, for example MongoDB Relational Migrator.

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

- `GET /rest/members` returns everyone, as before. It should be retired once clients use version 2.
- Emails are still case-sensitive, as before. Changing that needs a check for existing clashes and an
  index with a case-insensitive collation.
- The default login form has no rate limiting. With company sign-in, that is the provider's job.
- Sessions are held in memory, so several instances need sticky sessions or Spring Session.
- All three MongoDB nodes run on one machine, without authentication or TLS. That shows failover, but does
  not protect against losing the machine. Production needs separate machines, or Atlas.
- The bundled Keycloak runs in development mode with example accounts. It is only for local use.
- The member total on the page is an exact count, which reads an index from start to end. MongoDB's instant
  estimate was tried first, but showed 345 instead of 503 after a node was killed. With millions of
  members, keep a separate counter or drop the total.
- Speed under heavy load has not been measured.

## Use of GenAI

This migration was done with Claude Code: analysing the legacy code, probing its behaviour, and
drafting code, tests and documentation. Generated work was not trusted on sight. The contract tests
had to pass on the original app before they counted as evidence for the new one, and bugs were
introduced on purpose (no unique index, open API, changed message) to confirm that tests failed.

The checking step is saved as a repeatable workflow, `/migrate-check` (see the README), so that it can be run
for each class of a larger system. The legacy application decides what is correct, not the AI: a test that
fails there is wrong. The workflow may not change the application or weaken a test, and a person decides
what to do about differences. Its first use, on `MemberRegistration`, added four tests and found no
differences ([report](migrate-check/MemberRegistration.md)).
