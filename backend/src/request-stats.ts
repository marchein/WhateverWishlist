/**
 * Counts API requests per user for the admin CLI. Only numbers per hour are kept – no addresses, paths or
 * times – and they are deleted after 30 days. Requests without a login are not counted at all.
 */
import type { RequestHandler } from 'express';
import type { DB } from './db.js';

const HOUR = 3_600_000;
const KEEP_HOURS = 30 * 24;

export interface RequestCounts {
  last24Hours: number;
  last7Days: number;
  last30Days: number;
}

const hourOf = (time: number) => Math.floor(time / HOUR);

export function countRequests(db: DB): RequestHandler {
  const add = db.prepare(
    `INSERT INTO api_requests (user_id, hour, count) VALUES (?, ?, 1)
     ON CONFLICT (user_id, hour) DO UPDATE SET count = count + 1`,
  );
  const cleanUp = db.prepare('DELETE FROM api_requests WHERE hour <= ?');
  let cleanedAt = 0;

  return (req, res, next) => {
    // The routes find out who is asking, so count once the answer is sent; it never waits for this.
    res.once('finish', () => {
      if (!req.user) return;
      try {
        const hour = hourOf(Date.now());
        add.run(req.user.id, hour);
        if (hour !== cleanedAt) {
          cleanUp.run(hour - KEEP_HOURS);
          cleanedAt = hour;
        }
      } catch (error) {
        // Statistics must never get in the way, e.g. while the server shuts down.
        if (db.open) console.error('Could not count a request:', error);
      }
    });
    next();
  };
}

const NONE: RequestCounts = { last24Hours: 0, last7Days: 0, last30Days: 0 };

/** Looks up counts by user ID. The current hour counts as a full one. */
export function requestCounts(db: DB, time = Date.now()) {
  const hour = hourOf(time);
  const rows = db
    .prepare(
      `SELECT user_id AS userId,
              SUM(CASE WHEN hour > @hour - 24 THEN count ELSE 0 END) AS last24Hours,
              SUM(CASE WHEN hour > @hour - 168 THEN count ELSE 0 END) AS last7Days,
              SUM(count) AS last30Days
       FROM api_requests WHERE hour > @hour - @keep GROUP BY user_id`,
    )
    .all({ hour, keep: KEEP_HOURS }) as (RequestCounts & { userId: string })[];
  const byUser = new Map(rows.map(({ userId, ...counts }) => [userId, counts]));
  return (userId: string) => byUser.get(userId) ?? NONE;
}
