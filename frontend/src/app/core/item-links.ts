import { Injectable, inject } from '@angular/core';
import { AlertController } from '@ionic/angular';
import { I18nService } from './i18n/i18n';

/** Names each link by its shop; links to the same shop also show what differs, e.g. "shop.com/red". */
export function linkLabels(links: string[]): string[] {
  const parsed = links.map((link) => {
    try {
      const url = new URL(link);
      const host = url.hostname.replace(/^www\./, '');
      return { host, full: host + (url.pathname + url.search).replace(/\/$/, '') };
    } catch {
      return { host: link, full: link };
    }
  });
  return parsed.map(({ host, full }) => {
    if (parsed.filter((other) => other.host === host).length === 1) return host;
    // The end of an address tells products apart; shops often start them all the same way.
    return full.length > 45 ? `${host}/…${full.slice(-20)}` : full;
  });
}

/** Opens a wish's shop page from its picture; with several links the user picks one. */
@Injectable({ providedIn: 'root' })
export class ItemLinks {
  private readonly alerts = inject(AlertController);
  private readonly i18n = inject(I18nService);

  async open(item: { title: string; links: string[] }): Promise<void> {
    const { links } = item;
    if (links.length <= 1) {
      if (links[0]) this.openTab(links[0]);
      return;
    }
    const labels = linkLabels(links);
    const alert = await this.alerts.create({
      header: this.i18n.t('links.choose'),
      subHeader: item.title,
      cssClass: 'links-alert',
      buttons: [
        // Opened right in the click handler; browsers block new tabs that open later.
        ...links.map((link, index) => ({ text: labels[index]!, handler: () => this.openTab(link) })),
        { text: this.i18n.t('common.cancel'), role: 'cancel' },
      ],
    });
    await alert.present();
  }

  private openTab(link: string): void {
    window.open(link, '_blank', 'noopener,noreferrer');
  }
}
