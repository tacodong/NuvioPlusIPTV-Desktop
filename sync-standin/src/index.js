// Stand-in for Live TV Setup Sync on the Mac build, until homelessbrian's livetv-cloud accepts it.
// Speaks the same /v1/setup protocol the app uses (see LiveTvCloudSync.kt), written from that
// client code, not from his Worker. One saved setup (and the one before it) per Nuvio account.

const MAX_BODY = 5 * 1024 * 1024; // what a save may send
const MAX_STORED = 1_900_000; // a D1 value is capped near 2 MB; stored compressed and encrypted
const SAVES_PER_DAY = 500;
const AUTH_CACHE_MS = 5 * 60 * 1000;

const authCache = new Map(); // sha256(token) -> { uid, email, until }

export default {
  async fetch(request, env) {
    try {
      return await handle(request, env);
    } catch (e) {
      console.log("error", e && e.message);
      return json(500, { error: "server_error" });
    }
  },
};

export async function handle(request, env) {
  const url = new URL(request.url);
  const path = url.pathname.replace(/\/+$/, "");

  if (path === "/v1/health") return json(200, { ok: true, service: "livetv-sync-standin" });
  if (path !== "/v1/setup" && path !== "/v1/setup/previous") return json(404, { error: "not_found" });

  const user = await authenticate(request, env);
  if (!user) return json(401, { error: "unauthorized" });
  if (!allowed(user, env)) return json(403, { error: "account_not_allowed" });

  const method = request.method.toUpperCase();
  if (path === "/v1/setup/previous") {
    if (method !== "GET") return json(405, { error: "method_not_allowed" });
    return readCopy(env, "previous_setups", user.uid);
  }
  if (method === "GET") return readCopy(env, "setups", user.uid);
  if (method === "PUT") return save(request, env, user.uid);
  if (method === "DELETE") {
    await env.DB.batch([
      env.DB.prepare("DELETE FROM setups WHERE uid = ?").bind(user.uid),
      env.DB.prepare("DELETE FROM previous_setups WHERE uid = ?").bind(user.uid),
    ]);
    return json(200, { deleted: true });
  }
  return json(405, { error: "method_not_allowed" });
}

// The token is checked with Nuvio's sign-in server; only a hash of it is kept, for 5 minutes.
async function authenticate(request, env) {
  const header = request.headers.get("Authorization") || "";
  const token = header.startsWith("Bearer ") ? header.slice(7).trim() : "";
  const apikey = request.headers.get("apikey") || "";
  if (!token || !apikey) return null;

  const key = await sha256Hex(token);
  const now = Date.now();
  const hit = authCache.get(key);
  if (hit && hit.until > now) return hit;

  const response = await fetch(`${env.AUTH_URL}/auth/v1/user`, {
    headers: { Authorization: `Bearer ${token}`, apikey },
  });
  if (response.status !== 200) return null;
  const body = await response.json().catch(() => null);
  if (!body || typeof body.id !== "string" || !body.id) return null;

  const user = { uid: body.id, email: String(body.email || "").toLowerCase(), until: now + AUTH_CACHE_MS };
  authCache.set(key, user);
  if (authCache.size > 1000) authCache.delete(authCache.keys().next().value);
  return user;
}

// ALLOWED_EMAILS (a secret, comma-separated) limits the service to this household's accounts.
function allowed(user, env) {
  const list = String(env.ALLOWED_EMAILS || "")
    .split(",")
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean);
  return list.length > 0 && list.includes(user.email);
}

async function readCopy(env, table, uid) {
  const row = await env.DB.prepare(
    `SELECT revision, saved_at, device, device_id, data FROM ${table} WHERE uid = ?`,
  ).bind(uid).first();
  if (!row) return json(404, { error: "not_found" });
  const data = JSON.parse(await unseal(env, row.data));
  return json(200, {
    revision: row.revision,
    savedAt: row.saved_at,
    device: row.device,
    deviceId: row.device_id,
    data,
  });
}

async function save(request, env, uid) {
  const length = Number(request.headers.get("Content-Length") || "0");
  if (length > MAX_BODY) return json(413, { error: "too_big" });
  const text = await request.text();
  if (text.length > MAX_BODY) return json(413, { error: "too_big" });

  let body;
  try {
    body = JSON.parse(text);
  } catch {
    return json(400, { error: "bad_json" });
  }
  const data = body && body.data;
  if (!data || typeof data !== "object" || Array.isArray(data) || Object.keys(data).length === 0) {
    return json(400, { error: "empty_setup" });
  }
  const baseRevision = Number.isInteger(body.baseRevision) ? body.baseRevision : -1;
  const device = String(body.device || "").slice(0, 200);
  const deviceId = String(body.deviceId || "").slice(0, 200);

  const today = new Date().toISOString().slice(0, 10);
  const current = await env.DB.prepare(
    "SELECT revision, saved_at, device, device_id, data, save_day, saves_today FROM setups WHERE uid = ?",
  ).bind(uid).first();
  const currentRevision = current ? current.revision : 0;
  if (baseRevision !== currentRevision) return json(409, { error: "conflict", revision: currentRevision });

  const savesToday = current && current.save_day === today ? current.saves_today : 0;
  if (savesToday >= SAVES_PER_DAY) return json(429, { error: "limit" });

  const sealed = await seal(env, JSON.stringify(data));
  if (sealed.length > MAX_STORED) return json(413, { error: "too_big" });

  const revision = currentRevision + 1;
  const savedAt = new Date().toISOString();
  const statements = [];
  if (current) {
    statements.push(
      env.DB.prepare(
        "INSERT OR REPLACE INTO previous_setups (uid, revision, saved_at, device, device_id, data) VALUES (?, ?, ?, ?, ?, ?)",
      ).bind(uid, current.revision, current.saved_at, current.device, current.device_id, current.data),
    );
  }
  // The revision check is repeated in the write, so two saves racing on one base can't both land.
  statements.push(
    env.DB.prepare(
      `INSERT INTO setups (uid, revision, saved_at, device, device_id, data, save_day, saves_today)
       VALUES (?, ?, ?, ?, ?, ?, ?, 1)
       ON CONFLICT(uid) DO UPDATE SET revision = excluded.revision, saved_at = excluded.saved_at,
         device = excluded.device, device_id = excluded.device_id, data = excluded.data,
         save_day = excluded.save_day, saves_today = ?
       WHERE setups.revision = ?`,
    ).bind(uid, revision, savedAt, device, deviceId, sealed, today, savesToday + 1, currentRevision),
  );
  const results = await env.DB.batch(statements);
  const written = results[results.length - 1];
  if (!written.meta || written.meta.changes !== 1) {
    return json(409, { error: "conflict", revision: currentRevision + 1 });
  }
  return json(200, { revision, savedAt });
}

// Stored as gzip, then AES-GCM with the DATA_KEY secret (base64, 32 bytes): iv(12) || ciphertext.
async function seal(env, text) {
  const compressed = await streamBytes(new Blob([text]).stream().pipeThrough(new CompressionStream("gzip")));
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const cipher = new Uint8Array(
    await crypto.subtle.encrypt({ name: "AES-GCM", iv }, await dataKey(env), compressed),
  );
  const out = new Uint8Array(iv.length + cipher.length);
  out.set(iv);
  out.set(cipher, iv.length);
  return out;
}

async function unseal(env, stored) {
  const bytes = stored instanceof Uint8Array ? stored : new Uint8Array(stored);
  const plain = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: bytes.slice(0, 12) },
    await dataKey(env),
    bytes.slice(12),
  );
  const text = await streamBytes(new Blob([plain]).stream().pipeThrough(new DecompressionStream("gzip")));
  return new TextDecoder().decode(text);
}

let cachedKey = null;
async function dataKey(env) {
  if (cachedKey && cachedKey.source === env.DATA_KEY) return cachedKey.key;
  const raw = Uint8Array.from(atob(env.DATA_KEY || ""), (c) => c.charCodeAt(0));
  if (raw.length !== 32) throw new Error("DATA_KEY must be 32 bytes, base64");
  const key = await crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]);
  cachedKey = { source: env.DATA_KEY, key };
  return key;
}

async function streamBytes(stream) {
  return new Uint8Array(await new Response(stream).arrayBuffer());
}

async function sha256Hex(text) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function json(status, body) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" },
  });
}
