-- Profile photo. The id changes on every upload, so the image URL can be cached forever.
ALTER TABLE users ADD COLUMN avatar_id UUID UNIQUE;
ALTER TABLE users ADD COLUMN avatar_type VARCHAR(20);
ALTER TABLE users ADD CONSTRAINT users_avatar_check CHECK ((avatar_id IS NULL) = (avatar_type IS NULL));
