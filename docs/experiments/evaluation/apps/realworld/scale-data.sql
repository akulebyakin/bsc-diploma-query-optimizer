-- Seeded synthetic data for RealWorld (raeperd/realworld-springboot-java) on PostgreSQL, docs/experiments/evaluation.
-- Sizes: 20,000 users, 100,000 articles (5 per user), 200 tags, 1-4 tags per article, 0-6 favorites per article,
-- 0-6 comments per article, 50,000 followings. Passwords are a fixed bcrypt hash of a random string: nobody can sign in
-- as a generated user. The load script registers its own user through the API.
SELECT setseed(0.42);

INSERT INTO users (name, bio, image, email, password)
SELECT 'user' || g, 'bio ' || g, null, 'user' || g || '@example.org',
       '$2a$10$7EqJtq98hPqEX7fNZaFWoOhi5BW8nBHhDpqXK1zJbyAK1jR9F1A4K'
FROM generate_series(1, 20000) g;

INSERT INTO articles (author_id, title, slug, description, body, created_at, updated_at)
SELECT u.id, 'Article ' || u.id || ' ' || k || ' ' || md5((u.id * 10 + k)::text),
       'article-' || u.id || '-' || k || '-' || left(md5((u.id * 10 + k)::text), 8),
       'description ' || k, 'body of article ' || u.id || ' ' || k,
       timestamp '2020-01-01' + (floor(random() * 2000 + 0 * u.id) || ' days')::interval
                              + (floor(random() * 86400 + 0 * u.id) || ' seconds')::interval,
       timestamp '2025-06-01'
FROM users u CROSS JOIN generate_series(1, 5) k
ORDER BY u.id, k;

INSERT INTO tags (tag_value) SELECT 'tag' || g FROM generate_series(1, 200) g;

INSERT INTO articles_tags (article_id, tag_id)
SELECT DISTINCT a.id, t.id FROM articles a
CROSS JOIN LATERAL (SELECT (SELECT min(id) FROM tags) + floor(random() * 200 + 0 * a.id)::int AS id
                    FROM generate_series(1, 1 + floor(random() * 4 + 0 * a.id)::int)) t;

INSERT INTO article_favorites (article_id, user_id)
SELECT DISTINCT a.id, u.id FROM articles a
CROSS JOIN LATERAL (SELECT (SELECT min(id) FROM users) + floor(random() * 20000 + 0 * a.id)::int AS id
                    FROM generate_series(1, floor(random() * 7 + 0 * a.id)::int)) u;

INSERT INTO comments (author_id, article_id, body, created_at, updated_at)
SELECT (SELECT min(id) FROM users) + floor(random() * 20000 + 0 * a.id)::int, a.id, 'comment ' || c,
       a.created_at + (floor(random() * 30 + 0 * a.id) || ' days')::interval, a.created_at
FROM articles a CROSS JOIN LATERAL generate_series(1, floor(random() * 7 + 0 * a.id)::int) c
ORDER BY a.id, c;

INSERT INTO user_followings (follower_id, followee_id)
SELECT DISTINCT f, e FROM (
  SELECT (SELECT min(id) FROM users) + floor(random() * 20000 + 0 * g)::int AS f,
         (SELECT min(id) FROM users) + floor(random() * 20000 + 0 * g)::int AS e
  FROM generate_series(1, 50000) g) x WHERE f <> e;

ANALYZE;
