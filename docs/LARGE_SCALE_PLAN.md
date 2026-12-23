# Migrating a far larger system the same way

Kitchensink has about ten classes and one table. This plan shows how the approach would work for a system
with, say, hundreds of classes and tables. **Done here** marks what this repository really contains; the rest
is a plan and has not been tried.

## 1. Break the problem up

Split by business capability, not by technical layer. "All entities, then all services" delivers nothing usable
until the end. One capability, from page to database, can go live and be rolled back alone.

1. **Inventory.** List screens, endpoints, tables, jobs and integrations. Use access logs to find what nobody
   uses, and do not migrate it.
2. **Map dependencies.** Which code writes which table? Tables written by several capabilities are the hardest
   part, so find them first.
3. **Draw the boundaries.** Give every table one owner.
4. **Order the slices.** Start with one that is small but real, and proves the whole path. Then take the risky
   ones while there is still time. Leave rarely used ones for last.

Kitchensink is that first slice: member registration, with a page, an API, a table and validation.

### Every slice follows the same steps

| Step | Finished when | In this repository |
|------|---------------|--------------------|
| Record behaviour | Responses of the running legacy application are known | **Done here** |
| Safety net | Contract tests pass on the legacy application | **Done here**: `MemberApiContract` |
| Data model | Designed from how the data is read, with indexes and rules | **Done here** |
| Logic and API | The same contract tests pass on the new application | **Done here** |
| Copy data | Every field compared, no differences | **Done here**: `migration` package |
| Go live | Small share of traffic first, then more, error rates compared | Plan |
| Remove | Old code, copied table and migration code deleted | Prepared: a test keeps the migration code removable |

Small tasks follow from this table: each row is one or a few reviewable pull requests with a clear end.

## 2. Infrastructure

```mermaid
flowchart LR
    users["Users and systems"] --> router["Routing layer"]
    router -->|"migrated slices"| new["New application"]
    router -->|"everything else"| old["Legacy application"]
    new --> mongo[("MongoDB")]
    old --> sql[("SQL database")]
    sql -->|"copy and catch up"| mongo
```

- **Routing layer** (strangler fig pattern): sends each path to the old or new application. Rolling back is a
  routing change, not a deployment. Plan.
- **Environments:** the same container image everywhere, only configuration differs. **Done here:** Dockerfile,
  Compose, environment variables. Plan: test and production environments, created from code.
- **Shared sign-in**, so that users do not notice which application answers. **Done here:** OpenID Connect.
- **Observability:** the same dashboards for old and new, to compare them. **Done here:** health checks.
  Plan: metrics, tracing and central logs.

## 3. Scaffolding

Build once, use for every slice:

- a project template with security, error format, health checks and tests. This repository could be the start.
- a pipeline that runs all tests and builds the image on every change. **Done here:** GitHub Actions.
- a coverage limit and architecture rules that fail the build. **Done here:** JaCoCo, `ArchitectureTest`.
- a real database for every test run. **Done here:** Testcontainers.
- a repeatable check of one legacy class with GenAI. **Done here:** `/migrate-check`.
- automatic updates and vulnerability checks for dependencies. Plan.

## 4. Risks

| Risk | How to reduce it | Here |
|------|------------------|------|
| Behaviour nobody documented | The running application decides, not its documentation | **Done** |
| Data lost or changed | Compare every field; stop on any difference | **Done** |
| Wrong and hard to undo | Go live per slice; keep the old system ready; roll back by routing | Plan |
| Writes after the switch are missing in the old system | Copy new data back until rolling back is no longer needed | Plan |
| Two systems write the same data | One owner per table; the other side calls its API | Plan |
| New system is slower | Check query plans; load test each slice with real data sizes | Query plans **done**, load test plan |
| Old technology creeps back | Architecture tests | **Done** |
| Business waits too long | Each slice brings something usable; only urgent fixes in the old code | Plan |
| AI writes plausible but wrong code | Tests must pass on the legacy application first; people review and decide | Tests **done**, second reviewer plan |

## 5. Quality

A slice is finished when:

- contract tests pass on both applications, and every intended difference is written down
- unit, integration, security and architecture tests pass, above the coverage limit
- its queries use an index
- its data was compared without differences
- rolling it back was practised, not only described
- someone other than the author reviewed it

## 6. Moving data without stopping

1. Copy everything while the old system is in use.
2. Catch up with changes until few are left. For large tables, use change data capture instead of reading the
   whole table again, for example MongoDB Relational Migrator.
3. Make the slice read-only for a moment, catch up a last time, compare, and switch the route.
4. Keep the old data until the new system has proven itself.

Steps 1, 2 and the comparison are **done here**, tested with 500 rows.

## 7. Teams

One team first builds the scaffolding and the first slice. Later teams each own whole slices and reuse it.
Decisions that affect everyone are written down with their reasons, as in [MIGRATION.md](MIGRATION.md).
