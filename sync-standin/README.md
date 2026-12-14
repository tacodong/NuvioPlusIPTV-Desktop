# Live TV Setup Sync stand-in

Setup Sync on the desktop builds (Mac, Windows and Linux), until homelessbrian's livetv-cloud accepts them. His service only answers builds carrying his app key, so this small Cloudflare Worker keeps the setup in sync between desktop installs signed in to the same Nuvio account in the meantime. TV and phone keep using his service.

It speaks the protocol the app already uses (`/v1/setup`, `/v1/setup/previous`, written from `LiveTvCloudSync.kt`, not from his Worker):

- The app sends its Nuvio access token; the Worker asks Nuvio's sign-in server (`AUTH_URL`) whose it is and remembers only a hash of it for 5 minutes.
- Only accounts listed in the `ALLOWED_EMAILS` secret can use it.
- One setup per account plus the one before it, in D1, compressed and encrypted with the `DATA_KEY` secret.
- A save names the revision it was based on; an out-of-date one gets 409. Limits: 5 MB per save, 500 saves per day.

## Deploy

```bash
npx wrangler@4.171.0 d1 create livetv-sync-standin            # put the id in wrangler.toml
npx wrangler@4.171.0 d1 execute livetv-sync-standin --remote --file schema.sql
openssl rand -base64 32 | npx wrangler@4.171.0 secret put DATA_KEY
npx wrangler@4.171.0 secret put ALLOWED_EMAILS                  # comma-separated Nuvio sign-in emails
npx wrangler@4.171.0 deploy
```

Then set the fork's `LIVETV_SYNC_URL` repo secret to the Worker's address; desktop release builds sync there.

## Test

`node --test test/` runs the Worker locally (`wrangler dev --local`) against a fake sign-in server.

## Cutover and retirement

When Brian provides an app key, set the `LIVETV_APP_KEY` secret, remove the `LIVETV_SYNC_URL` override and publish the approved Desktop build. A build targeting the official endpoint with that key uses the native protocol. The [TV relay](../tv-relay/README.md) retires its local pairing and the new service starts with a separate merge baseline. Review the saved setup on first use. Turning off the relay does not opt anyone into cloud sync.

Verify the intended account and a real change from TV to Desktop before retiring the Worker, D1 data or relay guest. Keep rollback available until that verification succeeds.
