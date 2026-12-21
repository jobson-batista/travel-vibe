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
