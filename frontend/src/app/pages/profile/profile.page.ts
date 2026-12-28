import { Component, computed, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import {
  IonBackButton,
  IonButton,
  IonButtons,
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonLabel,
  IonList,
  IonRefresher,
  IonRefresherContent,
  IonRouterLink,
  IonSpinner,
  IonTitle,
  IonToolbar,
  type RefresherCustomEvent,
  type ViewWillEnter,
} from '@ionic/angular';
import { ApiService } from '../../core/api.service';
import { I18nService, LocalDatePipe, TranslatePipe } from '../../core/i18n/i18n';
import type { UserProfile } from '../../core/models';
import { RecentService } from '../../core/recent.service';
import { NotifyService } from '../../core/ui';

/** Someone's public wishlists, plus their private ones the viewer already follows. */
@Component({
  selector: 'app-profile',
  templateUrl: 'profile.page.html',
  styleUrls: ['profile.page.scss'],
  imports: [
    LocalDatePipe,
    TranslatePipe,
    RouterLink,
    IonRouterLink,
    IonHeader,
    IonToolbar,
    IonTitle,
    IonButtons,
    IonBackButton,
    IonButton,
    IonIcon,
    IonContent,
    IonRefresher,
    IonRefresherContent,
    IonList,
    IonItem,
    IonLabel,
    IonSpinner,
  ],
})
export class ProfilePage implements ViewWillEnter {
  private readonly api = inject(ApiService);
  private readonly notify = inject(NotifyService);
  private readonly i18n = inject(I18nService);
  private readonly recent = inject(RecentService);

  /** Bound from the :id route parameter. */
  readonly id = input.required<string>();
  private readonly loaded = signal<UserProfile | null>(null);
  /** What the start page already knew is shown from the first frame, until the current state arrives. */
  readonly profile = computed(() => this.loaded() ?? this.recent.profile(this.id()));
  readonly name = computed(() => this.profile()?.displayName ?? this.recent.name(this.id()));
  readonly failed = signal(false);
  readonly busy = signal(false);

  ionViewWillEnter(): void {
    void this.load();
  }

  async load(event?: RefresherCustomEvent): Promise<void> {
    try {
      this.show(await this.api.getProfile(this.id()));
      this.failed.set(false);
    } catch (error) {
      this.failed.set(true);
      await this.notify.error(error);
    } finally {
      await event?.target.complete();
    }
  }

  async toggleFollow(): Promise<void> {
    const current = this.profile();
    if (!current || current.isSelf || this.busy()) return;
    this.busy.set(true);
    try {
      const { isFollowing } = current.isFollowing
        ? await this.api.unfollowUser(current.id)
        : await this.api.followUser(current.id);
      this.show({ ...(this.profile() ?? current), isFollowing });
      await this.notify.success(
        this.i18n.t(isFollowing ? 'profile.followed' : 'profile.unfollowed', { name: current.displayName }),
      );
    } catch (error) {
      await this.notify.error(error);
    } finally {
      this.busy.set(false);
    }
  }

  private show(profile: UserProfile): void {
    this.loaded.set(profile);
    this.recent.rememberProfile(profile);
  }
}
