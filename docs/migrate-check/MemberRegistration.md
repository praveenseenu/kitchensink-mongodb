# migrate-check: MemberRegistration

Legacy class: `service/MemberRegistration.java`, a `@Stateless` EJB that saves a member and fires an event.
Replaced by: `MemberService.register`, `MemberNumbers`, `MemberRegistrationRequest`.

**Result: no differences found.** Four gaps in the contract tests were filled.

| Behaviour | Evidence | Result |
|-----------|----------|--------|
| A registered member gets an id and can be read at once | `registeringReturns200WithEmptyBodyAndTheMemberCanBeRead` | Same, already tested |
| The same email twice is refused | `duplicateEmailIsAConflict` | Same, already tested |
| Emails that differ only in case are different | `emailsDifferingOnlyInCaseAreDifferent` | Same, already tested |
| Values are stored exactly as sent: spaces, accents, HTML | `valuesAreStoredExactlyAsSent` | Same, **new test** |
| A rejected registration stores nothing and changes nobody | `rejectedRegistrationsLeaveNothingBehind` | Same, **new test** |
| Later members get higher ids | `laterMembersGetHigherIds` | Same, **new test** |
| Limits are inclusive: name 25, phone 10 to 12 | `lengthLimitsAreInclusive` | Same, **new test** |
| An `id` sent by the client | "Intentional differences" in [MIGRATION.md](../MIGRATION.md) | Changed on purpose |
| The same email at the same instant | "Intentional differences" in [MIGRATION.md](../MIGRATION.md) | Changed on purpose |

## Needs a decision

Nothing.

## Not checked

- `memberEventSrc.fire` refreshes the list on the legacy web page. That is internal to the old page; the new
  page reads the list again after each registration.
- Ids can have gaps in both applications. The test asks only for increasing ids, not consecutive ones.

## Test run

Legacy application on WildFly 42, `LegacyContractIT`:
`Tests run: 13, Failures: 0, Errors: 0, Skipped: 0`

This application, `MigratedContractIT`:
`Tests run: 16, Failures: 0, Errors: 0, Skipped: 0`
