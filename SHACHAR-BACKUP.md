# Shachar backup (2026-12-02)

Downloaded from the deployed sites because the computer is off.

- `shachar-backup/` — the live site https://shachar-ai.web.app (all pages, CSS, JS, images).
- `shachar-preview/` — the new homepage from the preview channel https://shachar-ai--preview-d82rlfq8.web.app
  (only files that differ from live: pages, site.css, chat.js, home.js).
  Note: this preview still has the "מה אפשר לבקש משחר" section. On 1 Dec it was deleted on the computer,
  but the upload to the live site was stopped before it finished.

Not included (exists only on the computer): the Cloudflare worker (`deploy/cloudflare/worker.js`,
the `/api/*` server at shachar.noamre3.workers.dev), Firebase config, test/deploy tools, the AI key.
