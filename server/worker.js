// Cockpit sync server: a tiny Cloudflare Worker + D1 database.
// It stores an encrypted copy of the app's data per account. Everything is encrypted on the phone,
// so this server (and whoever runs it) can't read tasks or passwords. See README.md for setup.

const MAX_ACCOUNTS = 25;              // keeps strangers from filling the free database
const MAX_BLOB_CHARS = 4_000_000;
const MAX_FAILS = 5;
const LOCK_MS = 15 * 60 * 1000;
const ID_RE = /^[A-Za-z0-9_-]{43}$/;  // 32 random-looking bytes, base64url

const json = (status, body) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });

async function sha256hex(text) {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function sameText(a, b) {
  if (a.length !== b.length) return false;
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}

export default {
  async fetch(request, env) {
    if (request.method === "GET") return json(200, { ok: true, service: "cockpit-sync" });
    if (request.method !== "POST") return json(405, { ok: false, error: "method" });

    let body;
    try {
      const text = await request.text();
      if (text.length > MAX_BLOB_CHARS + 2000) return json(413, { ok: false, error: "too_large" });
      body = JSON.parse(text);
    } catch (e) {
      return json(400, { ok: false, error: "bad_json" });
    }
    const op = body.op, id = body.id, auth = body.auth;
    if (typeof id !== "string" || !ID_RE.test(id) || typeof auth !== "string" || !ID_RE.test(auth)) {
      return json(400, { ok: false, error: "bad_request" });
    }
    const now = Date.now();
    const db = env.DB;

    if (op === "register") {
      const { wrappedKey, blob } = body;
      if (typeof wrappedKey !== "string" || wrappedKey.length > 400 || typeof blob !== "string" || blob.length > MAX_BLOB_CHARS) {
        return json(400, { ok: false, error: "bad_request" });
      }
      const count = await db.prepare("SELECT COUNT(*) AS n FROM accounts").first();
      if (count.n >= MAX_ACCOUNTS) return json(403, { ok: false, error: "closed" });
      const r = await db
        .prepare("INSERT INTO accounts (id, auth_hash, wrapped_key, blob, version, updated_at) VALUES (?1, ?2, ?3, ?4, 1, ?5) ON CONFLICT(id) DO NOTHING")
        .bind(id, await sha256hex(auth), wrappedKey, blob, now)
        .run();
      if (!r.meta.changes) return json(409, { ok: false, error: "exists" });
      return json(200, { ok: true, version: 1 });
    }

    if (!["login", "pull", "push", "changeAuth", "delete"].includes(op)) return json(400, { ok: false, error: "bad_op" });

    // Every other request has to prove it knows the password-derived key
    const row = await db.prepare("SELECT * FROM accounts WHERE id = ?1").bind(id).first();
    const authHash = await sha256hex(auth);
    if (!row) return json(401, { ok: false, error: "auth" });
    if (row.lock_until > now) return json(423, { ok: false, error: "locked", retryAfter: Math.ceil((row.lock_until - now) / 1000) });
    if (!sameText(authHash, row.auth_hash)) {
      const fails = row.fails + 1;
      if (fails >= MAX_FAILS) {
        await db.prepare("UPDATE accounts SET fails = 0, lock_until = ?2 WHERE id = ?1").bind(id, now + LOCK_MS).run();
      } else {
        await db.prepare("UPDATE accounts SET fails = ?2 WHERE id = ?1").bind(id, fails).run();
      }
      return json(401, { ok: false, error: "auth" });
    }
    if (row.fails) await db.prepare("UPDATE accounts SET fails = 0 WHERE id = ?1").bind(id).run();

    switch (op) {
      case "login":
        return json(200, { ok: true, wrappedKey: row.wrapped_key, blob: row.blob, version: row.version });

      case "pull":
        if (body.known === row.version) return json(200, { ok: true, version: row.version, same: true });
        return json(200, { ok: true, version: row.version, blob: row.blob });

      case "push": {
        const { blob, base } = body;
        if (typeof blob !== "string" || blob.length > MAX_BLOB_CHARS || !Number.isInteger(base)) return json(400, { ok: false, error: "bad_request" });
        // Only succeeds if nobody uploaded since the phone last looked
        const r = await db
          .prepare("UPDATE accounts SET blob = ?2, version = version + 1, updated_at = ?3 WHERE id = ?1 AND version = ?4")
          .bind(id, blob, now, base)
          .run();
        if (!r.meta.changes) {
          const cur = await db.prepare("SELECT blob, version FROM accounts WHERE id = ?1").bind(id).first();
          return json(409, { ok: false, error: "conflict", version: cur.version, blob: cur.blob });
        }
        return json(200, { ok: true, version: base + 1 });
      }

      case "changeAuth": {
        const { newAuth, wrappedKey } = body;
        if (typeof newAuth !== "string" || !ID_RE.test(newAuth) || typeof wrappedKey !== "string" || wrappedKey.length > 400) {
          return json(400, { ok: false, error: "bad_request" });
        }
        await db.prepare("UPDATE accounts SET auth_hash = ?2, wrapped_key = ?3 WHERE id = ?1").bind(id, await sha256hex(newAuth), wrappedKey).run();
        return json(200, { ok: true });
      }

      case "delete":
        await db.prepare("DELETE FROM accounts WHERE id = ?1").bind(id).run();
        return json(200, { ok: true });
    }
  },
};
