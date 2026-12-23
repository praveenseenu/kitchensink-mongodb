# Design

How the application is built, and which principles and patterns it uses. Why it was built this way:
[MIGRATION.md](MIGRATION.md). How the approach would work for a much larger system:
[LARGE_SCALE_PLAN.md](LARGE_SCALE_PLAN.md).

## High-level design

```mermaid
flowchart LR
    person["Person<br/>(browser)"]
    system["Other system<br/>(API client)"]
    idp["Company sign-in<br/>(OpenID Connect, optional)"]
    subgraph app["Kitchensink (Spring Boot)"]
        web["Web pages<br/>session and CSRF token"]
        api["REST API<br/>v1 as before, v2 paged"]
        core["Member use cases"]
    end
    db[("MongoDB<br/>3-node replica set")]
    old[("Legacy SQL database")]
    job["Migration job<br/>(removed after the switch)"]

    person --> web
    system --> api
    web --> core
    api --> core
    core --> db
    app -.-> idp
    old --> job --> db
```

| Quality | How it is met |
|---------|---------------|
| Compatible | `/rest/members` answers like the original; the same contract tests run on both applications |
| Available | Three database nodes, readiness and liveness checks, graceful shutdown, 503 within seconds of an outage |
| Scalable | Members are independent of the instance that wrote them; pages are read from an index |
| Secure | Nothing about members is public, roles are checked on the server, passwords are stored hashed |
| Changeable | Small packages with one-way dependencies, checked in every build |

It is one deployable application, not microservices: there is one business capability and one team. The
packages are the lines along which it could be split.

## Low-level design

### Packages

```mermaid
flowchart TD
    web --> member
    web --> security
    web --> insights
    insights --> member
    config --> member
    migration --> member
```

| Package | Responsibility |
|---------|----------------|
| `member` | The business rules and their storage. Knows nothing about HTTP or security |
| `web` | Turns HTTP into calls to `member`, and errors into responses |
| `security` | Who you are and what you may do |
| `migration` | Copies legacy data. Nothing depends on it, so it can be deleted |
| `insights` | The "Behind the scenes" page, only in the `local` profile |
| `config` | Framework settings and demo data |

### Main classes

```mermaid
classDiagram
    MemberRestController --> MemberService
    MemberRestControllerV2 --> MemberService
    MemberPageController --> MemberService
    MemberService --> MemberRepository
    MemberService --> MemberNumbers
    MemberService --> MemberPageReader
    MemberPageReader ..> MemberOrder
    MemberPageReader ..> MemberCursor
    SecurityConfig --> SignInMethod
    SignInMethod <|.. AccountSignIn
    SignInMethod <|.. CompanySignIn
    class SignInMethod {
        <<interface>>
        configureApi(http)
        configureWeb(http)
    }
    class MemberService {
        register(request)
        findPage(order, after, before, size)
        findById(id)
        findByNumber(number)
    }
```

### Registering a member

```mermaid
sequenceDiagram
    participant C as Client
    participant S as Security
    participant W as Controller
    participant M as MemberService
    participant D as MongoDB
    C->>S: POST /rest/members
    S-->>C: 401 not signed in, 403 not an ADMIN
    S->>W: allowed
    W-->>C: 400 invalid fields
    W->>M: register(request)
    M->>D: is the email taken?
    M-->>C: 409 email taken
    M->>D: insert
    D-->>M: refused by the unique index if someone was faster (409)
    M-->>C: 200 registered
```

### Errors

The business code throws exceptions that say what went wrong. One class per kind of client decides how to
show them: `RestExceptionHandler` as JSON, `PageExceptionHandler` as a page.

| Problem | API | Web page |
|---------|-----|----------|
| Invalid field | 400 with a message per field | Message next to the field |
| Email taken | 409 | Message next to the email |
| Unknown member | 404 | Not applicable |
| Unknown page position or sort order | 400 | Back to the first page |
| Database unavailable | 503 | Error page, 503 |
| Anything unexpected | 500, details only in the log | Error page, 500, details only in the log |

### Validation, in two layers

1. `MemberRegistrationRequest`: the original rules, for the API and the form alike.
2. MongoDB: `$jsonSchema` and unique indexes, for every program that writes.

## Principles

| Principle | Where to see it |
|-----------|-----------------|
| Single responsibility | `MemberService` holds the use cases, `MemberPageReader` paging, `MemberNumbers` numbering |
| Open/closed | Company sign-in was added as a new `SignInMethod`; the access rules in `SecurityConfig` did not change |
| Liskov substitution | `SecurityConfig` treats both sign-in methods the same, and never asks which one it has |
| Interface segregation | `SignInMethod` has two methods. `MemberCursor` and `MemberPageReader`'s methods are hidden from other packages |
| Dependency inversion | Classes receive what they need through the constructor. `SecurityConfig` depends on the `SignInMethod` interface |
| Don't repeat yourself | The API and the form share one input class and one service |
| Fail fast | A migration that does not match exactly stops with an error |
| Least privilege | The container does not run as root; CI can only read the repository |

Some of these are rules in `ArchitectureTest`, so breaking them fails the build: no cycles between packages,
no field injection, `member` does not know about the web, controllers do not use repositories, nothing
depends on the migration, and no JBoss, EJB, JSF or JPA class can return.

## Patterns

| Pattern | Class | Problem it solves |
|---------|-------|-------------------|
| Strategy | `SignInMethod` with `AccountSignIn` and `CompanySignIn` | Change how people sign in through configuration |
| Repository | `MemberRepository` | Business code without query code |
| Service layer | `MemberService` | One place for the rules, used by the API and the pages |
| Data transfer object | `MemberRegistrationRequest` | Clients cannot set fields such as `id` |
| Value object | `MemberOrder`, `MemberCursor` | An invalid sort order or position cannot exist |
| Template method | `MemberApiContract` | The same tests run on the old and the new application |
| Post/Redirect/Get | `MemberPageController` | Refreshing the page does not register twice |
| Block allocation (hi/lo) | `MemberNumbers` | One counter update per 50 registrations |

## Left out on purpose

A pattern that solves no problem here only adds code to read.

- **Interfaces with one implementation**, such as `MemberService` and `MemberServiceImpl`. The class can be
  replaced in tests as it is. An interface is easy to extract when a second implementation appears.
- **Hexagonal architecture.** `Member` carries a few Spring Data annotations. Separate storage and domain
  models would mean mapping between two identical classes.
- **Events, CQRS, a cache.** Nothing else reacts to a registration, and reads are already served by an index.
- **Microservices.** See the high-level design.
