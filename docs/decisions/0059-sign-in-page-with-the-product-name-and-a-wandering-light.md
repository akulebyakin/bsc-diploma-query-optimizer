# ADR 0059: Sign-in page with the product name and a wandering light

- Status: accepted (variant chosen by the owner on 2026-12-21)
- Date: 2026-12-21

## Context
Since ADR 0019 the e-mail and password are entered on the Keycloak login page, so SCR-01 only explains the product
and leads there. It still had a heading, a lead line, two help sentences, info banners and a product picture
(`ProductPreview`). The owner compared four mockups of a shorter, darker page
([canvas](https://claude.ai/artifact/7hkAbKqwTCfX6TnuFG8cAr)) and chose variant 3, "Big name" (`Glow.dc.html`),
to be built 1:1.

## Decision
| Part | Desktop (mockup 1440 x 900) | Phone (< 600 px, layout of `Phone.dc.html`) |
|---|---|---|
| Name | `h1` "Query Optimizer", 76 px, mark 72 px, side by side | mark 80 px above a 24 px name, in the free space |
| Status | pill: "Signed out" (I-01), "Session expired" (I-02), refusal in red with its full text (ERR-02, ERR-19; `role="alert"`, focused) | same |
| Action | one link "Sign in" with an arrow | full width, at the bottom |
| Help | "Help" at the bottom; opens the note "You sign in with your company account. Forgot your password? Ask your administrator." (D12) | same |
| Background | light (blur 90/110 px) wanders; reveals a 48 px grid and two SQL blocks drawn in the page colour `#0e1014` | grid only (SQL would run under the text) |

- Motion: easing 0.022 towards the mouse, 0.008 on the idle path; 3 s after the mouse stops it wanders again. Touch
  and pen never steer it. Reduced motion (system or display setting) keeps it still in the middle.
- The page is dark in both themes; its colours are fixed in `SignInPage.module.css`, not taken from the theme tokens.
- `ProductPreview` and its six WebP pictures are removed.

## Consequences
- Fewer words on SCR-01; the copy of I-01 and I-02 is shortened to fit a pill (UX specification section 8).
- The heading of SCR-01 is the product name; tests find the page by it and by the "Sign in" link.
- Only transforms and a mask change per frame; on a hidden tab the browser stops the animation.
