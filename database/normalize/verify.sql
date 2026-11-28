-- Post-migration assertions for V16__normalize_book_taxonomy.sql.
-- Any failure raises and aborts; run it after the migration.
--
--   docker exec -i lms-postgres-1 psql -U lms -d lms -v ON_ERROR_STOP=1 -f - \
--     < database/normalize/verify.sql

DO $$
DECLARE
    n integer;
    total_links integer;
    top_name text;
    top_links integer;
BEGIN
    SELECT count(*) INTO n FROM book;
    IF n <> 6109 THEN
        RAISE EXCEPTION 'expected 6109 books, found %', n;
    END IF;

    SELECT count(*) INTO n FROM book b
     WHERE NOT EXISTS (SELECT 1 FROM book_category bc WHERE bc.book_id = b.id);
    IF n > 0 THEN
        RAISE EXCEPTION '% books without a category', n;
    END IF;

    SELECT count(*) INTO n FROM book b
     WHERE NOT EXISTS (SELECT 1 FROM book_author ba WHERE ba.book_id = b.id);
    IF n > 0 THEN
        RAISE EXCEPTION '% books without an author', n;
    END IF;

    SELECT count(*) INTO n FROM category
     WHERE name IN ('Amour', 'Botanique', 'Englisch', 'Estados Unidos',
                    'Confianza en sí mismo', 'Unclassified');
    IF n > 0 THEN
        RAISE EXCEPTION '% junk categories still present', n;
    END IF;

    SELECT count(*) INTO n FROM category c
     WHERE NOT EXISTS (SELECT 1 FROM book_category bc WHERE bc.category_id = c.id);
    IF n > 0 THEN
        RAISE EXCEPTION '% categories with no books', n;
    END IF;

    SELECT count(*) INTO total_links FROM book_category;
    SELECT c.name, count(*) INTO top_name, top_links
      FROM book_category bc JOIN category c ON c.id = bc.category_id
     GROUP BY c.name ORDER BY 2 DESC LIMIT 1;
    IF top_links::numeric / total_links >= 0.30 THEN
        RAISE EXCEPTION 'largest category % holds % of % links (%)',
            top_name, top_links, total_links, round(100.0 * top_links / total_links, 1);
    END IF;

    SELECT count(*) INTO n FROM book WHERE language IS DISTINCT FROM 'en';
    IF n > 0 THEN
        RAISE EXCEPTION '% books are no longer language=en', n;
    END IF;
END $$;

SELECT c.name AS category, count(*) AS books,
       round(100.0 * count(*) / sum(count(*)) OVER (), 1) AS pct
  FROM book_category bc JOIN category c ON c.id = bc.category_id
 GROUP BY c.name ORDER BY books DESC;
