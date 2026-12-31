#!/bin/sh
# design/, backup/ and updater/ are copies from LazyDroidSMS. This compares them with the commit there that is noted in
# shared-commit.txt. With --merged, which releases use, the commit also has to be in its main branch.
set -eu
cd "$(dirname "$0")/.."
here=$PWD
commit=$(cat shared-commit.txt)
# Anything else, such as a branch name or an option, would make git fetch something other than one fixed commit.
case "$commit" in
  *[!0123456789abcdef]*) valid= ;;
  *) valid=yes ;;
esac
if [ -z "$valid" ] || [ "${#commit}" -ne 40 ]; then
  echo "::error::shared-commit.txt must contain a 40-character hex commit SHA."; exit 1
fi
home=$(mktemp -d)
trap 'rm -rf "$home"' EXIT
git init -q "$home"
cd "$home"
url=https://github.com/LazyDroidSMS/lazy-droid-sms
if [ "${1:-}" = --merged ]; then
  git fetch -q --filter=blob:none "$url" main
  git merge-base --is-ancestor "$commit" FETCH_HEAD || { echo "::error::$commit isn't in the main branch of LazyDroidSMS."; exit 1; }
fi
git fetch -q --depth 1 "$url" "$commit"
mkdir copy
git archive FETCH_HEAD design backup updater | tar -x -C copy
for folder in design backup updater; do
  if [ -n "$(cd "$here" && git ls-files --others --exclude-standard "$folder")" ]; then
    echo "::error::$folder/ has files that aren't committed."; exit 1
  fi
  mkdir -p now
  (cd "$here" && git archive HEAD "$folder") | tar -x -C now
  diff -r "copy/$folder" "now/$folder" || { echo "::error::$folder/ differs from LazyDroidSMS. Change it there, then run its scripts/copy-shared.sh."; exit 1; }
done
echo "The shared folders are the same as in LazyDroidSMS at $commit."
