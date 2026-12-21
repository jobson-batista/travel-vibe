-- Until when each user has seen the friends' feed: later friends' places count as news on the "Amigos" tab.
-- Existing accounts start from now, so nobody opens the app to a badge full of old places.
ALTER TABLE users
    ADD COLUMN feed_seen_at TIMESTAMPTZ NOT NULL DEFAULT now();
