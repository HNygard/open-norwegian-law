---
name: verify
description: Verify a change in open-norwegian-law (reading amendments, consolidating laws, law references) before opening a pull request or saying it is done. Gives the commands, what counts as pass or fail, and the evidence to put in the pull request.
---

# Verify an open-norwegian-law change

What the output is and its known gaps: `README.md`, "Consolidated laws" and
"Kjente hull".

## 1. Tests

```bash
mvn test
```

- **Pass:** `BUILD SUCCESS`, `Failures: 0, Errors: 0`.

## 2. Consolidate every law

For a change in `no.law.amendment` (the classes in `CLAUDE.md`). Needs a clone of
norsk-lovtidend; about 5 minutes. The script pulls that clone first.

```bash
git -C <norsk-lovtidend> log -1 --format=%h
tools/consolidate-all.sh <norsk-lovtidend>
git diff --stat -- konsolidert | tail -1
git diff -- konsolidert/SUMMARY.md
```

- **A refactoring passes** when `git status --short konsolidert` is empty. The output
  is deterministic: same code and same input give the same bytes.
- **A change of the rules passes** when the diff holds only laws the change is about.
  Read at least five changed laws, or all if fewer, against the announcement in
  `<norsk-lovtidend>/cache/`. Text in the wrong place is worse than a change left out.
- **A diff you cannot explain:** run the script on the base commit with the same
  norsk-lovtidend commit. A diff there too comes from newer input, not from you;
  commit that separately.

## 3. SUMMARY.md makes sense

- "Lover konsolidert" is unchanged, unless norsk-lovtidend got new laws.
- "Fullstendige" + "Ikke fullstendige" = "Lover konsolidert".
- "Endringer satt inn" goes up, or you can say which wrong changes went away.
- "Endringer utelatt" goes up only if changes that used to be missed are now seen.

## In the pull request

A "Verified" section: the test count, the norsk-lovtidend commit, the numbers from
`SUMMARY.md` before and after, how many files changed, and the laws you read with
what you saw. Commit the new `konsolidert/` in the same pull request.
