-- Achievements already unlocked: only who, which and when, so each one is announced once and never taken back.
-- seen_at: when the owner saw it in the app (NULL shows the celebration once).
CREATE TABLE user_achievements (
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    code        VARCHAR(40) NOT NULL,
    unlocked_at TIMESTAMPTZ NOT NULL,
    seen_at     TIMESTAMPTZ,
    PRIMARY KEY (user_id, code)
);

-- First time the achievements were worked out for the account: what was earned before that is recorded as already
-- seen, without notifications.
ALTER TABLE users ADD COLUMN achievements_checked_at TIMESTAMPTZ;

-- "Fui por indicação": a place registered near a friend's place that was on the user's "Quero ir".
-- Kept after the friend's place is deleted, so the recognition (and who suggested it) is not lost.
CREATE TABLE place_referrals (
    place_id        UUID        PRIMARY KEY REFERENCES places (id) ON DELETE CASCADE,
    user_id         UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    source_place_id UUID        REFERENCES places (id) ON DELETE SET NULL,
    source_user_id  UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at      TIMESTAMPTZ NOT NULL
);
CREATE INDEX place_referrals_user_idx ON place_referrals (user_id);
CREATE INDEX place_referrals_source_user_idx ON place_referrals (source_user_id);
