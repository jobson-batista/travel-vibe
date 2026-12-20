-- Username: unique, lowercase, 3-30 characters (letters, digits, dot, underscore; starts with a letter or digit).
-- It never has "@", so login can tell it apart from an email.
ALTER TABLE users ADD COLUMN username VARCHAR(30);

-- Existing accounts get one from the email's local part, with a number when it repeats.
WITH base AS (
    SELECT id, created_at,
           left(regexp_replace(regexp_replace(lower(split_part(email, '@', 1)), '[^a-z0-9._]', '', 'g'), '^[._]+', ''), 24) AS b
    FROM users
), padded AS (
    SELECT id, created_at,
           CASE WHEN b = '' THEN 'user' ELSE b || repeat('0', greatest(0, 3 - length(b))) END AS b
    FROM base
), ranked AS (
    SELECT id, b, row_number() OVER (PARTITION BY b ORDER BY created_at, id) AS n FROM padded
)
UPDATE users u SET username = CASE WHEN r.n = 1 THEN r.b ELSE r.b || r.n END
FROM ranked r WHERE r.id = u.id;

ALTER TABLE users ALTER COLUMN username SET NOT NULL;
ALTER TABLE users ADD CONSTRAINT users_username_uk UNIQUE (username);
ALTER TABLE users ADD CONSTRAINT users_username_check CHECK (username ~ '^[a-z0-9][a-z0-9._]{2,29}$');
