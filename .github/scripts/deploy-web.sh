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
cli="$RUNNER_TEMP/vercel/node_modules/.bin/vercel"
work=$(mktemp -d)
git archive "$GITHUB_SHA:frontend/$app" | tar -x -C "$work"
cd "$work"
test -s package.json && test -s src/main.tsx && test -s vercel.json || exit 1
base="https://lms-staging-$app.vercel.app"
args=(--prod --skip-domain --yes --non-interactive --json --scope "$VERCEL_ORG_ID" --meta "revision=$GITHUB_SHA")
if [[ $app == admin-web ]]; then
  args+=(--build-env VITE_SHOW_WATERMARK_READER=false)
fi
result=$("$cli" deploy "${args[@]}" --token "$VERCEL_TOKEN")
id=$(jq -er '
  .deployment | select(.readyState == "READY" and .target == "production") | .id
' <<<"$result")
# Team tokens can read the deployment directly without a CLI user lookup.
api() {
  curl -fsS --max-time 30 -X "$1" -H "Authorization: Bearer $VERCEL_TOKEN" "${@:3}" \
    "https://api.vercel.com/$2?teamId=$VERCEL_ORG_ID"
}
echo "Checking $app deployment $id before promotion"
api GET "v13/deployments/$id" |
  jq -e --arg project "$project" --arg sha "$GITHUB_SHA" '
    .projectId == $project and .meta.revision == $sha and
    .readyState == "READY" and .target == "production"
  ' >/dev/null
api POST "v10/projects/$project/promote/$id" --json '{}' >/dev/null
for attempt in {1..30}; do
  current=$(api GET "v9/projects/$project" | jq -r '.targets.production.id')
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
