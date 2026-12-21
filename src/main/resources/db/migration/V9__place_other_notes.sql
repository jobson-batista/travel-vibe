-- Free-text notes in the tips section of a place.
ALTER TABLE places
    ADD COLUMN other_notes VARCHAR(2000);
