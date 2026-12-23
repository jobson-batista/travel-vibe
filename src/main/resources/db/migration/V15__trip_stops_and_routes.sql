-- Trip planner: the stops of a trip, in order, optionally by day. Name and position are copied when the stop is
-- added, so a stop survives even if the place it came from is deleted or the friendship ends.
CREATE TABLE trip_stops (
    id               UUID PRIMARY KEY,
    trip_id          UUID             NOT NULL REFERENCES trips (id) ON DELETE CASCADE,
    position         INTEGER          NOT NULL,
    day              DATE,
    name             VARCHAR(120)     NOT NULL,
    latitude         DOUBLE PRECISION NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude        DOUBLE PRECISION NOT NULL CHECK (longitude BETWEEN -180 AND 180),
    note             VARCHAR(200),
    -- The place it came from ("Quero ir", a friend's place, one of mine).
    source_place_id  UUID REFERENCES places (id) ON DELETE SET NULL,
    -- The place registered when someone got there.
    visited_place_id UUID REFERENCES places (id) ON DELETE SET NULL,
    added_by         UUID REFERENCES users (id) ON DELETE SET NULL,
    created_at       TIMESTAMPTZ      NOT NULL
);
CREATE INDEX trip_stops_trip_idx ON trip_stops (trip_id, position);
CREATE INDEX trip_stops_visited_idx ON trip_stops (visited_place_id) WHERE visited_place_id IS NOT NULL;

-- The driving route of a trip, as the routing service returned it. Valid while stops_hash matches the stops.
CREATE TABLE trip_routes (
    trip_id     UUID PRIMARY KEY REFERENCES trips (id) ON DELETE CASCADE,
    stops_hash  VARCHAR(64) NOT NULL,
    -- Encoded polyline (precision 5) of the whole route.
    geometry    TEXT        NOT NULL,
    leg_meters  INTEGER[]   NOT NULL,
    leg_seconds INTEGER[]   NOT NULL,
    computed_at TIMESTAMPTZ NOT NULL
);
