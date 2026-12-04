-- Language audit. The Google Books page has no Language field and the ISBN
-- registration group only tells you where the publisher is, so look at the
-- text we actually store.
--
--   docker exec -i lms-postgres-1 psql -U lms -d lms -X -f - < database/normalize/check_language.sql

\echo '== 1. books whose title/description is not plain ASCII =='
SELECT count(*) AS books,
       count(*) FILTER (WHERE title ~ '[^\x20-\x7E]')       AS title_non_ascii,
       count(*) FILTER (WHERE description ~ '[^\x20-\x7E]') AS description_non_ascii
  FROM book;

\echo '== 2. non-Latin scripts (a hit here is a genuinely foreign book) =='
SELECT 'cyrillic' AS script, count(*) AS books FROM book
 WHERE title ~ '[А-Яа-яЁё]' OR description ~ '[А-Яа-яЁё]'
UNION ALL SELECT 'chinese', count(*) FROM book
 WHERE title ~ '[一-鿿]' OR description ~ '[一-鿿]'
UNION ALL SELECT 'japanese', count(*) FROM book
 WHERE title ~ '[ぁ-んァ-ヶ]' OR description ~ '[ぁ-んァ-ヶ]'
UNION ALL SELECT 'korean', count(*) FROM book
 WHERE title ~ '[가-힣]' OR description ~ '[가-힣]'
UNION ALL SELECT 'arabic', count(*) FROM book
 WHERE title ~ '[ا-ي]' OR description ~ '[ا-ي]'
UNION ALL SELECT 'greek', count(*) FROM book
 WHERE title ~ '[α-ωΑ-Ω]' OR description ~ '[α-ωΑ-Ω]'
UNION ALL SELECT 'hebrew', count(*) FROM book
 WHERE title ~ '[א-ת]' OR description ~ '[א-ת]'
UNION ALL SELECT 'devanagari', count(*) FROM book
 WHERE title ~ '[अ-ह]' OR description ~ '[अ-ह]'
UNION ALL SELECT 'thai', count(*) FROM book
 WHERE title ~ '[ก-ฮ]' OR description ~ '[ก-ฮ]';

\echo '== 3. the 19 books registered outside 978-0 / 978-1 =='
SELECT left(isbn13, 4) AS isbn_group, isbn13, title, language,
       left(coalesce(description, ''), 60) AS description_head
  FROM book
 WHERE left(isbn13, 4) NOT IN ('9780', '9781')
 ORDER BY 1, 2;

\echo '== 4. titles with accented Latin (check by hand, usually English typography) =='
SELECT isbn13, title FROM book
 WHERE title ~ '[^\x20-\x7E]'
 ORDER BY title;
