#!/bin/bash
set -euo pipefail
umask 077
root=/var/lib/lms-staging-deploy
exec 8>"$root/request.lock"
flock -n 8
IFS=' ' read -r -t 10 -n 106 sha nonce
[[ $sha =~ ^[a-f0-9]{40}$ && $nonce =~ ^[a-f0-9]{64}$ ]]
mkdir "$root/used/$nonce"
upload="$root/incoming/$sha.tar.gz"
trap 'rm -f -- "$upload"' EXIT
timeout 60 head -c 33554433 > "$upload"
[[ $(stat -c %s "$upload") -le 33554432 ]]
/usr/local/lib/lms-staging-deploy/deploy-staging.sh "$sha" </dev/null >&2
echo OK
