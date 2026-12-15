#!/usr/bin/env bash
set -euo pipefail

app=$1
case "$app" in
  main-web) project=prj_aptXPAmBv35H6P4EF6qClNqQzYAj; route=login ;;
  admin-web) project=prj_v20ojrec7rv53Uu1eFJ3lU6KOYgC; route=admin/logs ;;
  *) exit 2 ;;
esac
: "${VERCEL_TOKEN:?Missing project token for $app}"
export VERCEL_PROJECT_ID="$project" VERCEL_ORG_ID=team_09VHOsGSgbuU1qzLQLCcTCEZ
work=$(mktemp -d)
git archive "$GITHUB_SHA:frontend/$app" | tar -x -C "$work"
cd "$work"
test -s package.json && test -s src/main.tsx && test -s vercel.json || exit 1
base="https://lms-staging-$app.vercel.app"
api() {
  curl -fsS --max-time 30 -X "$1" -H "Authorization: Bearer $VERCEL_TOKEN" "${@:3}" \
    "https://api.vercel.com/$2?teamId=$VERCEL_ORG_ID"
}
python3 "$GITHUB_WORKSPACE/.github/scripts/vercel_payload.py" "$app" > "$RUNNER_TEMP/$app.json"
id=$(api POST v13/deployments --json "@$RUNNER_TEMP/$app.json" | jq -er '.id')
echo "Waiting for $app deployment $id"
for attempt in {1..90}; do
  state=$(api GET "v13/deployments/$id" |
    jq -er --arg project "$project" --arg sha "$GITHUB_SHA" '
      select(.projectId == $project and .meta.revision == $sha and .target == "production") | .readyState')
  case $state in
    READY) break ;;
    ERROR|CANCELED) echo "::error::$app deployment $state"; exit 1 ;;
  esac
  if [[ $attempt == 90 ]]; then echo "::error::$app build timed out"; exit 1; fi
  sleep 5
done
for attempt in {1..30}; do
  current=$(api GET "v13/deployments/lms-staging-$app.vercel.app" | jq -r '.id')
  if [[ $current == "$id" ]]; then break; fi
  if [[ $attempt == 30 ]]; then echo "::error::Promotion timed out for $app"; exit 1; fi
  sleep 4
done
curl -fsS --retry 4 --max-time 20 "$base/$route" -o index-check.html
asset=$(grep -oE '/assets/index-[a-zA-Z0-9_-]+\.js' index-check.html | head -1)
curl -fsS --retry 4 --max-time 20 "$base$asset" -o bundle-check.js
grep -Fq 'api.lms-staging.workers.dev' bundle-check.js
if [[ $app == admin-web ]] && grep -Fq 'watermark-heading' bundle-check.js; then
  echo "::error::Unexpected watermark reader on staging"
  exit 1
fi
echo "$app deployed: $id ($GITHUB_SHA)" >> "$GITHUB_STEP_SUMMARY"
