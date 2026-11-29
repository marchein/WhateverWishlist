import { Location } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { DomSanitizer } from '@angular/platform-browser';
import {
  IonBackButton,
  IonButton,
  IonButtons,
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonList,
  IonRadio,
  IonRadioGroup,
  IonSpinner,
  IonTitle,
  IonToolbar,
  ModalController,
  NavController,
  type ViewWillEnter,
} from '@ionic/angular';
import { ItemEditorComponent } from '../../components/item-editor/item-editor.component';
import { ApiService } from '../../core/api.service';
import { AuthService } from '../../core/auth.service';
import { I18nService, PricePipe, TranslatePipe } from '../../core/i18n/i18n';
import type { Item, ItemInput, ScrapeResult, Wishlist } from '../../core/models';
import { ADD_PATH, bookmarkletUrl, parseAddRequest, scrapeInput, type AddRequest } from '../../core/page-capture';
import { AssetUrlPipe, HostnamePipe, NotifyService } from '../../core/ui';

/** Survives the detour through the login page; sessionStorage keeps it to this tab. */
const PENDING_KEY = 'wishlist.pendingAdd';
const LAST_LIST_KEY = 'wishlist.lastAddList';

interface Pending {
  request: AddRequest;
  /** Opened by the bookmarklet in a new tab, which may close itself again afterwards. */
  canClose: boolean;
}

function readPending(): Pending | null {
  try {
    const value = JSON.parse(sessionStorage.getItem(PENDING_KEY) ?? 'null') as Pending | null;
    return value && typeof value === 'object' && value.request ? value : null;
  } catch {
    return null;
  }
}

function writePending(pending: Pending | null): void {
  try {
    if (pending) sessionStorage.setItem(PENDING_KEY, JSON.stringify(pending));
    else sessionStorage.removeItem(PENDING_KEY);
  } catch {
    // A full or blocked storage only costs the login detour.
  }
}

/**
 * Target of the "Add to wishlist" bookmarklet (and the installed web app's share target): reads the
 * page, lets the user pick a list and adds the wish with one tap. Opened without a page it explains
 * how to set up the bookmarklet.
 */
@Component({
  selector: 'app-add',
  templateUrl: 'add.page.html',
  styleUrls: ['add.page.scss'],
  imports: [
    TranslatePipe,
    PricePipe,
    AssetUrlPipe,
    HostnamePipe,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonBackButton,
    IonButton,
    IonContent,
    IonIcon,
    IonList,
    IonItem,
    IonRadioGroup,
    IonRadio,
    IonSpinner,
  ],
})
export class AddPage implements ViewWillEnter {
  private readonly api = inject(ApiService);
  private readonly auth = inject(AuthService);
  private readonly nav = inject(NavController);
  private readonly modals = inject(ModalController);
  private readonly notify = inject(NotifyService);
  private readonly i18n = inject(I18nService);
  private readonly location = inject(Location);

  readonly bookmarklet = bookmarkletUrl(window.location.origin);
  /** Angular would otherwise neutralize the javascript: link. */
  readonly bookmarkletHref = inject(DomSanitizer).bypassSecurityTrustUrl(this.bookmarklet);

  readonly request = signal<AddRequest | null>(null);
  readonly canClose = signal(false);
  readonly result = signal<ScrapeResult | null>(null);
  readonly reading = signal(false);
  readonly lists = signal<Wishlist[] | null>(null);
  readonly selectedId = signal<string | null>(null);
  readonly saving = signal(false);
  readonly added = signal<{ wishlist: Wishlist; item: Item } | null>(null);
  readonly imageFailed = signal(false);

  /** What the wish is called when the page gave no title: the shared text or the shop's address. */
  readonly title = computed(() => {
    const request = this.request();
    const found = this.result()?.title?.trim();
    if (found) return found.slice(0, 300);
    if (request?.text) return request.text.slice(0, 300);
    const url = this.link();
    if (!url) return '';
    try {
      return new URL(url).hostname.replace(/^www\./, '');
    } catch {
      return '';
    }
  });
  readonly link = computed(() => this.result()?.url ?? this.request()?.url ?? null);
  readonly selected = computed(() => this.lists()?.find((list) => list.id === this.selectedId()) ?? null);

  ionViewWillEnter(): void {
    void this.start();
  }

  async start(): Promise<void> {
    const fromUrl = parseAddRequest(window.location.search, window.location.hash);
    if (fromUrl) {
      const canClose = !!window.opener;
      // The shop page must not be reachable from here, and the long address shouldn't stay in history.
      if (canClose) window.opener = null;
      writePending({ request: fromUrl, canClose });
      this.location.replaceState(ADD_PATH);
    }
    const pending = readPending();
    this.request.set(pending?.request ?? null);
    this.canClose.set(pending?.canClose ?? false);
    this.added.set(null);
    this.result.set(null);
    if (!pending) return;

    if (!this.auth.isLoggedIn()) {
      await this.nav.navigateRoot(['/login'], { queryParams: { returnUrl: ADD_PATH } });
      return;
    }
    await Promise.all([this.read(pending.request), this.loadLists()]);
  }

  private async read(request: AddRequest): Promise<void> {
    const input = scrapeInput(request);
    if (!input) return;
    this.reading.set(true);
    try {
      const page = request.url && request.page ? { url: request.url, html: request.page } : undefined;
      this.result.set(await this.api.scrape(input, page));
    } catch (error) {
      await this.notify.error(error);
    } finally {
      this.reading.set(false);
    }
  }

  private async loadLists(): Promise<void> {
    try {
      const lists = await this.api.listWishlists();
      this.lists.set(lists);
      const last = localStorage.getItem(LAST_LIST_KEY);
      this.selectedId.set(lists.find((list) => list.id === last)?.id ?? lists[0]?.id ?? null);
    } catch (error) {
      this.lists.set([]);
      await this.notify.error(error);
    }
  }

  select(value: unknown): void {
    if (typeof value === 'string') this.selectedId.set(value);
  }

  /** The wish as it would be added right away. */
  itemInput(): ItemInput {
    const result = this.result();
    const link = this.link();
    return {
      title: this.title(),
      notes: null,
      imageUrl: result?.image ?? null,
      price: result?.price ?? null,
      currency: result?.price != null ? (result.currency ?? 'EUR') : null,
      priority: 3,
      quantity: 1,
      links: link ? [link] : [],
    };
  }

  async add(): Promise<void> {
    const wishlist = this.selected();
    if (!wishlist || this.saving() || this.reading()) return;
    if (!this.title()) {
      await this.edit();
      return;
    }
    this.saving.set(true);
    try {
      this.finish(wishlist, await this.api.createItem(wishlist.id, this.itemInput()));
    } catch (error) {
      await this.notify.error(error);
    } finally {
      this.saving.set(false);
    }
  }

  /** Opens the regular editor, filled in with what was found. */
  async edit(): Promise<void> {
    const wishlist = this.selected();
    if (!wishlist) return;
    const request = this.request();
    const prefill: ScrapeResult = this.result() ?? {
      input: request ? scrapeInput(request) : '',
      url: this.link(),
      finalUrl: null,
      status: 'failed',
      title: this.title() || null,
      image: null,
      price: null,
      currency: null,
      siteName: null,
      sources: {},
      messages: [],
    };
    const modal = await this.modals.create({
      component: ItemEditorComponent,
      componentProps: { wishlistId: wishlist.id, prefill },
    });
    await modal.present();
    const { data, role } = await modal.onWillDismiss<Item>();
    if (role === 'saved' && data) this.finish(wishlist, data);
  }

  private finish(wishlist: Wishlist, item: Item): void {
    localStorage.setItem(LAST_LIST_KEY, wishlist.id);
    writePending(null);
    this.added.set({ wishlist, item });
  }

  async openList(): Promise<void> {
    const added = this.added();
    if (added) await this.nav.navigateRoot(['/s', added.wishlist.shareToken]);
  }

  backToShop(): void {
    window.close();
  }

  async createList(): Promise<void> {
    await this.nav.navigateRoot('/wishlists');
  }

  async copyBookmarklet(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.bookmarklet);
      await this.notify.success(this.i18n.t('add.setup.copied'));
    } catch {
      await this.notify.error(this.i18n.t('add.setup.copyFailed'));
    }
  }

  /** Clicking the bookmarklet here would only add this page; it belongs in the bookmarks bar. */
  async explainDrag(event: Event): Promise<void> {
    event.preventDefault();
    await this.notify.success(this.i18n.t('add.setup.dragHint'));
  }
}
