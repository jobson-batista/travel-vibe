-- Friends the trip owner added: they can put their own places in the trip.
CREATE TABLE trip_members (
    trip_id  UUID        NOT NULL REFERENCES trips (id) ON DELETE CASCADE,
    user_id  UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    added_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (trip_id, user_id)
);
CREATE INDEX trip_members_user_idx ON trip_members (user_id);
