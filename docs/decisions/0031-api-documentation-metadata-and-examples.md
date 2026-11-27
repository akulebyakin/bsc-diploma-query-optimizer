# ADR 0031: API documentation lives in the contract file; the contract test compares structure

- Status: accepted (architecture role, under the owner's delegation, 2026-11-27; owner review pending)
- Date: 2026-11-27
- Deciders: architecture role
- Amends ADR 0021 (what `OpenApiContractIT` compares). Issue #200, epic #199.

## Context
The university criterion "API documentation" asks for a description of every operation, parameter and field,
realistic examples for typical and edge cases, and a validated specification. `docs/api/openapi.yaml` is the reviewed
source (ADR 0021). `OpenApiContractIT` compares it with the document springdoc generates from the code using
openapi-diff, which also compares descriptions, summaries and examples. To pass, every text and example of the file
was repeated in Java (`ApiResponseTexts`, `ContractExamples`, annotations). Complete documentation would double
that copy: a second place to edit, a review burden, and no check of behaviour, since a text in Java proves nothing
about what the server returns.

## Options
| Criterion | A. Keep comparing everything | B. Compare structure; texts and examples only in the file; examples checked against real responses | C. Generate the file from the code (code first) |
|---|---|---|---|
| Places to write a description | Two (file and Java) | One (file) | One (Java annotations) |
| Drift of structure detected | Yes | Yes | Not applicable |
| Drift of examples detected | Only between two copies | Against real responses (issue #203) | No |
| ADR 0021 (file is the source) | Kept | Kept | Reversed |
| Swagger UI shows | The generated copy | The reviewed file and the generated document | The generated document |

## Decision
Option B.
- `OpenApiContractIT` removes documentation-only metadata from both documents before the comparison
  (`DocumentationMetadata`): titles, summaries, descriptions, examples, external documentation and `x-` extensions.
  Paths, operations and their IDs, parameters, schemas (types, formats, constraints, enums, required, defaults),
  request bodies, media types, status codes, headers and security are still compared. Two tests show that a text
  change is not reported and a removed response property is.
- The texts and examples are written only in `docs/api/openapi.yaml` and the files it references.
  `ContractExamples` loses its copies of the examples and becomes `SharedResponses`; the descriptions of the four
  shared responses in `ApiResponseTexts` stay as markers that turn a response into a `$ref`.
- Examples are captured from real responses and compared with them (issue #203), so they cannot drift.
- Swagger UI in `qopt-api` (signed-in users only) shows the reviewed file first (`/api-docs/openapi.yaml`, copied
  from `docs/api/` at build time) and the generated document second; "Try it out" sends the CSRF header.

## Consequences
- A description or example in the file can no longer break the build through the contract test; Redocly and Spectral
  (issue #201) check that they exist and are well formed.
- The annotations in the controllers may keep short texts; they are not compared and are not the documentation.
- Found while writing this ADR: openapi-diff does not compare the item schema of an array in an OpenAPI 3.1 document
  (the parser models `type: [array]` as a generic JSON schema). This was already true before; a property removed
  from `RoleInfo` (returned as an array) goes unnoticed, while one removed from an object response is reported.
  Issue #203 closes the gap by validating real responses against the contract schemas.
