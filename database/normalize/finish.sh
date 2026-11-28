#!/usr/bin/env bash
# Waits for the scraper to finish, then generates + applies + verifies the
# taxonomy migration. Run it in the background; it writes finish.log.
set -euo pipefail
cd "$(dirname "$0")"

while pgrep -f 'python3 -u scrape_subjects.py' >/dev/null; do sleep 30; done

echo "== scrape finished, rows: $(wc -l < subjects.csv)"
grep -c ',blocked,' subjects.csv || true

python3 generate.py

docker exec -i lms-postgres-1 psql -U lms -d lms -X -q -v ON_ERROR_STOP=1 -f - \
  < ../../backend/src/lms/src/main/resources/db/migration/V16__normalize_book_taxonomy.sql
echo "== V10 applied"

docker exec -i lms-postgres-1 psql -U lms -d lms -X -q -v ON_ERROR_STOP=1 -f - < verify.sql
echo "== verify passed"
