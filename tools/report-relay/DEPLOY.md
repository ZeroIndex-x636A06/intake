# Deploy the report relay (for a Claude Code session on the home server)

Follow these steps in order. Ask the user whenever a choice is marked **ASK**. Never print the token or key back into
chat or logs, never commit `.env`, and never open router ports without the user saying yes.

Background: the relay (`relay.py`) receives problem reports from the Intake app and files them as GitHub issues labelled
`from-app` in `ZeroIndex-x636A06/intake`. It keeps working after that repo goes private.

1. **Where to put it. ASK** the user for the path next to their other docker compose projects (for example
   `~/docker/intake-report-relay`). Copy this folder (`relay.py`, `Dockerfile`, `docker-compose.yml`, `.gitignore`) there.
2. **The `.env` file.** In that folder create `.env` with mode 600:
   ```
   GITHUB_TOKEN=<token>
   GITHUB_REPO=ZeroIndex-x636A06/intake
   APP_KEY=<long random string>
   ```
   - **ASK** the user to paste or place the token themselves. It must be a fine-grained token for
     `ZeroIndex-x636A06/intake` only, with **Issues: Read and write** and nothing else. It lives only in this `.env`.
   - Generate `APP_KEY` with `openssl rand -hex 24` and write it straight into `.env`. Tell the user where it is (they
     need the same value for the app build), but do not echo it unless they ask.
3. **Start it:** `docker compose up -d --build`
4. **Check it:** `curl http://localhost:8787/health` should print `{"ok": true}`. If not, `docker compose logs`.
5. **Make it reachable from friends' phones over HTTPS. ASK** which they want, and do only that one:
   - **A reverse proxy they already run** (Caddy, Nginx Proxy Manager or Traefik): add a host such as
     `report.<their-domain>` forwarding to `127.0.0.1:8787` (or the container on the proxy's network) with a certificate.
     Then set `TRUST_PROXY=1` in `docker-compose.yml` so the per-IP limit sees real addresses.
   - **Cloudflare Tunnel** (`cloudflared`): a tunnel from a hostname to `http://localhost:8787`. Set `TRUST_PROXY=1`.
   - **Tailscale Funnel**: `tailscale funnel 8787` gives a public `https://<machine>.<tailnet>.ts.net` URL. Set `TRUST_PROXY=1`.
   Do not forward router ports unless the user explicitly asks for that. After any change, `docker compose up -d`.
6. **Test with a real issue.** This files a real issue in the repo; tell the user first, then close the issue after:
   ```sh
   curl -i -X POST "https://<public-host>/report" \
     -H "X-Intake-Key: $(grep ^APP_KEY= .env | cut -d= -f2-)" -H "content-type: application/json" \
     -d '{"reportId":"deploy-test-0001","title":"Relay deploy test","body":"### What happened\n\nTesting the relay. Safe to close."}'
   ```
   Expect `201 {"ok": true}` and an issue titled "[App] Relay deploy test" labelled `from-app`. Sending it again must
   not create a second issue. A wrong key must give 401.
7. **Hand back the URL.** Give the user the HTTPS URL ending in `/report`. They build it into the app by adding to
   `local.properties` (untracked) `REPORT_URL=https://<public-host>/report` and `REPORT_KEY=<the APP_KEY value>`, then
   rebuilding the app.
