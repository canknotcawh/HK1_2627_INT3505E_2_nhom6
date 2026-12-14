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
args=(--prod --skip-domain --yes --non-interactive --json --meta "revision=$GITHUB_SHA")
if [[ $app == admin-web ]]; then
  args+=(--build-env VITE_SHOW_WATERMARK_READER=false)
fi
result=$("$cli" deploy "${args[@]}" --token "$VERCEL_TOKEN")
id=$(jq -er '
  .deployment | select(.readyState == "READY" and .target == "production") | .id
' <<<"$result")
"$cli" inspect "$id" --json --token "$VERCEL_TOKEN" |
  jq -e --arg name "lms-staging-$app" '.name == $name' >/dev/null
"$cli" promote "$id" --yes --non-interactive --token "$VERCEL_TOKEN"
curl -fsS --retry 4 --max-time 20 "$base/$route" -o index-check.html
asset=$(grep -oE '/assets/index-[a-zA-Z0-9_-]+\.js' index-check.html | head -1)
curl -fsS --retry 4 --max-time 20 "$base$asset" -o bundle-check.js
grep -Fq 'api.lms-staging.workers.dev' bundle-check.js
if [[ $app == admin-web ]] && grep -Fq 'watermark-heading' bundle-check.js; then
  echo "::error::Unexpected watermark reader on staging"
  exit 1
fi
echo "$app deployed: $id ($GITHUB_SHA)" >> "$GITHUB_STEP_SUMMARY"
