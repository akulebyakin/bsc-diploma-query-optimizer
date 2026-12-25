# ADR 0010: Database copies come from a folder on the platform server

- Status: accepted, amended by ADR 0078 (upload through the site; an administrator may add a copy too)
- Date: 2026-11-23
- Deciders: owner (open decision O3 of the UX specification, answered in issue #62)

## Context
A verification restores a `pg_dump` of the target database into a fresh container (ADR 0005). The dump has to reach
the platform before it can be registered as a database copy (`database_snapshot`, SCR-12). Dumps of real databases
are often several gigabytes. The UX specification left open how the file gets there (O3).

## Options
| Criterion | A. Folder on the platform server | B. Browser upload |
|---|---|---|
| Large files (GB) | No limit; copied with the usual tools (scp, rsync, a mounted volume) | Needs multipart limits, resumable upload, temporary storage |
| Failure cases in the platform | File missing, not a custom-format dump, unsupported version | The same plus interrupted uploads, disk full during upload, timeouts |
| Who can add a file | Whoever can write to the folder, then a DBA registers it in SCR-12 | A DBA in the browser |
| Work in this release | Small | Large |

## Decision
Option A. The platform reads `QOPT_SNAPSHOT_DIR` (`qopt.snapshots.dir`). In SCR-12 a DBA enters the name of a file in
that folder; the platform accepts only a plain file name (no path, no symbolic link), reads the custom-format header
(`pg_dump -Fc`, V-12), checks the server version (ERR-15: 9.2 to 18, what the replay's `pg_restore` 18 restores),
computes size and SHA-256 and registers the file (ERR-14 if the same file is already registered for the project).
Without a configured folder SCR-12 shows the list only, with I-10.

## Consequences
- No upload code, no size limits in the web server; the DBA or an operator copies the file to the server first.
- The folder must be readable by the platform process and, for verification, by the replay (the job of PLAN.md step 9).
- Browser upload stays possible later as a second way to fill the same folder.
