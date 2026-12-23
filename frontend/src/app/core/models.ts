// Data shapes returned by the API (see PlaceResponse.java) and kept in IndexedDB.
export type PlaceType =
  | 'RESTAURANT' | 'BAR' | 'CAFE' | 'HOTEL' | 'MUSEUM'
  | 'BEACH' | 'PARK' | 'ATTRACTION' | 'SHOPPING' | 'OTHER';

export interface Place {
  id: string;
  name: string;
  type: PlaceType;
  latitude: number;
  longitude: number;
  address: string | null;
  city: string | null;
  rating: number;
  comment: string | null;
  visitedOn: string;
  createdAt?: string;
  updatedAt: string;
  authorName?: string;
  authorAvatar?: string | null;
  mine: boolean;
  photos: string[];
  tipOrder?: string | null;
  tipAvoid?: string | null;
  /** 1 to 4 ($ to $$$$). */
  priceLevel?: number | null;
  bestTime?: string | null;
  otherNotes?: string | null;
  tripId?: string | null;
  tripName?: string | null;
  /** In my "Quero ir" list. */
  saved?: boolean;
  commentCount?: number;
}

/** What waits on the "Amigos" tab. */
export interface FriendNews {
  requests: number;
  places: number;
}

export interface Trip {
  id: string;
  name: string;
  startedOn: string;
  endedOn: string | null;
  placeCount: number;
  mine: boolean;
  /** I created it or was added, so my places can go in it. */
  canPost?: boolean;
  authorName: string | null;
  places: Place[] | null;
  members?: TripMember[] | null;
  /** Planned stops, in order (detail only). */
  stops?: TripStop[] | null;
  /** The driving route through the stops, only while it matches them (detail only). */
  route?: TripRoute | null;
}

export interface TripStop {
  id: string;
  /** YYYY-MM-DD, or null when the stop has no day. */
  day: string | null;
  name: string;
  latitude: number;
  longitude: number;
  note: string | null;
  /** The place it came from, when I may open it. */
  sourcePlaceId: string | null;
  /** The place registered there, when I may open it. */
  visitedPlaceId: string | null;
}

export interface TripRoute {
  /** Encoded polyline, precision 5. */
  geometry: string;
  legMeters: number[];
  legSeconds: number[];
  computedAt: string;
}

export interface TripMember {
  userId: string;
  name: string;
  avatarId: string | null;
  owner: boolean;
  me: boolean;
}

export interface PlaceComment {
  id: string;
  authorName: string;
  authorAvatar?: string | null;
  text: string;
  createdAt: string;
  mine: boolean;
  canDelete: boolean;
}

export interface Recipient {
  userId: string;
  name: string;
}

export interface Recommendation {
  id: string;
  senderName: string;
  message: string | null;
  createdAt: string;
  place: Place;
}

export interface Me {
  id: string;
  name: string;
  username: string;
  email: string;
  avatarId?: string | null;
  /** false: the welcome screens were never finished or skipped. Missing in data saved by older versions. */
  onboarded?: boolean;
}

export interface FriendEntry {
  friendshipId: string;
  userId: string;
  name: string;
  avatarId?: string | null;
}

export interface Friendships {
  friends: FriendEntry[];
  receivedRequests: FriendEntry[];
}

export interface LocalPhoto {
  id: string;
  placeId: string;
  blob: Blob;
}

export type QueueOp =
  | { seq?: number; type: 'savePlace'; placeId: string }
  | { seq?: number; type: 'uploadPhoto'; placeId: string; photoId: string }
  | { seq?: number; type: 'deletePhoto'; placeId: string; photoId: string }
  | { seq?: number; type: 'deletePlace'; placeId: string };

export interface GeoResult {
  name: string | null;
  address: string | null;
  city: string | null;
  latitude: number;
  longitude: number;
}

/** The user's own collection and achievements (GET /api/me/progress). */
export interface ProgressCollection {
  places: number;
  cities: number;
  types: number;
  typesTotal: number;
  trips: number;
  photos: number;
}

export interface AchievementView {
  code: string;
  track: string;
  title: string;
  description: string;
  unlocked: boolean;
  unlockedAt: string | null;
  /** Unlocked and not seen in the app yet. */
  fresh: boolean;
  progress: number;
  target: number;
  /** "Faltam 2 tipos", while locked. */
  remaining: string | null;
}

export interface Progress {
  collection: ProgressCollection;
  achievements: AchievementView[];
}

/** The user's own year (GET /api/me/recap). */
export interface Recap {
  year: number;
  /** Enough places for a recap worth showing. */
  ready: boolean;
  minPlaces: number;
  places: number;
  cities: number;
  trips: number;
  photos: number;
  topCities: { name: string; places: number }[];
  favoriteType: { type: PlaceType; places: number } | null;
  bestPlace: { id: string; name: string; city: string | null; type: PlaceType; rating: number; photoId: string | null } | null;
  travelFriend: { name: string; username: string; avatarId: string | null; trips: number } | null;
  achievements: { code: string; title: string }[];
}

/** A group challenge: one goal and one progress bar for everyone in it (GET /api/challenges). */
export interface Challenge {
  id: string;
  title: string;
  target: number;
  /** Places of the group that count, never above the goal. */
  progress: number;
  startsOn: string;
  endsOn: string;
  state: 'UPCOMING' | 'ACTIVE' | 'ENDED' | 'COMPLETED';
  completedAt: string | null;
  createdBy: string | null;
  createdByMe: boolean;
  /** false: I was invited and have not answered. */
  joined: boolean;
  members: { name: string; username: string; avatarId: string | null; joined: boolean }[];
}

export interface ChallengeRequest {
  title: string;
  target: number;
  startsOn: string;
  endsOn: string;
  people: string[];
  tripId: string | null;
}

/** "Valeu a dica" on a friend's place: can I thank it, did I already. */
export interface ThanksState {
  canThank: boolean;
  thanked: boolean;
}

/** A thank-you the user received for a tip (only they see it). */
export interface ReceivedThanks {
  placeId: string;
  placeName: string;
  giverName: string;
  giverAvatarId: string | null;
  reason: 'SAVED' | 'RECOMMENDED' | 'REFERRAL';
  createdAt: string;
  fresh: boolean;
}
