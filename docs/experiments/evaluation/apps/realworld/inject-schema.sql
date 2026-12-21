-- Schema part of the injected defects of RealWorld (docs/experiments/evaluation). Run after schema.sql and scale-data.sql.
-- R-I4: table of the ArticleView entity and its sequence with increment 1
CREATE SEQUENCE IF NOT EXISTS article_view_seq INCREMENT BY 1;
CREATE TABLE IF NOT EXISTS article_views (
  id         BIGINT PRIMARY KEY,
  article_id BIGINT,
  source     VARCHAR(50)
);
-- R-I7: two identical indexes on articles (updated_at)
CREATE INDEX IF NOT EXISTS articles_updated_at_idx ON articles (updated_at);
CREATE INDEX IF NOT EXISTS articles_updated_idx ON articles (updated_at);
ANALYZE;
