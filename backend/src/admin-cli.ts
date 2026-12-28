import { existsSync } from 'node:fs';
import { ZodError } from 'zod';
import { passwordFromPrompt, passwordFromStdin } from './admin-input.js';
import { cacheAllImages, changeVisibility, listRequests, listUsers, listWishlists, resetPassword } from './admin.js';
import { config } from './config.js';
import { openDatabase } from './db.js';
import type { RequestCounts } from './request-stats.js';

const HELP = `Wishlist administration (requires access to the API container and its database)

  node dist/admin-cli.js users
      List every user with their wishlists and API requests (no passwords, hashes or share tokens).

  node dist/admin-cli.js wishlists [<email>]
      List all wishlists, or those of one user, with their ID and whether they are public or private.

  node dist/admin-cli.js requests
      Show how many API requests each user made in the last 24 hours, 7 days and 30 days.
      Requests without a login are not counted.

  node dist/admin-cli.js set-visibility <wishlist-id> public|private
      Public lists are shown to people who follow their owner. Private lists need the link.
      Both open for anyone with the link; search engines are always turned away.

  users, wishlists and requests print JSON; add --table for a readable table.

  node dist/admin-cli.js reset-password <email>
      Enter and confirm a new password at a hidden interactive prompt.

  node dist/admin-cli.js reset-password <email> --stdin
      Read one password line from stdin for automation.

  node dist/admin-cli.js cache-images
      Cache all external images from items locally. This reduces dependency on third-party
      servers and improves performance. May take a long time with many external images.
      Original URLs remain in the database; caching is transparent to the web app.

Password resets sign the user out on every device. Public share links stay valid.
Passwords must be at least 8 characters and at most 72 UTF-8 bytes.

Other administration tools:
  - node dist/admin-recover-images.js — Recover items with corrupted cache URLs
`;

const printJson = (value: unknown) => process.stdout.write(`${JSON.stringify(value, null, 2)}\n`);

const requestColumns = (counts: RequestCounts) => ({
  '24 hours': counts.last24Hours,
  '7 days': counts.last7Days,
  '30 days': counts.last30Days,
});

async function main(): Promise<void> {
  const args = process.argv.slice(2);
  if (args.length === 0 || (args.length === 1 && ['--help', '-h'].includes(args[0]))) {
    process.stdout.write(HELP);
    return;
  }
  const [command, email, option] = args;
  const table = args.at(-1) === '--table';
  const listArgs = table ? args.slice(1, -1) : args.slice(1);
  const usersCommand = command === 'users' && listArgs.length === 0;
  const wishlistsCommand = command === 'wishlists' && listArgs.length <= 1 && !listArgs[0]?.startsWith('-');
  const requestsCommand = command === 'requests' && listArgs.length === 0;
  const visibilityCommand = command === 'set-visibility' && args.length === 3 && !!email &&
    (option === 'public' || option === 'private');
  const resetCommand = command === 'reset-password' && !!email &&
    (args.length === 2 || (args.length === 3 && option === '--stdin'));
  const cacheCommand = command === 'cache-images' && args.length === 1;
  if (
    !usersCommand && !wishlistsCommand && !requestsCommand && !visibilityCommand && !resetCommand && !cacheCommand
  ) {
    throw new Error('Unknown command or arguments. Use --help for usage.');
  }
  if (!existsSync(config.databaseFile)) throw new Error('Database does not exist. Start the API first and check DATABASE_FILE.');
  const db = openDatabase(config.databaseFile);
  try {
    if (usersCommand) {
      const users = listUsers(db);
      if (table) {
        console.table(users.map((user) => ({
          email: user.email,
          name: user.displayName,
          wishlists: user.wishlists.length,
          public: user.wishlists.filter((wishlist) => wishlist.isPublic).length,
          ...requestColumns(user.apiRequests),
          created: user.createdAt.slice(0, 10),
        })));
      } else printJson({ users });
    } else if (wishlistsCommand) {
      const wishlists = listWishlists(db, listArgs[0]);
      if (table) {
        console.table(wishlists.map((wishlist) => ({
          id: wishlist.id,
          owner: wishlist.ownerEmail,
          title: wishlist.title,
          visibility: wishlist.isPublic ? 'public' : 'private',
          wishes: wishlist.itemCount,
          date: wishlist.eventDate ?? '',
        })));
      } else printJson({ wishlists });
    } else if (requestsCommand) {
      const requests = listRequests(db);
      if (table) {
        console.table(requests.map((user) => ({ user: user.email, ...requestColumns(user) })));
      } else printJson({ requests });
    } else if (visibilityCommand) {
      const { title, ownerEmail, changed } = changeVisibility(db, email, option === 'public');
      process.stdout.write(`"${title}" of ${ownerEmail} ${changed ? 'is now' : 'already was'} ${option}.\n`);
    } else if (resetCommand) {
      const password = option === '--stdin' ? await passwordFromStdin() : await passwordFromPrompt();
      const account = await resetPassword(db, email, password);
      process.stdout.write(`Password reset for ${account}. All login sessions revoked. Shared links unchanged.\n`);
    } else if (cacheCommand) {
      const result = await cacheAllImages(db);
      process.stdout.write(`Cached ${result.cached} images. Skipped ${result.skipped} (already cached or local). Errors: ${result.errors}.\n`);
    }
  } finally {
    db.close();
  }
}

try {
  await main();
} catch (error) {
  const message = error instanceof ZodError
    ? error.issues.map((issue) => issue.message).join('; ')
    : error instanceof Error ? error.message : 'Administration command failed';
  process.stderr.write(`Error: ${message}\n`);
  process.exitCode = 1;
}
