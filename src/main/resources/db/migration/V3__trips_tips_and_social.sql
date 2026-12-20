-- Trips: a group of places (e.g. a road trip). Owned by one user; their accepted friends can see it.
CREATE TABLE trips (
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name       VARCHAR(80) NOT NULL,
    started_on DATE        NOT NULL,
    ended_on   DATE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (ended_on IS NULL OR ended_on >= started_on)
);
CREATE INDEX trips_user_idx ON trips (user_id, started_on DESC);

-- Short tips on a place, and the trip it belongs to.
ALTER TABLE places
    ADD COLUMN tip_order   VARCHAR(200),
    ADD COLUMN tip_avoid   VARCHAR(200),
    ADD COLUMN price_level SMALLINT CHECK (price_level BETWEEN 1 AND 4),
    ADD COLUMN best_time   VARCHAR(100),
    ADD COLUMN trip_id     UUID REFERENCES trips (id) ON DELETE SET NULL;
CREATE INDEX places_trip_idx ON places (trip_id) WHERE trip_id IS NOT NULL;

-- "Quero ir": places a user wants to visit.
CREATE TABLE saved_places (
    user_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    place_id   UUID        NOT NULL REFERENCES places (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, place_id)
);

-- Comments by the owner's accepted friends (and the owner) on a place.
CREATE TABLE place_comments (
    id         UUID PRIMARY KEY,
    place_id   UUID         NOT NULL REFERENCES places (id) ON DELETE CASCADE,
    author_id  UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    text       VARCHAR(500) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX place_comments_place_idx ON place_comments (place_id, created_at);

-- A place sent by one friend to another ("quando passar em X, vai aqui").
CREATE TABLE recommendations (
    id           UUID PRIMARY KEY,
    place_id     UUID        NOT NULL REFERENCES places (id) ON DELETE CASCADE,
    sender_id    UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    recipient_id UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    message      VARCHAR(300),
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (sender_id <> recipient_id)
);
CREATE UNIQUE INDEX recommendations_once_uk ON recommendations (place_id, sender_id, recipient_id);
CREATE INDEX recommendations_recipient_idx ON recommendations (recipient_id, created_at DESC);
