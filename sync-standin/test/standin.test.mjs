// Runs the Worker under `wrangler dev --local` with a fake Nuvio sign-in server and checks the
// protocol the app relies on. Run: node --test test/ (from sync-standin/).
import { test, before, after } from "node:test";
import assert from "node:assert/strict";
import { spawn, execFileSync } from "node:child_process";
import { createServer } from "node:http";
import { mkdtempSync, writeFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join, dirname } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const WRANGLER = ["--yes", "wrangler@4.171.0"];
const users = {
  "token-a": { id: "user-a", email: "Family@Example.com" },
  "token-b": { id: "user-b", email: "family@example.com" },
  "token-x": { id: "user-x", email: "stranger@example.com" },
};
let auth, worker, state, base;

before(async () => {
  auth = createServer((req, res) => {
    const token = (req.headers.authorization || "").replace("Bearer ", "");
    const user = req.headers.apikey === "pk" ? users[token] : undefined;
    res.writeHead(user ? 200 : 401, { "Content-Type": "application/json" });
    res.end(JSON.stringify(user || { error: "bad" }));
  });
  await new Promise((r) => auth.listen(0, "127.0.0.1", r));
  const authUrl = `http://127.0.0.1:${auth.address().port}`;

  state = mkdtempSync(join(tmpdir(), "standin-"));
  const key = Buffer.alloc(32, 7).toString("base64");
  writeFileSync(join(state, "dev.vars"), `DATA_KEY=${key}\nALLOWED_EMAILS=family@example.com\nAUTH_URL=${authUrl}\n`);
  execFileSync("npx", [...WRANGLER, "d1", "execute", "livetv-sync-standin", "--local",
    "--persist-to", state, "--file", "schema.sql"], { cwd: root, stdio: "ignore" });

  const port = 18000 + Math.floor(Math.random() * 1000);
  worker = spawn("npx", [...WRANGLER, "dev", "--local", "--port", String(port), "--persist-to", state,
    "--env-file", join(state, "dev.vars"), "--show-interactive-dev-session=false"], { cwd: root, stdio: "pipe" });
  base = `http://127.0.0.1:${port}`;
  for (let i = 0; i < 120; i++) {
    try {
      if ((await fetch(`${base}/v1/health`)).ok) return;
    } catch {}
    await new Promise((r) => setTimeout(r, 500));
  }
  throw new Error("wrangler dev did not start");
});

after(() => {
  worker?.kill();
  auth?.close();
  rmSync(state, { recursive: true, force: true });
});

const call = (method, path, token, body) =>
  fetch(base + path, {
    method,
    headers: {
      ...(token ? { Authorization: `Bearer ${token}`, apikey: "pk" } : {}),
      ...(body ? { "Content-Type": "application/json" } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });

test("health needs no sign-in", async () => {
  assert.equal((await call("GET", "/v1/health")).status, 200);
});

test("sign-in and household list are enforced", async () => {
  assert.equal((await call("GET", "/v1/setup")).status, 401);
  assert.equal((await call("GET", "/v1/setup", "nope")).status, 401);
  assert.equal((await call("GET", "/v1/setup", "token-x")).status, 403);
});

test("save, read, conflict, previous copy, delete", async () => {
  assert.equal((await call("GET", "/v1/setup", "token-a")).status, 404);

  const first = await call("PUT", "/v1/setup", "token-a", {
    baseRevision: 0, device: "MacBook Pro", deviceId: "d1", data: { playlists: [{ url: "http://x/get.php?u=1" }] },
  });
  assert.equal(first.status, 200);
  assert.equal((await first.json()).revision, 1);

  const read = await (await call("GET", "/v1/setup", "token-a")).json();
  assert.equal(read.revision, 1);
  assert.equal(read.device, "MacBook Pro");
  assert.deepEqual(read.data, { playlists: [{ url: "http://x/get.php?u=1" }] });

  const stale = await call("PUT", "/v1/setup", "token-a", { baseRevision: 0, device: "Other", deviceId: "d2", data: { a: 1 } });
  assert.equal(stale.status, 409);
  assert.equal((await stale.json()).revision, 1);

  const second = await call("PUT", "/v1/setup", "token-a", { baseRevision: 1, device: "Other", deviceId: "d2", data: { a: 2 } });
  assert.equal((await second.json()).revision, 2);
  const previous = await (await call("GET", "/v1/setup/previous", "token-a")).json();
  assert.equal(previous.revision, 1);
  assert.equal(previous.data.playlists.length, 1);

  // Each account has its own copy.
  assert.equal((await call("GET", "/v1/setup", "token-b")).status, 404);

  assert.equal((await call("PUT", "/v1/setup", "token-a", { baseRevision: 2, data: {} })).status, 400);
  assert.equal((await call("DELETE", "/v1/setup", "token-a")).status, 200);
  assert.equal((await call("GET", "/v1/setup", "token-a")).status, 404);
  assert.equal((await call("GET", "/v1/setup/previous", "token-a")).status, 404);
});

test("oversized setup is refused", async () => {
  const big = { blob: "x".repeat(5 * 1024 * 1024 + 10) };
  assert.equal((await call("PUT", "/v1/setup", "token-b", { baseRevision: 0, data: big })).status, 413);
});
