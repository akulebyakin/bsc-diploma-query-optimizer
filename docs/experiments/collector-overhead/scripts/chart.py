#!/usr/bin/env python3
"""chart.py [en|ru] <file.svg>: overhead of the collector with 95% intervals and the limits. Standard library only."""
import sys

from analyse import paired
from common import rows

TEXT = {
    "en": {"title": "Slowdown caused by the collector", "sub": "PetClinic, 200 requests/s, every request collected. "
           "Dot = estimate, line = 95% interval.",
           "p95Ms": "Response time, p95", "cpuMsPerRequest": "CPU per request",
           "rows": ["First version", "Release 0.10.0", "Now (ADR 0094, 0095)"], "limit": "limit", "goal": "goal"},
    "ru": {"title": "Насколько коллектор замедляет приложение", "sub": "PetClinic, 200 запросов в секунду, собираются все "
           "запросы. Точка: оценка, линия: погрешность (95%).",
           "p95Ms": "Время ответа, p95", "cpuMsPerRequest": "Процессор на запрос",
           "rows": ["Первая версия", "Релиз 0.10.0", "Сейчас"], "limit": "требование", "goal": "цель"}}
LIMITS = {"p95Ms": [(5, "goal"), (15, "limit")], "cpuMsPerRequest": [(3, "goal")]}
SURFACE, INK, MUTED, GRID, MARK = "#fcfcfb", "#0b0b0b", "#52514e", "#e1e0d9", "#2a78d6"
LEFT, RIGHT, MAXIMUM = 190, 860, 60


def x(percent):
    return LEFT + (percent + 5) / (MAXIMUM + 5) * (RIGHT - LEFT)


def text(px, py, content, size=14, color=INK, anchor="start", weight=400):
    return (f'<text x="{px:.1f}" y="{py:.1f}" font-size="{size}" fill="{color}" text-anchor="{anchor}" '
            f'font-weight="{weight}">{content}</text>')


def panel(top, key, words):
    first, fourth = rows("http.jsonl"), rows("http-fourth.jsonl")
    results = [paired(data, variant, lambda r: r["mix"][key])
               for data, variant in ((first, "before"), (first, "after"), (fourth, "onejar"))]
    bottom = top + 52 + 3 * 40
    out = [text(24, top + 14, words[key], 16, weight=600)]
    for tick in range(0, MAXIMUM + 1, 10):
        out += [f'<line x1="{x(tick):.1f}" x2="{x(tick):.1f}" y1="{top + 44}" y2="{bottom}" stroke="{GRID}"/>',
                text(x(tick), bottom + 18, f"{tick}%", 12, MUTED, "middle")]
    for value, name in LIMITS[key]:
        out += [f'<line x1="{x(value):.1f}" x2="{x(value):.1f}" y1="{top + 40}" y2="{bottom}" stroke="{INK}" '
                f'stroke-width="1.5" stroke-dasharray="{"none" if name == "limit" else "5 4"}"/>',
                text(x(value), top + 34, f"{words[name]} {value}%", 12, INK, "middle")]
    for i, (name, p) in enumerate(zip(words["rows"], results)):
        y, (mean, low, high) = top + 66 + i * 40, ((p[k] - 1) * 100 for k in ("ratio", "low", "high"))
        label = max([x(high)] + [x(value) for value, _ in LIMITS[key] if x(value) < x(high) + 130]) + 10  # not across a limit
        out += [text(24, y + 5, name, 14, weight=600 if i == 2 else 400),
                f'<line x1="{x(low):.1f}" x2="{x(high):.1f}" y1="{y}" y2="{y}" stroke="{MARK}" stroke-width="2"/>',
                f'<circle cx="{x(mean):.1f}" cy="{y}" r="6" fill="{MARK}" stroke="{SURFACE}" stroke-width="2"/>',
                text(label, y + 5, f"{mean:+.1f}% [{low:.1f}; {high:.1f}]", 13,
                     weight=600 if i == 2 else 400)]
    return out


def main():
    words = TEXT[sys.argv[1]]
    out = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1010 520" width="1010" height="520" '
           'font-family="system-ui, sans-serif">', f'<rect width="1010" height="520" fill="{SURFACE}"/>',
           text(24, 36, words["title"], 20, weight=600), text(24, 60, words["sub"], 13, MUTED),
           *panel(84, "p95Ms", words), *panel(302, "cpuMsPerRequest", words), "</svg>"]
    with open(sys.argv[2], "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")


if __name__ == "__main__":
    main()
