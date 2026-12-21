-- Web Push subscriptions: one row per browser or installed app that allowed notifications.
-- The endpoint is a secret URL given by the push service (Apple, Google, Mozilla, Microsoft); only the server sends to it.
CREATE TABLE push_subscriptions (
    id         UUID          PRIMARY KEY,
    user_id    UUID          NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    endpoint   VARCHAR(1000) NOT NULL UNIQUE,
    p256dh     VARCHAR(100)  NOT NULL,
    auth       VARCHAR(40)   NOT NULL,
    created_at TIMESTAMPTZ   NOT NULL,
    updated_at TIMESTAMPTZ   NOT NULL
);
CREATE INDEX push_subscriptions_user_idx ON push_subscriptions (user_id);
