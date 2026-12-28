import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ApiService } from '../../core/api.service';
import { I18nService } from '../../core/i18n/i18n';
import type { UserProfile } from '../../core/models';
import { RecentService } from '../../core/recent.service';
import { NotifyService } from '../../core/ui';
import { ProfilePage } from './profile.page';

describe('Profile page', () => {
  const getProfile = vi.fn();
  const followUser = vi.fn();
  const unfollowUser = vi.fn();
  const error = vi.fn();
  const success = vi.fn();
  const list = (title: string, isPublic: boolean) => ({
    id: title, title, description: null, eventDate: null, shareToken: `${title}-token`, isPublic, itemCount: 1,
    createdAt: '2026-01-01', updatedAt: '2026-01-01', isFollowing: !isPublic,
  });
  const profile = (changes: Partial<UserProfile> = {}): UserProfile => ({
    id: 'olivia', displayName: 'Olivia', isSelf: false, isFollowing: false,
    wishlists: [list('Birthday', true), list('Secret', false)], ...changes,
  });

  beforeEach(() => {
    getProfile.mockReset().mockResolvedValue(profile());
    followUser.mockReset().mockResolvedValue({ isFollowing: true });
    unfollowUser.mockReset().mockResolvedValue({ isFollowing: false });
    error.mockReset();
    success.mockReset();
    TestBed.configureTestingModule({
      imports: [ProfilePage],
      providers: [
        provideRouter([]),
        { provide: ApiService, useValue: { getProfile, followUser, unfollowUser } },
        { provide: NotifyService, useValue: { error, success } },
      ],
    });
    TestBed.inject(I18nService).setLanguage('en');
  });

  afterEach(() => localStorage.removeItem('wishlist.language'));

  async function loadPage() {
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.componentRef.setInput('id', 'olivia');
    await fixture.componentInstance.load();
    fixture.detectChanges();
    return fixture;
  }

  it('lists public wishlists and marks the private ones already followed', async () => {
    const element = (await loadPage()).nativeElement as HTMLElement;
    expect(getProfile).toHaveBeenCalledWith('olivia');
    const rows = [...element.querySelectorAll('ion-item')].map((row) => row.textContent ?? '');
    expect(rows).toHaveLength(2);
    expect(rows[0]).not.toContain('Private');
    expect(rows[1]).toContain('Private');
  });

  it('shows what the start page already knew before the current state arrives', async () => {
    getProfile.mockReturnValue(new Promise(() => undefined));
    TestBed.inject(RecentService).rememberProfile(profile({ isFollowing: true }));
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.componentRef.setInput('id', 'olivia');
    fixture.componentInstance.ionViewWillEnter();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('ion-title')?.textContent).toContain('Olivia');
    expect(element.querySelectorAll('ion-item')).toHaveLength(2);
    expect(element.querySelector('ion-spinner')).toBeNull();
  });

  it('shows at least the name when coming from a shared list', () => {
    getProfile.mockReturnValue(new Promise(() => undefined));
    TestBed.inject(RecentService).rememberName('olivia', 'Olivia');
    const fixture = TestBed.createComponent(ProfilePage);
    fixture.componentRef.setInput('id', 'olivia');
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    expect(element.querySelector('h1')?.textContent).toBe('Olivia');
    expect(element.querySelector('.profile ion-button')).toBeNull();
  });

  it('follows and unfollows the person', async () => {
    const fixture = await loadPage();
    const button = (fixture.nativeElement as HTMLElement).querySelector<HTMLElement>('.profile ion-button')!;
    button.click();
    await vi.waitFor(() => expect(success).toHaveBeenCalledTimes(1));
    expect(followUser).toHaveBeenCalledWith('olivia');
    expect(fixture.componentInstance.profile()?.isFollowing).toBe(true);
    await fixture.componentInstance.toggleFollow();
    expect(unfollowUser).toHaveBeenCalledWith('olivia');
    expect(fixture.componentInstance.profile()?.isFollowing).toBe(false);
  });

  it('keeps the state and reports the error when following fails', async () => {
    followUser.mockRejectedValue(new Error('offline'));
    const page = (await loadPage()).componentInstance;
    await page.toggleFollow();
    expect(page.profile()?.isFollowing).toBe(false);
    expect(page.busy()).toBe(false);
    expect(error).toHaveBeenCalled();
  });

  it('offers no follow button on the own profile and explains an empty one', async () => {
    getProfile.mockResolvedValue(profile({ isSelf: true, wishlists: [] }));
    const element = (await loadPage()).nativeElement as HTMLElement;
    expect(element.querySelector('.profile ion-button')).toBeNull();
    expect(element.querySelector('.placeholder')).not.toBeNull();
  });
});
