import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { ActionSheetController, AlertController, IonButton, IonModal, ModalController, NavController } from '@ionic/angular';
import { addIcons } from 'ionicons';
import { add, close, copyOutline, ellipsisVertical, eyeOffOutline, eyeOutline, giftOutline, shareSocialOutline } from 'ionicons/icons';
import { MoveDialog } from '../../components/move-dialog/move-dialog.component';
import { ApiService } from '../../core/api.service';
import type { WishlistWithItems } from '../../core/models';
import { ItemLinks } from '../../core/item-links';
import { NotifyService } from '../../core/ui';
import { WishlistDetailPage } from './wishlist-detail.page';

describe('Owner editing at the canonical share address', () => {
  const wishlist: WishlistWithItems = {
    id: 'list-id', title: 'Birthday', description: null, eventDate: null,
    shareToken: 'existing-token', createdAt: '', updatedAt: '', items: [], isPublic: false,
  };
  const getWishlist = vi.fn();
  const regenerateShareToken = vi.fn();
  const listFollowers = vi.fn();
  const removeFollower = vi.fn();
  const moveItems = vi.fn();
  const chooseTarget = vi.fn();
  const alertCreate = vi.fn();
  const updateWishlist = vi.fn();
  const alertDismiss = vi.fn();
  const menuChoice = vi.fn();
  const navigateRoot = vi.fn();
  const modalCreate = vi.fn();
  const error = vi.fn();
  const success = vi.fn();
  const systemShare = vi.fn();
  const writeText = vi.fn();

  beforeEach(() => {
    addIcons({ add, close, copyOutline, ellipsisVertical, eyeOffOutline, eyeOutline, giftOutline, shareSocialOutline });
    getWishlist.mockReset().mockResolvedValue(wishlist);
    regenerateShareToken.mockReset().mockResolvedValue({ ...wishlist, shareToken: 'new-token' });
    updateWishlist.mockReset().mockResolvedValue(wishlist);
    navigateRoot.mockReset();
    listFollowers.mockReset().mockResolvedValue([
      { userId: 'fred', displayName: 'Fred', followedAt: '2026-02-01T10:00:00.000Z' },
      { userId: 'gina', displayName: 'Gina', followedAt: '2026-02-02T10:00:00.000Z' },
    ]);
    moveItems.mockReset().mockImplementation(async (_id: string, ids: string[]) => ({ moved: ids.length }));
    chooseTarget.mockReset().mockResolvedValue({ id: 'birthday', title: 'Birthday' });
    success.mockReset();
    removeFollower.mockReset().mockResolvedValue(undefined);
    alertDismiss.mockReset().mockResolvedValue({ role: 'confirm' });
    alertCreate.mockReset().mockImplementation(async () => ({ present: vi.fn(), onDidDismiss: alertDismiss }));
    menuChoice.mockReset().mockReturnValue('regenerate');
    modalCreate.mockReset().mockResolvedValue({
      present: vi.fn(), onWillDismiss: async () => ({ role: 'saved' }),
    });
    error.mockReset();
    systemShare.mockReset().mockResolvedValue(undefined);
    writeText.mockReset().mockResolvedValue(undefined);
    vi.stubGlobal('navigator', {
      language: 'en',
      share: systemShare,
      clipboard: { writeText },
    });
    TestBed.configureTestingModule({
      imports: [WishlistDetailPage],
      providers: [
        { provide: ApiService, useValue: { getWishlist, updateWishlist, regenerateShareToken, listFollowers, removeFollower, moveItems } },
        { provide: MoveDialog, useValue: { chooseTarget } },
        { provide: NavController, useValue: { navigateRoot, navigateBack: vi.fn() } },
        { provide: NotifyService, useValue: { error, success } },
        { provide: ModalController, useValue: { create: modalCreate } },
        {
          provide: ActionSheetController, useValue: {
            create: async () => ({ present: vi.fn(), onDidDismiss: async () => ({ data: menuChoice() }) }),
          },
        },
        {
          provide: AlertController, useValue: { create: alertCreate },
        },
      ],
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  async function createEditor(renderTemplate = false) {
    if (!renderTemplate) {
      TestBed.overrideComponent(WishlistDetailPage, { set: { template: '', imports: [] } });
    }
    const fixture = TestBed.createComponent(WishlistDetailPage);
    fixture.componentRef.setInput('id', wishlist.id);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('loads the owner API on mount and refreshes when the parent revisits', async () => {
    const fixture = await createEditor();
    expect(getWishlist).toHaveBeenCalledWith(wishlist.id);
    fixture.componentRef.setInput('revision', 1);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(getWishlist).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance.shareUrl()).toMatch(/\/s\/existing-token$/);
  });

  it('makes the list public and goes back when that fails', async () => {
    const page = (await createEditor()).componentInstance;
    expect(page.isPublic()).toBe(false);
    await page.setPublic(true);
    expect(updateWishlist).toHaveBeenCalledWith(wishlist.id, { isPublic: true });
    expect(page.isPublic()).toBe(true);
    expect(success).toHaveBeenCalledTimes(1);
    updateWishlist.mockRejectedValue(new Error('offline'));
    await page.setPublic(false);
    expect(page.isPublic()).toBe(true);
    expect(error).toHaveBeenCalledTimes(1);
  });

  it('shows wish notes and orders wishes like the guest view', async () => {
    const item = (id: string, createdAt: string, priority: number, notes: string | null) => ({
      id, wishlistId: wishlist.id, title: id, notes,       imageUrl: null, displayImageUrl: null, currency: null,
      priority, quantity: 1, links: [], createdAt, updatedAt: createdAt,
    });
    getWishlist.mockResolvedValue({
      ...wishlist,
      items: [item('old', '2026-01-01', 5, null), item('new', '2026-02-01', 1, 'Size M, blue')],
    });
    const fixture = await createEditor(true);
    const titles = () => [...fixture.nativeElement.querySelectorAll('ion-item h3')].map((el: Element) => el.textContent);
    expect(titles()).toEqual(['new', 'old']);
    expect(fixture.nativeElement.querySelector('ion-label p.notes')?.textContent).toContain('Size M, blue');
    fixture.componentInstance.setSort('priority');
    fixture.detectChanges();
    expect(titles()).toEqual(['old', 'new']);
  });

  it('opens the shop from the picture and the editor from the rest of the row', async () => {
    const wish = (id: string, displayImageUrl: string | null, links: string[]) => ({
      id, wishlistId: wishlist.id, title: id, notes: null, imageUrl: displayImageUrl, displayImageUrl, price: null,
      currency: null, priority: 3, quantity: 1, links, createdAt: id, updatedAt: id,
    });
    const open = vi.spyOn(TestBed.inject(ItemLinks), 'open').mockResolvedValue();
    getWishlist.mockResolvedValue({
      ...wishlist,
      items: [
        wish('c', 'https://shop.example/c.jpg', ['https://shop.example/c']),
        wish('b', 'https://shop.example/b.jpg', []),
        wish('a', null, ['https://shop.example/a']),
      ],
    });
    const fixture = await createEditor(true);
    const pictures = fixture.nativeElement.querySelectorAll('button.open-link');
    expect(pictures).toHaveLength(1);
    pictures[0].click();
    expect(open).toHaveBeenCalledWith(expect.objectContaining({ id: 'c' }));
    expect(modalCreate).not.toHaveBeenCalled();

    fixture.nativeElement.querySelector('.edit-wish').click();
    await fixture.whenStable();
    expect(modalCreate).toHaveBeenCalledTimes(1);
    fixture.nativeElement.querySelectorAll('.thumb')[1].click();
    await fixture.whenStable();
    expect(modalCreate).toHaveBeenCalledTimes(2);

    fixture.componentInstance.startSelecting();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('button.open-link')).toBeNull();
  });

  describe('moving several wishes', () => {
    const item = (id: string) => ({
      id, wishlistId: wishlist.id, title: id, notes: null, imageUrl: null, displayImageUrl: null, price: null,
      currency: null, priority: 3, quantity: 1, links: [], createdAt: id, updatedAt: id,
    });
    const withItems = (...ids: string[]) => ({ ...wishlist, items: ids.map(item) });

    it('ticks wishes instead of opening them and moves the ticked ones', async () => {
      getWishlist.mockResolvedValue(withItems('a', 'b', 'c'));
      const fixture = await createEditor(true);
      const page = fixture.componentInstance;
      expect(fixture.nativeElement.querySelector('ion-checkbox')).toBeNull();
      page.startSelecting();
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('ion-fab')).toBeNull();
      const boxes = fixture.debugElement.queryAll(By.css('ion-checkbox'));
      expect(boxes).toHaveLength(3);
      boxes[0].triggerEventHandler('ionChange', { detail: { checked: true }, target: { checked: true } });
      boxes[1].triggerEventHandler('ionChange', { detail: { checked: true }, target: { checked: true } });
      boxes[1].triggerEventHandler('ionChange', { detail: { checked: false }, target: { checked: false } });
      boxes[2].triggerEventHandler('ionChange', { detail: { checked: true }, target: { checked: true } });
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('.selection-count').textContent).toContain('2 selected');

      getWishlist.mockResolvedValue(withItems('b'));
      await page.moveSelected();
      expect(chooseTarget).toHaveBeenCalledWith(wishlist.id, 2);
      expect(moveItems).toHaveBeenCalledWith(wishlist.id, ['c', 'a'], 'birthday');
      expect(success).toHaveBeenCalledWith('2 wishes moved to “Birthday”.');
      expect(page.selecting()).toBe(false);
      expect(page.wishlist()?.items.map((entry) => entry.id)).toEqual(['b']);
    });

    it('selects and deselects everything', async () => {
      getWishlist.mockResolvedValue(withItems('a', 'b'));
      const page = (await createEditor()).componentInstance;
      page.startSelecting();
      page.toggleAll();
      expect([...page.selected()]).toEqual(['a', 'b']);
      page.toggleAll();
      expect(page.selected().size).toBe(0);
    });

    it('keeps the selection when the dialog is cancelled', async () => {
      getWishlist.mockResolvedValue(withItems('a'));
      chooseTarget.mockResolvedValue(null);
      const page = (await createEditor()).componentInstance;
      page.startSelecting();
      page.toggleAll();
      await page.moveSelected();
      expect(moveItems).not.toHaveBeenCalled();
      expect(page.selected().size).toBe(1);
    });

    it('reports a failed move and drops wishes that are gone from the selection', async () => {
      getWishlist.mockResolvedValue(withItems('a', 'b'));
      const failure = new Error('gone');
      moveItems.mockRejectedValue(failure);
      const page = (await createEditor()).componentInstance;
      page.startSelecting();
      page.toggleAll();
      getWishlist.mockResolvedValue(withItems('b'));
      await page.moveSelected();
      expect(error).toHaveBeenCalledWith(failure);
      expect(page.selecting()).toBe(true);
      expect([...page.selected()]).toEqual(['b']);
      expect(page.moving()).toBe(false);
    });
  });

  it('requests the guest preview from the toolbar and the menu', async () => {
    const fixture = await createEditor(true);
    const previews = vi.fn();
    fixture.componentInstance.preview.subscribe(previews);
    const button = fixture.debugElement.queryAll(By.css('ion-header ion-button'))
      .find((element) => element.nativeElement.getAttribute('aria-label') === 'Preview as guest');
    button!.triggerEventHandler('click');
    expect(previews).toHaveBeenCalledTimes(1);
  });

  it('keeps item editing and refresh-after-save working', async () => {
    const fixture = await createEditor();
    await fixture.componentInstance.openEditor();
    expect(modalCreate).toHaveBeenCalledWith(expect.objectContaining({
      componentProps: { wishlistId: wishlist.id, item: undefined },
    }));
    expect(getWishlist).toHaveBeenCalledTimes(2);
  });

  it('opens the regenerate dialog with followers kept by default and moves to the new address', async () => {
    const fixture = await createEditor();
    const page = fixture.componentInstance;
    page.keepFollowers.set(false);
    await page.openMenu();
    expect(page.regenerating()).toBe(true);
    expect(page.keepFollowers()).toBe(true);
    expect(regenerateShareToken).not.toHaveBeenCalled();

    await page.confirmRegenerate();
    expect(regenerateShareToken).toHaveBeenCalledWith(wishlist.id, true);
    expect(navigateRoot).toHaveBeenCalledWith(['/s', 'new-token']);
    expect(page.regenerating()).toBe(false);
  });

  it('removes followers when the toggle is switched off and explains the consequence', async () => {
    getWishlist.mockResolvedValue({ ...wishlist, followerCount: 2 });
    const fixture = await createEditor(true);
    const page = fixture.componentInstance;
    page.regenerateLink();
    fixture.detectChanges();
    const modal = fixture.debugElement.queryAll(By.directive(IonModal))
      .map((element) => element.componentInstance as IonModal)
      .find((instance) => (instance as unknown as { el: HTMLElement }).el.classList.contains('regenerate-dialog'))!;
    await modal.present();
    fixture.detectChanges();
    const hint = () => document.querySelector('#keep-followers-hint')?.textContent ?? '';
    expect(document.querySelector('ion-toggle.keep-followers')?.textContent).toContain('Keep followers');
    expect(document.querySelector('ion-toggle.keep-followers')?.textContent).toContain('2 followers');
    expect(hint()).toContain('automatically use the new link');

    page.keepFollowers.set(false);
    fixture.detectChanges();
    expect(hint()).toContain('All current followers are removed');
    await page.confirmRegenerate();
    expect(regenerateShareToken).toHaveBeenCalledWith(wishlist.id, false);
    await modal.dismiss();
  });

  it('keeps the dialog open and reports errors when regenerating fails', async () => {
    const failure = new Error('Offline');
    regenerateShareToken.mockRejectedValue(failure);
    const page = (await createEditor()).componentInstance;
    page.regenerateLink();
    await page.confirmRegenerate();
    expect(error).toHaveBeenCalledWith(failure);
    expect(page.regenerating()).toBe(true);
    expect(page.regenerateBusy()).toBe(false);
    expect(navigateRoot).not.toHaveBeenCalled();
  });

  it('shows followers and removes one after confirmation', async () => {
    getWishlist.mockResolvedValue({ ...wishlist, followerCount: 2 });
    const fixture = await createEditor(true);
    const page = fixture.componentInstance;
    expect(fixture.nativeElement.querySelector('.followers-button')?.textContent).toContain('2 followers');

    menuChoice.mockReturnValue('followers');
    await page.openMenu();
    expect(listFollowers).toHaveBeenCalledWith(wishlist.id);
    expect(page.showingFollowers()).toBe(true);
    expect(page.followers()?.map((follower) => follower.displayName)).toEqual(['Fred', 'Gina']);

    alertDismiss.mockResolvedValue({ role: 'cancel' });
    await page.removeFollower(page.followers()![0]!);
    expect(removeFollower).not.toHaveBeenCalled();

    alertDismiss.mockResolvedValue({ role: 'destructive' });
    await page.removeFollower(page.followers()![0]!);
    expect(removeFollower).toHaveBeenCalledWith(wishlist.id, 'fred');
    expect(page.followers()?.map((follower) => follower.displayName)).toEqual(['Gina']);
    expect(page.wishlist()?.followerCount).toBe(1);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.followers-button')?.textContent).toContain('1 follower');
  });

  it('opens the share dialog without immediately copying or invoking system sharing', async () => {
    const fixture = await createEditor();
    fixture.componentInstance.share();
    expect(fixture.componentInstance.sharing()).toBe(true);
    expect(writeText).not.toHaveBeenCalled();
    expect(systemShare).not.toHaveBeenCalled();
  });

  it('keeps sharing in the inline panel without a duplicate navigation-bar button', async () => {
    const fixture = await createEditor(true);
    const headerButtons = fixture.debugElement.queryAll(By.css('ion-header ion-button'));
    expect(headerButtons.map((element) => element.nativeElement.textContent.trim())).not.toContain('Share');
    const button = fixture.debugElement.queryAll(By.css('.share-panel ion-button'))
      .find((element) => element.nativeElement.textContent.trim() === 'Share');
    expect(button).toBeDefined();
    button!.triggerEventHandler('click');
    await fixture.whenStable();
    expect(fixture.componentInstance.sharing()).toBe(false);
    expect(writeText).not.toHaveBeenCalled();
    expect(systemShare).toHaveBeenCalledWith(expect.objectContaining({ url: fixture.componentInstance.shareUrl() }));
  });

  it('displays the canonical link inline with Copy and a supported system Share button', async () => {
    const fixture = await createEditor(true);
    const panel = fixture.nativeElement.querySelector('.share-panel');
    expect(panel).not.toBeNull();
    expect(panel.querySelector('ion-input').value).toBe(fixture.componentInstance.shareUrl());
    const buttons = fixture.debugElement.queryAll(By.css('.share-panel ion-button'));
    expect(buttons.map((button) => button.nativeElement.textContent.trim())).toEqual(['Copy link', 'Share']);
    buttons[0].triggerEventHandler('click');
    await fixture.whenStable();
    expect(writeText).toHaveBeenCalledWith(fixture.componentInstance.shareUrl());
    buttons[1].triggerEventHandler('click');
    await fixture.whenStable();
    expect(systemShare).toHaveBeenCalledWith(expect.objectContaining({ url: fixture.componentInstance.shareUrl() }));
  });

  it('keeps the inline link and Copy button but hides system Share when unsupported', async () => {
    vi.stubGlobal('navigator', { language: 'en', clipboard: { writeText } });
    const fixture = await createEditor(true);
    const panel = fixture.nativeElement.querySelector('.share-panel');
    expect(panel.querySelector('ion-input').value).toBe(fixture.componentInstance.shareUrl());
    expect(panel.querySelectorAll('ion-button')).toHaveLength(1);
    expect(panel.textContent).toContain('Copy link');
  });

  it('still opens the dialog on browsers without Web Share', async () => {
    vi.stubGlobal('navigator', { language: 'en', clipboard: { writeText } });
    const fixture = await createEditor();
    fixture.componentInstance.share();
    expect(fixture.componentInstance.sharing()).toBe(true);
    expect(fixture.componentInstance.systemSharingAvailable).toBe(false);
    expect(writeText).not.toHaveBeenCalled();
  });

  it('copies the existing canonical link only when explicitly requested', async () => {
    const fixture = await createEditor();
    fixture.componentInstance.share();
    await fixture.componentInstance.copyLink();
    expect(writeText).toHaveBeenCalledWith(fixture.componentInstance.shareUrl());
    expect(fixture.componentInstance.shareUrl()).toMatch(/\/s\/existing-token$/);
    expect(fixture.componentInstance.sharing()).toBe(true);
  });

  it('shares the same URL using the system when requested', async () => {
    const fixture = await createEditor();
    await fixture.componentInstance.shareUsingDevice();
    expect(systemShare).toHaveBeenCalledWith(expect.objectContaining({
      title: wishlist.title, url: fixture.componentInstance.shareUrl(),
    }));
    expect(writeText).not.toHaveBeenCalled();
  });

  it('keeps the dialog open on cancellation without copying or reporting an error', async () => {
    systemShare.mockRejectedValue(new DOMException('Canceled', 'AbortError'));
    const fixture = await createEditor();
    fixture.componentInstance.share();
    await fixture.componentInstance.shareUsingDevice();
    expect(fixture.componentInstance.sharing()).toBe(true);
    expect(error).not.toHaveBeenCalled();
    expect(writeText).not.toHaveBeenCalled();
  });

  it('reports real sharing errors and leaves manual copying available', async () => {
    const failure = new Error('Permission denied');
    systemShare.mockRejectedValue(failure);
    const fixture = await createEditor();
    fixture.componentInstance.share();
    await fixture.componentInstance.shareUsingDevice();
    expect(error).toHaveBeenCalledWith(failure);
    expect(fixture.componentInstance.sharing()).toBe(true);
    expect(writeText).not.toHaveBeenCalled();
  });

  it('reports copying failures while keeping the link available for manual copying', async () => {
    writeText.mockRejectedValue(new Error('Clipboard unavailable'));
    const fixture = await createEditor();
    fixture.componentInstance.share();
    await fixture.componentInstance.copyLink();
    expect(error).toHaveBeenCalled();
    expect(fixture.componentInstance.sharing()).toBe(true);
  });
});
