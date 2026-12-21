#!/usr/bin/env python3
"""Generate a static Cloudflare Pages directory for the latest push APKs."""

import html
import os
from datetime import datetime, timezone
from pathlib import Path

PAGES_DIR = Path(os.environ.get("PAGES_DIR", "pages"))
REPO = os.environ.get("GITHUB_REPOSITORY", "Baka-SU/BakaSU")
BRANCH = os.environ.get("GITHUB_REF_NAME", "main")
COMMIT_SHA = os.environ.get("GITHUB_SHA", "")
RUN_ID = os.environ.get("GITHUB_RUN_ID", "")
SERVER_URL = os.environ.get("GITHUB_SERVER_URL", "https://github.com")

MAX_CF_PAGES_FILE_BYTES = 25 * 1024 * 1024  # 25 MiB Cloudflare Pages limit
KNOWN_ARCHES = ("arm64-v8a", "armeabi-v7a", "x86_64", "riscv64", "universal")


def detect_arch(filename: str) -> str:
    for arch in KNOWN_ARCHES:
        if arch in filename:
            return arch
    return "other"


def format_size(num_bytes: int) -> str:
    return f"{num_bytes / (1024 * 1024):.2f} MB"


def main() -> None:
    if not PAGES_DIR.exists():
        raise SystemExit(f"Directory not found: {PAGES_DIR}")

    apks = sorted(PAGES_DIR.glob("*.apk"), key=lambda p: p.name)
    if not apks:
        raise SystemExit(f"No .apk files found in {PAGES_DIR}")

    redirects: list[str] = []
    seen_arches: set[str] = set()
    rows: list[str] = []
    skipped: list[str] = []

    for apk in apks:
        size = apk.stat().st_size
        if size > MAX_CF_PAGES_FILE_BYTES:
            print(
                f"::warning::{apk.name} is {format_size(size)}, exceeding Cloudflare Pages' "
                "25 MiB limit; skipping."
            )
            # Remove it from the publish directory so the upload does not fail.
            apk.unlink()
            skipped.append(apk.name)
            continue

        arch = detect_arch(apk.name)
        if arch != "other" and arch not in seen_arches:
            seen_arches.add(arch)
            redirects.append(f"/latest/{arch} /{apk.name} 302")

        safe_name = html.escape(apk.name)
        safe_arch = html.escape(arch)
        rows.append(
            f"""      <a class="card" href="/{safe_name}" download>
        <div class="card-top">
          <span class="badge">{safe_arch}</span>
          <span class="size">{format_size(size)}</span>
        </div>
        <div class="filename">{safe_name}</div>
      </a>"""
        )

    # _redirects: stable /latest/<arch> shortcuts
    (PAGES_DIR / "_redirects").write_text("\n".join(redirects) + "\n", encoding="utf-8")

    # _headers: proper APK MIME type + no-cache for index & redirects
    headers_content = """/
  Cache-Control: no-cache, no-store, must-revalidate
/index.html
  Cache-Control: no-cache, no-store, must-revalidate
/latest/*
  Cache-Control: no-cache, no-store, must-revalidate
/*.apk
  Content-Type: application/vnd.android.package-archive
  Content-Disposition: attachment
"""
    (PAGES_DIR / "_headers").write_text(headers_content, encoding="utf-8")

    short_sha = COMMIT_SHA[:7] if COMMIT_SHA else "unknown"
    commit_url = f"{SERVER_URL}/{REPO}/commit/{COMMIT_SHA}" if COMMIT_SHA else f"{SERVER_URL}/{REPO}"
    run_url = (
        f"{SERVER_URL}/{REPO}/actions/runs/{RUN_ID}"
        if RUN_ID
        else f"{SERVER_URL}/{REPO}/actions"
    )
    built_at = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")

    index_html = f"""<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>{html.escape(REPO)} — Latest Nightly Builds</title>
  <style>
    :root {{ color-scheme: dark light; --bg: #0d1117; --card: #161b22; --border: #30363d; --text: #e6edf3; --muted: #8b949e; --accent: #58a6ff; }}
    @media (prefers-color-scheme: light) {{ :root {{ --bg: #f6f8fa; --card: #ffffff; --border: #d0d7de; --text: #1f2328; --muted: #656d76; --accent: #0969da; }} }}
    body {{ margin: 0; font-family: system-ui, -apple-system, sans-serif; background: var(--bg); color: var(--text); padding: 2rem 1rem; }}
    main {{ max-width: 720px; margin: 0 auto; }}
    h1 {{ font-size: 1.5rem; margin: 0 0 0.5rem; }}
    .meta {{ color: var(--muted); font-size: 0.9rem; margin-bottom: 1.5rem; display: flex; flex-wrap: wrap; gap: 0.75rem; }}
    .meta a {{ color: var(--accent); text-decoration: none; }}
    .grid {{ display: grid; gap: 0.75rem; }}
    .card {{ display: block; background: var(--card); border: 1px solid var(--border); border-radius: 10px; padding: 1rem 1.15rem; text-decoration: none; color: inherit; transition: border-color 0.15s; }}
    .card:hover {{ border-color: var(--accent); }}
    .card-top {{ display: flex; justify-content: space-between; align-items: center; margin-bottom: 0.4rem; }}
    .badge {{ font-size: 0.8rem; font-weight: 600; padding: 0.15rem 0.5rem; border-radius: 999px; background: color-mix(in srgb, var(--accent) 18%, transparent); color: var(--accent); }}
    .size {{ font-size: 0.85rem; color: var(--muted); }}
    .filename {{ font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 0.9rem; word-break: break-all; }}
  </style>
</head>
<body>
  <main>
    <h1>{html.escape(REPO)} — Latest Push</h1>
    <div class="meta">
      <span>Branch: <strong>{html.escape(BRANCH)}</strong></span>
      <span>Commit: <a href="{html.escape(commit_url)}">{html.escape(short_sha)}</a></span>
      <span><a href="{html.escape(run_url)}">Workflow Run</a></span>
      <span>Built: {built_at}</span>
    </div>
    <div class="grid">
{chr(10).join(rows)}
    </div>
  </main>
</body>
</html>
"""
    (PAGES_DIR / "index.html").write_text(index_html, encoding="utf-8")
    print(
        f"Generated {PAGES_DIR} with {len(apks) - len(skipped)} APK(s), "
        f"{len(redirects)} redirect(s), and {len(skipped)} skipped."
    )


if __name__ == "__main__":
    main()
