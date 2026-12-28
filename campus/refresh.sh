#!/bin/sh
# Run as the same unprivileged user as the campus server.
set -eu
cd "$(dirname "$0")"
app=$(pwd)
db=${CLAM_DB:-/var/lib/clamav}
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
cd "$tmp"
for name in main daily; do
  file="$db/$name.cld"
  if [ ! -s "$file" ]; then file="$db/$name.cvd"; fi
  test -s "$file"
  if [ "$name" = daily ] && [ -n "$(find "$file" -mmin +4320 -print)" ]; then
    echo 'ClamAV daily database stale' >&2; exit 1
  fi
  sigtool --unpack="$file"
done
node "$app/signatures.mjs" "$tmp" "$app/signatures.bin"
