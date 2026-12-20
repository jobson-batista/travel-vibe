-- The Java packages moved from br.com.travelvibe to br.dev.jobson.tv. Stored sessions hold the serialized principal
-- class under its old name and can no longer be read (every request with such a cookie failed with a 500):
-- everyone signs in again once. Attributes go with their session (ON DELETE CASCADE).
DELETE FROM SPRING_SESSION;
