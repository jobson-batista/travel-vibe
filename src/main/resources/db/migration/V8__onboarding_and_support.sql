-- When the user finished or skipped the welcome screens. NULL means the app shows them.
ALTER TABLE users ADD COLUMN onboarded_at TIMESTAMPTZ;
-- Accounts that already exist used the app before the welcome screens: they are not shown again on their own.
UPDATE users SET onboarded_at = now();

-- Messages sent from the Help screen. Read straight from the database for now.
CREATE TABLE support_messages (
    id          UUID          PRIMARY KEY,
    user_id     UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    category    VARCHAR(20)   NOT NULL CHECK (category IN ('QUESTION', 'PROBLEM', 'SUGGESTION')),
    message     VARCHAR(2000) NOT NULL,
    app_version VARCHAR(40),
    created_at  TIMESTAMPTZ   NOT NULL
);
CREATE INDEX support_messages_user_idx ON support_messages (user_id);
CREATE INDEX support_messages_created_idx ON support_messages (created_at DESC);
