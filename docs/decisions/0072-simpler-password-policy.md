# ADR 0072: Simpler password policy

- Status: accepted (owner, project thread 2026-12-24)
- Date: 2026-12-24
- Amends: ADR 0019 (password policy of the realm)

## Context
Self sign-up (ADR 0067) asked for 12 characters. The owner finds this too strict for people who try the platform.

## Decision
| Rule | Before | Now |
|---|---|---|
| Length | 12 | 7 |
| Latin letter | - | at least 1 |
| Symbol (not a letter or digit) | - | at least 1 |
| Not the user name, not one of the last 3, Argon2 | yes | unchanged |

## Consequences
- Weaker than NIST SP 800-63B-4 advises for a password as the only factor (length over composition). Accepted for a
  demo; online guessing stays limited by the lockout after 5 failures (`docs/backend/keycloak.md` section 3).
- A realm is imported only once, so a running realm changes only in the admin console.
- Existing passwords stay valid; the policy applies when a password is set.
