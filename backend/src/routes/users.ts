import { Router } from 'express';
import { requireAuth } from '../auth.js';
import type { DB } from '../db.js';
import { HttpError, notFound } from '../errors.js';
import { now, toWishlistDto, type WishlistRow } from '../models.js';

/**
 * Other people's profiles. There is no search or directory: a user's ID is only found on lists they shared.
 * A profile shows the public lists, plus private ones the viewer already follows through their link.
 */
export function usersRouter(db: DB): Router {
  const router = Router();
  router.use(requireAuth(db));

  const getUser = (id: string | undefined) => {
    const row = db.prepare('SELECT id, display_name FROM users WHERE id = ?').get(id) as
      | { id: string; display_name: string }
      | undefined;
    if (!row) throw notFound('User');
    return row;
  };

  router.get('/followed', (req, res) => {
    res.json(
      db
        .prepare(
          `SELECT u.id, u.display_name AS displayName, f.created_at AS followedAt,
                  (SELECT COUNT(*) FROM wishlists w WHERE w.owner_id = u.id AND (w.public_since IS NOT NULL OR EXISTS
                    (SELECT 1 FROM wishlist_follows wf WHERE wf.wishlist_id = w.id AND wf.user_id = f.follower_id)
                  )) AS wishlistCount
           FROM user_follows f JOIN users u ON u.id = f.user_id
           WHERE f.follower_id = ? ORDER BY u.display_name COLLATE NOCASE, u.id`,
        )
        .all(req.user!.id),
    );
  });

  router.get('/:id', (req, res) => {
    const user = getUser(req.params.id);
    const viewer = req.user!.id;
    const rows = db
      .prepare(
        `SELECT w.*, f.user_id IS NOT NULL AS is_following,
                (SELECT COUNT(*) FROM items i WHERE i.wishlist_id = w.id) AS item_count
         FROM wishlists w LEFT JOIN wishlist_follows f ON f.wishlist_id = w.id AND f.user_id = @viewer
         WHERE w.owner_id = @owner AND (w.public_since IS NOT NULL OR f.user_id IS NOT NULL)
         ORDER BY w.event_date IS NULL, w.event_date, w.created_at DESC`,
      )
      .all({ viewer, owner: user.id }) as (WishlistRow & { item_count: number; is_following: number })[];
    res.json({
      id: user.id,
      displayName: user.display_name,
      isSelf: user.id === viewer,
      isFollowing: !!db
        .prepare('SELECT 1 FROM user_follows WHERE follower_id = ? AND user_id = ?')
        .get(viewer, user.id),
      wishlists: rows.map((row) => ({ ...toWishlistDto(row), isFollowing: !!row.is_following })),
    });
  });

  router.put('/:id/follow', (req, res) => {
    const user = getUser(req.params.id);
    if (user.id === req.user!.id) throw new HttpError(403, 'OWN_PROFILE', 'You cannot follow yourself');
    db.prepare('INSERT OR IGNORE INTO user_follows (follower_id, user_id, created_at) VALUES (?, ?, ?)').run(
      req.user!.id,
      user.id,
      now(),
    );
    res.json({ isFollowing: true });
  });

  router.delete('/:id/follow', (req, res) => {
    const user = getUser(req.params.id);
    db.prepare('DELETE FROM user_follows WHERE follower_id = ? AND user_id = ?').run(req.user!.id, user.id);
    res.json({ isFollowing: false });
  });

  return router;
}
