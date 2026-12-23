// Trip planner and road mode maths, all on the device (works offline): the route line, legs, days, "No caminho",
// progress along the route and the links that hand a leg to Waze, Google Maps or Apple Maps.
import { Place, Trip, TripStop } from './models';
import { distanceKm } from './explore.service';

export type LatLon = [number, number];
export type TripPhase = 'planned' | 'active' | 'done';

export interface Leg {
  km: number;
  minutes: number;
}

export interface RoutePlan {
  /** The line drawn on the map: the road route, or straight lines between the stops. */
  line: LatLon[];
  /** Leg i goes from stop i to stop i + 1. */
  legs: Leg[];
  /** true when there is no road route: distances and times are estimates over straight lines. */
  estimated: boolean;
  /** Km from the start of the line to each point of the line. */
  along: number[];
  /** Km along the line where each stop sits. */
  stopsAlong: number[];
}

export interface DayTotal {
  day: string | null;
  km: number;
  minutes: number;
}

export interface AlongPlace {
  place: Place;
  /** Km from the start of the route. */
  alongKm: number;
  /** Km between the place and the route. */
  offKm: number;
}

/** Straight lines are shorter than roads: this turns them into a fair guess, at an average of 70 km/h. */
export const STRAIGHT_LINE_FACTOR = 1.3;
export const ESTIMATED_SPEED_KMH = 70;
/** "No caminho": places at most this far from the route. */
export const ALONG_MAX_KM = 5;
/** A day of driving longer than this gets a warning. */
export const LONG_DAY_MINUTES = 8 * 60;

/** A trip without a return date counts as on the road for this many days after the start. */
export const OPEN_TRIP_DAYS = 14;

/** Phase from the dates (local days, YYYY-MM-DD): before the start, between start and end, after the end. */
export function tripPhase(t: Pick<Trip, 'startedOn' | 'endedOn'>, today: string): TripPhase {
  if (today < t.startedOn) return 'planned';
  return today <= (t.endedOn ?? addDays(t.startedOn, OPEN_TRIP_DAYS)) ? 'active' : 'done';
}

/** YYYY-MM-DD plus {@code n} days. */
export function addDays(day: string, n: number): string {
  const d = new Date(`${day}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

/** Every day of the trip, for the day picker (at most 60; an open trip offers 14). */
export function tripDays(t: Pick<Trip, 'startedOn' | 'endedOn'>): string[] {
  const end = t.endedOn ?? addDays(t.startedOn, OPEN_TRIP_DAYS - 1);
  const out: string[] = [];
  for (let d = t.startedOn; d <= end && out.length < 60; d = addDays(d, 1)) out.push(d);
  return out;
}

/** Decodes an encoded polyline (precision 5). */
export function decodePolyline(encoded: string): LatLon[] {
  const out: LatLon[] = [];
  let index = 0;
  let lat = 0;
  let lon = 0;
  const next = (): number => {
    let result = 0;
    let shift = 0;
    let b: number;
    do {
      if (index >= encoded.length) throw new Error('Rota inválida');
      b = encoded.charCodeAt(index++) - 63;
      result |= (b & 0x1f) << shift;
      shift += 5;
    } while (b >= 0x20);
    return result & 1 ? ~(result >> 1) : result >> 1;
  };
  while (index < encoded.length) {
    lat += next();
    lon += next();
    out.push([lat / 1e5, lon / 1e5]);
  }
  return out;
}

/** The trip's line and legs: the stored road route when there is one, otherwise an estimate over straight lines. */
export function buildPlan(stops: TripStop[], route: Trip['route']): RoutePlan {
  const points: LatLon[] = stops.map((s) => [s.latitude, s.longitude]);
  let line: LatLon[] = points;
  let legs: Leg[];
  let estimated = true;
  if (route && route.legMeters.length === Math.max(0, stops.length - 1)) {
    try {
      const decoded = decodePolyline(route.geometry);
      if (decoded.length >= 2) {
        line = decoded;
        estimated = false;
      }
    } catch { /* a broken line: fall back to straight lines */ }
  }
  if (!estimated && route) {
    legs = route.legMeters.map((m, i) => ({ km: m / 1000, minutes: route.legSeconds[i] / 60 }));
  } else {
    legs = points.slice(1).map((p, i) => {
      const km = distanceKm(points[i][0], points[i][1], p[0], p[1]) * STRAIGHT_LINE_FACTOR;
      return { km, minutes: (km / ESTIMATED_SPEED_KMH) * 60 };
    });
  }
  const along = cumulative(line);
  const stopsAlong: number[] = [];
  let from = 0;
  for (const p of points) {
    // Stops come in order: each one is searched from where the previous one landed (a road can pass twice).
    const hit = project(line, along, p, from);
    stopsAlong.push(hit.alongKm);
    from = hit.segment;
  }
  return { line, legs, estimated, along, stopsAlong };
}

function cumulative(line: LatLon[]): number[] {
  const out = [0];
  for (let i = 1; i < line.length; i++) {
    out.push(out[i - 1] + distanceKm(line[i - 1][0], line[i - 1][1], line[i][0], line[i][1]));
  }
  return out;
}

/** Nearest point of the line to {@code p}: km along the line, km off it, and the segment index. */
export function project(line: LatLon[], along: number[], p: LatLon, fromSegment = 0): { alongKm: number; offKm: number; segment: number } {
  if (line.length === 1) return { alongKm: 0, offKm: distanceKm(line[0][0], line[0][1], p[0], p[1]), segment: 0 };
  const kx = 111.32 * Math.cos((p[0] * Math.PI) / 180); // km per degree of longitude here
  const ky = 110.57;
  let best = { alongKm: 0, offKm: Infinity, segment: 0 };
  for (let i = Math.max(0, fromSegment); i < line.length - 1; i++) {
    const ax = (line[i][1] - p[1]) * kx;
    const ay = (line[i][0] - p[0]) * ky;
    const bx = (line[i + 1][1] - p[1]) * kx;
    const by = (line[i + 1][0] - p[0]) * ky;
    const dx = bx - ax;
    const dy = by - ay;
    const len2 = dx * dx + dy * dy;
    const t = len2 === 0 ? 0 : Math.min(1, Math.max(0, -(ax * dx + ay * dy) / len2));
    const off = Math.hypot(ax + t * dx, ay + t * dy);
    if (off < best.offKm) {
      best = { alongKm: along[i] + t * (along[i + 1] - along[i]), offKm: off, segment: i };
    }
  }
  return best;
}

/** Driving per day: each leg counts on the day of the stop it arrives at (or the last day seen before it). */
export function dayTotals(stops: TripStop[], legs: Leg[]): DayTotal[] {
  const out: DayTotal[] = [];
  let current: string | null = stops[0]?.day ?? null;
  legs.forEach((leg, i) => {
    current = stops[i + 1]?.day ?? current;
    let row = out.find((d) => d.day === current);
    if (!row) { row = { day: current, km: 0, minutes: 0 }; out.push(row); }
    row.km += leg.km;
    row.minutes += leg.minutes;
  });
  return out;
}

/**
 * "No caminho": places near the route, in the order the road reaches them. Places that already are stops (same
 * place, or within 200 m of a stop) are left out.
 */
export function alongRoute(plan: RoutePlan, places: Place[], stops: TripStop[], maxKm = ALONG_MAX_KM): AlongPlace[] {
  if (plan.line.length < 2) return [];
  let minLat = Infinity, maxLat = -Infinity, minLon = Infinity, maxLon = -Infinity;
  for (const [lat, lon] of plan.line) {
    minLat = Math.min(minLat, lat); maxLat = Math.max(maxLat, lat);
    minLon = Math.min(minLon, lon); maxLon = Math.max(maxLon, lon);
  }
  const padLat = maxKm / 110;
  const padLon = maxKm / (111.32 * Math.cos((((minLat + maxLat) / 2) * Math.PI) / 180));
  const stopIds = new Set(stops.map((s) => s.sourcePlaceId).filter(Boolean));
  const seen = new Set<string>();
  const out: AlongPlace[] = [];
  for (const place of places) {
    if (seen.has(place.id) || stopIds.has(place.id)) continue;
    seen.add(place.id);
    if (place.latitude < minLat - padLat || place.latitude > maxLat + padLat
      || place.longitude < minLon - padLon || place.longitude > maxLon + padLon) continue;
    if (stops.some((s) => distanceKm(s.latitude, s.longitude, place.latitude, place.longitude) < 0.2)) continue;
    const hit = project(plan.line, plan.along, [place.latitude, place.longitude]);
    if (hit.offKm <= maxKm) out.push({ place, alongKm: hit.alongKm, offKm: hit.offKm });
  }
  return out.sort((a, b) => a.alongKm - b.alongKm);
}

/** Where a new stop at {@code alongKm} goes so that the stops stay in road order. */
export function insertIndex(plan: RoutePlan, alongKm: number): number {
  const i = plan.stopsAlong.findIndex((a) => a > alongKm);
  return i < 0 ? plan.stopsAlong.length : i;
}

/** Minutes left on the road to a point {@code kmAhead} along the route, at the pace of the leg it is in. */
export function minutesAhead(plan: RoutePlan, fromKm: number, toKm: number): number {
  let minutes = 0;
  for (let i = 0; i < plan.legs.length; i++) {
    const start = plan.stopsAlong[i];
    const end = plan.stopsAlong[i + 1];
    const legKm = end - start;
    const overlap = Math.min(end, toKm) - Math.max(start, fromKm);
    if (overlap > 0 && legKm > 0) minutes += (overlap / legKm) * plan.legs[i].minutes;
  }
  return minutes;
}

export function formatKm(km: number): string {
  if (km < 1) return `${Math.max(10, Math.round((km * 1000) / 10) * 10)} m`;
  return `${km < 10 ? km.toFixed(1).replace('.', ',') : Math.round(km).toLocaleString('pt-BR')} km`;
}

export function formatMinutes(minutes: number): string {
  const m = Math.max(1, Math.round(minutes));
  if (m < 60) return `${m} min`;
  const h = Math.floor(m / 60);
  const rest = m % 60;
  return rest ? `${h} h ${rest} min` : `${h} h`;
}

const point = (s: { latitude: number; longitude: number }) => `${+s.latitude.toFixed(6)},${+s.longitude.toFixed(6)}`;

/** Waze takes only the destination. */
export const wazeTo = (s: { latitude: number; longitude: number }) => `https://waze.com/ul?ll=${point(s)}&navigate=yes`;

export const appleMapsTo = (s: { latitude: number; longitude: number }) => `https://maps.apple.com/?daddr=${point(s)}&dirflg=d`;

/** Phones accept only a few stops in a Google Maps link: the route goes in links of up to 3 stops in between. */
export const GOOGLE_MAX_WAYPOINTS = 3;

/** Google Maps from {@code from} to {@code to} through {@code via} (without from: from where the phone is). */
export function googleRoute(to: TripStop, via: TripStop[] = [], from?: TripStop): string {
  const params = new URLSearchParams({ api: '1', destination: point(to), travelmode: 'driving' });
  if (from) params.set('origin', point(from));
  if (via.length) params.set('waypoints', via.slice(0, GOOGLE_MAX_WAYPOINTS).map(point).join('|'));
  return `https://www.google.com/maps/dir/?${params.toString()}`;
}

/** Splits consecutive stops into Google Maps links that respect the waypoint limit. */
export function googleLinks(stops: TripStop[]): string[] {
  const links: string[] = [];
  const step = GOOGLE_MAX_WAYPOINTS + 1;
  for (let i = 0; i < stops.length - 1; i += step) {
    const chunk = stops.slice(i, i + step + 1);
    links.push(googleRoute(chunk[chunk.length - 1], chunk.slice(1, -1), chunk[0]));
  }
  return links;
}

export interface FuelSettings {
  kmPerLiter: number;
  pricePerLiter: number;
  people: number;
}

export function fuelCost(km: number, f: FuelSettings): { liters: number; total: number; each: number } | null {
  if (!(f.kmPerLiter > 0) || !(f.pricePerLiter > 0)) return null;
  const liters = km / f.kmPerLiter;
  const total = liters * f.pricePerLiter;
  return { liters, total, each: total / Math.max(1, Math.round(f.people) || 1) };
}

export const money = (value: number) => value.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });

const WEEKDAYS = ['dom', 'seg', 'ter', 'qua', 'qui', 'sex', 'sáb'];
const MONTHS = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];

/** "sáb, 10 jan" */
export function dayLabel(day: string): string {
  const d = new Date(`${day}T12:00:00Z`);
  return `${WEEKDAYS[d.getUTCDay()]}, ${d.getUTCDate()} ${MONTHS[d.getUTCMonth()]}`;
}

/** The point of the route {@code km} from its start (used by the road mode simulation). */
export function pointAt(plan: RoutePlan, km: number): LatLon {
  const { line, along } = plan;
  if (km <= 0 || line.length < 2) return line[0];
  for (let i = 1; i < line.length; i++) {
    if (along[i] >= km) {
      const t = along[i] === along[i - 1] ? 0 : (km - along[i - 1]) / (along[i] - along[i - 1]);
      return [line[i - 1][0] + t * (line[i][0] - line[i - 1][0]), line[i - 1][1] + t * (line[i][1] - line[i - 1][1])];
    }
  }
  return line[line.length - 1];
}

/**
 * Reads a number typed with a comma or a dot as the decimal mark ("6,29", "6.29", " 6 ").
 * Anything that is not a plain number gives 0, so a half-typed value never breaks a sum.
 */
export function parseDecimal(text: string): number {
  const clean = text.trim().replace(',', '.');
  if (!/^\d*\.?\d*$/.test(clean)) return 0;
  const value = Number(clean);
  return Number.isFinite(value) ? value : 0;
}

/** The stretch of road between the last stop and the next one, and how much of it is behind. */
export interface LegProgress {
  /** Index of the stop the leg leaves from, or -1 when it starts where the driver started. */
  fromIndex: number;
  startKm: number;
  endKm: number;
  /** 0 at the start of the leg, 1 at the next stop. */
  ratio: number;
}

/**
 * Progress on the current leg. On the route it is measured along the road from the previous stop; off the route,
 * or before the first stop, it compares the straight-line distance left with the longest one seen (`baseKm`).
 */
export function legProgress(plan: RoutePlan, nextIndex: number, alongKm: number, onRoute: boolean, remainingKm: number, baseKm: number): LegProgress {
  if (onRoute && nextIndex > 0 && plan.stopsAlong.length > nextIndex) {
    const startKm = plan.stopsAlong[nextIndex - 1];
    const endKm = plan.stopsAlong[nextIndex];
    const length = endKm - startKm;
    return { fromIndex: nextIndex - 1, startKm, endKm, ratio: length > 0 ? clamp01((alongKm - startKm) / length) : 1 };
  }
  const base = Math.max(baseKm, remainingKm);
  return { fromIndex: -1, startKm: 0, endKm: base, ratio: base > 0 ? clamp01(1 - remainingKm / base) : 0 };
}

/** A friend's or "Quero ir" place on the current leg, placed at its share of the leg. */
export interface LegMark { item: AlongPlace; ratio: number; passed: boolean; }

/**
 * The places on the leg, in road order. Marks closer than `minGap` (share of the leg) to the one before are left out,
 * so their names never sit on top of each other; at most `max` marks.
 */
export function legMarks(along: AlongPlace[], leg: LegProgress, alongKm: number, minGap = 0.08, max = 5): LegMark[] {
  const length = leg.endKm - leg.startKm;
  if (leg.fromIndex < 0 || length <= 0) return [];
  const marks: LegMark[] = [];
  for (const a of along) {
    if (a.alongKm <= leg.startKm || a.alongKm >= leg.endKm) continue;
    const ratio = (a.alongKm - leg.startKm) / length;
    const last = marks.at(-1);
    if (last && ratio - last.ratio < minGap) continue;
    marks.push({ item: a, ratio, passed: a.alongKm < alongKm });
    if (marks.length === max) break;
  }
  return marks;
}

/** Km/h between two readings; 0 when the time is too short to tell. */
export function speedKmh(fromKm: number, toKm: number, seconds: number): number {
  return seconds >= 0.5 ? Math.abs(toKm - fromKm) / (seconds / 3600) : 0;
}

/**
 * How fast the lane marks scroll, by speed band: seconds per dash, or null when standing still.
 * Few bands, so the animation is not restarted at every reading.
 */
export function dashSeconds(kmh: number): number | null {
  if (kmh < 3) return null;
  if (kmh < 40) return 1.2;
  if (kmh < 90) return 0.7;
  return 0.45;
}

function clamp01(n: number): number {
  return Math.min(1, Math.max(0, n));
}
