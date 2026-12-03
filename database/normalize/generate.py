#!/usr/bin/env python3
"""Turn scraped Google Books subjects into V16__normalize_book_taxonomy.sql.

Only books listed in targets.csv whose page produced a subject we understand
get re-categorised. Everything else keeps today's category, so the migration
never degrades data it cannot explain.

    python3 generate.py --dry-run   # review counts, write nothing
    python3 generate.py
"""
import argparse
import csv
import sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
MIGRATION = (HERE.parent.parent / "backend" / "src" / "lms" / "src" / "main"
             / "resources" / "db" / "migration" / "V16__normalize_book_taxonomy.sql")
REVIEW = HERE / "unmapped_subjects.txt"

for _stream in (sys.stdout, sys.stderr):
    _stream.reconfigure(encoding="utf-8", errors="replace")

# The 30 categories that survive (36 minus the 6 junk labels).
CATEGORIES = [
    "Fiction", "Children's Books", "Biography & Memoir", "History", "Literary Studies",
    "Religion & Spirituality", "Lifestyle & Leisure", "Philosophy", "Arts & Entertainment",
    "Comics & Graphic Novels", "Drama", "Social Sciences & Law", "Science & Nature",
    "Education & Reference", "Poetry", "Mystery & Crime", "Business & Economics", "Humor",
    "Health & Medicine", "Fantasy", "Technology & Computing", "Self-Help", "Psychology",
    "Historical Fiction", "Family & Relationships", "Science Fiction", "Horror",
    "Young Adult", "Thriller & Suspense", "Romance",
]
JUNK = ["Amour", "Botanique", "Englisch", "Estados Unidos", "Confianza en sí mismo", "Unclassified"]

# BISAC level 1 -> our category.
L1 = {
    "fiction": "Fiction",
    "juvenile fiction": "Children's Books",
    "juvenile nonfiction": "Children's Books",
    "young adult fiction": "Young Adult",
    "young adult nonfiction": "Young Adult",
    "biography & autobiography": "Biography & Memoir",
    "history": "History",
    "literary criticism": "Literary Studies",
    "literary collections": "Literary Studies",
    "philosophy": "Philosophy",
    "religion": "Religion & Spirituality",
    "bibles": "Religion & Spirituality",
    "body, mind & spirit": "Religion & Spirituality",
    "comics & graphic novels": "Comics & Graphic Novels",
    "drama": "Drama",
    "poetry": "Poetry",
    "business & economics": "Business & Economics",
    "science": "Science & Nature",
    "nature": "Science & Nature",
    "mathematics": "Science & Nature",
    "social science": "Social Sciences & Law",
    "political science": "Social Sciences & Law",
    "law": "Social Sciences & Law",
    "psychology": "Psychology",
    "self-help": "Self-Help",
    "health & fitness": "Health & Medicine",
    "medical": "Health & Medicine",
    "cooking": "Lifestyle & Leisure",
    "travel": "Lifestyle & Leisure",
    "sports & recreation": "Lifestyle & Leisure",
    "crafts & hobbies": "Lifestyle & Leisure",
    "games": "Lifestyle & Leisure",
    "pets": "Lifestyle & Leisure",
    "gardening": "Lifestyle & Leisure",
    "house & home": "Lifestyle & Leisure",
    "transportation": "Lifestyle & Leisure",
    "computers": "Technology & Computing",
    "technology & engineering": "Technology & Computing",
    "education": "Education & Reference",
    "study aids": "Education & Reference",
    "reference": "Education & Reference",
    "language arts & disciplines": "Education & Reference",
    "foreign language study": "Education & Reference",
    "family & relationships": "Family & Relationships",
    "humor": "Humor",
    "music": "Arts & Entertainment",
    "art": "Arts & Entertainment",
    "photography": "Arts & Entertainment",
    "performing arts": "Arts & Entertainment",
    "architecture": "Arts & Entertainment",
    "design": "Arts & Entertainment",
    "antiques & collectibles": "Arts & Entertainment",
    "true crime": "Mystery & Crime",
}

# Fiction level 2 -> genre category; anything missing stays "Fiction".
FICTION_L2 = {
    "mystery & detective": "Mystery & Crime",
    "detective": "Mystery & Crime",
    "crime": "Mystery & Crime",
    "romance": "Romance",
    "fantasy": "Fantasy",
    "science fiction": "Science Fiction",
    "historical": "Historical Fiction",
    "suspense": "Thriller & Suspense",
    "thrillers": "Thriller & Suspense",
    "horror": "Horror",
    "humorous": "Humor",
    "young adult": "Young Adult",
}

# Pages with no Subjects row (localized junk at import time) - decided by hand.
MANUAL = {
    "9780571210916": "Poetry",             # Finders Keepers - English verse/essay collection
    "9781551052700": "Science & Nature",   # Ecuador Nature Guide - Botanique
    "9781852421175": "Social Sciences & Law",  # The Chomsky Reader - US foreign relations
}


def sql_str(value):
    return "'" + str(value).replace("'", "''") + "'"


def categorize(l1, l2, subjects):
    key = (l1 or "").strip().lower()
    if key == "fiction":
        return FICTION_L2.get((l2 or "").strip().lower(), "Fiction")
    if key in L1:
        return L1[key]
    # no level-1 match: a deeper segment sometimes matches (e.g. "Antiques / ...").
    for part in subjects.split("/")[1:]:
        sub = part.strip().lower()
        if sub in L1:
            return L1[sub]
    return None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true")
    args = ap.parse_args()

    with (HERE / "targets.csv").open(newline="", encoding="utf-8") as fh:
        targets = {r["isbn13"]: r for r in csv.DictReader(fh)}
    with (HERE / "subjects.csv").open(newline="", encoding="utf-8") as fh:
        scraped = {r["isbn13"]: r for r in csv.DictReader(fh)}

    mapping, skipped, unmapped = {}, [], Counter()
    for isbn, target in targets.items():
        row = scraped.get(isbn)
        if isbn in MANUAL:
            mapping[isbn] = MANUAL[isbn]
            continue
        if not row or row["status"] != "ok":
            skipped.append((isbn, target["title"], (row or {}).get("status", "missing")))
            continue
        category = categorize(row["subject_l1"], row["subject_l2"], row["subjects"])
        if category is None:
            unmapped[row["subject_l1"]] += 1
            skipped.append((isbn, target["title"], f"unmapped: {row['subjects']}"))
            continue
        mapping[isbn] = category

    moved = Counter(mapping.values())
    before = Counter(t["current_category"] for t in targets.values())
    print(f"targets={len(targets)} mapped={len(mapping)} skipped={len(skipped)}")
    print(f"before: {before.most_common(5)}")
    print(f"after : {moved.most_common(8)}")
    if unmapped:
        print(f"unmapped level-1 values: {unmapped.most_common()}")
        REVIEW.write_text("\n".join(f"{k}\t{v}" for k, v in unmapped.most_common()) + "\n",
                          encoding="utf-8") if not args.dry_run else None
    for row in skipped[:20]:
        print("  skip", row)
    if args.dry_run:
        return 0

    values = ",\n    ".join(f"({sql_str(i)}, {sql_str(c)})" for i, c in sorted(mapping.items()))
    sql = f"""-- Normalize book taxonomy from scraped Google Books subjects.
-- Generated by database/normalize/generate.py - do not edit by hand.
-- Only the {len(mapping)} books listed here are touched; all other books keep
-- their current category.
-- No language update: the 19 books registered outside 978-0/978-1 are English
-- editions from CH/DE/JP/IN/NL publishers, and no book has non-English text,
-- so language stays 'en' for the whole catalog.

CREATE TEMP TABLE _normalized(isbn13 varchar(20) PRIMARY KEY, category varchar(120) NOT NULL);
INSERT INTO _normalized (isbn13, category) VALUES
    {values};

-- Replace every link of the targeted books with the new one. The junk
-- categories must go too, or the DELETE FROM category below hits the FK.
DELETE FROM book_category bc
 USING book b, _normalized n
 WHERE bc.book_id = b.id AND b.isbn13 = n.isbn13;

INSERT INTO book_category (book_id, category_id)
SELECT b.id, c.id
  FROM book b
  JOIN _normalized n ON n.isbn13 = b.isbn13
  JOIN category c ON c.name = n.category
ON CONFLICT DO NOTHING;

-- Drop the 6 junk labels; their books were remapped above.
DELETE FROM category WHERE name IN ({", ".join(sql_str(c) for c in JUNK)});

DROP TABLE _normalized;
"""
    MIGRATION.write_text(sql, encoding="utf-8")
    print(f"wrote {MIGRATION} ({len(sql)} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
