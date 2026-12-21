-- Group challenges: a shared goal ("the group registers 20 places in January"). Cooperative: one progress bar for
-- the group, no per-person count is stored or shown.
CREATE TABLE challenges (
    id           UUID PRIMARY KEY,
    creator_id   UUID        REFERENCES users (id) ON DELETE SET NULL,
    title        VARCHAR(80) NOT NULL,
    target       INTEGER     NOT NULL CHECK (target BETWEEN 1 AND 500),
    starts_on    DATE        NOT NULL,
    ends_on      DATE        NOT NULL,
    -- Set once, when the goal is reached: the "goal reached" notice is sent only then.
    completed_at TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL,
    CHECK (ends_on >= starts_on)
);

-- INVITED: has not answered; JOINED: takes part; LEFT: left, and what they registered before leaving still counts.
CREATE TABLE challenge_members (
    challenge_id UUID        NOT NULL REFERENCES challenges (id) ON DELETE CASCADE,
    user_id      UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    status       VARCHAR(10) NOT NULL CHECK (status IN ('INVITED', 'JOINED', 'LEFT')),
    invited_at   TIMESTAMPTZ NOT NULL,
    left_at      TIMESTAMPTZ,
    PRIMARY KEY (challenge_id, user_id)
);
CREATE INDEX challenge_members_user_idx ON challenge_members (user_id);
