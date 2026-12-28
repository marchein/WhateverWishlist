import type { FollowedWishlist } from './models';
import { RecentService } from './recent.service';

describe('RecentService', () => {
  const list = (title: string, ownerId: string, changes: Partial<FollowedWishlist> = {}): FollowedWishlist => ({
    id: title, title, description: null, eventDate: null, shareToken: `${title}-token`, isPublic: true, itemCount: 1,
    createdAt: '2026-01-01', updatedAt: '2026-01-01', ownerId, ownerName: ownerId, followedVia: 'user',
    followedAt: '2026-01-01', ...changes,
  });
  const ada = { id: 'ada', displayName: 'Ada', followedAt: '2026-01-01', wishlistCount: 3 };

  it('puts a followed person\'s profile together like the server: dated lists first, then the newest', () => {
    const recent = new RecentService();
    recent.rememberStartPage([], [
      list('Old', 'ada'),
      list('New', 'ada', { createdAt: '2026-02-01' }),
      list('Later', 'ada', { eventDate: '2027-12-24' }),
      list('Sooner', 'ada', { eventDate: '2027-03-14', followedVia: 'list', isPublic: false }),
      list('Other', 'bob', { followedVia: 'list' }),
    ], [ada]);
    const profile = recent.profile('ada')!;
    expect(profile.wishlists.map(({ title }) => title)).toEqual(['Sooner', 'Later', 'New', 'Old']);
    expect(profile.wishlists.map(({ isFollowing }) => isFollowing)).toEqual([true, false, false, false]);
    expect(profile.isFollowing).toBe(true);
    expect(recent.profile('bob')).toBeNull();
    expect(recent.title('Other-token')).toBe('Other');
  });

  it('forgets people who are no longer followed, and everything on clear', () => {
    const recent = new RecentService();
    recent.rememberStartPage([], [list('Old', 'ada')], [ada]);
    recent.rememberStartPage([], [], []);
    expect(recent.profile('ada')).toBeNull();
    recent.clear();
    expect(recent.name('ada')).toBeUndefined();
    expect(recent.title('Old-token')).toBeUndefined();
  });
});
