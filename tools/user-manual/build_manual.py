#!/usr/bin/env python3
"""
Reproducible builder for the OpenGenesis User Manual (v0.9.0, build 19).

Reads the single maintained Markdown source under docs/guide.md and
docs/user-manual/01-*.md .. 11-*.md (excluding internal coverage.md and BUILD.md)
and produces:
  1. Searchable offline HTML edition -> .tools/user-manual/dist/html/index.html
  2. Full bookmarked PDF             -> .tools/user-manual/dist/OpenGenesis-User-Manual-0.9.0.pdf
  3. Two-page Quick Start PDF        -> .tools/user-manual/dist/OpenGenesis-Quick-Start-0.9.0.pdf

Zero external network requests, zero third-party fonts, zero analytics.
"""

from __future__ import annotations

import html
import json
import os
import re
import shutil
import zipfile
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DOCS_DIR = ROOT / "docs"
MANUAL_DIR = DOCS_DIR / "user-manual"
IMAGES_DIR = DOCS_DIR / "media" / "0.8.1"
MEDIA_DIR = DOCS_DIR / "media"
OUT_ROOT = ROOT / ".tools" / "user-manual"
BUILD_DIR = OUT_ROOT / "build"
DIST_DIR = OUT_ROOT / "dist"
HTML_DIR = DIST_DIR / "html"
HTML_ASSETS_DIR = HTML_DIR / "assets"

MANUAL_TITLE = "OpenGenesis User Manual"
VERSION = "0.9.0"
BUILD_NUMBER = "19"
EDITION_STATUS = "Connected Android app"

CHAPTER_FILES = [
    ("ch01", "01-getting-started.md", "1. Getting Started"),
    ("ch02", "02-first-sign-in.md", "2. First Sign-In"),
    ("ch03", "03-home-and-everyday-controls.md", "3. Home & Everyday Controls"),
    ("ch04", "04-climate.md", "4. Climate"),
    ("ch05", "05-charging-and-range.md", "5. Charging & Range"),
    ("ch06", "06-efficiency.md", "6. Efficiency"),
    ("ch07", "07-vehicle-reports-location-and-cameras.md", "7. Vehicle Reports, Location & Cameras"),
    ("ch08", "08-garage-and-personalization.md", "8. Garage & Personalization"),
    ("ch09", "09-schedules-reminders-and-widgets.md", "9. Schedules, Reminders & Widgets"),
    ("ch10", "10-updates-account-and-privacy.md", "10. Updates, Account & Privacy"),
    ("ch11", "11-troubleshooting-and-reference.md", "11. Troubleshooting & Reference"),
]

FILE_TO_CHID = {fname: chid for chid, fname, _ in CHAPTER_FILES}


def slugify(text: str) -> str:
    s = re.sub(r"<[^>]+>", "", text)
    s = re.sub(r"\*\*|\*|`|_", "", s)
    s = s.lower().strip()
    s = re.sub(r"[^a-z0-9\s-]", "", s)
    s = re.sub(r"[\s]+", "-", s)
    return s.strip("-")


def convert_inline(text: str, ch_id: str, asset_prefix: str) -> str:
    # Protect inline code first
    code_slots: list[str] = []

    def stash_code(m: re.Match[str]) -> str:
        code_slots.append(f"<code>{html.escape(m.group(1))}</code>")
        return f"\x00CODE{len(code_slots) - 1}\x00"

    t = re.sub(r"`([^`]+)`", stash_code, text)

    # Escape HTML special chars
    t = html.escape(t)

    # Links: [label](href)
    def repl_link(m: re.Match[str]) -> str:
        label = m.group(1)
        href = html.unescape(m.group(2)).strip()
        if href.startswith("http://") or href.startswith("https://"):
            return f'<a href="{html.escape(href)}" target="_blank" rel="noopener">{label}</a>'
        # Map relative chapter links to internal section anchors
        clean = href.split("#")[0]
        frag = href.split("#")[1] if "#" in href else ""
        base = Path(clean).name if clean else ""
        if base == "guide.md":
            target = "#top"
            return f'<a href="{target}">{label}</a>'
        if base in FILE_TO_CHID:
            target_ch = FILE_TO_CHID[base]
            target = f"#{target_ch}-{frag}" if frag else f"#{target_ch}"
            return f'<a href="{target}">{label}</a>'
        if href.startswith("#"):
            return f'<a href="#{ch_id}-{href[1:]}">{label}</a>'
        return f'<span class="doc-ref">{label}</span>'

    t = re.sub(r"\[([^\]]+)\]\(([^)]+)\)", repl_link, t)
    # Bold + Italic
    t = re.sub(r"\*\*([^*]+)\*\*", r"<strong>\1</strong>", t)
    t = re.sub(r"(?<!\*)\*([^*]+)\*(?!\*)", r"<em>\1</em>", t)

    # Restore code
    for idx, snippet in enumerate(code_slots):
        t = t.replace(f"\x00CODE{idx}\x00", snippet)
    return t


def render_math_block(expr: str) -> str:
    clean = expr.strip()
    clean = re.sub(r"\\text\{([^}]*)\}", r"\1", clean)
    clean = clean.replace(r"\times", "×").replace(r"\quad", "   ")
    clean = re.sub(r"\\frac\{([^}]*)\}\{([^}]*)\}", r"(\1) ÷ (\2)", clean)
    return f'<div class="math-formula">{html.escape(clean)}</div>'


def markdown_to_html(md_text: str, ch_id: str, asset_prefix: str) -> tuple[str, list[dict], str]:
    """Convert chapter markdown into semantic HTML, extracting h2 headings and plain search text."""
    lines = md_text.splitlines()
    out: list[str] = []
    headings: list[dict] = []
    plain_parts: list[str] = []
    i = 0
    n = len(lines)

    while i < n:
        line = lines[i]
        stripped = line.strip()

        if not stripped:
            i += 1
            continue

        # Skip trailing "**Next:** ..." or "**Back to start:** ..." nav lines in combined HTML/PDF
        if stripped.startswith("**Next:**") or stripped.startswith("**Back to start:**"):
            i += 1
            continue

        # Horizontal rule
        if stripped == "---":
            out.append('<hr class="section-rule">')
            i += 1
            continue

        # Fenced code block
        if stripped.startswith("```"):
            lang = stripped[3:].strip()
            code_lines = []
            i += 1
            while i < n and not lines[i].strip().startswith("```"):
                code_lines.append(lines[i])
                i += 1
            i += 1
            code_text = "\n".join(code_lines)
            plain_parts.append(code_text)
            out.append(f'<pre class="code-block" data-lang="{html.escape(lang)}"><code>{html.escape(code_text)}</code></pre>')
            continue

        # Display math block $$...$$
        if stripped.startswith("$$") and stripped.endswith("$$") and len(stripped) > 4:
            expr = stripped[2:-2]
            plain_parts.append(expr)
            out.append(render_math_block(expr))
            i += 1
            continue

        # Headings
        hm = re.match(r"^(#{1,4})\s+(.+)$", stripped)
        if hm:
            lvl = len(hm.group(1))
            raw_title = hm.group(2).strip()
            slug = slugify(raw_title)
            hid = ch_id if lvl == 1 else f"{ch_id}-{slug}"
            rendered = convert_inline(raw_title, ch_id, asset_prefix)
            plain_parts.append(raw_title)
            if lvl == 1:
                out.append(f'<h1 id="{hid}" class="chapter-title">{rendered}</h1>')
            elif lvl == 2:
                headings.append({"id": hid, "title": raw_title, "slug": slug})
                out.append(f'<h2 id="{hid}">{rendered}</h2>')
            elif lvl == 3:
                out.append(f'<h3 id="{hid}">{rendered}</h3>')
            else:
                out.append(f'<h4 id="{hid}">{rendered}</h4>')
            i += 1
            continue

        # Pending screenshot placeholder line: *[Screenshot pending ... — ID: `...`]*
        pm = re.match(r"^\*\[Screenshot pending[^\]]*ID:\s*(.+)\]\*$", stripped)
        if pm:
            ids_clean = pm.group(1).replace("`", "")
            out.append(
                f'<div class="pending-shot">'
                f'<span class="pending-badge">ILLUSTRATION PENDING FIXTURE</span>'
                f'<span class="pending-ids">Capture ID: <code>{html.escape(ids_clean)}</code> · Awaiting visual freeze &amp; approved synthetic vehicle fixture</span>'
                f"</div>"
            )
            i += 1
            continue

        # Standalone image + optional italic caption on next line
        im = re.match(r"^!\[([^\]]*)\]\(([^)]+)\)$", stripped)
        if im:
            alt = im.group(1).strip()
            src = im.group(2).strip()
            img_name = Path(src).name
            caption = ""
            if i + 1 < n and lines[i + 1].strip().startswith("*") and lines[i + 1].strip().endswith("*"):
                caption = lines[i + 1].strip()[1:-1]
                i += 1
            plain_parts.append(alt)
            if caption:
                plain_parts.append(caption)
            cap_html = f"<figcaption>{convert_inline(caption, ch_id, asset_prefix)}</figcaption>" if caption else ""
            out.append(
                f'<figure class="manual-figure">'
                f'<div class="figure-frame"><img src="{asset_prefix}{html.escape(img_name)}" alt="{html.escape(alt)}"></div>'
                f"{cap_html}"
                f"</figure>"
            )
            i += 1
            continue

        # Blockquote / callout
        if stripped.startswith(">"):
            bq_lines = []
            while i < n and lines[i].strip().startswith(">"):
                bq_lines.append(lines[i].strip()[1:].lstrip())
                i += 1
            joined = " ".join(bq_lines)
            plain_parts.append(joined)
            kind = "note"
            low = joined.lower()
            if "warning" in low or "caution" in low or "never" in low[:40]:
                kind = "warning"
            elif "important" in low[:40] or "security" in low[:40] or "privacy" in low[:40]:
                kind = "important"
            elif "tip" in low[:30]:
                kind = "tip"
            # Support multi-line list inside blockquote
            if any(re.match(r"^(\d+\.|-)\s+", bl) for bl in bq_lines):
                parts = []
                for bl in bq_lines:
                    if bl:
                        parts.append(f"<p>{convert_inline(bl, ch_id, asset_prefix)}</p>")
                inner = "".join(parts)
            else:
                inner = f"<p>{convert_inline(joined, ch_id, asset_prefix)}</p>"
            out.append(f'<div class="callout callout-{kind}">{inner}</div>')
            continue

        # Markdown table
        if stripped.startswith("|") and i + 1 < n and re.match(r"^\|[\s:|-]+\|$", lines[i + 1].strip()):
            header_cells = [c.strip() for c in stripped.strip("|").split("|")]
            i += 2
            rows = []
            while i < n and lines[i].strip().startswith("|"):
                rows.append([c.strip() for c in lines[i].strip().strip("|").split("|")])
                i += 1
            thead = "<tr>" + "".join(f"<th>{convert_inline(c, ch_id, asset_prefix)}</th>" for c in header_cells) + "</tr>"
            tbody_rows = []
            for r in rows:
                plain_parts.append(" ".join(r))
                tbody_rows.append("<tr>" + "".join(f"<td>{convert_inline(c, ch_id, asset_prefix)}</td>" for c in r) + "</tr>")
            out.append(f'<div class="table-wrap"><table><thead>{thead}</thead><tbody>{"".join(tbody_rows)}</tbody></table></div>')
            continue

        # Ordered list
        if re.match(r"^\d+\.\s+", stripped):
            items = []
            while i < n:
                cur = lines[i]
                cur_s = cur.strip()
                om = re.match(r"^\d+\.\s+(.+)$", cur_s)
                if om:
                    items.append([om.group(1)])
                    i += 1
                elif cur.startswith("   ") and cur_s.startswith("- "):
                    if items:
                        items[-1].append("SUB:" + cur_s[2:])
                    i += 1
                elif cur.startswith("   ") and cur_s:
                    if items:
                        items[-1].append(cur_s)
                    i += 1
                else:
                    break
            li_html = []
            for parts in items:
                main_parts = [p for p in parts if not p.startswith("SUB:")]
                sub_parts = [p[4:] for p in parts if p.startswith("SUB:")]
                plain_parts.append(" ".join(main_parts + sub_parts))
                sub_html = ""
                if sub_parts:
                    sub_html = "<ul>" + "".join(f"<li>{convert_inline(sp, ch_id, asset_prefix)}</li>" for sp in sub_parts) + "</ul>"
                li_html.append(f'<li>{convert_inline(" ".join(main_parts), ch_id, asset_prefix)}{sub_html}</li>')
            out.append(f'<ol class="step-list">{"".join(li_html)}</ol>')
            continue

        # Unordered list
        if stripped.startswith("- "):
            items = []
            while i < n:
                cur = lines[i]
                cur_s = cur.strip()
                if cur_s.startswith("- ") and not cur.startswith("  "):
                    items.append([cur_s[2:]])
                    i += 1
                elif cur.startswith("  ") and cur_s.startswith("- "):
                    if items:
                        items[-1].append("SUB:" + cur_s[2:])
                    i += 1
                elif cur.startswith("  ") and cur_s:
                    if items:
                        items[-1].append(cur_s)
                    i += 1
                else:
                    break
            li_html = []
            for parts in items:
                main_parts = [p for p in parts if not p.startswith("SUB:")]
                sub_parts = [p[4:] for p in parts if p.startswith("SUB:")]
                plain_parts.append(" ".join(main_parts + sub_parts))
                sub_html = ""
                if sub_parts:
                    sub_html = "<ul>" + "".join(f"<li>{convert_inline(sp, ch_id, asset_prefix)}</li>" for sp in sub_parts) + "</ul>"
                li_html.append(f'<li>{convert_inline(" ".join(main_parts), ch_id, asset_prefix)}{sub_html}</li>')
            out.append(f"<ul>{''.join(li_html)}</ul>")
            continue

        # Normal paragraph
        para = [stripped]
        i += 1
        while i < n:
            nxt = lines[i].strip()
            if (
                not nxt
                or nxt == "---"
                or nxt.startswith("#")
                or nxt.startswith(">")
                or nxt.startswith("|")
                or nxt.startswith("```")
                or nxt.startswith("$$")
                or nxt.startswith("- ")
                or nxt.startswith("![")
                or re.match(r"^\d+\.\s+", nxt)
                or re.match(r"^\*\[Screenshot pending", nxt)
            ):
                break
            para.append(nxt)
            i += 1
        text_joined = " ".join(para)
        plain_parts.append(text_joined)
        out.append(f"<p>{convert_inline(text_joined, ch_id, asset_prefix)}</p>")

    plain_joined = " ".join(plain_parts)
    plain_joined = re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", plain_joined)
    plain_joined = re.sub(r"\*\*|__|`|(?<!\w)\*|\*(?!\w)", "", plain_joined)
    plain_joined = re.sub(r"\s+", " ", plain_joined).strip()
    return "\n".join(out), headings, plain_joined


def parse_guide_task_index() -> list[tuple[str, str, str]]:
    """Extract the 'What do you want to do?' table directly from docs/guide.md (single source of truth)."""
    guide_text = (DOCS_DIR / "guide.md").read_text(encoding="utf-8")
    tasks: list[tuple[str, str, str]] = []
    in_table = False
    for line in guide_text.splitlines():
        s = line.strip()
        if s.startswith("| What you want to do"):
            in_table = True
            continue
        if in_table:
            if not s.startswith("|"):
                break
            if re.match(r"^\|[\s:|-]+\|$", s):
                continue
            cols = [c.strip() for c in s.strip("|").split("|")]
            if len(cols) >= 2:
                lm = re.search(r"\[([^\]]+)\]\(([^)]+)\)", cols[1])
                if lm:
                    label, href = lm.group(1), lm.group(2)
                    clean = href.split("#")[0]
                    frag = href.split("#")[1] if "#" in href else ""
                    base = Path(clean).name
                    chid = FILE_TO_CHID.get(base, "ch01")
                    anchor = f"#{chid}-{frag}" if frag else f"#{chid}"
                    tasks.append((cols[0], label, anchor))
    return tasks


def copy_local_assets(dest_assets: Path) -> None:
    dest_assets.mkdir(parents=True, exist_ok=True)
    # Copy cleared brand artwork from docs/media/
    for fname in ("obsidian-header.jpg", "obsidian-rise.jpg", "obsidian-fold.jpg", "wordmark.svg"):
        src = MEDIA_DIR / fname
        if src.is_file():
            shutil.copy2(src, dest_assets / fname)
    # Copy all reviewed manual screenshots from docs/user-manual/images/
    for img in (DOCS_DIR / "media" / VERSION).glob("*.png"):
        shutil.copy2(img, dest_assets / img.name)
    if IMAGES_DIR.is_dir():
        for img in IMAGES_DIR.iterdir():
            if img.is_file() and img.suffix.lower() in (".png", ".jpg", ".jpeg", ".webp", ".svg"):
                shutil.copy2(img, dest_assets / img.name)


SHARED_CSS = """
:root {
  --obsidian: #0A0B0C;
  --graphite: #14161A;
  --gunmetal: #1F2329;
  --steel: #343942;
  --champagne: #D4B483;
  --champagne-deep: #A6865B;
  --champagne-ink: #8A6938;
  --platinum: #F2F4F6;
  --silver: #C2C7CD;
  --titanium: #858B92;
  --paper: #FFFFFF;
  --paper-soft: #F7F6F3;
  --ink: #16181D;
  --ink-muted: #4E545F;
  --border-light: #E2DFD9;
  --font-sans: system-ui, -apple-system, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
  --font-mono: ui-monospace, "Cascadia Mono", Consolas, "Liberation Mono", Menlo, monospace;
}
* { box-sizing: border-box; }
html { scroll-behavior: smooth; }
body {
  margin: 0;
  font-family: var(--font-sans);
  font-size: 15px;
  line-height: 1.62;
  color: var(--ink);
  background: var(--paper-soft);
  -webkit-font-smoothing: antialiased;
}
code {
  font-family: var(--font-mono);
  font-size: 0.88em;
  background: #EFECE6;
  color: #1F2329;
  padding: 1px 5px;
  border-radius: 4px;
}
pre.code-block {
  background: #131519;
  color: #E7E9ED;
  padding: 14px 16px;
  border-radius: 8px;
  border-left: 3px solid var(--champagne);
  overflow-x: auto;
  white-space: pre-wrap;
  word-break: break-word;
  font-size: 12.5px;
  line-height: 1.5;
  margin: 14px 0;
}
pre.code-block code {
  background: transparent;
  color: inherit;
  padding: 0;
}
a { color: #7E5E2D; text-decoration: underline; text-underline-offset: 2px; }
a:hover { color: #543D1B; }
strong { color: #0E1014; font-weight: 650; }
h2 {
  margin: 26px 0 10px;
  font-size: 1.28rem;
  font-weight: 650;
  color: var(--obsidian);
  border-bottom: 1px solid var(--border-light);
  padding-bottom: 6px;
}
h3 {
  margin: 20px 0 8px;
  font-size: 1.04rem;
  font-weight: 650;
  color: #20242B;
}
h4 { margin: 14px 0 6px; font-size: 0.96rem; color: #2D323B; }
p { margin: 0 0 11px; }
ul, ol { margin: 8px 0 14px; padding-left: 24px; }
li { margin-bottom: 6px; }
ol.step-list { list-style: none; counter-reset: og-step; padding-left: 0; }
ol.step-list > li {
  counter-increment: og-step;
  position: relative;
  padding-left: 34px;
  margin-bottom: 9px;
}
ol.step-list > li::before {
  content: counter(og-step);
  position: absolute;
  left: 0;
  top: 2px;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: var(--obsidian);
  color: var(--champagne);
  border: 1.5px solid var(--champagne);
  font-size: 11.5px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}
hr.section-rule {
  border: 0;
  border-top: 1px solid var(--border-light);
  margin: 20px 0;
}
.table-wrap { overflow-x: auto; margin: 12px 0 16px; }
table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13.5px;
  background: var(--paper);
}
th {
  background: #17191E;
  color: var(--platinum);
  text-align: left;
  font-weight: 600;
  padding: 9px 11px;
  border: 1px solid #2A2E35;
}
th strong, th code {
  color: var(--platinum);
  background: rgba(255, 255, 255, 0.12);
}
td {
  padding: 8px 11px;
  border: 1px solid var(--border-light);
  vertical-align: top;
}
tbody tr:nth-child(even) td { background: #FAF9F6; }
.callout {
  border-radius: 8px;
  padding: 12px 15px;
  margin: 14px 0;
  border-left: 4px solid var(--champagne-deep);
  background: #FAF7F1;
  font-size: 14px;
}
.callout p:last-child { margin-bottom: 0; }
.callout-warning {
  background: #FDF5F2;
  border-left-color: #A8442A;
}
.callout-important {
  background: #F7F4EC;
  border-left-color: var(--obsidian);
}
.callout-tip {
  background: #F4F7F5;
  border-left-color: #3E6B58;
}
.math-formula {
  font-family: var(--font-mono);
  font-size: 13.5px;
  background: #F5F3EE;
  border: 1px solid var(--border-light);
  border-left: 3px solid var(--champagne-deep);
  padding: 10px 14px;
  border-radius: 6px;
  margin: 10px 0 14px;
  color: var(--obsidian);
}
.manual-figure {
  margin: 16px 0 20px;
  padding: 0;
  page-break-inside: avoid;
  break-inside: avoid;
}
.figure-frame {
  background: radial-gradient(circle at top, #1A1D23, #0A0B0C 75%);
  border: 1px solid #2D3138;
  border-radius: 12px;
  padding: 14px;
  text-align: center;
}
.figure-frame img {
  max-width: 100%;
  max-height: 540px;
  height: auto;
  border-radius: 8px;
  display: inline-block;
}
.manual-figure figcaption {
  margin-top: 8px;
  font-size: 12.8px;
  color: var(--ink-muted);
  text-align: center;
  line-height: 1.45;
}
.pending-shot {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  margin: 12px 0 16px;
  padding: 10px 14px;
  border-radius: 8px;
  border: 1px dashed #B9A584;
  background: #FAF8F4;
  font-size: 12.5px;
  color: var(--ink-muted);
}
.pending-badge {
  background: var(--obsidian);
  color: var(--champagne);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.08em;
  padding: 3px 7px;
  border-radius: 4px;
}
"""


def build_offline_html(chapters: list[dict], tasks: list[tuple[str, str, str]]) -> Path:
    copy_local_assets(HTML_ASSETS_DIR)

    nav_items = []
    chapter_articles = []
    search_index = []

    for ch in chapters:
        sub_links = "".join(
            f'<a class="nav-sub" href="#{h["id"]}">{html.escape(h["title"])}</a>'
            for h in ch["headings"]
        )
        nav_items.append(
            f'<div class="nav-group">'
            f'<a class="nav-ch" href="#{ch["id"]}">{html.escape(ch["nav_title"])}</a>'
            f'<div class="nav-subs">{sub_links}</div>'
            f"</div>"
        )
        chapter_articles.append(
            f'<article class="chapter-card" id="sec-{ch["id"]}">'
            f'<div class="chapter-banner">'
            f'<span class="chapter-kicker">OPENGENESIS USER MANUAL · V{VERSION}</span>'
            f'</div>'
            f'<div class="chapter-body">{ch["html"]}</div>'
            f"</article>"
        )
        search_index.append({
            "id": ch["id"],
            "title": ch["nav_title"],
            "headings": [{"id": h["id"], "title": h["title"]} for h in ch["headings"]],
            "text": ch["plain"][:14000],
        })

    task_rows = "".join(
        f'<tr><td>{convert_inline(goal, "guide", "assets/")}</td><td><a href="{anchor}">{html.escape(label)}</a></td></tr>'
        for goal, label, anchor in tasks
    )

    page_html = f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{MANUAL_TITLE} — v{VERSION} (Build {BUILD_NUMBER})</title>
<meta name="description" content="{MANUAL_TITLE} for the connected Android app, version {VERSION}, build {BUILD_NUMBER}.">
<style>
{SHARED_CSS}
.layout {{
  display: grid;
  grid-template-columns: 290px minmax(0, 1fr);
  min-height: 100vh;
}}
.topbar {{
  display: none;
  position: sticky;
  top: 0;
  z-index: 40;
  background: var(--obsidian);
  color: var(--platinum);
  border-bottom: 1px solid #262A31;
  padding: 10px 14px;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}}
.topbar-brand {{ display: flex; align-items: center; gap: 8px; text-decoration: none; color: var(--platinum); font-weight: 600; font-size: 13px; white-space: nowrap; min-width: 0; }}
.topbar-brand img {{ height: 14px; width: auto; display: block; flex-shrink: 0; }}
.menu-btn {{
  background: #1B1E24;
  color: var(--champagne);
  border: 1px solid #353A43;
  border-radius: 7px;
  padding: 6px 10px;
  font-size: 12px;
  font-weight: 600;
  white-space: nowrap;
  flex-shrink: 0;
  cursor: pointer;
}}
.sidebar {{
  position: sticky;
  top: 0;
  height: 100vh;
  overflow-y: auto;
  background: var(--obsidian);
  color: var(--silver);
  border-right: 1px solid #22262D;
  padding: 18px 16px 28px;
}}
.sb-head {{
  border-bottom: 1px solid #22262D;
  padding-bottom: 14px;
  margin-bottom: 14px;
}}
.sb-wordmark {{ width: 158px; height: auto; display: block; margin-bottom: 6px; }}
.sb-title {{ color: var(--platinum); font-size: 13.5px; font-weight: 600; }}
.sb-meta {{ color: var(--champagne); font-size: 11.5px; margin-top: 2px; }}
.search-box {{ position: relative; margin-bottom: 14px; }}
.search-box input {{
  width: 100%;
  background: #14161B;
  color: var(--platinum);
  border: 1px solid #30353F;
  border-radius: 8px;
  padding: 9px 11px;
  font-size: 13.5px;
}}
.search-box input:focus {{ outline: 2px solid var(--champagne); border-color: var(--champagne); }}
#search-results {{
  display: none;
  background: #14161B;
  border: 1px solid #323741;
  border-radius: 8px;
  margin-bottom: 14px;
  max-height: 300px;
  overflow-y: auto;
}}
.sr-item {{
  display: block;
  padding: 9px 11px;
  border-bottom: 1px solid #22262D;
  text-decoration: none;
  color: var(--platinum);
}}
.sr-item:last-child {{ border-bottom: 0; }}
.sr-item:hover {{ background: #1D2129; color: var(--champagne); }}
.sr-title {{ font-size: 12.5px; font-weight: 600; color: var(--champagne); }}
.sr-snip {{ font-size: 11.5px; color: var(--silver); margin-top: 2px; line-height: 1.38; }}
.sr-empty {{ padding: 10px 12px; font-size: 12px; color: var(--titanium); }}
.nav-group {{ margin-bottom: 10px; }}
.nav-ch {{
  display: block;
  color: var(--platinum);
  font-size: 13px;
  font-weight: 600;
  text-decoration: none;
  padding: 5px 6px;
  border-radius: 6px;
}}
.nav-ch:hover {{ background: #1A1D24; color: var(--champagne); }}
.nav-subs {{ padding-left: 10px; margin-top: 2px; }}
.nav-sub {{
  display: block;
  color: var(--titanium);
  font-size: 12px;
  text-decoration: none;
  padding: 3px 6px;
  border-radius: 5px;
}}
.nav-sub:hover {{ color: var(--platinum); background: #16191F; }}
.main {{
  padding: 24px 32px 64px;
  max-width: 920px;
  width: 100%;
  margin: 0 auto;
}}
.hero {{
  position: relative;
  border-radius: 14px;
  overflow: hidden;
  background: var(--obsidian) url("assets/obsidian-header.jpg") center/cover no-repeat;
  color: var(--platinum);
  padding: 34px 30px 28px;
  margin-bottom: 24px;
  border: 1px solid #2A2E35;
}}
.hero::before {{
  content: "";
  position: absolute;
  inset: 0;
  background: linear-gradient(110deg, rgba(10,11,12,0.92) 0%, rgba(10,11,12,0.72) 55%, rgba(10,11,12,0.45) 100%);
}}
.hero-inner {{ position: relative; z-index: 1; max-width: 620px; }}
.hero-wordmark {{ width: 210px; height: auto; display: block; margin-bottom: 12px; }}
.hero h1 {{ margin: 0 0 8px; font-size: 2rem; color: var(--platinum); letter-spacing: -0.01em; }}
.hero-sub {{ color: var(--silver); font-size: 14.5px; margin-bottom: 12px; }}
.edition-pill {{
  display: inline-block;
  background: rgba(212, 180, 131, 0.16);
  color: var(--champagne);
  border: 1px solid rgba(212, 180, 131, 0.45);
  border-radius: 999px;
  font-size: 11.5px;
  font-weight: 600;
  padding: 4px 11px;
}}
.task-card, .chapter-card {{
  background: var(--paper);
  border: 1px solid var(--border-light);
  border-radius: 12px;
  margin-bottom: 24px;
  overflow: hidden;
}}
.task-card {{ padding: 20px 24px; }}
.task-card h2 {{ margin-top: 0; }}
.chapter-banner {{
  background: var(--obsidian) url("assets/obsidian-header.jpg") right center/cover no-repeat;
  padding: 10px 24px;
  border-bottom: 2px solid var(--champagne);
}}
.chapter-kicker {{
  font-size: 10.5px;
  letter-spacing: 0.14em;
  color: var(--champagne);
  font-weight: 700;
}}
.chapter-body {{ padding: 20px 26px 26px; }}
.chapter-title {{
  margin: 0 0 14px;
  font-size: 1.62rem;
  color: var(--obsidian);
  line-height: 1.25;
}}
.footer-note {{
  text-align: center;
  color: var(--ink-muted);
  font-size: 12.5px;
  padding-top: 10px;
}}
.drawer-backdrop {{
  display: none;
  position: fixed;
  inset: 0;
  background: rgba(0, 0, 0, 0.6);
  z-index: 45;
}}
@media (max-width: 900px) {{
  .layout {{ display: block; }}
  .topbar {{ display: flex; }}
  .sidebar {{
    position: fixed;
    left: -320px;
    top: 0;
    width: 295px;
    max-width: 86vw;
    z-index: 50;
    transition: left 0.2s ease;
  }}
  .sidebar.open {{ left: 0; }}
  .drawer-backdrop.open {{ display: block; }}
  .main {{ padding: 14px 12px 48px; }}
  .hero {{ padding: 22px 18px; }}
  .hero h1 {{ font-size: 1.52rem; }}
  .task-card, .chapter-body {{ padding: 16px; }}
  .chapter-banner {{ padding: 9px 16px; }}
}}
@media print {{
  .sidebar, .topbar, .drawer-backdrop {{ display: none !important; }}
  .layout {{ display: block; }}
  .main {{ max-width: none; padding: 0; }}
  body {{ background: #fff; }}
  .chapter-card, .task-card {{ border: 0; border-radius: 0; }}
}}
</style>
</head>
<body>
<header class="topbar">
  <a class="topbar-brand" href="#top"><img src="assets/wordmark.svg" alt="OpenGenesis"><span>User Manual</span></a>
  <button class="menu-btn" id="menu-toggle" type="button" aria-label="Open navigation and search">Menu &amp; Search</button>
</header>
<div class="drawer-backdrop" id="backdrop"></div>
<div class="layout">
  <aside class="sidebar" id="sidebar" aria-label="OpenGenesis User Manual navigation">
    <div class="sb-head">
      <img class="sb-wordmark" src="assets/wordmark.svg" alt="OpenGenesis">
      <div class="sb-title">{MANUAL_TITLE}</div>
      <div class="sb-meta">v{VERSION} · Build {BUILD_NUMBER}</div>
    </div>
    <div class="search-box">
      <input type="search" id="manual-search" placeholder="Search manual offline…" aria-label="Search OpenGenesis User Manual">
    </div>
    <div id="search-results" role="region" aria-live="polite"></div>
    <nav>
      <div class="nav-group"><a class="nav-ch" href="#what-do-you-want-to-do">What do you want to do?</a></div>
      {"".join(nav_items)}
    </nav>
  </aside>
  <main class="main" id="top">
    <section class="hero">
      <div class="hero-inner">
        <img class="hero-wordmark" src="assets/wordmark.svg" alt="OpenGenesis">
        <h1>{MANUAL_TITLE}</h1>
        <p class="hero-sub">Connected Android App · Version {VERSION} (Alpha 2 · Build {BUILD_NUMBER}) · US Genesis, Hyundai and Kia accounts.</p>
        <span class="edition-pill">{EDITION_STATUS}</span>
      </div>
    </section>
    <section class="task-card" id="what-do-you-want-to-do">
      <h2>What do you want to do?</h2>
      <div class="table-wrap">
        <table>
          <thead><tr><th>Task</th><th>Go straight to</th></tr></thead>
          <tbody>{task_rows}</tbody>
        </table>
      </div>
    </section>
    {"".join(chapter_articles)}
    <footer class="footer-note">
      {MANUAL_TITLE} · Version {VERSION} (Alpha 2 · Build {BUILD_NUMBER}) · Independent open-source project (AGPL-3.0-only). Unaffiliated with Genesis Motor America or Hyundai Motor Group.
    </footer>
  </main>
</div>
<script>
(function() {{
  const INDEX = {json.dumps(search_index, ensure_ascii=False)};
  const input = document.getElementById('manual-search');
  const resultsEl = document.getElementById('search-results');
  const sidebar = document.getElementById('sidebar');
  const backdrop = document.getElementById('backdrop');
  const toggleBtn = document.getElementById('menu-toggle');

  function closeDrawer() {{
    sidebar.classList.remove('open');
    backdrop.classList.remove('open');
  }}
  if (toggleBtn) {{
    toggleBtn.addEventListener('click', () => {{
      sidebar.classList.toggle('open');
      backdrop.classList.toggle('open');
    }});
  }}
  backdrop.addEventListener('click', closeDrawer);
  sidebar.addEventListener('click', (e) => {{
    if (e.target.closest('a')) closeDrawer();
  }});

  function esc(s) {{
    return s.replace(/[&<>"]/g, c => ({{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}}[c]));
  }}

  input.addEventListener('input', () => {{
    const q = input.value.trim().toLowerCase();
    if (q.length < 2) {{
      resultsEl.style.display = 'none';
      resultsEl.innerHTML = '';
      return;
    }}
    const hits = [];
    for (const ch of INDEX) {{
      for (const h of ch.headings) {{
        if (h.title.toLowerCase().includes(q)) {{
          hits.push({{ href: '#' + h.id, title: ch.title + ' → ' + h.title, snip: 'Jump directly to section' }});
        }}
      }}
      const pos = ch.text.toLowerCase().indexOf(q);
      if (pos >= 0) {{
        const start = Math.max(0, pos - 48);
        const end = Math.min(ch.text.length, pos + q.length + 72);
        const snip = (start > 0 ? '…' : '') + ch.text.slice(start, end) + (end < ch.text.length ? '…' : '');
        hits.push({{ href: '#' + ch.id, title: ch.title, snip }});
      }}
    }}
    const dedup = [];
    const seen = new Set();
    for (const h of hits) {{
      if (!seen.has(h.href)) {{ seen.add(h.href); dedup.push(h); }}
      if (dedup.length >= 12) break;
    }}
    resultsEl.style.display = 'block';
    if (!dedup.length) {{
      resultsEl.innerHTML = '<div class="sr-empty">No matching topics found.</div>';
      return;
    }}
    resultsEl.innerHTML = dedup.map(h =>
      '<a class="sr-item" href="' + h.href + '"><div class="sr-title">' + esc(h.title) + '</div><div class="sr-snip">' + esc(h.snip) + '</div></a>'
    ).join('');
  }});
}})();
</script>
</body>
</html>
"""
    out_file = HTML_DIR / "index.html"
    out_file.write_text(page_html, encoding="utf-8")
    return out_file


def build_full_pdf_html(chapters: list[dict], tasks: list[tuple[str, str, str]]) -> Path:
    build_assets = BUILD_DIR / "assets"
    copy_local_assets(build_assets)

    toc_entries = []
    for ch in chapters:
        subs = "".join(
            f'<li><a href="#{h["id"]}">{html.escape(h["title"])}</a></li>'
            for h in ch["headings"]
        )
        toc_entries.append(
            f'<div class="toc-group">'
            f'<a class="toc-ch" href="#{ch["id"]}">{html.escape(ch["nav_title"])}</a>'
            f'<ul class="toc-sub">{subs}</ul>'
            f"</div>"
        )

    task_rows = "".join(
        f'<tr><td>{convert_inline(goal, "guide", "assets/")}</td><td><a href="{anchor}">{html.escape(label)}</a></td></tr>'
        for goal, label, anchor in tasks
    )

    chapter_sections = []
    for ch in chapters:
        chapter_sections.append(
            f'<section class="pdf-chapter">'
            f'<div class="pdf-ch-banner">'
            f'<div class="pdf-ch-kicker">OPENGENESIS USER MANUAL · V{VERSION}</div>'
            f"</div>"
            f'<div class="pdf-ch-body">{ch["html"]}</div>'
            f"</section>"
        )

    pdf_html = f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>{MANUAL_TITLE}</title>
<style>
{SHARED_CSS}
@page {{
  size: letter;
  margin: 0.72in 0.68in 0.76in 0.68in;
}}
@page :first {{
  margin: 0;
}}
body {{
  background: #FFFFFF;
  font-size: 10.2pt;
  line-height: 1.5;
}}
.cover-page {{
  width: 8.5in;
  height: 11in;
  background: #0A0B0C url("assets/obsidian-rise.jpg") center/cover no-repeat;
  position: relative;
  color: var(--platinum);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 0.85in 0.8in 0.78in;
  page-break-after: always;
  break-after: page;
}}
.cover-page::before {{
  content: "";
  position: absolute;
  inset: 0;
  background: linear-gradient(165deg, rgba(10,11,12,0.88) 0%, rgba(10,11,12,0.52) 48%, rgba(10,11,12,0.92) 100%);
}}
.cover-top, .cover-mid, .cover-bot {{ position: relative; z-index: 1; }}
.cover-wordmark {{ width: 2.65in; height: auto; display: block; }}
.cover-kicker {{
  margin-top: 14px;
  font-size: 9pt;
  letter-spacing: 0.22em;
  color: var(--champagne);
  font-weight: 700;
}}
.cover-mid {{ margin-top: 1.9in; }}
.cover-title {{
  font-size: 34pt;
  line-height: 1.1;
  font-weight: 700;
  color: #FFFFFF;
  margin: 0 0 14px;
  letter-spacing: -0.015em;
}}
.cover-desc {{
  font-size: 12.5pt;
  line-height: 1.55;
  color: #D4D9DF;
  max-width: 5.5in;
  margin: 0 0 22px;
}}
.cover-rule {{
  width: 1.4in;
  height: 2.5px;
  background: var(--champagne);
  margin: 0 0 18px;
}}
.cover-meta-grid {{
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
  max-width: 5.6in;
}}
.cover-meta-box {{
  background: rgba(14, 16, 20, 0.78);
  border: 1px solid rgba(212, 180, 131, 0.35);
  border-radius: 8px;
  padding: 10px 12px;
}}
.cover-meta-k {{ font-size: 7.5pt; letter-spacing: 0.14em; color: var(--champagne); font-weight: 700; }}
.cover-meta-v {{ font-size: 10.5pt; color: #FFFFFF; font-weight: 600; margin-top: 3px; }}
.cover-bot {{
  border-top: 1px solid rgba(212, 180, 131, 0.28);
  padding-top: 14px;
  font-size: 8.8pt;
  color: #B4BAC2;
  display: flex;
  justify-content: space-between;
  gap: 16px;
}}
.front-section {{ page-break-after: always; break-after: page; }}
.front-head {{
  font-size: 17pt;
  font-weight: 700;
  color: var(--obsidian);
  border-bottom: 2px solid var(--champagne);
  padding-bottom: 6px;
  margin: 0 0 12px;
}}
.toc-grid {{
  column-count: 2;
  column-gap: 24px;
}}
.toc-group {{
  break-inside: avoid;
  page-break-inside: avoid;
  margin-bottom: 10px;
}}
.toc-ch {{
  display: block;
  font-size: 10pt;
  font-weight: 700;
  color: var(--obsidian);
  text-decoration: none;
  border-bottom: 1px solid #E8E3D9;
  padding-bottom: 2px;
  margin-bottom: 4px;
}}
.toc-sub {{
  list-style: none;
  padding-left: 8px;
  margin: 0;
}}
.toc-sub li {{ margin: 2px 0; font-size: 8.6pt; }}
.toc-sub a {{ color: #4A505A; text-decoration: none; }}
.pdf-chapter {{
  page-break-before: always;
  break-before: page;
}}
.pdf-ch-banner {{
  background: #0A0B0C url("assets/obsidian-header.jpg") right center/cover no-repeat;
  border-radius: 8px;
  border-bottom: 2.5px solid var(--champagne);
  padding: 9px 16px;
  margin-bottom: 12px;
}}
.pdf-ch-kicker {{
  font-size: 8pt;
  letter-spacing: 0.16em;
  color: var(--champagne);
  font-weight: 700;
}}
.chapter-title {{
  font-size: 17pt;
  margin: 0 0 10px;
  color: var(--obsidian);
  page-break-after: avoid;
  break-after: avoid;
}}
h2, h3, h4 {{ page-break-after: avoid; break-after: avoid; }}
h2 {{ font-size: 12.5pt; margin: 18px 0 7px; }}
h3 {{ font-size: 10.6pt; margin: 13px 0 5px; }}
table {{ font-size: 8.8pt; }}
th, td {{ padding: 6px 8px; }}
tr, .callout, .manual-figure, .pending-shot, pre.code-block {{
  page-break-inside: avoid;
  break-inside: avoid;
}}
.figure-frame {{ padding: 10px; }}
.figure-frame img {{ max-height: 4.3in; }}
.callout {{ font-size: 9.4pt; padding: 9px 12px; margin: 10px 0; }}
ol.step-list > li {{ padding-left: 28px; margin-bottom: 6px; }}
ol.step-list > li::before {{ width: 19px; height: 19px; font-size: 9pt; top: 1px; }}
</style>
</head>
<body>
<section class="cover-page">
  <div class="cover-top">
    <img class="cover-wordmark" src="assets/wordmark.svg" alt="OpenGenesis">
    <div class="cover-kicker">CONNECTED ANDROID APP · SAMPLE VEHICLE DATA</div>
  </div>
  <div class="cover-mid">
    <div class="cover-rule"></div>
    <div class="cover-title">{MANUAL_TITLE}</div>
    <p class="cover-desc">Vehicle status, remote controls, charging, efficiency, schedules and widgets.</p>
    <div class="cover-meta-grid">
      <div class="cover-meta-box"><div class="cover-meta-k">VERSION</div><div class="cover-meta-v">{VERSION} (Build {BUILD_NUMBER})</div></div>
      <div class="cover-meta-box"><div class="cover-meta-k">REGION &amp; PLATFORM</div><div class="cover-meta-v">US · Android 8.0+</div></div>
      <div class="cover-meta-box"><div class="cover-meta-k">EDITION STATUS</div><div class="cover-meta-v">Published</div></div>
    </div>
  </div>
  <div class="cover-bot">
    <div>Independent open-source project (AGPL-3.0-only). Unaffiliated with Genesis Motor America or Hyundai Motor Group.</div>
    <div>Package: org.opengenesis.owner</div>
  </div>
</section>

<section class="front-section">
  <div class="front-head">What Do You Want to Do?</div>
  <p>Use this quick index to jump straight to step-by-step instructions. Every procedure lists its starting screen, prerequisites, confirmation cues, and recovery steps.</p>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Common task</th><th>Manual section</th></tr></thead>
      <tbody>{task_rows}</tbody>
    </table>
  </div>
</section>

<section class="front-section">
  <div class="front-head">Table of Contents</div>
  <div class="toc-grid">{"".join(toc_entries)}</div>
</section>

{"".join(chapter_sections)}
</body>
</html>
"""
    out_file = BUILD_DIR / "manual-print.html"
    out_file.write_text(pdf_html, encoding="utf-8")
    return out_file


def build_quick_start_html() -> Path:
    """Build a standalone, scannable two-page Quick Start reusing the exact verified instructions."""
    copy_local_assets(BUILD_DIR / "assets")
    qs_html = f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>{MANUAL_TITLE} - Quick Start</title>
<style>
{SHARED_CSS}
@page {{
  size: letter;
  margin: 0.44in 0.5in 0.46in 0.5in;
}}
body {{
  background: #FFFFFF;
  font-size: 8.75pt;
  line-height: 1.42;
}}
.qs-page {{
  width: 100%;
}}
.qs-page-break {{
  page-break-before: always;
  break-before: page;
}}
.qs-banner {{
  background: #0A0B0C url("assets/obsidian-header.jpg") right center/cover no-repeat;
  border-radius: 9px;
  border-bottom: 2.5px solid var(--champagne);
  color: var(--platinum);
  padding: 14px 18px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}}
.qs-banner img {{ width: 1.75in; height: auto; display: block; margin-bottom: 4px; }}
.qs-banner-title {{ font-size: 14.5pt; font-weight: 700; color: #FFFFFF; margin: 0; }}
.qs-banner-sub {{ font-size: 8.2pt; color: var(--champagne); font-weight: 600; letter-spacing: 0.04em; }}
.qs-badge {{
  background: rgba(10, 11, 12, 0.78);
  border: 1px solid rgba(212, 180, 131, 0.5);
  color: var(--champagne);
  border-radius: 6px;
  padding: 5px 9px;
  font-size: 7.8pt;
  font-weight: 700;
  text-align: right;
}}
.qs-grid-2 {{
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  margin-bottom: 10px;
}}
.qs-box {{
  border: 1px solid var(--border-light);
  border-radius: 8px;
  padding: 10px 12px;
  background: #FFFFFF;
  break-inside: avoid;
}}
.qs-box h2 {{
  margin: 0 0 6px;
  font-size: 10.2pt;
  border-bottom: 1.5px solid var(--champagne);
  padding-bottom: 3px;
}}
.qs-box h3 {{ margin: 7px 0 3px; font-size: 9pt; }}
.qs-box p {{ margin: 0 0 5px; }}
.qs-box ul {{ margin: 3px 0 6px; padding-left: 16px; }}
.qs-box li {{ margin-bottom: 3px; }}
ol.step-list {{ margin: 4px 0 6px; }}
ol.step-list > li {{ padding-left: 22px; margin-bottom: 4px; }}
ol.step-list > li::before {{ width: 15px; height: 15px; font-size: 7.5pt; top: 1.5px; }}
.qs-fig {{
  background: #0B0D10;
  border: 1px solid #2A2E35;
  border-radius: 8px;
  padding: 8px;
  text-align: center;
  margin: 6px 0 4px;
}}
.qs-fig img {{ max-width: 100%; max-height: 2.38in; height: auto; border-radius: 5px; display: inline-block; }}
.qs-cap {{ font-size: 7.6pt; color: var(--ink-muted); text-align: center; margin-bottom: 4px; }}
.qs-warn {{
  background: #FDF5F2;
  border-left: 3.5px solid #A8442A;
  border-radius: 5px;
  padding: 6px 9px;
  font-size: 8.1pt;
  margin: 6px 0;
}}
.qs-note {{
  background: #FAF7F1;
  border-left: 3.5px solid var(--champagne-deep);
  border-radius: 5px;
  padding: 6px 9px;
  font-size: 8.1pt;
  margin: 6px 0;
}}
table {{ font-size: 8pt; margin: 4px 0; }}
th, td {{ padding: 4.5px 6px; }}
.qs-footer {{
  margin-top: 8px;
  border-top: 1px solid var(--border-light);
  padding-top: 6px;
  font-size: 7.6pt;
  color: var(--ink-muted);
  display: flex;
  justify-content: space-between;
}}
</style>
</head>
<body>
<!-- PAGE 1 -->
<div class="qs-page">
  <div class="qs-banner">
    <div>
      <img src="assets/wordmark.svg" alt="OpenGenesis">
      <div class="qs-banner-title">{MANUAL_TITLE} — Quick Start</div>
      <div class="qs-banner-sub">Connected Android App · Version {VERSION} (Alpha 2 · Build {BUILD_NUMBER})</div>
    </div>
    <div class="qs-badge">US ACCOUNTS · ALPHA 2<br>ANDROID 8.0+ (11+ REC.)</div>
  </div>

  <div class="qs-grid-2">
    <div class="qs-box">
      <h2>1. Requirements &amp; Trusted Install</h2>
      <p><strong>You need:</strong> A US Genesis, Hyundai or Kia account (Hyundai and Kia are experimental), an enrolled vehicle, and a <strong>64-bit</strong> Android 8.0+ phone (<strong>Android 11+</strong> with screen lock &amp; strong biometrics recommended).</p>
      <div class="qs-note"><a href="https://github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.0-alpha.2">github.com/MentallyQuill/OpenGenesis/releases/tag/v0.9.0-alpha.2</a></div>
      <ol class="step-list">
        <li>Download the official <code>OpenGenesis-{VERSION}-alpha.2.apk</code> (not a source ZIP) and compare its full <strong>SHA-256</strong> with the release record.</li>
        <li>Open the APK in Android <strong>Files</strong>, allow install for this install only, and tap <strong>Install</strong>.</li>
        <li>Turn <strong>Allow from this source</strong> back <strong>off</strong> in <strong>Phone settings → Apps → Special app access → Install unknown apps</strong>.</li>
      </ol>
      <p><em>Upgrading from 0.7.3 or a debug build?</em> Turn off Trip Boost, note presets/schedules, tap <strong>Settings → Sign out</strong>, and uninstall the old build first (uninstalling erases local data).</p>
    </div>

    <div class="qs-box">
      <h2>2. First Sign-In &amp; Saved Access</h2>
      <p>Open <strong>Open Genesis</strong> from your app drawer. Wait for the splash screen (<code>v{VERSION}-alpha.2</code>) to advance to <strong>Sign in</strong>.</p>
      <ol class="step-list">
        <li>Choose your service. Enter email, password and PIN if shown. Verify Kia by code if asked.</li>
        <li><strong>Save Login</strong> saves <em>only your email</em>. Check <strong>Use Biometrics</strong> <em>(Android 11+ with screen lock)</em> to store encrypted credentials in Android Keystore for biometric unlock, schedules, <code>+10m</code> extensions, Trip Boost, guards, and widgets.</li>
        <li>Tap <strong>Sign in</strong>. Match the VIN in <strong>My Garage</strong>. Tap <strong>Configure</strong>, choose model, year and powertrain, review equipment and save.</li>
      </ol>
      <div class="qs-warn"><strong>Stop on auth refusal:</strong> If you see <code>Access refused</code> or <code>Account verification stopped</code>, stop retrying in OpenGenesis and check your login/PIN in the official service app first.</div>
    </div>
  </div>

  <div class="qs-box">
    <h2>Home and Efficiency</h2>
    <div class="qs-fig">
      <img src="assets/hero.jpg" alt="Home and Efficiency with sample data">
    </div>
    <div class="qs-cap">Sample data. Check the vehicle name and report time before using a control.</div>
  </div>

  <div class="qs-footer">
    <span>OpenGenesis User Manual — Quick Start (v{VERSION} · Build {BUILD_NUMBER})</span>
    <span>Page 1 of 2</span>
  </div>
</div>

<!-- PAGE 2 -->
<div class="qs-page qs-page-break">
  <div class="qs-grid-2">
    <div class="qs-box">
      <h2>3. First Refresh &amp; Reading Home</h2>
      <p><strong>Home</strong> opens with the service’s last <strong>Cached</strong> report (0 car wakes). Always check the subtitle under your vehicle name (e.g., <code>2h · Cached</code>) before trusting lock or range status.</p>
      <ol class="step-list">
        <li>Verify your car's name at top-left (tap it to open <strong>MY GARAGE</strong> if you have more than one vehicle).</li>
        <li>Tap the <strong>Live sync</strong> circular arrows icon in the top-right corner of <strong>Home</strong>.</li>
        <li>Wait up to 45 seconds while <strong>Syncing live…</strong> wakes the vehicle.</li>
        <li>Confirm the subtitle updates to <strong>Now · Live</strong>.</li>
      </ol>
      <p><strong>Missing values (<code>—</code>) mean unknown</strong> — never assume "all clear." Tap the car silhouette for <strong>Vehicle Status</strong> (tires, open windows, 12V, Location, Surround View) or the range bar for <strong>Charging</strong> (EV) / <strong>Fuel &amp; Efficiency</strong> (gas).</p>
    </div>

    <div class="qs-box">
      <h2>4. Common Everyday Tasks</h2>
      <h3>Lock or unlock doors</h3>
      <ol class="step-list">
        <li>On <strong>Home</strong>, tap <strong>Lock</strong> or <strong>Unlock</strong>, then tap <strong>Confirm</strong>.</li>
        <li><strong>Unlock</strong> additionally requires an unlocked Android 11+ phone and a fresh <strong>strong biometric</strong> (phone PIN cannot approve).</li>
      </ol>
      <h3>Start Cabin Climate</h3>
      <ol class="step-list">
        <li>Adjust temperature with <code>−</code>/<code>+</code> on <strong>Home</strong> (or tap the number for <strong>Cabin Climate</strong>, defrost, wheel, and <code>10 min</code> / <code>20 min · Extended</code>).</li>
        <li>Set runtime and <strong>Start delay</strong>. Choose <strong>Now</strong> or a delay up to 60 minutes, then tap <strong>Start</strong>. A saved login is required for timers.</li>
      </ol>
      <h3>EV Charging &amp; Trip Boost</h3>
      <p>Tap the range bar → drag the upper <strong>AC LIMIT</strong> or lower <strong>DC LIMIT</strong> diamond (<code>50%–100%</code>) → <strong>Accept</strong>. Tap <strong>Trip Boost · 100%</strong> for a one-time 100% AC charge that schedules a 6:00 AM revert.</p>
    </div>
  </div>

  <div class="qs-box" style="margin-bottom: 10px;">
    <h2>5. Interpreting Command Outcomes &amp; Safety Rules</h2>
    <table>
      <thead><tr><th>What you see</th><th>Meaning</th><th>Next step</th></tr></thead>
      <tbody>
        <tr><td>Moving button border · <strong>Confirming… (1/6)</strong></td><td>Pending vehicle confirmation (~70s max)</td><td>Wait; do not tap repeatedly.</td></tr>
        <tr><td>Status updates · <strong>Confirmed / State observed</strong></td><td>Vehicle confirmed and reported the new state</td><td>Done.</td></tr>
        <tr><td><strong>Diagnostic card</strong> or <strong>[Action] failed.</strong></td><td>Vehicle or Genesis rejected the command</td><td>Read explanation (check closed doors, Park, capability), tap <strong>Clear</strong>.</td></tr>
        <tr><td><strong>unconfirmed</strong> or <strong>Outcome unknown</strong></td><td>Timed out — <strong>car may or may not have acted</strong></td><td>Tap <strong>Live sync</strong> or check the car directly before retrying.</td></tr>
      </tbody>
    </table>
    <div class="qs-warn"><strong>Lock app vs. Sign out:</strong> <strong>Settings → Lock app</strong> keeps saved logins and schedules running. <strong>Settings → Sign out</strong> deletes saved credentials, garage entries, schedules, and presets — and stops Trip Boost's 6:00 AM restore. Turn off Trip Boost and verify charge limits before signing out or uninstalling.</div>
  </div>

  <div class="qs-box">
    <h2>6. Where to Get Help &amp; Safe Reporting</h2>
    <div class="qs-grid-2" style="margin-bottom: 0;">
      <div>
        <p><strong>Updates</strong> · Settings → Update notifications controls quiet afternoon checks. For a manual check, open About OpenGenesis → Check for Updates. Alphas are listed on GitHub.</p>
        <p><strong>Full documentation:</strong> Open the complete <strong>OpenGenesis User Manual</strong> (<code>docs/guide.md</code>, offline HTML, or full PDF) for Efficiency math, Surround View, Appearance, Pre-Warm schedules, Guards, and Android widgets.</p>
      </div>
      <div>
        <p><strong>Filing an issue safely:</strong> Report bugs at <code>github.com/MentallyQuill/OpenGenesis/issues</code> with app version (<code>0.9.0-alpha.2</code>), Android version, model/year, and steps. <strong>Never</strong> share emails, PINs, VINs, coordinates, Surround View photos, or real account screenshots. Report security flaws privately via GitHub Security Advisories.</p>
      </div>
    </div>
  </div>

  <div class="qs-footer">
    <span>Independent open-source project (AGPL-3.0-only) · Unaffiliated with Genesis Motor America or Hyundai Motor Group</span>
    <span>Page 2 of 2</span>
  </div>
</div>
</body>
</html>
"""
    out_file = BUILD_DIR / "quick-start-print.html"
    out_file.write_text(qs_html, encoding="utf-8")
    return out_file


def check_links_and_sanitization(chapters: list[dict]) -> list[str]:
    errors: list[str] = []
    # Verify all referenced images in markdown exist
    for ch in chapters:
        md = (MANUAL_DIR / ch["file"]).read_text(encoding="utf-8")
        for m in re.finditer(r"!\[([^\]]*)\]\(([^)]+)\)", md):
            alt, rel = m.group(1).strip(), m.group(2).strip()
            if not alt:
                errors.append(f"{ch['file']}: image {rel} missing alt text")
            target = (MANUAL_DIR / rel).resolve()
            if not target.is_file():
                errors.append(f"{ch['file']}: missing image file {rel}")
        # Verify internal .md links and anchors
        for m in re.finditer(r"\[([^\]]+)\]\(([^)]+)\)", md):
            href = m.group(2).strip()
            if href.startswith("http://") or href.startswith("https://"):
                continue
            parts = href.split("#")
            rel_path = parts[0]
            frag = parts[1] if len(parts) > 1 else ""
            if rel_path:
                target_file = (MANUAL_DIR / rel_path).resolve()
                if not target_file.is_file():
                    errors.append(f"{ch['file']}: broken link target {href}")
                elif frag and target_file.suffix == ".md":
                    t_text = target_file.read_text(encoding="utf-8")
                    t_slugs = {
                        slugify(hm.group(2))
                        for hm in re.finditer(r"^(#{1,4})\s+(.+)$", t_text, re.M)
                    }
                    if frag not in t_slugs:
                        errors.append(f"{ch['file']}: broken anchor #{frag} in {rel_path}")
            elif frag:
                t_slugs = {
                    slugify(hm.group(2))
                    for hm in re.finditer(r"^(#{1,4})\s+(.+)$", md, re.M)
                }
                if frag not in t_slugs:
                    errors.append(f"{ch['file']}: broken local anchor #{frag}")

    # Verify docs/guide.md links
    guide_md = (DOCS_DIR / "guide.md").read_text(encoding="utf-8")
    for m in re.finditer(r"\[([^\]]+)\]\(([^)]+)\)", guide_md):
        href = m.group(2).strip()
        if href.startswith("http://") or href.startswith("https://"):
            continue
        parts = href.split("#")
        rel_path = parts[0]
        frag = parts[1] if len(parts) > 1 else ""
        target_file = (DOCS_DIR / rel_path).resolve()
        if not target_file.is_file():
            errors.append(f"docs/guide.md: broken link target {href}")
        elif frag and target_file.suffix == ".md":
            t_text = target_file.read_text(encoding="utf-8")
            t_slugs = {
                slugify(hm.group(2))
                for hm in re.finditer(r"^(#{1,4})\s+(.+)$", t_text, re.M)
            }
            if frag not in t_slugs:
                errors.append(f"docs/guide.md: broken anchor #{frag} in {rel_path}")

    # Check exported HTML files for private paths, external fonts/analytics, or leaked coverage.md
    for html_path in [HTML_DIR / "index.html", BUILD_DIR / "manual-print.html", BUILD_DIR / "quick-start-print.html"]:
        content = html_path.read_text(encoding="utf-8")
        for forbidden in ("C:\\Users\\", "F:\\git\\", "fonts.googleapis.com", "fonts.gstatic.com", "googletagmanager", "coverage.md"):
            if forbidden in content:
                errors.append(f"{html_path.name}: contains forbidden string '{forbidden}'")
    return errors


def main() -> int:
    BUILD_DIR.mkdir(parents=True, exist_ok=True)
    DIST_DIR.mkdir(parents=True, exist_ok=True)
    HTML_DIR.mkdir(parents=True, exist_ok=True)

    chapters = []
    for ch_id, fname, nav_title in CHAPTER_FILES:
        md_text = (MANUAL_DIR / fname).read_text(encoding="utf-8")
        body_html, headings, plain = markdown_to_html(md_text, ch_id, "assets/")
        chapters.append({
            "id": ch_id,
            "file": fname,
            "nav_title": nav_title,
            "html": body_html,
            "headings": headings,
            "plain": plain,
        })

    tasks = parse_guide_task_index()
    html_out = build_offline_html(chapters, tasks)
    full_pdf_html = build_full_pdf_html(chapters, tasks)
    qs_pdf_html = build_quick_start_html()

    print(f"Built offline HTML: {html_out}")
    print(f"Staged full PDF HTML: {full_pdf_html}")
    print(f"Staged quick-start HTML: {qs_pdf_html}")

    # Run Node CDP renderer & verifier unless --html-only
    if "--html-only" not in sys.argv:
        node_script = Path(__file__).resolve().parent / "render_pdf_and_verify.mjs"
        res = subprocess.run(["node", str(node_script)], cwd=str(ROOT), check=False)
        if res.returncode != 0:
            print("ERROR: PDF rendering / verification failed.", file=sys.stderr)
            return res.returncode

    if "--html-only" not in sys.argv:
        # Include only the files used in this edition, even after earlier builds.
        site = html_out.read_text(encoding="utf-8")
        targets = set(re.findall(r'href="#([^"]+)"', site))
        missing = targets - set(re.findall(r'id="([^"]+)"', site))
        if missing:
            raise ValueError(f"Missing anchors: {missing}")
        archive = DIST_DIR / f"OpenGenesis-Manual-{VERSION}.zip"
        with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as z:
            z.write(html_out, "index.html")
            for asset in sorted(set(re.findall(r'assets/[a-zA-Z0-9_.-]+', site))):
                z.write(HTML_DIR / asset, asset)
        for product in [archive, DIST_DIR / f"OpenGenesis-Quick-Start-{VERSION}.pdf",
                        DIST_DIR / f"OpenGenesis-User-Manual-{VERSION}.pdf"]:
            shutil.copy2(product, MANUAL_DIR / product.name)

    errors = check_links_and_sanitization(chapters)
    if errors:
        print("LINK / SANITIZATION ERRORS:", file=sys.stderr)
        for e in errors:
            print("  -", e, file=sys.stderr)
        return 1

    print("All link, anchor, image, and sanitization checks PASSED.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
