"""Compute WCAG 2.2 contrast ratios for the colour pairs of the UX style guide.

Usage: python3 docs/ux/tools/contrast.py  (prints a Markdown table; no dependencies)
"""

PAIRS = [
    # (use, foreground, background, minimum required)
    ("Body text on surface", "#111827", "#FFFFFF", 4.5),
    ("Body text on page background", "#111827", "#F9FAFB", 4.5),
    ("Secondary text on surface", "#4B5563", "#FFFFFF", 4.5),
    ("Muted text (captions, hints) on surface", "#6B7280", "#FFFFFF", 4.5),
    ("Muted text on page background", "#6B7280", "#F9FAFB", 4.5),
    ("Secondary text on sidebar", "#4B5563", "#F3F4F6", 4.5),
    ("Link and primary text on surface", "#115E59", "#FFFFFF", 4.5),
    ("Text on primary button", "#FFFFFF", "#0F766E", 4.5),
    ("Text on primary button, hover", "#FFFFFF", "#115E59", 4.5),
    ("Text on danger button", "#FFFFFF", "#B91C1C", 4.5),
    ("Active navigation item text", "#115E59", "#E6F4F2", 4.5),
    ("Success text on success background", "#166534", "#F0FDF4", 4.5),
    ("Danger text on danger background", "#991B1B", "#FEF2F2", 4.5),
    ("Warning text on warning background", "#92400E", "#FFFBEB", 4.5),
    ("Info text on info background", "#1E40AF", "#EFF6FF", 4.5),
    ("Neutral chip text on neutral background", "#374151", "#F3F4F6", 4.5),
    ("N+1 chip text", "#6B21A8", "#FAF5FF", 4.5),
    ("Full table scan chip text", "#075985", "#F0F9FF", 4.5),
    ("Error text under a field", "#B91C1C", "#FFFFFF", 4.5),
    ("Code text on code background", "#111827", "#F3F4F6", 4.5),
    ("Input border on surface (non-text)", "#6B7280", "#FFFFFF", 3.0),
    ("Input border, error (non-text)", "#B91C1C", "#FFFFFF", 3.0),
    ("Focus ring on surface (non-text)", "#0F766E", "#FFFFFF", 3.0),
    ("Focus ring on page background (non-text)", "#0F766E", "#F9FAFB", 3.0),
    ("Focus ring on sidebar (non-text)", "#0F766E", "#F3F4F6", 3.0),
    ("Chart bar, before (non-text)", "#6B7280", "#FFFFFF", 3.0),
    ("Chart bar, after (non-text)", "#15803D", "#FFFFFF", 3.0),
]


def channel(c: int) -> float:
    s = c / 255
    return s / 12.92 if s <= 0.04045 else ((s + 0.055) / 1.055) ** 2.4


def luminance(hex_colour: str) -> float:
    h = hex_colour.lstrip("#")
    r, g, b = (int(h[i:i + 2], 16) for i in (0, 2, 4))
    return 0.2126 * channel(r) + 0.7152 * channel(g) + 0.0722 * channel(b)


def ratio(fg: str, bg: str) -> float:
    a, b = sorted((luminance(fg), luminance(bg)), reverse=True)
    return (a + 0.05) / (b + 0.05)


if __name__ == "__main__":
    print("| Use | Foreground | Background | Ratio | Required | Result |")
    print("|---|---|---|---|---|---|")
    failed = 0
    for use, fg, bg, need in PAIRS:
        r = ratio(fg, bg)
        ok = r >= need
        failed += not ok
        print(f"| {use} | `{fg}` | `{bg}` | {r:.2f}:1 | {need}:1 | {'pass' if ok else 'FAIL'} |")
    raise SystemExit(1 if failed else 0)
