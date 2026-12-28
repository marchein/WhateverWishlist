import { Component, Injectable, Input, OnInit, inject, signal } from '@angular/core';
import { IonButton, IonItem, IonLabel, IonList, IonSpinner, ModalController } from '@ionic/angular';
import { ApiService } from '../../core/api.service';
import { LocalDatePipe, TranslatePipe } from '../../core/i18n/i18n';
import type { Wishlist } from '../../core/models';
import { NotifyService } from '../../core/ui';

/** Dialog for choosing the list wishes are moved to; a new list can be created on the spot. */
@Component({
  selector: 'app-move-dialog',
  templateUrl: 'move-dialog.component.html',
  styleUrls: ['move-dialog.component.scss'],
  imports: [TranslatePipe, LocalDatePipe, IonButton, IonItem, IonLabel, IonList, IonSpinner],
})
export class MoveDialogComponent implements OnInit {
  // Plain @Inputs because Ionic assigns modal componentProps as properties.
  /** The list the wishes are on now; it isn't offered. */
  @Input({ required: true }) sourceId!: string;
  @Input({ required: true }) count!: number;

  private readonly api = inject(ApiService);
  private readonly modals = inject(ModalController);
  private readonly notify = inject(NotifyService);

  /** null while loading. */
  readonly lists = signal<Wishlist[] | null>(null);
  readonly newTitle = signal('');
  readonly busy = signal(false);

  async ngOnInit(): Promise<void> {
    try {
      this.lists.set((await this.api.listWishlists()).filter((list) => list.id !== this.sourceId));
    } catch (error) {
      await this.notify.error(error);
      this.cancel();
    }
  }

  choose(list: Wishlist): void {
    void this.modals.dismiss(list, 'chosen');
  }

  async createAndChoose(): Promise<void> {
    const title = this.newTitle().trim();
    if (!title || this.busy()) return;
    this.busy.set(true);
    try {
      this.choose(await this.api.createWishlist({ title, description: null, eventDate: null, isPublic: false }));
    } catch (error) {
      await this.notify.error(error);
    } finally {
      this.busy.set(false);
    }
  }

  cancel(): void {
    void this.modals.dismiss(null, 'cancel');
  }
}

@Injectable({ providedIn: 'root' })
export class MoveDialog {
  private readonly modals = inject(ModalController);

  /** The list the user picked, or null when they cancelled. */
  async chooseTarget(sourceId: string, count: number): Promise<Wishlist | null> {
    const modal = await this.modals.create({
      component: MoveDialogComponent,
      componentProps: { sourceId, count },
      cssClass: 'compact-dialog',
    });
    await modal.present();
    const { data, role } = await modal.onDidDismiss<Wishlist>();
    return role === 'chosen' && data ? data : null;
  }
}
