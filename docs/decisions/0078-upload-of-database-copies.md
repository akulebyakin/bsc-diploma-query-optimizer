# ADR 0078: Database copies are uploaded through the site

- Status: accepted (owner's choice of the mockup, project thread 2026-12-25)
- Date: 2026-12-25
- Amends: ADR 0010 (only a file of the server folder), UX specification 3.3 (only a DBA adds a copy)

## Context
The page "Database copies" asked for a file name "in the folder for database copies on the platform server" and did not
say which folder. Without access to the server's disk nobody could add a copy.

## Options
| Criterion | A. Upload in parts | B. Upload in one request | C. Only show the folder path |
|---|---|---|---|
| Slow connection | works; continues after a break | Traefik 3 cuts a request body after 60 s | - |
| Person without access to the server | can add a copy | can add a copy | cannot |
| New infrastructure | one volume | one volume, longer proxy timeout | none |

## Decision
A, with the server folder kept as the way for larger files.

| Topic | Rule |
|---|---|
| Who | DBA or administrator |
| Limit | 2 GB (`QOPT_SNAPSHOT_MAX_UPLOAD_SIZE`): the disk of the VM has 80 GB, and a verification also restores the copy |
| Free space | refused when less than `QOPT_SNAPSHOT_MIN_FREE_SPACE` would stay free, counting unfinished uploads |
| Parts | 8 MB; the server names the next byte, so the same file (name, size, time) of the same user continues |
| Check | the header after the first part, the whole file at the end; a refused file is removed |
| Storage | volume `snapshot-uploads`: `qopt-api` writes, `qopt-worker` reads. The server folder stays read-only |
| File name | a random name on disk; the user's name is only shown |
| Clean-up | an unfinished upload is removed a day after its last part |
| Delete | an uploaded file is erased, a file of the server folder stays there. The row stays, so results stay. Refused while a verification uses the copy |
| Server folder | its path on the host comes from `QOPT_SNAPSHOT_HOST_DIR`; only those who may add a copy see it |

## Consequences
- A dump is untrusted SQL. It is restored only in the isolated container of ADR 0005, as before.
- The metadata backup (deployment.md 11.5) does not hold the uploaded files; a lost copy is uploaded again.
- Deployment: the compose file changes (volume, variables), so new images alone do not turn uploads on.
