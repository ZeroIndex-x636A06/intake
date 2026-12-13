# Intake report relay

A small Python 3 server (standard library only) for the app's "Report a problem". The app posts a JSON report here, and
the relay files it as a GitHub issue labelled `from-app` in `ZeroIndex-x636A06/intake`. It runs in Docker on your own
server and is not part of the app build. It keeps working after the repo goes private.

## The GitHub token

Create a fine-grained personal access token for **ZeroIndex-x636A06/intake only**, with **Issues: Read and write** and
nothing else. It lives only in the server's `.env` file, never in the app or the repo.

## Settings (environment variables)

| Name | Default | Meaning |
| --- | --- | --- |
| `GITHUB_TOKEN` | required | The token above |
| `APP_KEY` | required | A long random string, e.g. `openssl rand -hex 24`. The app sends it as `X-Intake-Key` |
| `GITHUB_REPO` | `ZeroIndex-x636A06/intake` | Where issues go |
| `PORT` | `8787` | Listen port |
| `RATE_PER_HOUR` | `10` | Reports per IP per hour (in memory) |
| `MAX_BYTES` | `16384` | Largest request body |
| `TRUST_PROXY` | `0` | Set `1` only behind a proxy or tunnel you control, to read `X-Forwarded-For` |
| `DATA_DIR` | `/data` | Holds `filed.json`, the reportIds already filed, so a restart or app resend never duplicates |

## Behaviour

`POST /report` only (plus `GET /health`). Checks the key, the size and that the body is a JSON object. Strips tags and
control characters and removes the `@` from mentions so nobody is notified. Replies `201 {"ok": true}`, a 4xx (the app
drops that report) or 429/5xx (the app retries later). It logs one line per report without the text.

## Run it

See `DEPLOY.md`. In short: create `.env`, run `docker compose up -d --build`, check `curl http://localhost:8787/health`,
put HTTPS in front, then build the app with `REPORT_URL=https://<your-host>/report` and the same `REPORT_KEY=<APP_KEY>`
in `local.properties`.

## About the key

The key is built into the app, so anyone who unpacks the APK can read it. It is a speed bump against casual spam, not a
secret. The size cap, the rate limit, the sanitising and a token that can only write issues are the real protection. To
rotate: change `APP_KEY`, restart, ship a new build.

## Test

`python3 -m unittest test_relay` (in this folder). GitHub is mocked.
