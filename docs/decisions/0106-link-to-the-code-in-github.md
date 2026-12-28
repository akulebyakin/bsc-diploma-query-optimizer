# ADR 0106: A link to the code in the connected repository

- Status: accepted (asked for by the owner, project thread 2026-12-28)
- Date: 2026-12-28
- Uses the connection of ADR 0092 and ADR 0102

## Context
The problem page and the assistant name a method, and a person then searches for it. The collector already records the
full class name and the line; the project may have a connected GitHub repository.

## Decision
| Part | Choice |
|---|---|
| File | the only file of the newest commit of the connected branch whose path ends with the package and the outer class (`.java`, `.kt`) |
| Line | linked only when it is inside the recorded method in that file (`LINE`) |
| Code has moved | the beginning of the method, when the file has one method of that name (`METHOD`) |
| Method is gone, overloaded, or the file is Kotlin | the file, and the button says "Open file in GitHub" (`FILE`) |
| No repository, no file, two files, no answer of GitHub, or a problem without a place in the code (ADR 0105) | no button; the place can still be copied |
| Address | names the commit, so a later push does not move the line |
| Request | `getCodePlace`, apart from `getProblem`, because it waits for GitHub; an answer is kept for 5 minutes |
| Assistant | the button under the answer to "Where is it in the code?" comes from the server, never from the model's text |

## Alternatives
| Alternative | Why not |
|---|---|
| Build the path from the class name only | wrong in a multi-module repository, and nobody would see it |
| Code search of GitHub | ten requests a minute, and new code is found late |
| A Java parser | a library for one question; brackets and strings are enough to find a method's body |
| Let the model write the link | it can invent one |

## Consequences
- `LINE` says that the line is inside the method, not that the method is unchanged since the recording: the platform does
  not know the commit that ran.
- A private repository opens only for people with access to it in GitHub.
- A repository with more files than GitHub lists in one answer (100,000) gets no link.
