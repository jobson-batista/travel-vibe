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
  mine: boolean;
  photos: string[];
}

export interface Me {
  id: string;
  name: string;
  email: string;
}

export interface FriendEntry {
  friendshipId: string;
  userId: string;
  name: string;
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
