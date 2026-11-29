import http from "node:http";
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { DatabaseSync } from "node:sqlite";

const HOST = process.env.HYPE_HOST || "127.0.0.1";
const PORT = Number(process.env.HYPE_PORT || 4120);
const BASE_DIR = process.env.HYPE_BASE_DIR || "/opt/hype-license";
const DATA_DIR = path.join(BASE_DIR, "data");
const KEYS_DIR = path.join(BASE_DIR, "keys");
const DB_PATH = path.join(DATA_DIR, "licenses.db");
const PRIV_KEY_PATH = path.join(KEYS_DIR, "private.pem");
const PUB_KEY_PATH = path.join(KEYS_DIR, "public.pem");
const OFFLINE_TTL_SEC = 86400; // 24 hours
const RATE_LIMIT_MAX = 30;
const RATE_LIMIT_WINDOW_MS = 60_000;

fs.mkdirSync(DATA_DIR, { recursive: true });
fs.mkdirSync(KEYS_DIR, { recursive: true });

function loadOrCreateKeys() {
  if (!fs.existsSync(PRIV_KEY_PATH) || !fs.existsSync(PUB_KEY_PATH)) {
    const { privateKey, publicKey } = crypto.generateKeyPairSync("ed25519", {
      privateKeyEncoding: { type: "pkcs8", format: "pem" },
      publicKeyEncoding: { type: "spki", format: "pem" },
    });
    fs.writeFileSync(PRIV_KEY_PATH, privateKey, { mode: 0o600 });
    fs.writeFileSync(PUB_KEY_PATH, publicKey, { mode: 0o644 });
  }
  const privPem = fs.readFileSync(PRIV_KEY_PATH, "utf8");
  const pubPem = fs.readFileSync(PUB_KEY_PATH, "utf8");
  return {
    privateKey: crypto.createPrivateKey(privPem),
    publicKey: crypto.createPublicKey(pubPem),
  };
}

const { privateKey } = loadOrCreateKeys();

const db = new DatabaseSync(DB_PATH);
db.exec(`
  PRAGMA journal_mode = WAL;
  CREATE TABLE IF NOT EXISTS licenses (
    code TEXT PRIMARY KEY,
    bound_hwid TEXT,
    plan TEXT NOT NULL DEFAULT 'standard',
    note TEXT DEFAULT '',
    created_at INTEGER NOT NULL,
    activated_at INTEGER,
    expires_at INTEGER,
    revoked INTEGER NOT NULL DEFAULT 0,
    last_seen_at INTEGER,
    last_version TEXT
  );
  CREATE TABLE IF NOT EXISTS audit_log (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    ts INTEGER NOT NULL,
    action TEXT NOT NULL,
    code TEXT,
    hwid TEXT,
    detail TEXT
  );
`);

const stmtFind = db.prepare("SELECT * FROM licenses WHERE code = ?");
const stmtBind = db.prepare(
  "UPDATE licenses SET bound_hwid = ?, activated_at = ?, last_seen_at = ?, last_version = ? WHERE code = ?"
);
const stmtTouch = db.prepare(
  "UPDATE licenses SET last_seen_at = ?, last_version = ? WHERE code = ?"
);
const stmtAudit = db.prepare(
  "INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, ?, ?, ?, ?)"
);

// Sliding-window per-IP rate limiter
const rateBuckets = new Map();
setInterval(() => {
  const cutoff = Date.now() - RATE_LIMIT_WINDOW_MS;
  for (const [ip, timestamps] of rateBuckets.entries()) {
    const fresh = timestamps.filter((t) => t > cutoff);
    if (fresh.length === 0) {
      rateBuckets.delete(ip);
    } else {
      rateBuckets.set(ip, fresh);
    }
  }
}, RATE_LIMIT_WINDOW_MS).unref();

function getClientIp(req) {
  const cfIp = req.headers["cf-connecting-ip"];
  if (typeof cfIp === "string" && cfIp.trim()) return cfIp.trim();
  const xff = req.headers["x-forwarded-for"];
  if (typeof xff === "string" && xff.trim()) return xff.split(",")[0].trim();
  return req.socket?.remoteAddress || "unknown";
}

function isRateLimited(ip) {
  const nowMs = Date.now();
  const cutoff = nowMs - RATE_LIMIT_WINDOW_MS;
  const list = (rateBuckets.get(ip) || []).filter((t) => t > cutoff);
  if (list.length >= RATE_LIMIT_MAX) {
    rateBuckets.set(ip, list);
    return true;
  }
  list.push(nowMs);
  rateBuckets.set(ip, list);
  return false;
}

function json(res, status, body) {
  const buf = Buffer.from(JSON.stringify(body), "utf8");
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": buf.length,
    "Cache-Control": "no-store",
  });
  res.end(buf);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    let size = 0;
    req.on("data", (chunk) => {
      size += chunk.length;
      if (size > 8192) {
        reject(new Error("BODY_TOO_LARGE"));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
      try {
        const raw = Buffer.concat(chunks).toString("utf8");
        resolve(raw ? JSON.parse(raw) : {});
      } catch {
        reject(new Error("INVALID_JSON"));
      }
    });
    req.on("error", reject);
  });
}

function issueSignedToken(row, hwid, now) {
  const expiresAt = row.expires_at ?? null;
  const verifiedUntil =
    expiresAt !== null ? Math.min(now + OFFLINE_TTL_SEC, expiresAt) : now + OFFLINE_TTL_SEC;
  const payloadObj = {
    code: row.code,
    hwid,
    plan: row.plan || "standard",
    issuedAt: now,
    verifiedUntil,
    expiresAt,
  };
  const payloadJson = JSON.stringify(payloadObj);
  const payloadB64 = Buffer.from(payloadJson, "utf8").toString("base64");
  const sig = crypto.sign(null, Buffer.from(payloadJson, "utf8"), privateKey);
  const signatureB64 = sig.toString("base64");
  return {
    ok: true,
    payload: payloadB64,
    signature: signatureB64,
    verifiedUntil,
    expiresAt,
    plan: payloadObj.plan,
  };
}

function handleAuth(req, res, allowBind) {
  const ip = getClientIp(req);
  if (isRateLimited(ip)) {
    return json(res, 429, { ok: false, error: "RATE_LIMITED" });
  }

  readJsonBody(req)
    .then((body) => {
      const now = Math.floor(Date.now() / 1000);
      const code = String(body.code || "").trim().toUpperCase();
      const hwid = String(body.hwid || "").trim();
      const modVersion = String(body.modVersion || "").trim().slice(0, 64);

      if (!code || code.length > 64 || !hwid || hwid.length < 16 || hwid.length > 128) {
        return json(res, 400, { ok: false, error: "BAD_REQUEST" });
      }

      const row = stmtFind.get(code);
      if (!row) {
        stmtAudit.run(now, allowBind ? "ACTIVATE_FAIL" : "VERIFY_FAIL", code, hwid, `INVALID_CODE ip=${ip}`);
        return json(res, 404, { ok: false, error: "INVALID_CODE" });
      }
      if (row.revoked === 1) {
        stmtAudit.run(now, allowBind ? "ACTIVATE_FAIL" : "VERIFY_FAIL", code, hwid, `REVOKED ip=${ip}`);
        return json(res, 403, { ok: false, error: "REVOKED" });
      }
      if (row.expires_at !== null && now > row.expires_at) {
        stmtAudit.run(now, allowBind ? "ACTIVATE_FAIL" : "VERIFY_FAIL", code, hwid, `EXPIRED ip=${ip}`);
        return json(res, 403, { ok: false, error: "EXPIRED" });
      }

      if (!row.bound_hwid) {
        if (!allowBind) {
          return json(res, 403, { ok: false, error: "NOT_ACTIVATED" });
        }
        stmtBind.run(hwid, now, now, modVersion, code);
        stmtAudit.run(now, "ACTIVATE_BIND", code, hwid, `v=${modVersion} ip=${ip}`);
      } else if (row.bound_hwid !== hwid) {
        stmtAudit.run(now, "HWID_MISMATCH", code, hwid, `bound=${row.bound_hwid.slice(0, 12)} ip=${ip}`);
        return json(res, 403, { ok: false, error: "HWID_MISMATCH" });
      } else {
        stmtTouch.run(now, modVersion, code);
        stmtAudit.run(now, allowBind ? "ACTIVATE_OK" : "VERIFY_OK", code, hwid, `v=${modVersion} ip=${ip}`);
      }

      return json(res, 200, issueSignedToken(row, hwid, now));
    })
    .catch((err) => {
      json(res, 400, { ok: false, error: err.message || "BAD_REQUEST" });
    });
}

const server = http.createServer((req, res) => {
  const url = (req.url || "/").split("?")[0];
  if (req.method === "GET" && url === "/health") {
    return json(res, 200, { ok: true, service: "hype-license" });
  }
  if (req.method === "POST" && url === "/api/v1/activate") {
    return handleAuth(req, res, true);
  }
  if (req.method === "POST" && url === "/api/v1/verify") {
    return handleAuth(req, res, false);
  }
  return json(res, 404, { ok: false, error: "NOT_FOUND" });
});

function shutdown() {
  server.close(() => {
    try {
      db.close();
    } catch {}
    process.exit(0);
  });
  setTimeout(() => process.exit(0), 3000).unref();
}

process.on("SIGTERM", shutdown);
process.on("SIGINT", shutdown);

server.listen(PORT, HOST, () => {
  console.log(`hype-license listening on http://${HOST}:${PORT}`);
});
