import { TestBed } from '@angular/core/testing';
import { AlertController, ModalController } from '@ionic/angular';
import { ApiService } from '../../core/api.service';
import type { Item, Wishlist } from '../../core/models';
import { NotifyService } from '../../core/ui';
import { ItemEditorComponent } from '../item-editor/item-editor.component';
import { MoveDialog, MoveDialogComponent } from './move-dialog.component';

const list = (id: string, title: string): Wishlist => ({
  id, title, description: null, eventDate: null, shareToken: id, itemCount: 1, isPublic: false, createdAt: '', updatedAt: '',
});

describe('Moving wishes', () => {
  const listWishlists = vi.fn();
  const createWishlist = vi.fn();
  const updateItem = vi.fn();
  const moveItems = vi.fn();
  const dismiss = vi.fn();
  const error = vi.fn();
  const success = vi.fn();
  const chooseTarget = vi.fn();

  beforeEach(() => {
    vi.stubGlobal('navigator', { language: 'en' });
    listWishlists.mockReset().mockResolvedValue([list('xmas', 'Christmas'), list('bday', 'Birthday')]);
    createWishlist.mockReset().mockResolvedValue(list('new', 'Easter'));
    updateItem.mockReset().mockResolvedValue({});
    moveItems.mockReset().mockResolvedValue({ moved: 1 });
    for (const mock of [dismiss, error, success]) mock.mockReset();
    chooseTarget.mockReset().mockResolvedValue(list('bday', 'Birthday'));
    TestBed.configureTestingModule({
      providers: [
        { provide: ApiService, useValue: { listWishlists, createWishlist, updateItem, moveItems } },
        { provide: ModalController, useValue: { dismiss } },
        { provide: AlertController, useValue: {} },
        { provide: NotifyService, useValue: { error, success } },
      ],
    });
  });

  afterEach(() => vi.unstubAllGlobals());

  async function createDialog() {
    const fixture = TestBed.createComponent(MoveDialogComponent);
    fixture.componentInstance.sourceId = 'xmas';
    fixture.componentInstance.count = 2;
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('offers every other list and returns the chosen one', async () => {
    const fixture = await createDialog();
    expect(fixture.nativeElement.querySelector('h2').textContent).toBe('Move 2 wishes');
    const items = fixture.nativeElement.querySelectorAll('ion-item');
    expect([...items].map((el: Element) => el.querySelector('h3')?.textContent)).toEqual(['Birthday']);
    items[0].click();
    expect(dismiss).toHaveBeenCalledWith(expect.objectContaining({ id: 'bday' }), 'chosen');
  });

  it('creates a new list as the target', async () => {
    listWishlists.mockResolvedValue([list('xmas', 'Christmas')]);
    const fixture = await createDialog();
    expect(fixture.nativeElement.textContent).toContain("You don't have another wishlist yet");
    await fixture.componentInstance.createAndChoose();
    expect(createWishlist).not.toHaveBeenCalled();
    fixture.componentInstance.newTitle.set('  Easter ');
    await fixture.componentInstance.createAndChoose();
    expect(createWishlist).toHaveBeenCalledWith({ title: 'Easter', description: null, eventDate: null, isPublic: false });
    expect(dismiss).toHaveBeenCalledWith(expect.objectContaining({ id: 'new' }), 'chosen');
  });

  describe('from the editor', () => {
    function createEditor() {
      TestBed.overrideProvider(MoveDialog, { useValue: { chooseTarget } });
      TestBed.overrideComponent(ItemEditorComponent, { set: { template: '', imports: [] } });
      const editor = TestBed.createComponent(ItemEditorComponent).componentInstance;
      editor.wishlistId = 'xmas';
      editor.item = {
        id: 'drone', wishlistId: 'xmas', title: 'Drone', notes: null, imageUrl: null, displayImageUrl: null,
        price: null, currency: null, priority: 3, quantity: 1, links: [], createdAt: '', updatedAt: '',
      } satisfies Item;
      editor.ngOnInit();
      return editor;
    }

    it('saves changes made in the form, then moves the wish', async () => {
      const editor = createEditor();
      editor.form.controls.title.setValue('Big drone');
      await editor.move();
      expect(updateItem).toHaveBeenCalledWith('xmas', 'drone', expect.objectContaining({ title: 'Big drone' }));
      expect(moveItems).toHaveBeenCalledWith('xmas', ['drone'], 'bday');
      expect(dismiss).toHaveBeenCalledWith(editor.item, 'moved');
      expect(success).toHaveBeenCalledWith('1 wish moved to “Birthday”.');
    });

    it('changes nothing when no list was chosen or the form is invalid', async () => {
      const editor = createEditor();
      chooseTarget.mockResolvedValue(null);
      await editor.move();
      editor.form.controls.title.setValue('');
      await editor.move();
      expect(chooseTarget).toHaveBeenCalledTimes(1);
      expect(updateItem).not.toHaveBeenCalled();
      expect(moveItems).not.toHaveBeenCalled();
    });
  });
});
