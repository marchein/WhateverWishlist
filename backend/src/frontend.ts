import { existsSync, readFileSync } from 'node:fs';
import path from 'node:path';
import compression from 'compression';
import express, { Router, type Request, type Response } from 'express';
import { smartBannerFor, type IosAppConfig } from './app-links.js';
import type { DB } from './db.js';
import { shareLinkPreview } from './routes/shared.js';

/** Paths that belong to the API and are never answered with the web app. */
const SERVER_PATHS = /^\/(?:api|uploads|_cache|\.well-known)(?:\/|$)/;
const SHARE_PAGE = /^\/s\/([A-Za-z0-9_-]{8,64})\/?$/;
/** Angular names its bundles by content hash, so they never change under the same name. */
const HASHED_ASSET = /\.(?:js|css)$/;

export interface FrontendOptions {
  /** The built web app (frontend/www). */
  dir: string;
  db: DB;
  ios: IosAppConfig;
  publicUrl: string | undefined;
}

/**
 * Serves the web app from the API server (all-in-one image): static files, index.html for every app
 * route, and on that page the tags crawlers and Safari only read without JavaScript – Open Graph tags on
 * share links (messenger previews) and the Smart App Banner. Replaces the nginx container.
 */
export function frontendRouter({ dir, db, ios, publicUrl }: FrontendOptions): Router {
  const indexFile = path.join(dir, 'index.html');
  if (!existsSync(indexFile)) throw new Error(`WEB_DIR has no index.html: ${dir}`);
  const indexHtml = readFileSync(indexFile, 'utf8');
  const [beforeHead, afterHead] = splitAtHeadEnd(indexHtml);

  const router = Router();
  router.use(compression());
  router.use((_req, res, next) => {
    res.set({
      'X-Content-Type-Options': 'nosniff',
      'X-Frame-Options': 'DENY',
      // Shops often block hotlinked product images when a foreign Referer is sent.
      'Referrer-Policy': 'no-referrer',
    });
    next();
  });

  const sendIndex = (req: Request, res: Response, token?: string) => {
    const extra = (token ? shareLinkPreview(db, req, token) : '') + smartBannerFor(req, ios, publicUrl, token);
    // Every deploy changes the bundle names in index.html, so it must always be revalidated.
    res.type('html').set('Cache-Control', 'no-cache').send(beforeHead + extra + afterHead);
  };

  router.get('/healthz', (_req, res) => {
    res.type('text').set('Cache-Control', 'no-store').send('ok\n');
  });
  router.get('/index.html', (req, res) => sendIndex(req, res));
  router.get(SHARE_PAGE, (req, res) => sendIndex(req, res, SHARE_PAGE.exec(req.path)?.[1]));

  router.use(
    express.static(dir, {
      index: false,
      redirect: false,
      dotfiles: 'ignore',
      setHeaders: (res, file) => {
        if (HASHED_ASSET.test(file)) res.set('Cache-Control', 'public, max-age=31536000, immutable');
      },
    }),
  );

  // App routes (/wishlists, /add, …) get the app; missing files (anything with an extension) stay 404.
  router.get('/{*path}', (req, res, next) => {
    if (SERVER_PATHS.test(req.path) || path.posix.extname(req.path)) {
      next();
      return;
    }
    sendIndex(req, res);
  });

  return router;
}

function splitAtHeadEnd(html: string): [string, string] {
  const index = html.indexOf('</head>');
  if (index === -1) return [html, ''];
  return [html.slice(0, index), html.slice(index)];
}
