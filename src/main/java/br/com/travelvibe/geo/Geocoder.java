package br.com.travelvibe.geo;

import java.util.List;
import java.util.Optional;

/** Address search, and address lookup from coordinates. */
public interface Geocoder {

    List<GeoResult> search(String text);

    Optional<GeoResult> reverse(double latitude, double longitude);
}
