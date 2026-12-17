# Deploy LMS on Home Server

Staging runs on [Oracle](../oracle/README.md). Keep the home server checkout
at `/srv/home-server/apps/lms-preview-v31` for rollback. The steps below
describe the previous home server installation.

Use a checkout under `/srv/home-server/apps/lms`. Run Compose from
`deployment/home-server`. The stack uses the existing Neon PostgreSQL database.

The staging API origin is
`https://api.lms-staging.workers.dev`. It serves
`lms-staging-main-web.vercel.app` and `lms-staging-admin-web.vercel.app`.

1. Copy `lms-api.env.example` and `ai-leak.env.example` to `.env.lms-api` and
   `.env.ai-leak`. Set mode `0600`. Use the existing Neon database and direct TLS
   endpoint. Use the same internal API key in both files. Preserve the existing
   JWT and canary signing keys when moving a running backend.
   Configure [staging email](#staging-email) before starting the API.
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

## Resident V6 worker

Set `APP_V6_WORKER_ENABLED=true` in `.env.lms-api` to opt into the shared
Python worker for preparation, issuance and tracing. The default is `false`;
turn it off and recreate only `lms-api` to restore the old worker path.
No schema or watermark configuration changes are required.

The worker accepts one command and two waiting commands per API instance.
Waiting beyond 60 seconds or exceeding the queue returns HTTP 503. Trace
execution retains its 900-second timeout. Issuance shares this queue instead
of using two separate Python workers. Avoid scheduling preview indexing
maintenance concurrently with benchmarks; it runs as a separate process.

The Python budget is the smaller of 25% of the container memory limit and
512 MiB. An explicit `APP_V6_MEMORY_MIB` overrides this default, capped at
1 GiB and 40% of a finite container limit. It can also supply a budget on
Linux hosts without a finite cgroup limit. Without either, the opt-in path refuses to run.
For the 2.5 GiB staging container, a 1 GiB Python budget uses
`APP_V6_MEMORY_MIB=1024` and `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=40 -XX:+ExitOnOutOfMemoryError`
to leave headroom for native allocations while keeping the container limit.
RSS monitoring requires Linux `/proc`; no unmonitored fallback is allowed.
The page cache holds at most two pages and the smaller of 128 MiB and 25%
of that Python budget. It contains read-only reference rasters, luminance,
texture and configuration, invalidated when their file versions change.
Request images, alignments, scores and session lists are not retained.

The supervisor samples process-tree RSS every 100 ms, kills a worker at its
budget, and recycles it between commands if retained RSS is still at 80%.
Transient peaks below the budget do not discard an otherwise healthy cache. This is active
RSS protection, not a dedicated kernel memory limit: transient peaks between
samples remain possible. The Compose container limit remains the hard guard.
Logs include queue/worker times, cache bytes/hits/misses, peak RSS and stage
timings. Never interpret cache occupancy as total Python RSS.
On glibc hosts, freed native allocations are trimmed between commands;
allocator arenas are capped at two. Cached page arrays remain live.

Set `APP_V6_FINGERPRINT_OPTIMIZED=true` to reuse request-local camera and
candidate-template buffers during scoring. The default is `false`; disable it
and recreate `lms-api` to restore reference scoring. Candidate order, all 100
null samples, rounding, clipping, thresholds and reduction order are unchanged.
These buffers are released after scoring and do not enter the page cache.
They share the same 1 GiB Python RSS budget and single-command queue.
Camera remapping and photometry skip pixels outside the visibility bounding box;
Gaussian blur still uses the complete input, preserving boundary contributions.

## Staging email

On a server with the isolated deployment installed, run
`sudo python3 -I configure-gmail.py sender@gmail.com` from this directory.
It uses the installed API env file or prompts privately for the app password,
checks Gmail authentication, then recreates only the API using its current image.
It restores the previous configuration on startup failure. Keep the source
env file in sync before reinstalling the deployment.

For an existing deployment, merge only the SMTP block from
`lms-api.env.example` into the server's `.env.lms-api`. Preserve other keys.
The staging installer copies this file from the preview checkout to
`/etc/lms-staging/.env.lms-api`. If installed, update both copies.

Use a dedicated staging mailbox. For Gmail set `MAIL_FROM` and
`SPRING_MAIL_USERNAME` to the mailbox address and `SPRING_MAIL_PASSWORD`
to its app password. For another provider use its STARTTLS host, SMTP
credentials and verified sender. Compose reads raw values, so omit quotes.
Keep credentials on the server. Recreate the API container through the
active deployment's Compose configuration to load the new environment.

Register a controlled test address and verify the six-digit code in its inbox.
Then request a password reset for that active password account. Confirm delivery
and open the link on the staging reader site configured by `MAIN_WEB_URL`.
The generic API response alone does not confirm delivery. Google-only accounts
skip password reset emails. Complaint replies also use this SMTP configuration.
