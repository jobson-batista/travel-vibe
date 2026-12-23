import { describe, expect, it } from 'vitest';
import { TripStop } from './models';
import {
  dashSeconds, legMarks, legProgress, parseDecimal, speedKmh,
  addDays, alongRoute, appleMapsTo, buildPlan, dayLabel, dayTotals, decodePolyline, formatKm, formatMinutes, fuelCost,
  googleLinks, googleRoute, insertIndex, minutesAhead, money, pointAt, project, tripDays, tripPhase, wazeTo,
} from './route';
import type { RoutePlan } from './route';
import { place } from '../../testing/helpers';

const stop = (id: string, latitude: number, longitude: number, day: string | null = null, extra: Partial<TripStop> = {}): TripStop =>
  ({ id, day, name: id, latitude, longitude, note: null, sourcePlaceId: null, visitedPlaceId: null, ...extra });

// Fortaleza → Aracati → Mossoró, roughly along the coast road.
const fortaleza = stop('fortaleza', -3.7319, -38.5267, '2027-01-10');
const aracati = stop('aracati', -4.5617, -37.7697, '2027-01-10');
const mossoro = stop('mossoro', -5.1875, -37.3442, '2027-01-11');

describe('trip phases and days', () => {
  it('goes from planned to on the road to done by the dates', () => {
    const t = { startedOn: '2027-01-10', endedOn: '2027-01-12' };
    expect(tripPhase(t, '2027-01-09')).toBe('planned');
    expect(tripPhase(t, '2027-01-10')).toBe('active');
    expect(tripPhase(t, '2027-01-12')).toBe('active');
    expect(tripPhase(t, '2027-01-13')).toBe('done');
    // Without a return date, two weeks on the road.
    expect(tripPhase({ startedOn: '2027-01-10', endedOn: null }, '2027-01-24')).toBe('active');
    expect(tripPhase({ startedOn: '2027-01-10', endedOn: null }, '2027-01-25')).toBe('done');
  });

  it('lists the days of a trip and names them', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01');
    expect(tripDays({ startedOn: '2027-01-10', endedOn: '2027-01-12' })).toEqual(['2027-01-10', '2027-01-11', '2027-01-12']);
    expect(tripDays({ startedOn: '2027-01-10', endedOn: null })).toHaveLength(14);
    expect(tripDays({ startedOn: '2027-01-01', endedOn: '2027-12-31' })).toHaveLength(60);
    expect(dayLabel('2027-01-09')).toBe('sáb, 9 jan');
  });
});

describe('route line', () => {
  it('decodes an encoded polyline and refuses a broken one', () => {
    expect(decodePolyline('_p~iF~ps|U_ulLnnqC_mqNvxq`@')).toEqual([[38.5, -120.2], [40.7, -120.95], [43.252, -126.453]]);
    expect(() => decodePolyline('_p~i')).toThrow();
  });

  it('estimates over straight lines without a road route', () => {
    const plan = buildPlan([fortaleza, aracati, mossoro], null);
    expect(plan.estimated).toBe(true);
    expect(plan.line).toHaveLength(3);
    expect(plan.legs[0].km).toBeGreaterThan(140); // ~124 km straight × 1.3
    expect(plan.legs[0].km).toBeLessThan(175);
    expect(plan.legs[0].minutes).toBeCloseTo((plan.legs[0].km / 70) * 60);
    expect(plan.stopsAlong[0]).toBe(0);
    expect(plan.stopsAlong[2]).toBeCloseTo(plan.along[2]);
  });

  it('uses the road route when it matches the stops, and falls back when it is broken', () => {
    const route = { geometry: '_p~iF~ps|U_ulLnnqC_mqNvxq`@', legMeters: [160000, 90000], legSeconds: [7200, 3600], computedAt: '' };
    const plan = buildPlan([fortaleza, aracati, mossoro], route);
    expect(plan.estimated).toBe(false);
    expect(plan.legs).toEqual([{ km: 160, minutes: 120 }, { km: 90, minutes: 60 }]);
    expect(buildPlan([fortaleza, aracati, mossoro], { ...route, geometry: '_p~i' }).estimated).toBe(true);
    expect(buildPlan([fortaleza, aracati, mossoro], { ...route, geometry: '_p~iF~ps|U' }).estimated).toBe(true);
    expect(buildPlan([fortaleza, aracati], route).estimated).toBe(true); // legs do not match the stops
    expect(buildPlan([], null).legs).toEqual([]);
  });

  it('projects a point on the line and finds the point at a distance', () => {
    const plan = buildPlan([stop('a', 0, 0), stop('b', 0, 1)], null);
    const hit = project(plan.line, plan.along, [0.01, 0.5]);
    expect(hit.alongKm).toBeCloseTo(plan.along[1] / 2, 0);
    expect(hit.offKm).toBeCloseTo(1.1, 1);
    expect(project([[0, 0]], [0], [0, 0.01]).offKm).toBeCloseTo(1.11, 1);
    expect(project([[0, 0], [0, 0]], [0, 0], [0, 0]).offKm).toBe(0);
    const [lat, lon] = pointAt(plan, plan.along[1] / 2);
    expect(lat).toBeCloseTo(0);
    expect(lon).toBeCloseTo(0.5);
    expect(pointAt(plan, -1)).toEqual([0, 0]);
    expect(pointAt(plan, 1e9)).toEqual([0, 1]);
  });
});

describe('days, "No caminho" and time left', () => {
  const plan = buildPlan([fortaleza, aracati, mossoro], null);

  it('adds up the driving of each day on the day of arrival', () => {
    const days = dayTotals([fortaleza, aracati, mossoro], plan.legs);
    expect(days.map((d) => d.day)).toEqual(['2027-01-10', '2027-01-11']);
    expect(days[0].km).toBeCloseTo(plan.legs[0].km);
    // A stop without a day stays on the day before.
    const noDay = dayTotals([fortaleza, { ...aracati, day: null }, mossoro], plan.legs);
    expect(noDay[0].km).toBeCloseTo(plan.legs[0].km);
  });

  it('finds places near the road in road order, leaving out stops and faraway places', () => {
    const near = place({ id: 'n', latitude: -4.2, longitude: -38.1 });       // between Fortaleza and Aracati
    const later = place({ id: 'l', latitude: -4.9, longitude: -37.55 });     // between Aracati and Mossoró
    const far = place({ id: 'f', latitude: -7.2, longitude: -39.3 });        // Juazeiro: far away
    const onStop = place({ id: 's', latitude: -4.5618, longitude: -37.7698 }); // at Aracati
    const asSource = place({ id: 'src', latitude: -4.21, longitude: -38.11 });
    const stops = [fortaleza, { ...aracati, sourcePlaceId: 'src' }, mossoro];
    const found = alongRoute(plan, [later, near, far, onStop, asSource, near], stops, 10);
    expect(found.map((a) => a.place.id)).toEqual(['n', 'l']);
    expect(insertIndex(plan, found[0].alongKm)).toBe(1);
    expect(insertIndex(plan, 1e9)).toBe(3);
    expect(alongRoute(buildPlan([fortaleza], null), [near], [fortaleza])).toEqual([]);
  });

  it('works out the minutes left at the pace of each leg', () => {
    const total = plan.legs[0].minutes + plan.legs[1].minutes;
    expect(minutesAhead(plan, 0, plan.stopsAlong[2])).toBeCloseTo(total);
    expect(minutesAhead(plan, plan.stopsAlong[1], plan.stopsAlong[2])).toBeCloseTo(plan.legs[1].minutes);
  });
});

describe('formats, links and fuel', () => {
  it('writes distances, times and money the Brazilian way', () => {
    expect(formatKm(0.004)).toBe('10 m');
    expect(formatKm(0.456)).toBe('460 m');
    expect(formatKm(4.25)).toBe('4,3 km');
    expect(formatKm(1234.4)).toBe('1.234 km');
    expect(formatMinutes(0.2)).toBe('1 min');
    expect(formatMinutes(59)).toBe('59 min');
    expect(formatMinutes(120)).toBe('2 h');
    expect(formatMinutes(135)).toBe('2 h 15 min');
    expect(money(12.5)).toMatch(/R\$\s12,50/);
  });

  it('builds the Waze, Apple Maps and Google Maps links', () => {
    expect(wazeTo(aracati)).toBe('https://waze.com/ul?ll=-4.5617,-37.7697&navigate=yes');
    expect(appleMapsTo(aracati)).toBe('https://maps.apple.com/?daddr=-4.5617,-37.7697&dirflg=d');
    expect(googleRoute(aracati)).toBe('https://www.google.com/maps/dir/?api=1&destination=-4.5617%2C-37.7697&travelmode=driving');
    const withStops = new URL(googleRoute(mossoro, [aracati], fortaleza));
    expect(withStops.searchParams.get('origin')).toBe('-3.7319,-38.5267');
    expect(withStops.searchParams.get('waypoints')).toBe('-4.5617,-37.7697');
  });

  it('splits a long day into Google Maps links of at most three stops in between', () => {
    const many = Array.from({ length: 9 }, (_, i) => stop(`s${i}`, -3 - i * 0.1, -38));
    const links = googleLinks(many).map((l) => new URL(l).searchParams);
    expect(links).toHaveLength(2);
    expect(links[0].get('waypoints')!.split('|')).toHaveLength(3);
    expect(links[0].get('destination')).toBe(links[1].get('origin'));
    expect(links[1].get('destination')).toBe('-3.8,-38');
    expect(googleLinks([fortaleza])).toEqual([]);
  });

  it('works out fuel and splits it', () => {
    expect(fuelCost(120, { kmPerLiter: 12, pricePerLiter: 6, people: 2 })).toEqual({ liters: 10, total: 60, each: 30 });
    expect(fuelCost(120, { kmPerLiter: 12, pricePerLiter: 6, people: 0 })!.each).toBe(60);
    expect(fuelCost(120, { kmPerLiter: 0, pricePerLiter: 6, people: 1 })).toBeNull();
  });

  it('reads decimals typed with a comma or a dot', () => {
    expect(parseDecimal('6,29')).toBe(6.29);
    expect(parseDecimal('6.29')).toBe(6.29);
    expect(parseDecimal(' 17 ')).toBe(17);
    expect(parseDecimal('6,')).toBe(6);
    expect(parseDecimal(',5')).toBe(0.5);
    expect(parseDecimal('')).toBe(0);
    expect(parseDecimal('6,2,9')).toBe(0);
    expect(parseDecimal('abc')).toBe(0);
  });
});

describe('road mode progress', () => {
  const plan = { line: [], legs: [], estimated: false, along: [], stopsAlong: [0, 40, 100] } as unknown as RoutePlan;
  const near = (name: string, alongKm: number) => ({ place: place({ name }), alongKm, offKm: 0.5 });

  it('measures the leg along the road from the previous stop', () => {
    expect(legProgress(plan, 2, 70, true, 30, 0)).toEqual({ fromIndex: 1, startKm: 40, endKm: 100, ratio: 0.5 });
    expect(legProgress(plan, 1, -5, true, 45, 0).ratio).toBe(0);
    expect(legProgress(plan, 1, 50, true, 0, 0).ratio).toBe(1);
  });

  it('falls back to the straight line before the first stop or off the route', () => {
    expect(legProgress(plan, 0, 0, true, 3, 12)).toEqual({ fromIndex: -1, startKm: 0, endKm: 12, ratio: 0.75 });
    expect(legProgress(plan, 2, 70, false, 8, 0).ratio).toBe(0);
    expect(legProgress(plan, 2, 70, false, 0, 0).ratio).toBe(0);
  });

  it('places friends on the leg and keeps their names apart', () => {
    const leg = legProgress(plan, 2, 55, true, 45, 0);
    const marks = legMarks([near('Antes', 30), near('A', 46), near('B', 48), near('C', 70), near('Depois', 120)], leg, 55);
    expect(marks.map((m) => m.item.place.name)).toEqual(['A', 'C']);
    expect(marks[0]).toMatchObject({ ratio: 0.1, passed: true });
    expect(marks[1].passed).toBe(false);
    expect(legMarks([near('A', 46)], legProgress(plan, 0, 0, true, 3, 3), 0)).toEqual([]);
    expect(legMarks([near('A', 45), near('B', 55), near('C', 65)], leg, 0, 0.01, 2)).toHaveLength(2);
  });

  it('reads the speed and picks a lane speed band', () => {
    expect(speedKmh(10, 11, 36)).toBeCloseTo(100);
    expect(speedKmh(10, 11, 0.2)).toBe(0);
    expect(dashSeconds(1)).toBeNull();
    expect(dashSeconds(30)).toBe(1.2);
    expect(dashSeconds(80)).toBe(0.7);
    expect(dashSeconds(110)).toBe(0.45);
  });
});
