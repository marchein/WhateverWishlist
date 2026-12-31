# WhateverWishlist

[![Latest push CI status](https://github.com/marchein/WhateverWishlist/actions/workflows/docker.yml/badge.svg?event=push)](https://github.com/marchein/WhateverWishlist/actions/workflows/docker.yml?query=event%3Apush)
[![Latest tag](https://img.shields.io/github/v/tag/marchein/WhateverWishlist?label=latest%20tag)](https://github.com/marchein/WhateverWishlist/tags)
[![Node.js 24](https://img.shields.io/badge/Node.js-24-339933?logo=nodedotjs&logoColor=white)](#development-and-contributing)
[![100% AI-generated](https://img.shields.io/badge/AI--generated-100%25-8A2BE2)](#-ai-generated-project)

CI status reflects the latest push workflow run across branches, including tests, lint and builds.
The version badge shows the latest Git tag, not a GitHub Release.

<img src="./frontend/src/assets/icon/app-icon.svg" width="80" alt="WhateverWishlist gift icon" />

A self-hosted wishlist for wishes from any shop. Share one link with friends and family:
they can mark gifts as bought, while purchases stay hidden from the logged-in owner.
Runs in any browser and can be installed to the home screen as a web app (PWA).

**Start here:** [Get the apps](#get-the-apps) · [Deploy](#deploy-with-docker) · [Update](#update-or-roll-back) ·
[Manage users](#command-line-administration) · [Back up](#back-up-and-restore) ·
[Contribute](#development-and-contributing) · [Publish a release](#build-and-publish-on-github) · [Install the web app](#install-as-an-app)

## Get the apps

[![iPhone and iPad: join on TestFlight](https://img.shields.io/badge/iPhone_%26_iPad-TestFlight-0D96F6?style=for-the-badge&logo=apple&logoColor=white)](https://testflight.apple.com/join/rDMA6M2K)
[![Android: download the APK](https://img.shields.io/badge/Android-Download_APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/marchein/WhateverWishlist/releases/latest/download/WhateverWishlist.apk)

**iPhone and iPad** (iOS 18 or later)

1. Install Apple's free [TestFlight](https://apps.apple.com/app/testflight/id899247664) app.
2. Open the [invitation](https://testflight.apple.com/join/rDMA6M2K) on the device, then tap **Accept** and **Install**.

TestFlight also delivers updates.

**Android** (9 or later)

1. Open the [APK download](https://github.com/marchein/WhateverWishlist/releases/latest/download/WhateverWishlist.apk) on the phone.
2. Open the downloaded file. Android asks once whether your browser may install apps: allow it, go back and tap
   **Install**. Play Protect may warn because the app doesn't come from the Play Store.
3. Optional: to open wishlist links in the app, choose **App status**, then
   **Open wishlist links in this app**.

There are no automatic updates: download the newest APK from the same link and install it over the app. You stay
signed in.

Both downloads connect to `wishlist.hein.cx`. For your own server, build the apps with your address
([iOS](ios/README.md), [Android](android/README.md)) or use the [web app](#install-as-an-app).

## 🤖 AI-generated project

The code in this repository is **100% AI-generated**. I (@marchein) act as the
directing developer: I define the requirements, review every change, test the
results, and decide what ships — but I did not hand-write the implementation.
Treat it accordingly and review before deploying anything to production.

## Deploy with Docker

Requires Docker Engine with the Compose plugin, a domain, and an HTTPS reverse proxy.
The server only needs the Compose file and configuration, not the source code.

```bash
mkdir -p ~/wishlist && cd ~/wishlist
curl -fsSLO https://raw.githubusercontent.com/marchein/WhateverWishlist/main/docker-compose.yml
curl -fsSL -o .env https://raw.githubusercontent.com/marchein/WhateverWishlist/main/.env.example
openssl rand -base64 48
nano .env
```

Paste the generated secret into `JWT_SECRET` and set `PUBLIC_URL` to your actual HTTPS address.
Never commit the real `.env`.

| Setting | Purpose |
| --- | --- |
| `JWT_SECRET` | Required; at least 32 characters. Keep it stable: changing it signs everyone out. |
| `ALLOW_REGISTRATION` | `true` (default) lets anyone create an account. Set `false` once everyone has one; existing accounts keep working. |
| `PUBLIC_URL` | Public origin, e.g. `https://wishlist.example.com`; used in messenger previews. |
| `WISHLIST_PORT` | Host binding; use `127.0.0.1:8080` with a reverse proxy on the same host. |
| `TRUST_PROXY` | Number of proxies in front of the container: `1` behind your HTTPS proxy, empty without one. |
| `CORS_ORIGINS` | Additional allowed origins; usually empty because the web app is served from the same origin. |
| `SCRAPER_ACCEPT_LANGUAGE` | Language requested from shops when reading product pages. |
| `IMAGE_CACHE_DIR` | Directory to store cached images; default `data/image-cache`. Relative to the data volume. |
| `IMAGE_CACHE_MAX_SIZE` | Maximum cache size in bytes; default `209715200` (200 MB). Examples: `104857600` (100 MB), `524288000` (500 MB), `1073741824` (1 GB). |
| `IMAGE_CACHE_MAX_AGE` | Days before deleting unused cached images; default `30`. |
| `IOS_APP_IDS` | Optional. `<TeamID>.<bundle ID>` of the iOS app: share links open in the app, Handoff, shared passwords. See [ios/README.md](ios/README.md#web-integration). |
| `IOS_APP_STORE_ID` | Optional. Numeric App Store ID; shows Safari's Smart App Banner. |

If the GitHub container packages are private, first run `docker login ghcr.io -u YOUR_GITHUB_USERNAME`
and enter a token with `read:packages` permission. Public packages do not require login.

```bash
docker compose pull
docker compose up -d --no-build
docker compose ps
docker compose logs --tail=100
```

The `app` service should become healthy. It runs `ghcr.io/marchein/whateverwishlist:latest`, a single
container with the web app, the API, the SQLite database and uploads, on host port 8080.

For example, put this behind [Caddy](https://caddyserver.com), which handles HTTPS certificates:

```caddyfile
wishlist.example.com {
    reverse_proxy 127.0.0.1:8080
}
```

Open your public address and create an account. Check `/api/health` for backend health/version,
or **App status** (`/status`) for the installed frontend version and connected backend version/address.

For a local, non-HTTPS trial, set `WISHLIST_PORT=8080`, `PUBLIC_URL=http://localhost:8080`
and leave `TRUST_PROXY` empty, then open `http://localhost:8080`.

### Switch from the separate containers

Until 1.4.3, Wishlist was also published as two images, `whateverwishlist-api` and `whateverwishlist-web`
(before that `wishlist-api`/`wishlist-web`). Since 1.5.0 there is only the single image; the old ones no
longer receive updates. The new setup uses the same Compose project and data volume (`wishlist_data`), so
nothing has to be copied. Make a [backup](#back-up-and-restore) first, then in your deployment directory:

```bash
docker compose down
curl -fsSLO https://raw.githubusercontent.com/marchein/WhateverWishlist/main/docker-compose.yml
nano .env   # TRUST_PROXY: 2 → 1 (one proxy fewer in front of the server)
docker compose pull
docker compose up -d --no-build --remove-orphans
```

Your reverse proxy keeps pointing to port 8080. Commands that used the `api` service now use `app`.
To go back, run `docker compose down`, restore your previous Compose file, pin both images to `1.4.3` and set
`TRUST_PROXY=2` again.

## Update or roll back

Make a [backup](#back-up-and-restore) before upgrading. In the directory containing your deployed
Compose file and `.env`:

```bash
docker compose pull
docker compose up -d --no-build
docker compose ps
```

Then reload the web app and check **App status**. Installed home-screen apps load the new version
from the server as well.

- `latest` follows the newest tagged release.
- To pin or roll back, change the image tag in [docker-compose.yml](docker-compose.yml) to a release,
  e.g. `:1.5.0`, then run the commands above.
- Database migrations run automatically. Rolling back an image does not reverse migrations;
  restore the matching pre-upgrade backup if an older release cannot use the upgraded database.
- `docker compose down` stops the stack without deleting data. **Do not use `down -v`** unless
  you intend to delete the database and uploaded images.

## Command-line administration

These are **local operator commands**, not public HTTP endpoints. Anyone able to run commands in the
container already has administrative access to the database. Run these from your deployment directory.

### List every user and their wishlists

```bash
docker compose exec -T app node dist/admin-cli.js users
```

The JSON output includes each user's ID, email, display name and creation time, with all their wishlists
(IDs, titles, descriptions, dates, public or private, item counts and timestamps) and their number of API
requests. Users without wishlists have an empty
array. Passwords, password hashes, login tokens, share tokens and purchase information are not included.
Treat the output as personal data. Add `--table` to this and the next two commands for a readable table.

### See wishlists and make them public or private

```bash
docker compose exec -T app node dist/admin-cli.js wishlists --table
docker compose exec -T app node dist/admin-cli.js wishlists person@example.com --table
docker compose exec -T app node dist/admin-cli.js set-visibility <wishlist-id> public
docker compose exec -T app node dist/admin-cli.js set-visibility <wishlist-id> private
```

`wishlists` shows the ID that `set-visibility` needs. See [Sharing and privacy](#sharing-and-privacy) for what
public and private mean.

### See how much each user uses the API

```bash
docker compose exec -T app node dist/admin-cli.js requests --table
```

Shows the number of requests in the last 24 hours, 7 days and 30 days, busiest users first. Only requests of
logged-in users are counted, as one number per user and hour: no addresses, paths or exact times. Counting
starts with version 1.6.0, and counts are deleted after 30 days.

### Reset a user's password

```bash
docker compose exec app node dist/admin-cli.js reset-password person@example.com
```

Enter the new password twice at the **hidden prompt**. Email lookup is case-insensitive.
The password must have at least 8 characters and at most 72 UTF-8 bytes, just like registration.

A successful reset:

- Replaces the password hash and signs that user out on **all devices**.
- Does not affect other users, wishlists, purchases or existing public share links.
- Requires the user to log in again with their new password.

For automation, supply exactly one password line through stdin from a protected secret source:

```bash
docker compose exec -T app node dist/admin-cli.js reset-password person@example.com --stdin < /secure/path/new-password.txt
```

The final newline is optional. Do not put passwords in command arguments, shell history or committed
files. Protect and remove any temporary password file. Invalid input or an unknown user exits nonzero
without changing the account. Interactive prompts require a TTY, so omit `-T` for interactive resets.

For local development, the equivalent is `npm run admin --prefix backend -- users` or
`npm run admin --prefix backend -- reset-password person@example.com`. The configured database must
already exist; the CLI will not silently create an empty one.

### Cache external images locally

```bash
docker compose exec -T app node dist/admin-cli.js cache-images
```

Downloads and optimizes all external images from product shops and caches them on your server.
This reduces dependency on third-party servers and improves performance. The command:

- Automatically optimizes images to progressive JPEG with 75% quality
- Skips images that are already cached or already stored locally
- Respects cache size limits (default: 200 MB; configured via `IMAGE_CACHE_MAX_SIZE`)
- May take a long time if you have many items with external images

The original image URLs stay in the database and in the item form. The API additionally returns a
`displayImageUrl` for each item: the `/_cache/<hash>` path when the image is cached, otherwise the original
URL. Wishlist and shared views render `displayImageUrl`, so cached images are served from your server.
Images that are not cached yet are cached in the background the next time an item is loaded. Cached
images are served from `/_cache/<hash>` with immutable cache headers (1 year).

For local development:

```bash
npm run admin --prefix backend -- cache-images
```

### Show all available commands

```bash
docker compose exec -T app node dist/admin-cli.js --help
```

Available commands: `users`, `reset-password <email> [--stdin]` and `cache-images`.
The image recovery tool below is a separate script.

### Recover corrupted image URLs

If items have cache URLs (`/_cache/<hash>`) instead of original URLs in the database, run the recovery tool:

```bash
docker compose exec app node dist/admin-recover-images.js
```

This interactive tool asks for input, so run it **without** `-T`. It guides you through:

- Automatically restoring URLs from the cache manifest (if available)
- Manually entering original URLs for items not in the manifest
- Updating the database and manifest in sync

This should not happen with the current version; if it does, ensure all containers are running
the latest code:

```bash
docker compose pull
docker compose up -d --no-build
```

For local development, run from the `backend/` directory:

```bash
npx tsx src/admin-recover-images.ts
```

## Back up and restore

The default Compose project stores the database and uploads in the **`wishlist_data`** volume.
If you override the Compose project name, adjust the volume name below.

Stop API writes while archiving the entire volume, including SQLite's WAL files:

```bash
docker compose stop app
docker run --rm -v wishlist_data:/data:ro -v "$PWD:/backup" alpine \
  tar czf /backup/wishlist-$(date +%F).tgz -C /data .
docker compose start app
```

Keep the archive and a secure copy of `.env` off the server. They contain private data and secrets.
If archiving fails, start the container again before troubleshooting.

To restore, stop the container, prepare an **empty** data volume, and extract the chosen archive:

```bash
docker run --rm -v wishlist_data:/data -v "$PWD:/backup:ro" alpine \
  tar xzf /backup/wishlist-YYYY-MM-DD.tgz -C /data
docker compose start app
```

Verify health, account access and uploads after restoring. Do not extract an old backup over a live database.

## Development and contributing

Requires **Node 24** and npm; `.nvmrc` selects the supported version.

Frontend TypeScript stays on the latest 6.0.x release because Angular 22,
Ionic's Angular toolkit and typescript-eslint do not yet support TypeScript 7.
The backend uses TypeScript 7 independently.

Stop the development server before installing or updating dependencies, then restart
`npm run dev`. A running Angular watcher can retain stale package metadata after an update.

```bash
git clone https://github.com/marchein/wishlist.git
cd wishlist
nvm install
nvm use
npm run install:all
npm run dev
```

The frontend runs on `http://localhost:4200`, the API on `http://localhost:3000`.
Backend configuration is in [backend/.env.example](backend/.env.example). Development data, uploads
and an automatically generated JWT secret live under `backend/data/` by default.

```text
backend/src/       Express API, SQLite migrations, scraper, administration CLI and tests
frontend/src/      Ionic + Angular web app
scripts/           Package-version synchronization and release checks
```

Before opening a pull request:

```bash
npm test
npm run lint --prefix frontend
npm run build
```

`npm test` covers version synchronization, generated icon content, frontend behavior, API behavior,
CLI subprocesses, password validation, session revocation and database migration compatibility.
Tests use temporary databases, not development or production data.

Frontend development-tool dependencies `glob` and `minimatch` are pinned through npm overrides
to patched releases for GHSA-3g3m-2fjr-6pw4 and GHSA-g3hv-75wg-m249. These cross-major overrides
are validated with tests, lint and builds; remove them once upstream tools
request patched versions themselves.

- Branch from `main`, keep changes focused, add regression tests, and describe user-visible changes in the PR.
- Keep English and German translations aligned.
- Preserve existing `/s/<token>` links and owner-only editing. Never expose purchase data to authenticated owners.
- Append database migrations; never edit a migration that has already shipped.
- Update this README when operational commands or deployment behavior change.
- Do not commit credentials, real databases, uploads, backups or exported user information.

### Change app artwork

The original source is [app-icon.svg](frontend/src/assets/icon/app-icon.svg). After editing it:

```bash
npm run icons:generate --prefix frontend
npm run test:icons --prefix frontend
```

Commit the regenerated favicon, home-screen and manifest icons together with the source.
Generation uses the development dependency `sharp`; no system image tools are needed.
The tests check dimensions, opacity and actual visible artwork, not just file existence.

To test the complete stack from source:

```bash
cp .env.example .env
# Configure .env as described in the deployment section.
docker compose build
docker compose up -d --no-build
```

## Build and publish on GitHub

The [Docker images workflow](.github/workflows/docker.yml) runs tests, frontend lint, production
builds, a development frontend build and a smoke test of the image on every branch push and
release-tag push. Pull request events do not trigger a separate run, avoiding duplicate checks for branch
pushes. It publishes the image for
`linux/amd64` and `linux/arm64` only when a `vMAJOR.MINOR.PATCH` tag is pushed or the workflow is run
manually.
It uses the built-in `GITHUB_TOKEN` with package-write permission; no registry secret is needed.

After committing the changes intended for the release, prepare the next version:

```bash
npm version 1.0.4 --no-git-tag-version
npm run version:check -- v1.0.4
npm test
npm run lint --prefix frontend
npm run build
git add package.json package-lock.json backend/package.json backend/package-lock.json frontend/package.json frontend/package-lock.json
git commit -m "Release 1.0.4"
git tag -a v1.0.4 -m "Release 1.0.4"
git push origin main
git push origin v1.0.4
```

The root `npm version` hook synchronizes **all package manifests and lockfiles**. CI rejects a tag
that does not match them. Both the frontend and backend report their own package version.

In GitHub, watch **Actions → Docker images**. A successful tagged run publishes:

```text
ghcr.io/marchein/whateverwishlist:1.0.4  :1.0  :1  :latest  :sha-<commit>
```

New GHCR packages may be private. Make them public in their package settings or authenticate on the
deployment host as described above. For forks, the workflow uses your repository's image names;
update the Compose image name accordingly.

For an untagged preview build, use **Actions → Docker images → Run workflow** on the desired branch.
Manual runs publish `sha-<commit>` images but **do not update `latest`**. Pin the Compose image to
that SHA tag to test it. Use a new version/tag for a release; do not move an existing release tag.

To publish the image of a release again, run the workflow on `main` with **version** set (e.g. `1.5.0`).
That version must match the package versions; the release tags and `latest` then point to the new build.

## Install as an app

WhateverWishlist is a Progressive Web App that works with any server. For the native iPhone, iPad and Android apps see
[Get the apps](#get-the-apps).

- **iPhone/iPad (Safari):** open your address, tap **Share → Add to Home Screen**.
- **Android/desktop (Chrome, Edge):** open your address and choose **Install app** from the browser menu.

The installed app opens full-screen with its own icon and always uses the version currently
deployed on your server. Icons and name come from
[site.webmanifest](frontend/src/assets/icon/site.webmanifest).

## Sharing and privacy

`/s/<token>` is the normal wishlist address for both owners and recipients: copying the browser
address works. Owners get editing controls; others can mark quantities as bought and undo purchases.
The logged-in owner's API responses omit purchase information, even through the shared address.

Anyone with a share link can access its recipient view without an account. Treat it as a bearer link.
Explicitly regenerating the link or deleting the list invalidates that link; ordinary edits, upgrades
and password resets do not.

Logged-in recipients can follow a shared list from its `/s/<token>` page. Followed lists appear in a
separate section on the start page below the user's own wishlists. Owners can see who follows a list
(display names only) and remove individual followers. When regenerating the share link, the owner
chooses whether followers keep the list (their start page then points to the new link) or are removed.
Removing a follower does not revoke the link itself; regenerate it to do that.

### Public and private lists

Every wishlist is **private** unless its owner switches on **Public**, also all lists created before 1.6.0:

- **Private:** only people with the share link can see the list.
- **Public:** people who follow the owner see the list too, without needing its link.

The owner's name on a shared list leads to their profile, which needs a login. It shows the owner's public
lists and those private ones the visitor already follows, and never reveals that others exist. Following the
person puts all of their public lists on the start page, including lists made public later. When a list becomes
private again, it disappears there, but whoever saved or was sent its link can still open it.

### Search engines

Nothing is meant to be found by search engines, including public lists. Known search engine, AI and SEO crawlers
get `403 Forbidden` for every page, API response and image. All responses carry `X-Robots-Tag: noindex`, and
`robots.txt` asks everyone else to stay away. Link previews in messengers such as WhatsApp or iMessage still
work. A crawler that pretends to be a normal browser can't be recognized, but it also won't find any lists
without a link.

Owners can move wishes to another of their lists, for example what's left after Christmas to the birthday
list: one wish from its editor, or several with **Select** above the wishes (`POST /api/wishlists/:id/items/move`,
all or nothing). Purchases stay with the wish, so guests of the new list see what was already bought; the
owner is told that this happens in general, never whether it applies.

A click on a wish's picture opens its shop page, for owners and guests; with several links a dialog lists them.

Shop-link import supports common product metadata, with manual entry when a shop blocks access.

## Save from any page

Logged-in users find **Save from any page** (bookmarks icon on the start page, `/add`). It offers a
bookmarklet: tapped on a product page, it opens `/add` in a new tab with the page's address and the
parts of the page the scraper reads (title, meta tags, JSON-LD, product markup, at most 100 000
characters). The details therefore come from what the user's own browser shows, including shops that
block the server. The user picks a list (the last one used is preselected) and adds the wish with one
tap or opens the editor first. Captured pages stay in the browser tab until they are sent to
`POST /api/scrape` (`page: { url, html }`); the server only loads the shop itself for missing details.

- **Computer:** drag the button into the bookmarks bar.
- **iPhone, iPad, Android:** copy the code, bookmark any page and replace the bookmark's address with it.
- **iOS app:** Share → Wishlist in Safari or any shop app does the same natively (see [ios/README.md](ios/README.md#share-extension)).
- **Android:** the Android app and the installed web app both appear in the share menu.
Messenger previews include list details and an image, never purchase information.
