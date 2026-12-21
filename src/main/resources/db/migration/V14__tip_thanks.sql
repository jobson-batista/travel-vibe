-- "Valeu a dica": a friend who saved, recommended or went to a place because of someone's tip thanks the owner with
-- one tap. Private: only the owner sees it, and there is no counter anywhere. Once per friend and place.
CREATE TABLE tip_thanks (
    place_id    UUID        NOT NULL REFERENCES places (id) ON DELETE CASCADE,
    giver_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    owner_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    -- What the friend did with the tip: SAVED ("Quero ir"), RECOMMENDED (to someone else), REFERRAL (went there).
    reason      VARCHAR(12) NOT NULL CHECK (reason IN ('SAVED', 'RECOMMENDED', 'REFERRAL')),
    created_at  TIMESTAMPTZ NOT NULL,
    seen_at     TIMESTAMPTZ,
    -- Set by the daily summary: at most one notification a day per owner.
    notified_at TIMESTAMPTZ,
    PRIMARY KEY (place_id, giver_id),
    CHECK (giver_id <> owner_id)
);
CREATE INDEX tip_thanks_owner_idx ON tip_thanks (owner_id, created_at DESC);
CREATE INDEX tip_thanks_unnotified_idx ON tip_thanks (owner_id) WHERE notified_at IS NULL;
