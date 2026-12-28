"""Compute WCAG 2.2 contrast ratios for the colour pairs of the UX style guide, in both modes.

Usage: python3 docs/ux/tools/contrast.py  (prints one Markdown table per mode; no dependencies)
Exit code 1 if any pair fails. Token values are the Figma variables of the collection "Color" (modes Light, Dark).
"""

PALETTES = {
    "Light": {
        "bg.page": "#F7F8FA", "bg.surface": "#FFFFFF", "bg.subtle": "#F1F3F6", "bg.sidebar": "#F3F4F7",
        "border.default": "#E4E7EC", "border.control": "#7D8592",
        "text.primary": "#14171C", "text.secondary": "#4A5260", "text.muted": "#646C79", "text.on-action": "#FFFFFF",
        "action.primary": "#3554F0", "action.primary.hover": "#2742CC", "nav.active.bg": "#E9ECF1",
        "indicator": "#14171C", "overlay.scrim": "#14171C",
        "success.text": "#0E6E3D", "success.bg": "#EDF8F2", "success.strong": "#15803D",
        "danger.text": "#A8231A", "danger.bg": "#FEF1F0", "danger.strong": "#C4291D",
        "warning.text": "#844600", "warning.bg": "#FFF5E3", "info.text": "#1849A9", "info.bg": "#EEF4FF",
        "neutral.text": "#3F4652", "neutral.bg": "#F1F3F6",
        "type.nplusone.text": "#6526B8", "type.nplusone.bg": "#F5EFFF",
        "type.fullscan.text": "#0B5A80", "type.fullscan.bg": "#EAF5FB",
        "type.connection.text": "#B0186F", "type.connection.bg": "#FDEEF6",
    },
    "Dark": {
        "bg.page": "#0E1014", "bg.surface": "#15181E", "bg.subtle": "#1C2028", "bg.sidebar": "#111318",
        "border.default": "#272C35", "border.control": "#6E7787",
        "text.primary": "#ECEEF2", "text.secondary": "#A6AEBB", "text.muted": "#8D95A3", "text.on-action": "#0B0D10",
        "action.primary": "#5CC8FF", "action.primary.hover": "#8FD9FF", "nav.active.bg": "#232831",
        "indicator": "#ECEEF2", "overlay.scrim": "#000000",
        "success.text": "#5ED69C", "success.bg": "#10281D", "success.strong": "#3CC983",
        "danger.text": "#FF8F86", "danger.bg": "#331718", "danger.strong": "#FF6F64",
        "warning.text": "#F3C46D", "warning.bg": "#2C2312", "info.text": "#8FB6FF", "info.bg": "#162139",
        "neutral.text": "#C5CBD5", "neutral.bg": "#232831",
        "type.nplusone.text": "#C9AEFF", "type.nplusone.bg": "#251C3B",
        "type.fullscan.text": "#7FD3F4", "type.fullscan.bg": "#0F2832",
        "type.connection.text": "#FF8AC6", "type.connection.bg": "#3A1A2C",
    },
}

PAIRS = [
    # (use, foreground token, background token, minimum required)
    ("Body text on surface", "text.primary", "bg.surface", 4.5),
    ("Body text on page background", "text.primary", "bg.page", 4.5),
    ("Secondary text on surface", "text.secondary", "bg.surface", 4.5),
    ("Muted text (captions, hints) on surface", "text.muted", "bg.surface", 4.5),
    ("Muted text on page background", "text.muted", "bg.page", 4.5),
    ("Secondary text on sidebar", "text.secondary", "bg.sidebar", 4.5),
    ("Active navigation item text", "text.primary", "nav.active.bg", 4.5),
    ("Text on primary button", "text.on-action", "action.primary", 4.5),
    ("Text on primary button, hover", "text.on-action", "action.primary.hover", 4.5),
    ("Text on danger button", "text.on-action", "danger.strong", 4.5),
    ("Success text on success background", "success.text", "success.bg", 4.5),
    ("Danger text on danger background", "danger.text", "danger.bg", 4.5),
    ("Warning text on warning background", "warning.text", "warning.bg", 4.5),
    ("Info text on info background", "info.text", "info.bg", 4.5),
    ("Neutral chip text on neutral background", "neutral.text", "neutral.bg", 4.5),
    ("N+1 chip text", "type.nplusone.text", "type.nplusone.bg", 4.5),
    ("Full table scan chip text", "type.fullscan.text", "type.fullscan.bg", 4.5),
    ("Connection chip text", "type.connection.text", "type.connection.bg", 4.5),
    ("Error text under a field", "danger.strong", "bg.surface", 4.5),
    ("Code text on code background", "text.primary", "bg.subtle", 4.5),
    ("Input border on surface (non-text)", "border.control", "bg.surface", 3.0),
    ("Input border, error (non-text)", "danger.strong", "bg.surface", 3.0),
    ("Focus ring on surface (non-text)", "action.primary", "bg.surface", 3.0),
    ("Focus ring on page background (non-text)", "action.primary", "bg.page", 3.0),
    ("Focus ring on sidebar (non-text)", "action.primary", "bg.sidebar", 3.0),
    ("Selection mark on surface (non-text)", "indicator", "bg.surface", 3.0),
    ("Chart mark, before (non-text)", "border.control", "bg.surface", 3.0),
    ("Chart mark, after (non-text)", "success.strong", "bg.surface", 3.0),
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
    failed = 0
    for mode, palette in PALETTES.items():
        print(f"**{mode} mode**\n")
        print("| Use | Foreground | Background | Ratio | Required | Result |")
        print("|---|---|---|---|---|---|")
        for use, fg_token, bg_token, need in PAIRS:
            fg, bg = palette[fg_token], palette[bg_token]
            r = ratio(fg, bg)
            ok = r >= need
            failed += not ok
            print(f"| {use} | `{fg}` | `{bg}` | {r:.2f}:1 | {need}:1 | {'pass' if ok else 'FAIL'} |")
        print()
    raise SystemExit(1 if failed else 0)
