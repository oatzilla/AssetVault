// AssetVault Zero-Knowledge E2EE Sync API (Cloudflare Workers + D1)
// Security: Constant-time Bearer token comparison (Web Crypto SHA-256),
// strict payload bounds, zero plaintext storage (AES-256-GCM ciphertext only).

const MAX_RECORD_BATCH = 200;
const MAX_BLOB_B64_LEN = 3_000_000; // ~2.2 MB encrypted payload per attachment
const ALLOWED_ENTITY_TYPES = new Set([
  "ASSET",
  "ASSET_SPEC",
  "REMINDER_RULE",
  "SERVICE_LOG",
  "CARD_ITEM",
  "CONTACT_TECH",
  "ATTACHMENT_META",
]);

function securityHeaders(extra = {}) {
  return {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store, no-cache, must-revalidate",
    "X-Content-Type-Options": "nosniff",
    "X-Frame-Options": "DENY",
    "Strict-Transport-Security": "max-age=63072000; includeSubDomains; preload",
    ...extra,
  };
}

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: securityHeaders(),
  });
}

async function constantTimeEqual(a, b) {
  const enc = new TextEncoder();
  const [ha, hb] = await Promise.all([
    crypto.subtle.digest("SHA-256", enc.encode(a)),
    crypto.subtle.digest("SHA-256", enc.encode(b)),
  ]);
  const ba = new Uint8Array(ha);
  const bb = new Uint8Array(hb);
  let diff = 0;
  for (let i = 0; i < ba.length; i++) {
    diff |= ba[i] ^ bb[i];
  }
  return diff === 0;
}

async function verifyAuth(request, env) {
  const secret = env.VAULT_API_TOKEN;
  if (!secret || typeof secret !== "string" || secret.length < 16) {
    return false;
  }
  const auth = request.headers.get("Authorization") || "";
  if (!auth.startsWith("Bearer ")) return false;
  const token = auth.slice(7).trim();
  if (!token) return false;
  return constantTimeEqual(token, secret);
}

function logEvent(level, event, meta = {}) {
  console.log(
    JSON.stringify({
      ts: new Date().toISOString(),
      level,
      service: "assetvault-api",
      event,
      ...meta,
    })
  );
}

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    const path = url.pathname;
    const method = request.method;

    try {
      // Public health endpoint (no sensitive info)
      if (method === "GET" && path === "/health") {
        return jsonResponse({
          status: "ok",
          service: "assetvault-api",
          e2ee: "AES-256-GCM",
          ts: Date.now(),
        });
      }

      // All /v1/* endpoints require constant-time Bearer token auth
      const authed = await verifyAuth(request, env);
      if (!authed) {
        logEvent("warn", "auth_failed", { path, method });
        return jsonResponse({ error: "unauthorized" }, 401);
      }

      // GET /v1/vault/meta
      if (method === "GET" && path === "/v1/vault/meta") {
        const row = await env.DB.prepare(
          "SELECT id, salt_b64, verifier_b64, kdf_iterations, updated_at FROM vault_meta WHERE id = 'primary'"
        ).first();
        return jsonResponse({ meta: row || null });
      }

      // PUT /v1/vault/meta
      if (method === "PUT" && path === "/v1/vault/meta") {
        const body = await request.json();
        const { salt_b64, verifier_b64, kdf_iterations } = body || {};
        if (
          typeof salt_b64 !== "string" ||
          salt_b64.length < 16 ||
          typeof verifier_b64 !== "string" ||
          verifier_b64.length < 16
        ) {
          return jsonResponse({ error: "invalid_vault_meta" }, 400);
        }
        const iters = Number.isInteger(kdf_iterations)
          ? Math.max(100000, Math.min(600000, kdf_iterations))
          : 120000;
        const now = Date.now();
        await env.DB.prepare(
          `INSERT INTO vault_meta (id, salt_b64, verifier_b64, kdf_iterations, updated_at)
           VALUES ('primary', ?, ?, ?, ?)
           ON CONFLICT(id) DO UPDATE SET
             salt_b64 = excluded.salt_b64,
             verifier_b64 = excluded.verifier_b64,
             kdf_iterations = excluded.kdf_iterations,
             updated_at = excluded.updated_at`
        )
          .bind(salt_b64, verifier_b64, iters, now)
          .run();
        logEvent("info", "vault_meta_updated", { kdf_iterations: iters });
        return jsonResponse({ ok: true, updated_at: now });
      }

      // POST /v1/sync/push
      if (method === "POST" && path === "/v1/sync/push") {
        const body = await request.json();
        const records = Array.isArray(body?.records) ? body.records : null;
        if (!records || records.length > MAX_RECORD_BATCH) {
          return jsonResponse({ error: "invalid_records_batch" }, 400);
        }
        if (records.length === 0) {
          return jsonResponse({ ok: true, accepted: 0, server_time: Date.now() });
        }

        const stmts = [];
        for (const r of records) {
          if (
            !r ||
            typeof r.id !== "string" ||
            r.id.length < 1 ||
            r.id.length > 128 ||
            !ALLOWED_ENTITY_TYPES.has(r.entity_type) ||
            typeof r.ciphertext_b64 !== "string" ||
            r.ciphertext_b64.length > 500_000 ||
            typeof r.iv_b64 !== "string" ||
            typeof r.updated_at !== "number"
          ) {
            return jsonResponse({ error: "invalid_record_item", id: r?.id || null }, 400);
          }
          const ver = Number.isInteger(r.version) ? r.version : 1;
          const del = r.deleted ? 1 : 0;
          const dev = typeof r.device_id === "string" ? r.device_id.slice(0, 64) : "unknown";
          // Last-Write-Wins (LWW) guarded upsert
          stmts.push(
            env.DB.prepare(
              `INSERT INTO vault_records
                (id, entity_type, ciphertext_b64, iv_b64, version, deleted, device_id, updated_at)
               VALUES (?, ?, ?, ?, ?, ?, ?, ?)
               ON CONFLICT(id) DO UPDATE SET
                 entity_type = excluded.entity_type,
                 ciphertext_b64 = excluded.ciphertext_b64,
                 iv_b64 = excluded.iv_b64,
                 version = excluded.version,
                 deleted = excluded.deleted,
                 device_id = excluded.device_id,
                 updated_at = excluded.updated_at
               WHERE excluded.updated_at >= vault_records.updated_at`
            ).bind(r.id, r.entity_type, r.ciphertext_b64, r.iv_b64, ver, del, dev, r.updated_at)
          );
        }

        await env.DB.batch(stmts);
        logEvent("info", "sync_push", { count: records.length });
        return jsonResponse({
          ok: true,
          accepted: records.length,
          server_time: Date.now(),
        });
      }

      // GET /v1/sync/pull?since=0&limit=200
      if (method === "GET" && path === "/v1/sync/pull") {
        const since = Math.max(0, parseInt(url.searchParams.get("since") || "0", 10) || 0);
        const limit = Math.max(
          1,
          Math.min(MAX_RECORD_BATCH, parseInt(url.searchParams.get("limit") || "200", 10) || 200)
        );
        const res = await env.DB.prepare(
          `SELECT id, entity_type, ciphertext_b64, iv_b64, version, deleted, device_id, updated_at
           FROM vault_records
           WHERE updated_at > ?
           ORDER BY updated_at ASC
           LIMIT ?`
        )
          .bind(since, limit)
          .all();

        const rows = res.results || [];
        const nextCursor = rows.length > 0 ? rows[rows.length - 1].updated_at : since;
        logEvent("info", "sync_pull", { since, returned: rows.length });
        return jsonResponse({
          records: rows,
          next_since: nextCursor,
          has_more: rows.length === limit,
          server_time: Date.now(),
        });
      }

      // Blob endpoints: /v1/blobs/:id
      const blobMatch = path.match(/^\/v1\/blobs\/([a-zA-Z0-9_-]{1,128})$/);
      if (blobMatch) {
        const blobId = blobMatch[1];

        if (method === "PUT") {
          const body = await request.json();
          const { mime_type, ciphertext_b64, iv_b64, size_bytes, sha256 } = body || {};
          if (
            typeof mime_type !== "string" ||
            typeof ciphertext_b64 !== "string" ||
            ciphertext_b64.length > MAX_BLOB_B64_LEN ||
            typeof iv_b64 !== "string" ||
            typeof sha256 !== "string"
          ) {
            return jsonResponse({ error: "invalid_blob_payload" }, 400);
          }
          const now = Date.now();
          await env.DB.prepare(
            `INSERT INTO vault_blobs (id, mime_type, ciphertext_b64, iv_b64, size_bytes, sha256, deleted, updated_at)
             VALUES (?, ?, ?, ?, ?, ?, 0, ?)
             ON CONFLICT(id) DO UPDATE SET
               mime_type = excluded.mime_type,
               ciphertext_b64 = excluded.ciphertext_b64,
               iv_b64 = excluded.iv_b64,
               size_bytes = excluded.size_bytes,
               sha256 = excluded.sha256,
               deleted = 0,
               updated_at = excluded.updated_at`
          )
            .bind(blobId, mime_type, ciphertext_b64, iv_b64, Number(size_bytes) || 0, sha256, now)
            .run();
          logEvent("info", "blob_put", { id: blobId, size_bytes: Number(size_bytes) || 0 });
          return jsonResponse({ ok: true, id: blobId, updated_at: now });
        }

        if (method === "GET") {
          const row = await env.DB.prepare(
            "SELECT id, mime_type, ciphertext_b64, iv_b64, size_bytes, sha256, updated_at FROM vault_blobs WHERE id = ? AND deleted = 0"
          )
            .bind(blobId)
            .first();
          if (!row) return jsonResponse({ error: "blob_not_found" }, 404);
          return jsonResponse({ blob: row });
        }

        if (method === "DELETE") {
          const now = Date.now();
          await env.DB.prepare(
            "UPDATE vault_blobs SET deleted = 1, ciphertext_b64 = '', iv_b64 = '', updated_at = ? WHERE id = ?"
          )
            .bind(now, blobId)
            .run();
          logEvent("info", "blob_delete", { id: blobId });
          return jsonResponse({ ok: true, id: blobId, updated_at: now });
        }
      }

      // GET /v1/update/latest — Private GitHub Releases proxy (requires optional GITHUB_TOKEN secret on Worker)
      if (method === "GET" && path === "/v1/update/latest") {
        const ghToken = env.GITHUB_TOKEN;
        const ghRepo = env.GITHUB_REPO || "oatzilla/AssetVault";
        if (!ghToken) {
          return jsonResponse({ error: "github_token_not_configured" }, 503);
        }
        const ghResp = await fetch(`https://api.github.com/repos/${ghRepo}/releases/latest`, {
          headers: {
            "Authorization": `Bearer ${ghToken}`,
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "AssetVault-Worker/1.4",
          },
        });
        if (!ghResp.ok) {
          return jsonResponse({ error: "github_upstream_error", status: ghResp.status }, ghResp.status);
        }
        const rel = await ghResp.json();
        const apk = (rel.assets || []).find((a) => typeof a.name === "string" && a.name.toLowerCase().endsWith(".apk"));
        return jsonResponse({
          tag_name: rel.tag_name || "",
          name: rel.name || rel.tag_name || "",
          body: rel.body || "",
          published_at: rel.published_at || "",
          asset_id: apk?.id || 0,
          asset_name: apk?.name || "",
          asset_size: apk?.size || 0,
        });
      }

      // GET /v1/update/download/:assetId — Streams private GitHub Release APK without buffering in memory
      const dlMatch = path.match(/^\/v1\/update\/download\/(\d{1,15})$/);
      if (method === "GET" && dlMatch) {
        const ghToken = env.GITHUB_TOKEN;
        const ghRepo = env.GITHUB_REPO || "oatzilla/AssetVault";
        if (!ghToken) {
          return jsonResponse({ error: "github_token_not_configured" }, 503);
        }
        const assetId = dlMatch[1];
        const ghResp = await fetch(`https://api.github.com/repos/${ghRepo}/releases/assets/${assetId}`, {
          headers: {
            "Authorization": `Bearer ${ghToken}`,
            "Accept": "application/octet-stream",
            "User-Agent": "AssetVault-Worker/1.4",
          },
          redirect: "follow",
        });
        if (!ghResp.ok || !ghResp.body) {
          return jsonResponse({ error: "apk_download_failed", status: ghResp.status }, ghResp.status || 502);
        }
        const outHeaders = new Headers({
          "Content-Type": "application/vnd.android.package-archive",
          "Cache-Control": "no-store",
          "X-Content-Type-Options": "nosniff",
        });
        const cl = ghResp.headers.get("Content-Length");
        if (cl) outHeaders.set("Content-Length", cl);
        return new Response(ghResp.body, { status: 200, headers: outHeaders });
      }

      // GET /v1/stats
      if (method === "GET" && path === "/v1/stats") {
        const [recStats, blobStats, meta] = await Promise.all([
          env.DB.prepare(
            "SELECT COUNT(*) AS total, SUM(CASE WHEN deleted = 0 THEN 1 ELSE 0 END) AS active, MAX(updated_at) AS last_updated FROM vault_records"
          ).first(),
          env.DB.prepare(
            "SELECT COUNT(*) AS count, COALESCE(SUM(size_bytes), 0) AS total_bytes FROM vault_blobs WHERE deleted = 0"
          ).first(),
          env.DB.prepare("SELECT updated_at FROM vault_meta WHERE id = 'primary'").first(),
        ]);
        return jsonResponse({
          vault_initialized: Boolean(meta),
          records_total: recStats?.total || 0,
          records_active: recStats?.active || 0,
          last_updated: recStats?.last_updated || 0,
          blobs_count: blobStats?.count || 0,
          blobs_bytes: blobStats?.total_bytes || 0,
          server_time: Date.now(),
        });
      }

      return jsonResponse({ error: "not_found" }, 404);
    } catch (err) {
      logEvent("error", "unhandled_exception", {
        path,
        method,
        message: err instanceof Error ? err.message : String(err),
      });
      return jsonResponse({ error: "internal_error" }, 500);
    }
  },
};
