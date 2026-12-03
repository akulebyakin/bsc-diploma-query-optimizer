#!/usr/bin/env python3
"""Checks a pull request for attribution to AI tools (AGENTS.md, "Commits and branches"; ADR 0039).

Looks at:
  1. the title and description of the pull request,
  2. the author and committer of every commit of the pull request and every commit message (trailers included),
  3. the comments of the pull request: conversation comments, review summaries and review comments,
  4. the lines the pull request adds, except in the files where naming the tools is required or describes this rule
     (EXEMPT_PATHS: the thesis, the university requirements, AGENTS.md, this check).

Text is checked for attribution markers ("Generated with <tool>", a Co-authored-by trailer naming a tool, links to
a tool's site, ...), not for a bare tool name, so that a comment may still talk about a tool. A commit author or
committer is checked for a tool identity (name or e-mail).

On GitHub Actions the result is also set as the commit status "attribution" of the head commit, so that a comment
added later turns the pull request red as well; branch protection of main requires that status.

Usage: check_attribution.py            (in a workflow: reads GITHUB_EVENT_PATH, GITHUB_REPOSITORY, GITHUB_TOKEN)
       check_attribution.py --pr N     (locally, with GITHUB_TOKEN set, e.g. GITHUB_TOKEN=$(gh auth token))
Exit code: 0 nothing found, 1 attribution found, 2 setup error.
"""
from __future__ import annotations

import argparse
import fnmatch
import json
import os
import re
import sys
import urllib.error
import urllib.request
from dataclasses import dataclass

STATUS_CONTEXT = "attribution"

# Names of AI coding tools and assistants, used inside the markers below.
TOOLS = (
    r"claude(?:\s+code)?|anthropic|chat\s?gpt|openai|gpt-?\d[\w.-]*|copilot|cursor(?:\s?agent)?"
    r"|codex|gemini|bard|devin|aider|windsurf|codeium|tabnine|codewhisperer|amazon\s+q|junie|cody|qodo|coderabbit"
    r"|replit\s+agent|lovable|bolt\.new|kiro|cline|roo\s?code|continue\.dev|grok|mistral|le\s+chat|deepseek|qwen"
    r"|llama|perplexity|an?\s+(?:ai|llm)|ai(?:\s+(?:assistant|agent|model|tool))?|llm"
)

TOOL_EMAIL = re.compile(r"noreply@anthropic\.com|cursoragent@cursor\.com|\+copilot@users\.noreply", re.I)

# Attribution markers in free text (description, commit messages, comments, added lines).
TEXT_MARKERS = [
    ("generated-by", re.compile(
        r"\b(?:generated|written|created|authored|produced|made|built|drafted|coded)\s+(?:by|with|using|via)\s+"
        r"\[?(?:(?:github|google|amazon|microsoft|jetbrains|openai|anthropic)(?:'s)?\s+)?(?:" + TOOLS + r")\b", re.I)),
    ("co-authored-by-tool", re.compile(r"^\s*co-authored-by:.*\b(?:" + TOOLS + r")\b", re.I | re.M)),
    ("ai-trailer", re.compile(r"^\s*(?:generated|assisted|ai-assisted|ai-generated)-by:", re.I | re.M)),
    ("tool-link", re.compile(
        r"(?:claude\.ai/code|claude\.com/(?:product/)?claude-code|chatgpt\.com|chat\.openai\.com|"
        r"github\.com/features/copilot|cursor\.(?:com|sh)|codeium\.com|windsurf\.com|devin\.ai|aider\.chat)", re.I)),
    ("tool-email", TOOL_EMAIL),
    ("robot-footer", re.compile("\N{ROBOT FACE}\\s*(?:generated|created|written|made)", re.I)),
]

# A tool as the author or committer of a commit.
IDENTITY = re.compile(
    r"\b(?:claude|anthropic|chatgpt|openai|copilot|cursor\s?agent|cursoragent|codex|gemini|devin|aider|windsurf|"
    r"codeium|tabnine|junie|cody|coderabbit)\b", re.I)

# Files where the tools must or may be named: the AI-use statement of the thesis and the BA document, the university
# rules that require it, the agent rules, and this check with its test and documentation.
EXEMPT_PATHS = [
    "docs/thesis/*",
    "docs/university/*",
    "AGENTS.md",
    "scripts/ci/check_attribution.py",
    "scripts/ci/test_check_attribution.py",
    "docs/decisions/0039-*",
]


@dataclass(frozen=True)
class Finding:
    where: str
    rule: str
    excerpt: str

    def __str__(self) -> str:
        return f"{self.where}: {self.rule}: {self.excerpt}"


def excerpt(text: str, match: re.Match) -> str:
    start = text.rfind("\n", 0, match.start()) + 1
    end = text.find("\n", match.end())
    line = text[start:end if end >= 0 else len(text)].strip()
    return line if len(line) <= 160 else line[:157] + "..."


def check_text(where: str, text: str | None) -> list[Finding]:
    if not text:
        return []
    found = []
    for rule, pattern in TEXT_MARKERS:
        for match in pattern.finditer(text):
            found.append(Finding(where, rule, excerpt(text, match)))
    return found


def check_identity(where: str, name: str | None, email: str | None) -> list[Finding]:
    identity = f"{name or ''} <{email or ''}>"
    if IDENTITY.search(identity) or TOOL_EMAIL.search(identity):
        return [Finding(where, "tool-identity", identity)]
    return []


def exempt(path: str) -> bool:
    return any(fnmatch.fnmatch(path, pattern) for pattern in EXEMPT_PATHS)


def added_lines(patch: str | None) -> str:
    if not patch:
        return ""
    return "\n".join(line[1:] for line in patch.splitlines() if line.startswith("+") and not line.startswith("+++"))


def check_pull_request(pr: dict, commits: list[dict], comments: list[tuple[str, str]],
                       files: list[dict]) -> list[Finding]:
    found = []
    found += check_text("pull request title", pr.get("title"))
    found += check_text("pull request description", pr.get("body"))
    for c in commits:
        sha = c["sha"][:7]
        commit = c.get("commit", {})
        for role in ("author", "committer"):
            person = commit.get(role) or {}
            found += check_identity(f"commit {sha} {role}", person.get("name"), person.get("email"))
            login = (c.get(role) or {}).get("login")
            if login and IDENTITY.search(login):
                found.append(Finding(f"commit {sha} {role}", "tool-identity", login))
        found += check_text(f"commit {sha} message", commit.get("message"))
    for where, body in comments:
        found += check_text(where, body)
    for f in files:
        if not exempt(f["filename"]):
            found += check_text(f"added lines of {f['filename']}", added_lines(f.get("patch")))
    return found


class GitHub:
    def __init__(self, repository: str, token: str, api: str = "https://api.github.com"):
        self.base = f"{api}/repos/{repository}"
        self.token = token

    def request(self, method: str, path: str, body: dict | None = None):
        req = urllib.request.Request(self.base + path, method=method,
                                     data=json.dumps(body).encode() if body is not None else None)
        req.add_header("Authorization", f"Bearer {self.token}")
        req.add_header("Accept", "application/vnd.github+json")
        req.add_header("X-GitHub-Api-Version", "2022-11-28")
        with urllib.request.urlopen(req, timeout=30) as response:
            return json.load(response)

    def pages(self, path: str) -> list:
        items, page = [], 1
        while True:
            sep = "&" if "?" in path else "?"
            batch = self.request("GET", f"{path}{sep}per_page=100&page={page}")
            items += batch
            if len(batch) < 100:
                return items
            page += 1


def collect(gh: GitHub, number: int):
    pr = gh.request("GET", f"/pulls/{number}")
    commits = gh.pages(f"/pulls/{number}/commits")
    comments = [(f"comment {c['html_url']}", c.get("body")) for c in gh.pages(f"/issues/{number}/comments")]
    comments += [(f"review {r['html_url']}", r.get("body")) for r in gh.pages(f"/pulls/{number}/reviews")]
    comments += [(f"review comment {c['html_url']}", c.get("body")) for c in gh.pages(f"/pulls/{number}/comments")]
    files = gh.pages(f"/pulls/{number}/files")
    return pr, commits, comments, files


def pr_number_from_event() -> int | None:
    path = os.environ.get("GITHUB_EVENT_PATH")
    if not path:
        return None
    event = json.load(open(path, encoding="utf-8"))
    if "pull_request" in event:
        return event["pull_request"]["number"]
    issue = event.get("issue") or {}
    if issue.get("pull_request"):
        return issue["number"]
    return None


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--pr", type=int, help="pull request number (default: from the GitHub event)")
    parser.add_argument("--no-status", action="store_true", help="do not set the commit status")
    args = parser.parse_args()

    token = os.environ.get("GITHUB_TOKEN")
    repository = os.environ.get("GITHUB_REPOSITORY", "akulebyakin/bsc-diploma-query-optimizer")
    number = args.pr or pr_number_from_event()
    if not token or not number:
        print("need GITHUB_TOKEN and a pull request (--pr N or a pull request event)", file=sys.stderr)
        return 2
    gh = GitHub(repository, token)
    pr, commits, comments, files = collect(gh, number)
    found = check_pull_request(pr, commits, comments, files)

    if found:
        print(f"attribution to AI tools found in pull request #{number} (AGENTS.md, 'Commits and branches'):")
        for f in found:
            print(f"  {f}")
        print("Remove it: edit the description or comment; for commits, rewrite the branch "
              "(git commit --amend --reset-author, or git rebase with new messages) and push with --force-with-lease.")
    else:
        print(f"pull request #{number}: no attribution to AI tools in {len(commits)} commits, "
              f"{len(comments)} comments, {len(files)} files")

    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as out:
            out.write("## Attribution check\n\n")
            out.write("\n".join(f"- {f}" for f in found) + "\n" if found else "No attribution to AI tools found.\n")

    if not args.no_status and os.environ.get("GITHUB_ACTIONS") == "true":
        run_url = (f"{os.environ.get('GITHUB_SERVER_URL', 'https://github.com')}/{repository}/actions/runs/"
                   f"{os.environ.get('GITHUB_RUN_ID', '')}")
        description = (f"{len(found)} attribution finding(s) to AI tools" if found
                       else "no attribution to AI tools")
        try:
            gh.request("POST", f"/statuses/{pr['head']['sha']}", {
                "state": "failure" if found else "success", "context": STATUS_CONTEXT,
                "description": description, "target_url": run_url})
        except urllib.error.HTTPError as error:
            print(f"could not set the commit status: {error}", file=sys.stderr)
            return 2
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
