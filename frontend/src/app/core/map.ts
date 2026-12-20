// Leaflet helpers. Map tiles come from OpenStreetMap (allowed by the CSP); offline the map stays grey.
import * as L from 'leaflet';

const TILE_URL = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
const ATTRIBUTION = '© <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a>';

export const BRAZIL: L.LatLngTuple = [-14.2, -51.9];

export function createMap(element: HTMLElement, options: L.MapOptions = {}): L.Map {
  L.Icon.Default.imagePath = '/leaflet/';
  const map = L.map(element, { zoomControl: true, ...options });
  map.attributionControl.setPrefix('<a href="https://leafletjs.com" target="_blank" rel="noopener">Leaflet</a>');
  // The OSM tile policy asks for a Referer; our default Referrer-Policy is same-origin.
  L.tileLayer(TILE_URL, { maxZoom: 19, attribution: ATTRIBUTION, referrerPolicy: 'strict-origin-when-cross-origin' }).addTo(map);
  return map;
}

export { L };
