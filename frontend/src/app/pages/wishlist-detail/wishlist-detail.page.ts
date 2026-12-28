import { Component, computed, inject, input, model, output, signal, type OnChanges, type SimpleChanges } from '@angular/core';
import {
  ActionSheetController,
  AlertController,
  IonBackButton,
  IonButton,
  IonButtons,
  IonCheckbox,
  IonContent,
  IonFab,
  IonFabButton,
  IonFooter,
  IonHeader,
  IonIcon,
  IonInput,
  IonItem,
  IonLabel,
  IonList,
  IonModal,
  IonSelect,
  IonSelectOption,
  IonSpinner,
  IonTitle,
  IonToggle,
  IonToolbar,
  ModalController,
  NavController,
} from '@ionic/angular';
import { NgTemplateOutlet } from '@angular/common';
import { environment } from '../../../environments/environment';
import { ItemEditorComponent } from '../../components/item-editor/item-editor.component';
import { MoveDialog } from '../../components/move-dialog/move-dialog.component';
import { PriorityStarsComponent } from '../../components/priority-stars.component';
import { ApiService } from '../../core/api.service';
import { I18nService, LocalDatePipe, PricePipe, TranslatePipe } from '../../core/i18n/i18n';
import type { Follower, Item, WishlistWithItems } from '../../core/models';
import { ItemLinks } from '../../core/item-links';
import { AssetUrlPipe, NotifyService } from '../../core/ui';
import { SORT_OPTIONS, sortItems, type Sort } from '../shared-wishlist/sort-items';

/** The owner's view of one wishlist. Intentionally shows nothing about purchases. */
@Component({
  selector: 'app-wishlist-detail',
  templateUrl: 'wishlist-detail.page.html',
  styleUrls: ['wishlist-detail.page.scss'],
  imports: [
    NgTemplateOutlet,
    LocalDatePipe,
    TranslatePipe,
    AssetUrlPipe,
    PricePipe,
    PriorityStarsComponent,
    IonHeader,
    IonToolbar,
    IonButtons,
    IonBackButton,
    IonTitle,
    IonButton,
    IonIcon,
    IonInput,
    IonContent,
    IonList,
    IonModal,
    IonItem,
    IonLabel,
    IonSelect,
    IonSelectOption,
    IonSpinner,
    IonToggle,
    IonFab,
    IonFabButton,
    IonFooter,
    IonCheckbox,
  ],
})
export class WishlistDetailPage implements OnChanges {
  private readonly api = inject(ApiService);
  private readonly modals = inject(ModalController);
  private readonly alerts = inject(AlertController);
  private readonly actionSheets = inject(ActionSheetController);
  private readonly nav = inject(NavController);
  private readonly notify = inject(NotifyService);
  private readonly i18n = inject(I18nService);
  private readonly moveDialog = inject(MoveDialog);
  protected readonly links = inject(ItemLinks);

  /** Supplied only after the shared API confirms this viewer owns the list. */
  readonly id = input.required<string>();
  readonly revision = input(0);
  /** Shown until the list has loaded. */
  readonly knownTitle = input<string>();
  /** Shared with the guest preview so both views list wishes in the same order. */
  readonly sort = model<Sort>('newest');
  /** Asks the parent to show the list the way guests see it, still without purchases. */
  readonly preview = output<void>();
  protected readonly sortOptions = SORT_OPTIONS;
  readonly wishlist = signal<WishlistWithItems | null>(null);
  readonly isPublic = signal(false);
  readonly visibilityBusy = signal(false);
  readonly sharing = signal(false);
  readonly showingFollowers = signal(false);
  readonly regenerating = signal(false);
  readonly keepFollowers = signal(true);
  readonly regenerateBusy = signal(false);
  readonly canDismissRegenerate = async (): Promise<boolean> => !this.regenerateBusy();
  /** null while the follower list is loading. */
  readonly followers = signal<Follower[] | null>(null);
  readonly systemSharingAvailable = typeof navigator.share === 'function';
  readonly shareUrl = computed(() => {
    const wishlist = this.wishlist();
    return wishlist ? `${environment.webBaseUrl || window.location.origin}/s/${wishlist.shareToken}` : '';
  });

  readonly sortedItems = computed(() => {
    const wishlist = this.wishlist();
    return wishlist ? sortItems(wishlist.items, this.sort(), this.i18n.locale(), false) : [];
  });

  /** Several wishes can be ticked and moved together. */
  readonly selecting = signal(false);
  readonly selected = signal<ReadonlySet<string>>(new Set());
  readonly moving = signal(false);
  readonly allSelected = computed(() => {
    const count = this.wishlist()?.items.length ?? 0;
    return count > 0 && this.selected().size === count;
  });

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['id']) this.stopSelecting();
    void this.load();
  }

  async load(): Promise<void> {
    try {
      const wishlist = await this.api.getWishlist(this.id());
      this.wishlist.set(wishlist);
      this.isPublic.set(wishlist.isPublic);
      // Wishes removed meanwhile (e.g. on another device) can't be moved any more.
      this.selected.update((ids) => new Set(wishlist.items.filter((item) => ids.has(item.id)).map((item) => item.id)));
      if (!wishlist.items.length) this.stopSelecting();
    } catch (error) {
      await this.notify.error(error);
      await this.nav.navigateBack('/wishlists');
    }
  }

  async openEditor(item?: Item): Promise<void> {
    const modal = await this.modals.create({
      component: ItemEditorComponent,
      componentProps: { wishlistId: this.id(), item },
    });
    await modal.present();
    const { role } = await modal.onWillDismiss();
    if (role === 'saved' || role === 'deleted' || role === 'moved') await this.load();
  }

  startSelecting(): void {
    this.selected.set(new Set());
    this.selecting.set(true);
  }

  stopSelecting(): void {
    this.selecting.set(false);
    this.selected.set(new Set());
  }

  setSelected(item: Item, checked: boolean): void {
    this.selected.update((ids) => {
      const next = new Set(ids);
      if (checked) next.add(item.id);
      else next.delete(item.id);
      return next;
    });
  }

  toggleAll(): void {
    this.selected.set(this.allSelected() ? new Set() : new Set(this.wishlist()?.items.map((item) => item.id)));
  }

  async moveSelected(): Promise<void> {
    const ids = [...this.selected()];
    if (!ids.length || this.moving()) return;
    const target = await this.moveDialog.chooseTarget(this.id(), ids.length);
    if (!target) return;
    this.moving.set(true);
    try {
      const { moved } = await this.api.moveItems(this.id(), ids, target.id);
      this.stopSelecting();
      await this.notify.success(this.i18n.t('move.done', { count: moved, title: target.title }));
    } catch (error) {
      await this.notify.error(error);
    } finally {
      this.moving.set(false);
    }
    // Also after an error: a wish that no longer exists should disappear from the selection.
    await this.load();
  }

  async setPublic(isPublic: boolean): Promise<void> {
    const wishlist = this.wishlist();
    if (!wishlist || this.visibilityBusy() || isPublic === this.isPublic()) return;
    this.isPublic.set(isPublic);
    this.visibilityBusy.set(true);
    try {
      await this.api.updateWishlist(wishlist.id, { isPublic });
      await this.notify.success(
        this.i18n.t(isPublic ? 'visibility.nowPublic' : 'visibility.nowPrivate', { title: wishlist.title }),
      );
    } catch (error) {
      this.isPublic.set(!isPublic);
      await this.notify.error(error);
    } finally {
      this.visibilityBusy.set(false);
    }
  }

  setSort(value: unknown): void {
    this.sort.set(SORT_OPTIONS.find((option) => option.value === value)?.value ?? 'newest');
  }

  share(): void {
    if (this.wishlist()) this.sharing.set(true);
  }

  async shareUsingDevice(): Promise<void> {
    const wishlist = this.wishlist();
    if (!wishlist) return;
    const url = this.shareUrl();
    const text = this.i18n.t('detail.shareText', { title: wishlist.title });
    try {
      if (!navigator.share) throw new Error('System sharing is not available');
      await navigator.share({ title: wishlist.title, text, url });
    } catch (error) {
      if ((error instanceof Error || error instanceof DOMException) && error.name === 'AbortError') return;
      await this.notify.error(error);
    }
  }

  async copyLink(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.shareUrl());
      await this.notify.success(this.i18n.t('detail.linkCopied'));
    } catch {
      await this.notify.error(this.i18n.t('detail.copyFailed'));
    }
  }

  async openMenu(): Promise<void> {
    const t = this.i18n.t.bind(this.i18n);
    const sheet = await this.actionSheets.create({
      buttons: [
        { text: t('detail.copyLink'), icon: 'copy-outline', data: 'copy' },
        { text: t('detail.menu.edit'), icon: 'create-outline', data: 'edit' },
        { text: t('detail.menu.preview'), icon: 'eye-outline', data: 'preview' },
        {
          text: t('detail.menu.followers', { count: this.wishlist()?.followerCount ?? 0 }),
          icon: 'people-outline',
          data: 'followers',
        },
        { text: t('detail.menu.regenerate'), icon: 'refresh-outline', data: 'regenerate' },
        { text: t('detail.menu.delete'), icon: 'trash-outline', role: 'destructive', data: 'delete' },
        { text: t('common.cancel'), role: 'cancel' },
      ],
    });
    await sheet.present();
    const { data } = await sheet.onDidDismiss<string>();
    if (data === 'copy') await this.copyLink();
    if (data === 'edit') await this.editDetails();
    if (data === 'preview') this.preview.emit();
    if (data === 'followers') await this.openFollowers();
    if (data === 'regenerate') this.regenerateLink();
    if (data === 'delete') await this.deleteList();
  }

  private async editDetails(): Promise<void> {
    const wishlist = this.wishlist()!;
    const t = this.i18n.t.bind(this.i18n);
    const alert = await this.alerts.create({
      header: t('detail.edit.header'),
      inputs: [
        { name: 'title', value: wishlist.title, placeholder: t('detail.edit.title'), attributes: { maxlength: 120 } },
        {
          name: 'description',
          type: 'textarea',
          value: wishlist.description ?? '',
          placeholder: t('detail.edit.description'),
        },
        { name: 'eventDate', type: 'date', value: wishlist.eventDate ?? '' },
      ],
      buttons: [
        { text: t('common.cancel'), role: 'cancel' },
        { text: t('common.save'), role: 'confirm' },
      ],
    });
    await alert.present();
    const { role, data } = await alert.onDidDismiss<{ values: { title: string; description: string; eventDate: string } }>();
    if (role !== 'confirm' || !data?.values.title.trim()) return;
    try {
      await this.api.updateWishlist(wishlist.id, {
        title: data.values.title.trim(),
        description: data.values.description.trim() || null,
        eventDate: data.values.eventDate || null,
      });
      await this.load();
    } catch (error) {
      await this.notify.error(error);
    }
  }

  /** Opens the dialog; followers are kept unless the owner switches the toggle off. */
  regenerateLink(): void {
    this.keepFollowers.set(true);
    this.regenerating.set(true);
  }

  async confirmRegenerate(): Promise<void> {
    if (this.regenerateBusy()) return;
    this.regenerateBusy.set(true);
    try {
      const wishlist = await this.api.regenerateShareToken(this.id(), this.keepFollowers());
      this.regenerating.set(false);
      await this.nav.navigateRoot(['/s', wishlist.shareToken]);
      await this.notify.success(this.i18n.t('detail.regenerate.done'));
    } catch (error) {
      await this.notify.error(error);
    } finally {
      this.regenerateBusy.set(false);
    }
  }

  async openFollowers(): Promise<void> {
    this.followers.set(null);
    this.showingFollowers.set(true);
    try {
      this.followers.set(await this.api.listFollowers(this.id()));
    } catch (error) {
      this.showingFollowers.set(false);
      await this.notify.error(error);
    }
  }

  async removeFollower(follower: Follower): Promise<void> {
    const t = this.i18n.t.bind(this.i18n);
    const alert = await this.alerts.create({
      header: t('detail.followers.removeHeader', { name: follower.displayName }),
      message: t('detail.followers.removeMessage'),
      buttons: [
        { text: t('common.cancel'), role: 'cancel' },
        { text: t('detail.followers.remove'), role: 'destructive' },
      ],
    });
    await alert.present();
    if ((await alert.onDidDismiss()).role !== 'destructive') return;
    try {
      await this.api.removeFollower(this.id(), follower.userId);
      this.followers.update((list) => list?.filter((entry) => entry.userId !== follower.userId) ?? null);
      this.wishlist.update(
        (wishlist) => wishlist && { ...wishlist, followerCount: Math.max(0, (wishlist.followerCount ?? 1) - 1) },
      );
    } catch (error) {
      await this.notify.error(error);
    }
  }

  private async deleteList(): Promise<void> {
    const alert = await this.alerts.create({
      header: this.i18n.t('detail.delete.header'),
      message: this.i18n.t('detail.delete.message'),
      buttons: [
        { text: this.i18n.t('common.cancel'), role: 'cancel' },
        { text: this.i18n.t('common.delete'), role: 'destructive' },
      ],
    });
    await alert.present();
    if ((await alert.onDidDismiss()).role !== 'destructive') return;
    try {
      await this.api.deleteWishlist(this.id());
      await this.nav.navigateRoot('/wishlists');
    } catch (error) {
      await this.notify.error(error);
    }
  }
}
