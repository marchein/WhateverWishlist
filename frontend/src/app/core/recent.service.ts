import { Injectable } from '@angular/core';
import type { FollowedUser, FollowedWishlist, UserProfile, Wishlist } from './models';

const byDate = (a: Wishlist, b: Wishlist): number =>
  Number(!a.eventDate) - Number(!b.eventDate) ||
  (a.eventDate ?? '').localeCompare(b.eventDate ?? '') ||
  b.createdAt.localeCompare(a.createdAt);

/**
 * What earlier pages already loaded. The next page shows it at once while it fetches the current state, instead of
 * sliding in empty and jumping to its content. Kept in memory only and emptied when the account changes.
 */
@Injectable({ providedIn: 'root' })
export class RecentService {
  private readonly profiles = new Map<string, UserProfile>();
  private readonly names = new Map<string, string>();
  private readonly titles = new Map<string, string>();

  profile = (userId: string): UserProfile | null => this.profiles.get(userId) ?? null;
  name = (userId: string): string | undefined => this.names.get(userId);
  title = (shareToken: string): string | undefined => this.titles.get(shareToken);

  rememberName(userId: string, name: string): void {
    this.names.set(userId, name);
  }

  rememberProfile(profile: UserProfile): void {
    this.profiles.set(profile.id, profile);
    this.names.set(profile.id, profile.displayName);
    for (const list of profile.wishlists) this.rememberTitle(list);
  }

  rememberTitle({ shareToken, title }: Pick<Wishlist, 'shareToken' | 'title'>): void {
    this.titles.set(shareToken, title);
  }

  /** The start page holds every list a followed person's profile shows, so their profile can be put together. */
  rememberStartPage(own: Wishlist[], followed: FollowedWishlist[], people: FollowedUser[]): void {
    for (const list of [...own, ...followed]) this.rememberTitle(list);
    // Someone unfollowed elsewhere must not keep an outdated profile.
    this.profiles.clear();
    for (const { id, displayName } of people) {
      this.rememberProfile({
        id,
        displayName,
        isSelf: false,
        isFollowing: true,
        wishlists: followed
          .filter((list) => list.ownerId === id)
          .map((list) => ({ ...list, isFollowing: list.followedVia === 'list' }))
          .sort(byDate),
      });
    }
  }

  clear(): void {
    this.profiles.clear();
    this.names.clear();
    this.titles.clear();
  }
}
