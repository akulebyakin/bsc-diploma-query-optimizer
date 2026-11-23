"""Convert docs/ux/ux-specification.md to a print-ready HTML file for the PDF export.

Usage: python3 md2html.py SPEC.md OUT.html [PAGES.json] [DATE]
Only the Python standard library is used. Supports the Markdown subset used by the specification: headings,
paragraphs, bold, italics, inline code, links, images with "*Figure ...*" captions, pipe tables, lists,
block quotes and fenced code. PAGES.json maps heading ids to page numbers for the table of contents.
"""
import html
import json
import re
import sys

PROJECT_TITLE = ("Web Platform for Automated Detection and Empirically Verified Optimization "
                 "of Inefficient Database Queries in Java Applications")


import math
import os
from urllib.parse import unquote

BASE = "."
CONTENT_W_MM = 170
MAX_PART_MM = 232


def png_size(src):
    path = os.path.join(BASE, unquote(src))
    try:
        with open(path, "rb") as f:
            head = f.read(24)
        if head[:8] != b"\x89PNG\r\n\x1a\n":
            return None
        return int.from_bytes(head[16:20], "big"), int.from_bytes(head[20:24], "big")
    except OSError:
        return None


def figure_html(src, alt, cap):
    size = png_size(src)
    capt = f"<figcaption>{cap}</figcaption>" if cap else ""
    if size:
        w, h = size
        full_h = CONTENT_W_MM * h / w
        parts = math.ceil(full_h / MAX_PART_MM)
        if parts > 1:
            ph = full_h / parts
            body = "".join(
                f'<div class="part" style="height:{ph:.1f}mm"><img src="{src}" alt="{html.escape(alt)}" '
                f'style="margin-top:-{k * ph:.1f}mm"></div>' for k in range(parts))
            return f'<figure class="split">{body}{capt}</figure>'
    return f'<figure><img src="{src}" alt="{html.escape(alt)}">{capt}</figure>'


def slug(text):
    t = re.sub(r"<[^>]+>", "", text).strip().lower()
    t = re.sub(r"[^\w\- ]", "", t)
    return t.replace(" ", "-")


def inline(text):
    codes = []

    def keep(m):
        codes.append("<code>" + html.escape(m.group(1)) + "</code>")
        return f"\x00{len(codes) - 1}\x00"

    t = re.sub(r"`([^`]+)`", keep, text)
    t = html.escape(t, quote=False)
    t = re.sub(r"!\[([^\]]*)\]\(([^)]+)\)", lambda m: f'<img src="{m.group(2)}" alt="{m.group(1)}">', t)
    t = re.sub(r"\[([^\]]+)\]\(([^)]+)\)", lambda m: f'<a href="{m.group(2)}">{m.group(1)}</a>', t)
    t = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", t)
    t = re.sub(r"(?<![\w*])\*(?!\s)(.+?)(?<!\s)\*(?![\w*])", r"<em>\1</em>", t)
    t = re.sub(r"(?<![\w/])_(?!\s)([^_]+?)(?<!\s)_(?![\w/])", r"<em>\1</em>", t)
    t = re.sub(r"\x00(\d+)\x00", lambda m: codes[int(m.group(1))], t)
    return t


def split_row(line):
    line = line.strip()
    if line.startswith("|"):
        line = line[1:]
    if line.endswith("|"):
        line = line[:-1]
    cells, cur, in_code = [], "", False
    for ch in line:
        if ch == "`":
            in_code = not in_code
        if ch == "|" and not in_code:
            cells.append(cur.strip())
            cur = ""
        else:
            cur += ch
    cells.append(cur.strip())
    return cells


def convert(md, pages):
    lines = md.split("\n")
    out, toc = [], []
    i, n = 0, len(lines)
    section, sub, fig_pending, table_no, sec_title = "", "", None, {}, ""
    skip_contents = False
    while i < n:
        line = lines[i]
        h = re.match(r"^(#{1,4})\s+(.*)$", line)
        if h:
            level, text = len(h.group(1)), h.group(2).strip()
            skip_contents = text == "Contents"
            if skip_contents or level == 1:
                i += 1
                continue
            hid = slug(text)
            m = re.match(r"^(\d+)\.", text)
            if level == 2:
                section = m.group(1) if m else ""
                sec_title = re.sub(r"^\d+\.\s*", "", text)
            if level <= 3:
                toc.append((level, text, hid))
            sub = re.sub(r"^\d+(\.\d+)*\.?\s*", "", text)
            out.append(f'<h{level} id="{hid}">{inline(text)}</h{level}>')
            i += 1
            continue
        if skip_contents:
            i += 1
            continue
        if line.startswith("```"):
            buf = []
            i += 1
            while i < n and not lines[i].startswith("```"):
                buf.append(lines[i])
                i += 1
            out.append("<pre><code>" + html.escape("\n".join(buf)) + "</code></pre>")
            i += 1
            continue
        if line.startswith("|") and i + 1 < n and re.match(r"^\|?\s*:?-{3,}", lines[i + 1]):
            head = split_row(line)
            i += 2
            rows = []
            while i < n and lines[i].startswith("|"):
                rows.append(split_row(lines[i]))
                i += 1
            key = section or "0"
            table_no[key] = table_no.get(key, 0) + 1
            cap = f"Table {key}.{table_no[key]}. {html.escape(sub or sec_title)}"
            t = [f'<p class="tcap">{cap}</p><table><thead><tr>']
            t += [f"<th>{inline(c)}</th>" for c in head]
            t.append("</tr></thead><tbody>")
            for r in rows:
                t.append("<tr>" + "".join(f"<td>{inline(c)}</td>" for c in r) + "</tr>")
            t.append("</tbody></table>")
            out.append("".join(t))
            continue
        img = re.match(r"^!\[([^\]]*)\]\(([^)]+)\)\s*$", line)
        if img:
            fig_pending = (img.group(2), img.group(1))
            i += 1
            continue
        if line.startswith("*Figure") or (fig_pending and line.strip().startswith("*")):
            buf = [line]
            while not buf[-1].rstrip().endswith("*") and i + 1 < n:
                i += 1
                buf.append(lines[i])
            cap = inline(" ".join(b.strip() for b in buf).strip("*"))
            src, alt = fig_pending if fig_pending else ("", "")
            out.append(figure_html(src, alt, cap) if src else f"<figure><figcaption>{cap}</figcaption></figure>")
            fig_pending = None
            i += 1
            continue
        if fig_pending:
            out.append(figure_html(fig_pending[0], fig_pending[1], ""))
            fig_pending = None
        if line.startswith(">"):
            buf = []
            while i < n and lines[i].startswith(">"):
                buf.append(lines[i].lstrip(">").strip())
                i += 1
            out.append("<blockquote><p>" + inline(" ".join(buf)) + "</p></blockquote>")
            continue
        lm = re.match(r"^(\s*)([-*]|\d+\.)\s+(.*)$", line)
        if lm:
            ordered = lm.group(2)[0].isdigit()
            tag = "ol" if ordered else "ul"
            items = []
            while i < n:
                m2 = re.match(r"^(\s*)([-*]|\d+\.)\s+(.*)$", lines[i])
                if m2:
                    items.append(m2.group(3))
                elif lines[i].startswith("  ") and lines[i].strip() and items:
                    items[-1] += " " + lines[i].strip()
                else:
                    break
                i += 1
            out.append(f"<{tag}>" + "".join(f"<li>{inline(x)}</li>" for x in items) + f"</{tag}>")
            continue
        if not line.strip():
            i += 1
            continue
        buf = []
        while i < n and lines[i].strip() and not re.match(r"^(#{1,4}\s|```|\||>|!\[|\s*([-*]|\d+\.)\s)", lines[i]):
            buf.append(lines[i].strip())
            i += 1
        if buf:
            out.append("<p>" + inline(" ".join(buf)) + "</p>")
        else:
            i += 1
    first_h2 = next((k for k, x in enumerate(out) if x.startswith("<h2")), 0)
    intro = [x for x in out[:first_h2]
             if not x.startswith("<p><strong>Web Platform") and not x.startswith("<p>Author:")]
    out = out[first_h2:]
    toc_html = ['<nav class="toc">'] + [f'<div class="intro">{x}</div>' for x in intro]
    toc_html.append('<h2 class="toc-title">Contents</h2><ol>')
    for level, text, hid in toc:
        page = pages.get(hid, "")
        toc_html.append(f'<li class="l{level}"><a href="#{hid}"><span class="t">{inline(text)}</span>'
                        f'<span class="p">{page}</span></a></li>')
    toc_html.append("</ol></nav>")
    return "\n".join(toc_html), "\n".join(out)


CSS = """
@page { size: A4; margin: 20mm 15mm 20mm 25mm;
  @top-right { content: counter(page); font: 9pt var(--sans); color: #4A5260; }
  @top-left { content: "UX Design Specification"; font: 9pt var(--sans); color: #4A5260; } }
@page :first { @top-right { content: none; } @top-left { content: none; } }
:root { --sans: "Inter", -apple-system, "Segoe UI", "Helvetica Neue", Arial, sans-serif;
  --mono: "JetBrains Mono", "SF Mono", Menlo, Consolas, monospace; }
html { font: 11pt/1.45 var(--sans); color: #14171C; }
body { margin: 0; }
.title-page { height: 250mm; display: flex; flex-direction: column; justify-content: center; break-after: page; }
.title-page .kind { font-size: 13pt; color: #4A5260; margin: 0 0 6mm; }
.title-page h1 { font-size: 24pt; line-height: 1.2; margin: 0 0 10mm; font-weight: 650; }
.title-page .meta { font-size: 11pt; line-height: 1.7; color: #14171C; }
.title-page .note { margin-top: 18mm; font-size: 9.5pt; color: #4A5260; max-width: 140mm; }
.toc { break-after: page; }
.toc ol { list-style: none; padding: 0; margin: 0; }
.toc li a { display: flex; gap: 6px; color: inherit; text-decoration: none; padding: 1.5px 0; }
.toc li .t { flex: 1; display: flex; }
.toc li .t::after { content: ""; flex: 1; border-bottom: 1px dotted #9AA1AC; margin: 0 4px 4px; }
.toc li.l2 { font-weight: 600; margin-top: 6px; }
.toc li.l3 { padding-left: 7mm; font-size: 10pt; }
h2 { font-size: 16pt; margin: 0 0 4mm; break-before: page; break-after: avoid; }
h2.toc-title { break-before: auto; }
h3 { font-size: 12.5pt; margin: 7mm 0 2mm; break-after: avoid; }
h4 { font-size: 11pt; margin: 5mm 0 2mm; break-after: avoid; }
p { margin: 0 0 2.5mm; orphans: 3; widows: 3; }
a { color: #2742CC; text-decoration: none; }
code { font: 9pt var(--mono); background: #F1F3F6; padding: 0 2px; border-radius: 3px; }
pre { background: #F1F3F6; padding: 3mm; border-radius: 4px; white-space: pre-wrap; break-inside: avoid; }
pre code { background: none; padding: 0; }
table { width: 100%; border-collapse: collapse; margin: 2mm 0 5mm; font-size: 9pt; line-height: 1.35; }
.tcap { font-size: 9pt; font-weight: 600; color: #4A5260; margin: 3mm 0 1.5mm; break-after: avoid; }
p:has(> strong:only-child) { break-after: avoid; }
.intro p { color: #4A5260; }
.intro { margin-bottom: 4mm; }
thead { display: table-header-group; }
tr { break-inside: avoid; }
th, td { border: 1px solid #E4E7EC; padding: 1.5mm 2mm; vertical-align: top; text-align: left; overflow-wrap: break-word; hyphens: manual; }
td code { overflow-wrap: break-word; }
th { background: #F1F3F6; font-weight: 600; }
figure { margin: 4mm 0 6mm; break-inside: avoid; }
figure img { display: block; max-width: 100%; max-height: 225mm; margin: 0 auto; border: 1px solid #E4E7EC; }
figure.split { break-inside: auto; }
figure.split .part { overflow: hidden; break-inside: avoid; border: 1px solid #E4E7EC; margin-bottom: 3mm; }
figure.split .part img { display: block; width: 100%; max-width: none; max-height: none; border: 0; }
figcaption { font-size: 9pt; color: #4A5260; margin-top: 2mm; text-align: center; }
blockquote { margin: 3mm 0; padding: 2mm 4mm; border-left: 3px solid #844600; background: #FFF5E3; }
ul, ol { margin: 0 0 3mm; padding-left: 6mm; }
li { margin: 0.5mm 0; }
"""


def main():
    src, dst = sys.argv[1], sys.argv[2]
    pages = json.load(open(sys.argv[3])) if len(sys.argv) > 3 and sys.argv[3] != "-" else {}
    date = sys.argv[4] if len(sys.argv) > 4 else ""
    global BASE
    BASE = os.path.dirname(os.path.abspath(src))
    md = open(src, encoding="utf-8").read()
    toc, body = convert(md, pages)
    title = f"""<section class="title-page"><p class="kind">UX Design Specification</p>
<h1>{PROJECT_TITLE}</h1>
<div class="meta">Author: Andrei Kulebiakin<br>European Humanities University, programme Informatics<br>
Bachelor project, Stage 3 (UX part)<br>{html.escape(date)}</div>
<p class="note">Values on screens are examples from the Spring PetClinic test application, not measurements.
Usability test results do not exist yet; section 9.7 is a template to be filled after the sessions.</p></section>"""
    doc = (f'<!doctype html><html lang="en"><head><meta charset="utf-8"><title>UX Design Specification</title>'
           f"<style>{CSS}</style></head><body>{title}{toc}{body}</body></html>")
    open(dst, "w", encoding="utf-8").write(doc)


if __name__ == "__main__":
    main()
