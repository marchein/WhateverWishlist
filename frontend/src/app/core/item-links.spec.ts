import { TestBed } from '@angular/core/testing';
import { AlertController } from '@ionic/angular';
import { I18nService } from './i18n/i18n';
import { ItemLinks, linkLabels } from './item-links';

describe('Links behind a wish picture', () => {
  const create = vi.fn();
  const open = vi.fn();
  let links: ItemLinks;

  beforeEach(() => {
    vi.stubGlobal('navigator', { language: 'en' });
    open.mockReset();
    vi.spyOn(window, 'open').mockImplementation(open);
    create.mockReset().mockResolvedValue({ present: vi.fn() });
    TestBed.configureTestingModule({ providers: [{ provide: AlertController, useValue: { create } }] });
    // A language stored by another test file would win over the browser's.
    TestBed.inject(I18nService).setLanguage('en');
    links = TestBed.inject(ItemLinks);
  });

  afterEach(() => {
    localStorage.removeItem('wishlist.language');
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('opens a single link directly', async () => {
    await links.open({ title: 'Lamp', links: ['https://www.shop.com/lamp'] });
    expect(open).toHaveBeenCalledWith('https://www.shop.com/lamp', '_blank', 'noopener,noreferrer');
    expect(create).not.toHaveBeenCalled();
  });

  it('lets the user choose between several links', async () => {
    await links.open({ title: 'Lamp', links: ['https://www.shop.com/lamp', 'https://other.de/x'] });
    expect(open).not.toHaveBeenCalled();
    const { buttons, subHeader } = create.mock.calls[0]![0];
    expect(subHeader).toBe('Lamp');
    expect(buttons.map((button: { text: string }) => button.text)).toEqual(['shop.com', 'other.de', 'Cancel']);
    buttons[1].handler();
    expect(open).toHaveBeenCalledWith('https://other.de/x', '_blank', 'noopener,noreferrer');
  });

  it('does nothing without a link', async () => {
    await links.open({ title: 'Lamp', links: [] });
    expect(open).not.toHaveBeenCalled();
    expect(create).not.toHaveBeenCalled();
  });

  it('tells links to the same shop apart', () => {
    expect(linkLabels(['https://shop.com/red', 'https://www.shop.com/blue/', 'https://a.de/1'])).toEqual([
      'shop.com/red', 'shop.com/blue', 'a.de',
    ]);
    const [one, two] = linkLabels([`https://shop.com/${'x'.repeat(80)}-1`, `https://shop.com/${'x'.repeat(80)}-2`]);
    expect(one).not.toBe(two);
    expect(one!.length).toBeLessThan(60);
  });
});
