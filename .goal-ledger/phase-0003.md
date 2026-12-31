# phase-0003 — Companion CI & supply-chain hardening (C-08)

- Status: done
- Owner: executor
- Depends on: none
- Goal: Pin all GitHub Actions in `lds-companion` to exact commit SHAs, scope `contents: write` on `release.yml` to tag publish, and validate `shared-commit.txt` as a 40-hex SHA in `scripts/check-shared.sh` (C-08).
- Done when: Every `uses:` in `.github/workflows/*.yml` uses a 40-char commit SHA, `release.yml` keeps workflow-level `permissions: contents: read` (granting `contents: write` only on the tag publish job or via a split publish job), `scripts/check-shared.sh` rejects non-40-hex `shared-commit.txt`, and `./scripts/check-shared.sh --merged` passes.
- Pattern to follow: `.github/workflows/ci.yml`, `.github/workflows/release.yml`, `.github/workflows/dependency-submission.yml`, `scripts/check-shared.sh`

## Context
- Exact verified commit SHAs (resolved 2026-12-31 from GitHub):
  - `actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7`
  - `actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6`
  - `gradle/actions/setup-gradle@e8fca55a592a1b6a1217db26eec54c8faaf5aceb # v6`
  - `gradle/actions/dependency-submission@e8fca55a592a1b6a1217db26eec54c8faaf5aceb # v6`
  - `actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9 # v7`
  - `actions/download-artifact@37930b1c2abaa49bbe596cd826c3c89aef350131 # v7`
- To scope `contents: write` to tag publish only in `release.yml`: set workflow-level `permissions:\n  contents: read`, keep the `build` job with `contents: read` (building, signing, checking signature, writing `SHA256SUMS.txt`, and uploading `dist/*` via `actions/upload-artifact` when `github.ref_type == 'tag'`), and add a `publish` job (`needs: build`, `if: github.ref_type == 'tag'`, `permissions:\n  contents: write`) that downloads `dist/` via `actions/download-artifact` and runs `gh release create "$GITHUB_REF_NAME" dist/* "${flags[@]}"`!
- In `scripts/check-shared.sh`: immediately after `commit=$(cat shared-commit.txt)`, validate `case "$commit" in [0-9a-f][0-9a-f]...)` or `printf '%s\n' "$commit" | grep -Eq '^[0-9a-f]{40}$'` and exit 1 with `::error::shared-commit.txt must contain a 40-character hex commit SHA.` if invalid.

## Scope
- In: `.github/workflows/ci.yml`, `.github/workflows/release.yml`, `.github/workflows/dependency-submission.yml`, `scripts/check-shared.sh`
- Out: `app/`, `backup/`, `updater/`, `design/`, `shared-commit.txt`

## Sub-tasks
1. [done] Validate `shared-commit.txt` as an exact 40-char lowercase hex SHA in `scripts/check-shared.sh` — done when: `sh -n scripts/check-shared.sh` and `./scripts/check-shared.sh --merged` both pass.
2. [done] Pin all `uses:` Actions in `.github/workflows/ci.yml`, `.github/workflows/release.yml`, and `.github/workflows/dependency-submission.yml` to their exact 40-char commit SHAs, and scope `contents: write` in `release.yml` to tag publishing only (not `workflow_dispatch`) — done when: zero unpinned `uses:` tags remain across `.github/workflows/*.yml`.

## Verify
```sh
sh -n scripts/check-shared.sh && ./scripts/check-shared.sh --merged && python3 -c "import glob, re, sys; files = sorted(glob.glob('.github/workflows/*.yml')); bad = [(f, l.strip()) for f in files for l in open(f) if 'uses:' in l and not re.search(r'@[0-9a-f]{40}\b', l)]; print('checked', len(files), 'workflows'); sys.exit('\n'.join(map(str, bad)) if bad else 0)"
```

## Escalate when
- Splitting `release.yml` needs a GitHub Action SHA not listed in `## Context` → stop, set `Status: needs-human — reason: need commit SHA for <action>`

## Log
- (append-only, one line per event)
- sub-task 1: `scripts/check-shared.sh` exits 1 unless `shared-commit.txt` is exactly 40 lowercase hex characters (a `case` on the whole value, so a second line is rejected too)
- sub-task 2: pinned all 12 `uses:` to the SHAs in Context; split `release.yml` into `build` (contents: read) and tag-only `publish` (contents: write); set `GH_REPO` in `publish` because it has no checkout

## Evidence
- (append-only: command → observed result)
- `sh -n scripts/check-shared.sh` → rc=0; `./scripts/check-shared.sh --merged` → "The shared folders are the same as in LazyDroidSMS at d41d1781a775e930c2e60ad204bb71fe3b61b25b.", rc=0
- scratch copies of the script with shared-commit.txt = empty, `main`, 39 chars, 41 chars, uppercase, non-hex, two SHAs, `--upload-pack=x` → all 8 print the `::error::` line, rc=1
- `git ls-remote` for the v6/v7 tags of the five action repositories → every pinned SHA matches (gradle/actions: the peeled commit of its annotated tag)
- phase `## Verify` → shared folders the same, "checked 3 workflows", rc=0
- Ruby YAML parse of the 3 workflows and `bash -n` of every `run:` → no errors; release.yml: top contents=read, `publish` needs=build, if=`github.ref_type == 'tag'`, contents=write
- not run: the workflows themselves on GitHub (nothing was pushed or tagged); actionlint isn't installed
