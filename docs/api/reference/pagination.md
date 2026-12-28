# Pagination, filtering and sorting

## 1. Which lists are paged
| Operation | Paged | Filters | Sort | Default order |
|---|---|---|---|---|
| `listProblems` | yes | `endpoint`, `type`, `status`, `period`, `q` | `sort` (`share`, `calls`), `order` (`asc`, `desc`) | share of time, then calls, descending; problem id ascending breaks ties |
| `listSuggestions` | yes | `status`, `kind`, `verdict` | - | suggestion id ascending |
| `listVerifications` | yes | - | - | newest first (requested time, then id, descending) |
| `listUsers` | yes | - | - | active users first, then id ascending |
| `listProjects` | no | - | - | name ignoring case, then id |
| `listEndpoints` | no | - | - | name |
| `listSnapshots` | no | - | - | newest first |
| `listProblemTypes` | no | - | - | by group, in the order of the catalogue |
| `listRoles` | no | - | - | DEVELOPER, TECH_LEAD, DBA, ADMINISTRATOR |

The unpaged lists are short by nature (projects of one installation, endpoints of one application, database copies,
four roles). The order of every list is stable: the last sort key is a unique id, so the same request returns the
same order and pages do not overlap while the data does not change.

## 2. Paging: offset pages
- `page`: page number from 0 (default 0).
- `size`: items per page from 1 to 200 (default 50).
- The response is an envelope with `items` and `page`:

```json
{
  "items": [ { "id": 3, "title": "Same query repeated: visits", "...": "..." } ],
  "page": { "number": 0, "size": 50, "totalElements": 2, "totalPages": 1 }
}
```

`totalElements` counts the items that match the filters; `totalPages` is `totalElements / size` rounded up. A page past
the end has an empty `items` list and is not an error. A value outside the limits is a 422 `VALIDATION_FAILED` with
the field code `OUT_OF_RANGE` (a non-number: `FORMAT`).

Read all pages:

```bash
page=0
while :; do
  body=$(curl -s "$QOPT/projects/1/problems?period=30d&status=ALL&page=$page&size=200" -H "Authorization: Bearer $TOKEN")
  echo "$body" | jq -c '.items[]'
  [ "$page" -ge $(( $(echo "$body" | jq .page.totalPages) - 1 )) ] && break
  page=$((page + 1))
done
```

**Why offset pages, not cursors.** The lists are small (at most a few hundred rows per project in the intended use),
the web interface shows page numbers and totals, and the data changes rarely between two requests of one reader. With
offset paging a row inserted or deleted between two page requests can shift the following rows by one; the stable
order with the id as tie breaker keeps the shift predictable. A cursor (keyset) API would avoid it; if lists grow, it can be
added as a new, optional parameter without breaking v1 (see [Versioning](versioning.md)).

**Upper bound of `page`.** `page` is at most 10 737 418, so that the offset `page * size` stays within 2^31-1 for
every `size`; a larger value is a 422 with `OUT_OF_RANGE` (since 0.3.1).

## 3. Filtering
Filters are query parameters, combined with AND; a missing or blank filter is not applied. Values are exact and
case-sensitive unless noted.

| Parameter | Operation | Rule |
|---|---|---|
| `endpoint` | `listProblems` | equals the endpoint name, e.g. `GET /owners` (URL-encode spaces and braces) |
| `type` | `listProblems` | `N_PLUS_ONE` or `FULL_SCAN` |
| `status` | `listProblems` | `OPEN` (default), `NOT_DETECTED`, `WONT_FIX`, or `ALL` for no filter |
| `period` | `listProblems` | `24h` (default), `7d`, `30d`: last detected within this period before the request; always applied |
| `q` | `listProblems` | case-insensitive substring of the normalized SQL, the endpoint name, the class name or the method name; `%` and `_` are matched literally |
| `status` | `listSuggestions` | a suggestion status |
| `kind` | `listSuggestions` | a suggestion kind |
| `verdict` | `listSuggestions` | verdict of the latest finished verification; suggestions never tested do not match |

An unknown enum value is a 422 with field code `FORMAT`. `listSuggestions` and `listVerifications` answer an unknown
project with an empty page rather than 404.

Examples on the demo data: [last 7 days](../examples/listProblems/200-last-7-days.json),
[default period, nothing found](../examples/listProblems/200-nothing-in-24h.json),
[suggestions filtered by status](../examples/listSuggestions/200-accepted-only.json).

## 4. Sorting
Only `listProblems` takes sort parameters: `sort=share` (share of the endpoint's database time, then calls) or
`sort=calls` (calls, then share), both in the direction of `order` (default `desc`), with the problem id ascending as
the last key. The other lists have the fixed order of section 1.
