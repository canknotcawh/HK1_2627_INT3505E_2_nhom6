# Deploy LMS on Home Server

Use a checkout under `/srv/home-server/apps/lms`. Run Compose from
`deployment/home-server`. The stack uses the existing Neon PostgreSQL database.

The staging API origin is
`https://api.lms-staging.workers.dev`. It serves
`lms-staging-main-web.vercel.app` and `lms-staging-admin-web.vercel.app`.

1. Copy `lms-api.env.example` and `ai-leak.env.example` to `.env.lms-api` and
   `.env.ai-leak`. Set mode `0600`. Use the existing Neon database and direct TLS
   endpoint. Use the same internal API key in both files. Preserve the existing
   JWT and canary signing keys when moving a running backend.
2. Create `/srv/home-server/data/lms` with write access for the configured
   container UID and GID. Restore any existing uploads under `books/` and
   preview forensic files under `preview-forensics/` before switching traffic.
3. Run `sudo docker compose config --quiet`, then
   `sudo docker compose up -d --build`. Flyway is disabled by default so startup
   validates the existing schema. Enable `LMS_FLYWAY_ENABLED` only for a planned
   migration.
4. Verify `curl -fsS http://127.0.0.1:8080/api/v1/public/categories` and
   check that `sudo docker compose ps` shows `ai-leak` as healthy.
5. Install `cloudflared`, place the remotely managed tunnel token in
   `/etc/cloudflared/lms-home.token` with owner `root` and mode `0600`, and
   install and enable `lms-cloudflared.service` with systemd. Point the Cloudflare
   Workers VPC HTTP service to `localhost:8080` through this tunnel. Run
   `npx wrangler deploy --config wrangler.jsonc` to publish the API Worker.
   The AI service stays on the Compose network and LMS reaches
   it at `http://ai-leak:6767`.
6. Verify HTTPS and CORS from both Vercel origins. Set `VITE_API_BASE_URL` in
   both Vercel projects to `https://api.lms-staging.workers.dev` and deploy both
   frontends to production. Each client supplies its own API path.

## Swagger UI

The [staging Swagger UI](https://docs.lms-staging.workers.dev/swagger-ui/index.html)
is served by the `docs` Worker. Cloudflare Access grants access to members of
the `LMS Swagger members` rule group with an email one-time PIN. Manage members
in Cloudflare Zero Trust under **Access controls → Policies → Rule groups**.

Run `npx wrangler deploy --config wrangler.docs.jsonc` from this directory to
deploy the documentation Worker. Requests sent through **Try it out** use the
documentation hostname. Protected API endpoints still require an LMS access
token, and admin endpoints require the `ADMIN` role.

## Preview index

Build the API and page-matching images from the same revision. Configure
`.env.page-matching` from the example with the same database and TLS settings
as the API. Set the same internal `PAGE_MATCHING_TOKEN` in both environments.
Run Flyway through V31 before starting the new worker. Keep the existing
preview-forensics directory, including the V6 key, and both worker volumes.

From the repository root on the host, run
`python3 dev/index_preview.py BOOK_UUID /absolute/path/textbook.pdf --compose deployment/home-server/compose.yaml`.
Use the book UUID for that deployment. An unsuccessful page can be retried with the same command.
The CLI checks the active preview hash before indexing and reports prepared and rebuilt counts.
