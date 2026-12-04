-- Books that need a Google Books page fetch.
-- Only books whose stored subject is junk, or whose subject is the bare word
-- "Fiction" (no sub-genre to split on). Everything else keeps its current
-- category and is never fetched.
--
-- Run: docker exec -i lms-postgres-1 psql -U lms -d lms -X -v ON_ERROR_STOP=1 -f - \
--        < database/normalize/targets.sql > database/normalize/targets.csv
COPY (
    SELECT b.gg_id,
           b.isbn13,
           b.title,
           c.name AS current_category,
           btrim(s.categories) AS raw_subject,
           CASE WHEN c.name = 'Fiction' THEN 'fiction_bare' ELSE 'junk' END AS reason
    FROM book b
    JOIN book_source s ON s.book_id = b.id
    JOIN book_category bc ON bc.book_id = b.id
    JOIN category c ON c.id = bc.category_id
    WHERE c.name IN ('Amour', 'Botanique', 'Englisch', 'Estados Unidos',
                     'Confianza en sí mismo', 'Unclassified')
       OR (c.name = 'Fiction' AND btrim(s.categories) = 'Fiction')
    ORDER BY 6 DESC, b.isbn13
) TO STDOUT WITH (FORMAT csv, HEADER true);
