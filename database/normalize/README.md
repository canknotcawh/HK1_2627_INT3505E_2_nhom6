# Taxonomy normalization

Re-categorises the books whose stored subject carries no useful genre, using the
`Subjects` row of their Google Books page. Nothing else in the catalog is touched.

## What gets scraped (and what does not)

`targets.sql` selects the only two groups that need a fetch:

| reason | rule | books |
|---|---|---|
| `junk` | category is one of `Amour`, `Botanique`, `Englisch`, `Estados Unidos`, `Confianza en sí mismo`, `Unclassified` | 6 |
| `fiction_bare` | category is `Fiction` **and** the stored subject is literally `Fiction` | 2395 |

Books whose stored subject already names a genre (`Detective and mystery stories`,
`Juvenile Fiction`, `Biography & Autobiography`, …) are **not** fetched — they are
fine where they are. Total: **2401 of 6109** books.

## Pipeline

No WSL needed: the scripts are plain Python 3 (stdlib only). On Windows, `run.ps1`
runs the whole chain — scrape, generate V10, apply, verify:

```powershell
cd database\normalize
powershell -ExecutionPolicy Bypass -File .\run.ps1 -Limit 20       # 20 books first
powershell -ExecutionPolicy Bypass -File .\run.ps1 -Background     # full scrape, detached
powershell -ExecutionPolicy Bypass -File .\run.ps1 -SkipScrape     # generate + apply + verify
```

The same steps by hand (any OS, `python` = `python3` on Linux/macOS):

```bash
# 1. target list (needs lms-postgres-1 running)
docker exec -i lms-postgres-1 psql -U lms -d lms -X -q -v ON_ERROR_STOP=1 -f - \
  < database/normalize/targets.sql > database/normalize/targets.csv

# 2. scrape - serial, 4-6 s per request, resumable, aborts if Google pushes back
python3 database/normalize/scrape_subjects.py [--limit 20]

# 3. generate the migration
python3 database/normalize/generate.py --dry-run   # review counts first
python3 database/normalize/generate.py

# 4. apply + assert
docker exec -i lms-postgres-1 psql -U lms -d lms -v ON_ERROR_STOP=1 -f - \
  < backend/src/lms/src/main/resources/db/migration/V16__normalize_book_taxonomy.sql
docker exec -i lms-postgres-1 psql -U lms -d lms -v ON_ERROR_STOP=1 -f - \
  < database/normalize/verify.sql
```

`scrape_subjects.py` uses only the standard library, keeps `subjects.csv` as a
checkpoint (re-running skips what is done), backs off 60/120/300 s on a non-200 and
stops after 3 bad responses in a row. `status` values:

- `ok` — subject breadcrumbs parsed, book gets re-categorised
- `no_subject` — page has no `Subjects` row (7 books); handled by the `MANUAL` map
  in `generate.py`, everything else keeps its category
- `not_found` / `blocked` — book keeps its category; re-run later

## Mapping

`generate.py` holds the rules:

- BISAC level 1 → one of the 30 existing categories (`Fiction`, `History`, …).
- Inside `Fiction`, level 2 picks the genre (`Mystery & Detective` → `Mystery & Crime`,
  `Romance` → `Romance`, `Historical` → `Historical Fiction`, …); anything else
  (`Literary`, `General`, `Short Stories`, `Women`) stays `Fiction`.
- No rule hit → the book keeps its current category and is listed as skipped, so the
  migration never guesses.

The 6 junk categories are deleted at the end of the migration, after their books
have been remapped.

## Language: no change needed

The Google Books page has no `Language` field, and the ISBN registration group is
**not** the text language: the 19 books outside `978-0`/`978-1` are English editions
published in CH/DE/JP/IN/NL (Konemann's *War and Peace*, Kodansha's *Coin Locker
Babies*, …). Checking every title and description finds only English text (the 449
non-ASCII rows are curly quotes and dashes). So `language` stays `en` for all 6109
books and `verify.sql` asserts it.
