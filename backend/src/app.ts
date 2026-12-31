import cors from 'cors';
import express from 'express';
import { rateLimit } from 'express-rate-limit';
import helmet from 'helmet';
import { appLinksRouter } from './app-links.js';
import { config } from './config.js';
import { rejectCrawlers } from './crawlers.js';
import type { DB } from './db.js';
import { errorHandler, notFound } from './errors.js';
import { frontendRouter } from './frontend.js';
import { countRequests } from './request-stats.js';
import { authRouter } from './routes/auth.js';
import { imageCacheRouter } from './routes/image-cache.js';
import { scrapeRouter } from './routes/scrape.js';
import { sharedRouter } from './routes/shared.js';
import { uploadsRouter } from './routes/uploads.js';
import { usersRouter } from './routes/users.js';
import { wishlistsRouter } from './routes/wishlists.js';
import { version } from './version.js';

export function createApp(db: DB, { webDir = config.webDir }: { webDir?: string } = {}) {
  const app = express();
  app.set('trust proxy', config.trustProxy);
  app.disable('x-powered-by');
  app.use(rejectCrawlers());

  // The web app comes from the same server. Mounted before helmet, whose
  // Content-Security-Policy is meant for API responses, not for the app's pages.
  if (webDir) app.use(frontendRouter({ dir: webDir, db, ios: config.ios, publicUrl: config.publicUrl }));

  // Images are loaded by the frontend from a different origin, so allow cross-origin embedding.
  app.use(helmet({ crossOriginResourcePolicy: { policy: 'cross-origin' } }));
  app.use(cors({ origin: config.corsOrigins }));
  // Page snapshots from the bookmarklet and the iOS share extension are bigger than other requests.
  app.use('/api/scrape', express.json({ limit: '600kb' }));
  app.use(express.json({ limit: '100kb' }));

  const authLimiter = rateLimit({
    windowMs: 15 * 60_000,
    limit: 30,
    message: { code: 'RATE_LIMITED', message: 'Too many attempts, please try again later' },
  });
  // Shared links accept anonymous writes, so keep them on a leash.
  const sharedWriteLimiter = rateLimit({
    windowMs: 15 * 60_000,
    limit: 100,
    skip: (req) => req.method === 'GET',
    message: { code: 'RATE_LIMITED', message: 'Too many requests, please try again later' },
  });

  app.get('/api/health', (_req, res) => {
    res.set('Cache-Control', 'no-store').json({ ok: true, version, registration: config.allowRegistration });
  });
  app.use(appLinksRouter(config.ios));
  app.use('/api', countRequests(db));
  app.use('/api/auth', authLimiter, authRouter(db));
  app.use('/api/wishlists', wishlistsRouter(db));
  app.use('/api/users', usersRouter(db));
  app.use('/api/shared', sharedWriteLimiter, sharedRouter(db));
  app.use('/api/scrape', scrapeRouter(db));
  app.use('/api/uploads', uploadsRouter(db));
  app.use(
    '/uploads',
    express.static(config.uploadDir, { index: false, dotfiles: 'deny', immutable: true, maxAge: '30d' }),
  );
  app.use('/_cache', imageCacheRouter());

  app.use('/api', () => {
    throw notFound('Endpoint');
  });
  app.use(errorHandler);
  return app;
}

