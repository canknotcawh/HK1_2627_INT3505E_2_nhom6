#!/usr/bin/env bash
# Internal systemd worker. SSH users cannot execute this as root.
set -Eeuo pipefail
umask 022
[[ $EUID == 0 ]] || exit 1
[[ $# == 1 && $1 =~ ^[0-9a-f]{40}$ ]] || { echo 'Expected one full commit SHA.' >&2; exit 2; }
sha=$1
root=/var/lib/lms-staging-deploy
app=/srv/lms/deployment
services=(lms-api ai-leak page-matching)
mkdir -p "$root/releases"
exec 9>"$root/deploy.lock"
flock -w 30 9
release=$(mktemp -d "$root/releases/$sha.XXXXXX")
(
  cd "$release"
  mkdir source
  chown lms-unpack source
  cd source
  timeout 90 setpriv --reuid=lms-unpack --regid=lms-unpack --clear-groups --no-new-privs \
    python3 -I /usr/local/lib/lms-staging-deploy/validate-release.py - < "$root/incoming/$sha.tar.gz"
)
rm -f -- "$root/incoming/$sha.tar.gz"
cd "$app"
base=(docker compose --project-name lms-oracle --project-directory "$app" -f "$app/compose.yaml")
override="$root/current.yaml"
previous="$release/previous.yaml"
printf 'services:\n' > "$previous"
for service in "${services[@]}"; do
  container=$("${base[@]}" ps -q "$service")
  [[ -n $container ]] || { echo "Missing existing service: $service" >&2; exit 1; }
  image=$(docker inspect --format '{{.Image}}' "$container")
  printf '  %s:\n    image: "%s"\n' "$service" "$image" >> "$previous"
done
cat > "$release/compose.yaml" <<EOF
services:
  lms-api:
    image: lms-staging/lms-api:$sha
  ai-leak:
    image: lms-staging/ai-leak:$sha
  page-matching:
    image: lms-staging/page-matching:$sha
EOF
# Build does not change running containers. Bound total time independently of SSH.
contexts=(lms ai-leak-predictor lms/page-matching)
for i in "${!services[@]}"; do
  service=${services[i]}
  context="$release/source/backend/src/${contexts[i]}"
  cmp "$app/$service.Dockerfile" "$context/Dockerfile" || { echo "Review Dockerfile changes on Oracle before deploying" >&2; exit 1; }
  timeout 35m docker build -t "lms-staging/$service:$sha" "$context"
done
rollback() {
  code=$?
  trap - ERR HUP INT TERM
  echo 'Deployment failed; restoring previous images.' >&2
  cp "$previous" "$override"
  if ! timeout 180 "${base[@]}" -f "$override" up -d --wait --wait-timeout 165 --no-build --pull never "${services[@]}"; then
    echo 'ROLLBACK FAILED: operator intervention required.' >&2
  fi
  exit "$code"
}
trap rollback ERR
trap 'false' HUP INT TERM
cp "$release/compose.yaml" "$override"
timeout 180 "${base[@]}" -f "$override" up -d --wait --wait-timeout 165 --no-build --pull never "${services[@]}"
healthy=false
deadline=$((SECONDS + 180))
for ((attempt=0; attempt<45 && SECONDS<deadline; attempt++)); do
  if curl -fsS --max-time 5 http://127.0.0.1:18080/api/v1/public/books >/dev/null \
    && timeout --foreground 10 "${base[@]}" exec -T ai-leak python -c \
      "from urllib.request import urlopen; urlopen('http://127.0.0.1:6767/health', timeout=3).close()" \
    && timeout --foreground 10 "${base[@]}" exec -T page-matching python -c \
      'import http.client, os; c=http.client.HTTPConnection("127.0.0.1",8092,timeout=3); c.request("GET","/",headers={"X-Page-Matching-Token":os.environ["PAGE_MATCHING_TOKEN"]}); assert c.getresponse().status == 404'; then
    healthy=true
    break
  fi
  sleep 3
done
[[ $healthy == true ]]
printf '%s\n' "$sha" > "$root/revision"
trap - ERR HUP INT TERM
echo "Healthy staging revision: $sha"
