import { createApp } from './app.js';
import { config } from './config.js';
import { openDatabase } from './db.js';

const db = openDatabase(config.databaseFile);
const app = createApp(db);

const server = app.listen(config.port, () => {
  const what = config.webDir ? 'Wishlist (web app + API)' : 'Wishlist API';
  console.log(`${what} listening on http://localhost:${config.port}`);
  // TRUST_PROXY=2 counted the separate nginx web container used until 1.4; with the web app built in, one proxy fewer
  // sits in front, and trusting one hop too many lets clients fake their IP address (rate limits).
  if (config.webDir && config.trustProxy === 2) {
    console.warn('TRUST_PROXY=2 is meant for the old api + web setup. Behind one HTTPS proxy, set TRUST_PROXY=1.');
  }
});

const shutdown = () => {
  server.close(() => {
    db.close();
    process.exit(0);
  });
};
process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);
