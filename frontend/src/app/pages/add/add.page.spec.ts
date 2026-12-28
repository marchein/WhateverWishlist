import { Location } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { ModalController, NavController } from '@ionic/angular';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import type { Item, ScrapeResult, Wishlist } from '../../core/models';
import { NotifyService } from '../../core/ui';
import { AddPage } from './add.page';

describe('AddPage (bookmarklet target)', () => {
  const list = (id: string, title: string): Wishlist => ({
    isPublic: false,
    id, title, description: null, eventDate: null, shareToken: `token-${id}`, createdAt: '', updatedAt: '',
  });
  const scraped: ScrapeResult = {
    input: 'https://shop.example/lamp', url: 'https://shop.example/lamp', finalUrl: null, status: 'ok',
    title: 'Great Lamp', image: 'https://img.example/lamp.jpg', price: 49.9, currency: 'EUR', siteName: 'shop',
    sources: {}, messages: [],
  };
  const item = { id: 'item', title: 'Great Lamp' } as Item;

  const scrape = vi.fn();
  const listWishlists = vi.fn();
  const createItem = vi.fn();
  const navigateRoot = vi.fn();
  const replaceState = vi.fn();
  const modalCreate = vi.fn();
  const error = vi.fn();
  let loggedIn = true;

  function createPage(hash = '', search = ''): AddPage {
    window.history.replaceState(null, '', `/add${search}${hash}`);
    return TestBed.runInInjectionContext(() => new AddPage());
  }

  beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    for (const mock of [scrape, listWishlists, createItem, navigateRoot, replaceState, modalCreate, error]) mock.mockReset();
    loggedIn = true;
    scrape.mockResolvedValue(scraped);
    listWishlists.mockResolvedValue([list('a', 'Birthday'), list('b', 'Christmas')]);
    createItem.mockResolvedValue(item);
    TestBed.configureTestingModule({
      providers: [
        { provide: ApiService, useValue: { scrape, listWishlists, createItem } },
        { provide: AuthService, useValue: { isLoggedIn: () => loggedIn } },
        { provide: NavController, useValue: { navigateRoot } },
        { provide: ModalController, useValue: { create: modalCreate } },
        { provide: NotifyService, useValue: { error, success: vi.fn() } },
        { provide: Location, useValue: { replaceState } },
      ],
    });
  });

  it('explains the bookmarklet when opened directly', async () => {
    const page = createPage();
    await page.start();
    expect(page.request()).toBeNull();
    expect(page.bookmarklet.startsWith('javascript:')).toBe(true);
    expect(scrape).not.toHaveBeenCalled();
  });

  it('reads the captured page and adds the wish to the last used list with one tap', async () => {
    localStorage.setItem('wishlist.lastAddList', 'b');
    const page = createPage('#url=https%3A%2F%2Fshop.example%2Flamp&page=%3Ctitle%3ELamp%3C%2Ftitle%3E');
    await page.start();

    expect(replaceState).toHaveBeenCalledWith('/add');
    expect(scrape).toHaveBeenCalledWith('https://shop.example/lamp', {
      url: 'https://shop.example/lamp',
      html: '<title>Lamp</title>',
    });
    expect(page.selectedId()).toBe('b');

    await page.add();
    expect(createItem).toHaveBeenCalledWith('b', {
      title: 'Great Lamp',
      notes: null,
      imageUrl: 'https://img.example/lamp.jpg',
      price: 49.9,
      currency: 'EUR',
      priority: 3,
      quantity: 1,
      links: ['https://shop.example/lamp'],
    });
    expect(page.added()?.wishlist.id).toBe('b');
    expect(sessionStorage.getItem('wishlist.pendingAdd')).toBeNull();
  });

  it('keeps the captured page across the login', async () => {
    loggedIn = false;
    const page = createPage('#url=https%3A%2F%2Fshop.example%2Flamp&page=x');
    await page.start();
    expect(navigateRoot).toHaveBeenCalledWith(['/login'], { queryParams: { returnUrl: '/add' } });
    expect(scrape).not.toHaveBeenCalled();

    loggedIn = true;
    const afterLogin = createPage();
    await afterLogin.start();
    expect(afterLogin.request()?.url).toBe('https://shop.example/lamp');
    expect(scrape).toHaveBeenCalledWith('https://shop.example/lamp', { url: 'https://shop.example/lamp', html: 'x' });
  });

  it('still adds the link when the page could not be read', async () => {
    scrape.mockRejectedValue(new Error('offline'));
    const page = createPage('', '?text=Nice%20lamp&url=https://shop.example/lamp');
    await page.start();
    expect(error).toHaveBeenCalled();
    expect(page.itemInput()).toMatchObject({ title: 'Nice lamp', links: ['https://shop.example/lamp'], price: null });
  });

  it('hands what was found to the editor', async () => {
    const present = vi.fn();
    modalCreate.mockResolvedValue({ present, onWillDismiss: async () => ({ data: item, role: 'saved' }) });
    const page = createPage('#url=https%3A%2F%2Fshop.example%2Flamp');
    await page.start();
    await page.edit();
    expect(modalCreate).toHaveBeenCalledWith(
      expect.objectContaining({ componentProps: { wishlistId: 'a', prefill: scraped } }),
    );
    expect(page.added()?.item).toBe(item);
  });
});
