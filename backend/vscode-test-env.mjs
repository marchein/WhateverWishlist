// Settings for running backend tests outside `npm test` (VS Code's Testing panel, debugging a single file):
// the same values as the npm script, so tests never touch backend/data/.
import os from 'node:os';
import path from 'node:path';

process.env.JWT_SECRET ??= 'test-only-secret-that-is-long-enough-123';
process.env.UPLOAD_DIR ??= path.join(os.tmpdir(), 'wishlist-test-uploads');
