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
const OFFLINE_TTL_SEC = 86400; // max 24h offline grace (never past license expires_at)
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
    bound_hwids_json TEXT NOT NULL DEFAULT '[]',
    max_hwids INTEGER NOT NULL DEFAULT 1,
    plan TEXT NOT NULL DEFAULT 'standard',
    is_trial INTEGER NOT NULL DEFAULT 0,
    is_admin INTEGER NOT NULL DEFAULT 0,
    duration_sec INTEGER,
    redeem_deadline INTEGER,
    note TEXT DEFAULT '',
    created_at INTEGER NOT NULL,
    activated_at INTEGER,
    expires_at INTEGER,
    revoked INTEGER NOT NULL DEFAULT 0,
    last_seen_at INTEGER,
    last_version TEXT
  );
  CREATE TABLE IF NOT EXISTS trial_claims (
    hwid TEXT PRIMARY KEY,
    code TEXT NOT NULL,
    claimed_at INTEGER NOT NULL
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

function ensureColumn(sql) {
  try {
    db.exec(sql);
  } catch {
    // Column already exists
  }
}

// Non-destructive online schema migration for existing DBs
ensureColumn("ALTER TABLE licenses ADD COLUMN bound_hwids_json TEXT NOT NULL DEFAULT '[]'");
ensureColumn("ALTER TABLE licenses ADD COLUMN max_hwids INTEGER NOT NULL DEFAULT 1");
ensureColumn("ALTER TABLE licenses ADD COLUMN is_trial INTEGER NOT NULL DEFAULT 0");
ensureColumn("ALTER TABLE licenses ADD COLUMN is_admin INTEGER NOT NULL DEFAULT 0");
ensureColumn("ALTER TABLE licenses ADD COLUMN duration_sec INTEGER");
ensureColumn("ALTER TABLE licenses ADD COLUMN redeem_deadline INTEGER");

// Migrate legacy single bound_hwid values into bound_hwids_json
db.exec(`
  UPDATE licenses
  SET bound_hwids_json = json_array(bound_hwid)
  WHERE bound_hwid IS NOT NULL AND bound_hwid != ''
    AND (bound_hwids_json IS NULL OR bound_hwids_json = '[]');
`);

const stmtFind = db.prepare("SELECT * FROM licenses WHERE code = ?");
const stmtFindTrialClaim = db.prepare("SELECT * FROM trial_claims WHERE hwid = ?");
const stmtRecordTrialClaim = db.prepare(
  "INSERT OR IGNORE INTO trial_claims (hwid, code, claimed_at) VALUES (?, ?, ?)"
);
const stmtUpdateActivation = db.prepare(`
  UPDATE licenses
  SET bound_hwid = ?, bound_hwids_json = ?, activated_at = ?, expires_at = ?, last_seen_at = ?, last_version = ?
  WHERE code = ?
`);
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

function parseHwids(row) {
  const set = new Set();
  if (row.bound_hwid) set.add(String(row.bound_hwid));
  if (row.bound_hwids_json) {
    try {
      const arr = JSON.parse(row.bound_hwids_json);
      if (Array.isArray(arr)) {
        for (const h of arr) {
          if (typeof h === "string" && h.trim()) set.add(h.trim());
        }
      }
    } catch {
      // Ignore malformed json
    }
  }
  return Array.from(set);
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

function issueSignedToken(row, hwid, hwids, now) {
  const expiresAt = row.expires_at ?? null;
  const verifiedUntil =
    expiresAt !== null ? Math.min(now + OFFLINE_TTL_SEC, expiresAt) : now + OFFLINE_TTL_SEC;
  const maxDevices = Math.max(1, Number(row.max_hwids || 1));
  const payloadObj = {
    code: row.code,
    hwid,
    plan: row.plan || "standard",
    isTrial: Boolean(row.is_trial),
    isAdmin: Boolean(row.is_admin),
    issuedAt: now,
    activatedAt: row.activated_at ?? now,
    verifiedUntil,
    expiresAt,
    maxDevices,
    usedDevices: hwids.length,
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
    isTrial: payloadObj.isTrial,
    isAdmin: payloadObj.isAdmin,
    maxDevices,
    usedDevices: hwids.length,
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
      if (!row.activated_at && row.redeem_deadline !== null && now > row.redeem_deadline) {
        stmtAudit.run(now, allowBind ? "ACTIVATE_FAIL" : "VERIFY_FAIL", code, hwid, `CLAIM_EXPIRED ip=${ip}`);
        return json(res, 403, { ok: false, error: "CLAIM_EXPIRED" });
      }
      if (row.expires_at !== null && now > row.expires_at) {
        stmtAudit.run(now, allowBind ? "ACTIVATE_FAIL" : "VERIFY_FAIL", code, hwid, `EXPIRED ip=${ip}`);
        return json(res, 403, { ok: false, error: "EXPIRED" });
      }

      const hwids = parseHwids(row);
      const maxDevices = Math.max(1, Number(row.max_hwids || 1));
      const alreadyBoundHere = hwids.includes(hwid);

      if (!alreadyBoundHere) {
        if (!allowBind) {
          if (hwids.length === 0) {
            return json(res, 403, { ok: false, error: "NOT_ACTIVATED" });
          }
          stmtAudit.run(now, "HWID_MISMATCH", code, hwid, `verify_unbound ip=${ip}`);
          return json(res, 403, { ok: false, error: "HWID_MISMATCH" });
        }

        // Trial anti-abuse: 1 trial key redemption per physical HWID
        if (row.is_trial === 1) {
          const priorTrial = stmtFindTrialClaim.get(hwid);
          if (priorTrial && priorTrial.code !== code) {
            stmtAudit.run(now, "TRIAL_DENIED", code, hwid, `prior=${priorTrial.code} ip=${ip}`);
            return json(res, 403, { ok: false, error: "TRIAL_ALREADY_USED" });
          }
        }

        if (hwids.length >= maxDevices) {
          stmtAudit.run(now, "HWID_MISMATCH", code, hwid, `slots=${hwids.length}/${maxDevices} ip=${ip}`);
          return json(res, 403, { ok: false, error: maxDevices > 1 ? "MAX_DEVICES_REACHED" : "HWID_MISMATCH" });
        }

        const nextHwids = [...hwids, hwid];
        const activatedAt = row.activated_at || now;
        let nextExpiresAt = row.expires_at ?? null;
        if (!row.activated_at && nextExpiresAt === null && row.duration_sec && Number(row.duration_sec) > 0) {
          nextExpiresAt = now + Number(row.duration_sec);
        }

        stmtUpdateActivation.run(
          nextHwids[0],
          JSON.stringify(nextHwids),
          activatedAt,
          nextExpiresAt,
          now,
          modVersion,
          code
        );
        if (row.is_trial === 1) {
          stmtRecordTrialClaim.run(hwid, code, now);
        }
        stmtAudit.run(now, "ACTIVATE_BIND", code, hwid, `slot=${nextHwids.length}/${maxDevices} exp=${nextExpiresAt ?? "lifetime"} v=${modVersion} ip=${ip}`);

        row.bound_hwid = nextHwids[0];
        row.bound_hwids_json = JSON.stringify(nextHwids);
        row.activated_at = activatedAt;
        row.expires_at = nextExpiresAt;
        return json(res, 200, issueSignedToken(row, hwid, nextHwids, now));
      }

      stmtTouch.run(now, modVersion, code);
      stmtAudit.run(now, allowBind ? "ACTIVATE_OK" : "VERIFY_OK", code, hwid, `v=${modVersion} ip=${ip}`);
      return json(res, 200, issueSignedToken(row, hwid, hwids, now));
    })
    .catch((err) => {
      json(res, 400, { ok: false, error: err.message || "BAD_REQUEST" });
    });
}

const ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

function randomGroup(len) {
  let out = "";
  for (let i = 0; i < len; i++) {
    out += ALPHABET[crypto.randomInt(0, ALPHABET.length)];
  }
  return out;
}

function generateLicenseCode(prefix = "HYPE") {
  const cleanPrefix = String(prefix || "HYPE").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 6) || "HYPE";
  return `${cleanPrefix}-${randomGroup(4)}-${randomGroup(4)}-${randomGroup(4)}`;
}

const ADMIN_PRESETS = {
  trial2h:  { durationSec: 2 * 3600,    plan: "trial",    isTrial: true,  prefix: "TRL",  devices: 1 },
  trial24h: { durationSec: 24 * 3600,   plan: "trial",    isTrial: true,  prefix: "TRL",  devices: 1 },
  "3d":     { durationSec: 3 * 86400,   plan: "trial",    isTrial: true,  prefix: "TRL",  devices: 1 },
  "7d":     { durationSec: 7 * 86400,   plan: "weekly",   isTrial: false, prefix: "HYPE", devices: 1 },
  "30d":    { durationSec: 30 * 86400,  plan: "monthly",  isTrial: false, prefix: "HYPE", devices: 1 },
  "90d":    { durationSec: 90 * 86400,  plan: "quarterly",isTrial: false, prefix: "HYPE", devices: 1 },
  "365d":   { durationSec: 365 * 86400, plan: "yearly",   isTrial: false, prefix: "HYPE", devices: 2 },
  lifetime: { durationSec: null,        plan: "lifetime", isTrial: false, prefix: "HYPE", devices: 1 },
};

function rowStatus(r, now) {
  if (r.revoked) return "REVOKED";
  if (!r.activated_at && r.redeem_deadline && now > r.redeem_deadline) return "CLAIM_EXPIRED";
  if (r.expires_at && now > r.expires_at) return "EXPIRED";
  const hwids = parseHwids(r);
  if (hwids.length > 0 || r.activated_at) return "ACTIVE";
  return "UNBOUND";
}

function authenticateAdmin(body, ip, now) {
  const code = String(body.code || "").trim().toUpperCase();
  const hwid = String(body.hwid || "").trim();
  if (!code || !hwid || hwid.length < 16 || hwid.length > 128) {
    return { ok: false, status: 400, error: "BAD_REQUEST" };
  }
  const row = stmtFind.get(code);
  if (!row || row.revoked === 1 || row.is_admin !== 1) {
    stmtAudit.run(now, "ADMIN_API_DENY", code, hwid, `NOT_ADMIN ip=${ip}`);
    return { ok: false, status: 403, error: "UNAUTHORIZED_ADMIN" };
  }
  if (row.expires_at !== null && now > row.expires_at) {
    return { ok: false, status: 403, error: "EXPIRED" };
  }
  const hwids = parseHwids(row);
  if (!hwids.includes(hwid)) {
    stmtAudit.run(now, "ADMIN_API_DENY", code, hwid, `HWID_MISMATCH ip=${ip}`);
    return { ok: false, status: 403, error: "HWID_MISMATCH" };
  }
  return { ok: true, adminCode: code, adminHwid: hwid };
}

function handleAdminRoute(req, res, endpoint) {
  const ip = getClientIp(req);
  if (isRateLimited(ip)) {
    return json(res, 429, { ok: false, error: "RATE_LIMITED" });
  }
  readJsonBody(req)
    .then((body) => {
      const now = Math.floor(Date.now() / 1000);
      const auth = authenticateAdmin(body, ip, now);
      if (!auth.ok) {
        return json(res, auth.status, { ok: false, error: auth.error });
      }

      if (endpoint === "/api/v1/admin/stats") {
        const rows = db.prepare("SELECT * FROM licenses").all();
        let active = 0, unbound = 0, revoked = 0, expired = 0, trials = 0;
        for (const r of rows) {
          if (r.is_trial) trials++;
          const st = rowStatus(r, now);
          if (st === "REVOKED") revoked++;
          else if (st === "EXPIRED" || st === "CLAIM_EXPIRED") expired++;
          else if (st === "ACTIVE") active++;
          else unbound++;
        }
        return json(res, 200, { ok: true, total: rows.length, active, unbound, revoked, expired, trials });
      }

      if (endpoint === "/api/v1/admin/list") {
        const filterStatus = body.status ? String(body.status).toUpperCase() : "";
        const limit = Math.max(1, Math.min(100, Number(body.limit || 40)));
        let rows = db.prepare("SELECT * FROM licenses ORDER BY created_at DESC").all();
        if (filterStatus && filterStatus !== "ALL") {
          rows = rows.filter((r) => rowStatus(r, now) === filterStatus);
        }
        const items = rows.slice(0, limit).map((r) => {
          const hwids = parseHwids(r);
          return {
            code: r.code,
            status: rowStatus(r, now),
            plan: r.plan || "standard",
            isTrial: Boolean(r.is_trial),
            isAdmin: Boolean(r.is_admin),
            maxDevices: Math.max(1, Number(r.max_hwids || 1)),
            usedDevices: hwids.length,
            durationSec: r.duration_sec ?? null,
            expiresAt: r.expires_at ?? null,
            remainingSec: r.expires_at ? Math.max(0, r.expires_at - now) : (r.duration_sec ?? null),
            note: r.note || "",
            createdAt: r.created_at,
          };
        });
        return json(res, 200, { ok: true, licenses: items });
      }

      if (endpoint === "/api/v1/admin/create") {
        const presetKey = body.preset ? String(body.preset).toLowerCase() : null;
        const preset = presetKey ? ADMIN_PRESETS[presetKey] : null;
        if (presetKey && !preset) {
          return json(res, 400, { ok: false, error: "UNKNOWN_PRESET" });
        }
        const count = Math.max(1, Math.min(25, Number(body.count || 1)));
        const mins = Number(body.minutes || 0);
        const hrs = Number(body.hours || 0);
        const days = Number(body.days || 0);
        const explicitDur = Math.round(mins * 60 + hrs * 3600 + days * 86400);
        const durationSec = explicitDur > 0 ? explicitDur : (preset ? preset.durationSec : null);

        const isTrial = Boolean(body.trial ?? (preset ? preset.isTrial : false));
        const plan = String(body.plan || (preset ? preset.plan : (isTrial ? "trial" : (durationSec ? "timed" : "lifetime")))).slice(0, 24);
        const prefix = String(body.prefix || (preset ? preset.prefix : (isTrial ? "TRL" : "HYPE")));
        const devices = Math.max(1, Math.min(20, Number(body.devices || (preset ? preset.devices : 1))));
        const fixedExpiry = Boolean(body.fixedExpiry);
        const claimDays = Number(body.claimDays || 0);
        const redeemDeadline = claimDays > 0 ? now + Math.round(claimDays * 86400) : null;
        const note = String(body.note || "").slice(0, 64);

        const fixedExpiresAt = fixedExpiry && durationSec ? now + durationSec : null;
        const storedDur = fixedExpiry ? null : durationSec;

        const ins = db.prepare(`
          INSERT INTO licenses (code, max_hwids, plan, is_trial, is_admin, duration_sec, redeem_deadline, note, created_at, expires_at)
          VALUES (?, ?, ?, ?, 0, ?, ?, ?, ?, ?)
        `);
        const generated = [];
        for (let i = 0; i < count; i++) {
          const newCode = generateLicenseCode(prefix);
          ins.run(newCode, devices, plan, isTrial ? 1 : 0, storedDur, redeemDeadline, note, now, fixedExpiresAt);
          generated.push(newCode);
          stmtAudit.run(now, "ADMIN_PANEL_CREATE", newCode, auth.adminHwid, `by=${auth.adminCode} plan=${plan} dur=${durationSec ?? "life"} dev=${devices}`);
        }
        return json(res, 200, { ok: true, codes: generated, plan, isTrial, durationSec, devices });
      }

      if (endpoint === "/api/v1/admin/manage") {
        const op = String(body.op || "").toLowerCase();
        const target = String(body.targetCode || "").trim().toUpperCase();
        if (!target) return json(res, 400, { ok: false, error: "BAD_REQUEST" });
        const row = stmtFind.get(target);
        if (!row) return json(res, 404, { ok: false, error: "NOT_FOUND" });
        if (target === auth.adminCode && (op === "delete" || op === "revoke")) {
          return json(res, 400, { ok: false, error: "CANNOT_SELF_REVOKE" });
        }

        switch (op) {
          case "revoke":
            db.prepare("UPDATE licenses SET revoked = 1 WHERE code = ?").run(target);
            stmtAudit.run(now, "ADMIN_PANEL_REVOKE", target, auth.adminHwid, `by=${auth.adminCode}`);
            return json(res, 200, { ok: true, op, targetCode: target });
          case "unrevoke":
            db.prepare("UPDATE licenses SET revoked = 0 WHERE code = ?").run(target);
            stmtAudit.run(now, "ADMIN_PANEL_UNREVOKE", target, auth.adminHwid, `by=${auth.adminCode}`);
            return json(res, 200, { ok: true, op, targetCode: target });
          case "reset_hwid":
            db.prepare("UPDATE licenses SET bound_hwid = NULL, bound_hwids_json = '[]', activated_at = NULL WHERE code = ?").run(target);
            stmtAudit.run(now, "ADMIN_PANEL_RESET_HWID", target, auth.adminHwid, `by=${auth.adminCode}`);
            return json(res, 200, { ok: true, op, targetCode: target });
          case "extend": {
            const addSec = Math.round(Number(body.minutes || 0) * 60 + Number(body.hours || 0) * 3600 + Number(body.days || 0) * 86400);
            if (addSec <= 0) return json(res, 400, { ok: false, error: "INVALID_DURATION" });
            if (!row.activated_at && row.expires_at === null && row.duration_sec !== null) {
              db.prepare("UPDATE licenses SET duration_sec = ? WHERE code = ?").run(Number(row.duration_sec) + addSec, target);
            } else {
              const base = row.expires_at && row.expires_at > now ? row.expires_at : now;
              db.prepare("UPDATE licenses SET expires_at = ? WHERE code = ?").run(base + addSec, target);
            }
            stmtAudit.run(now, "ADMIN_PANEL_EXTEND", target, auth.adminHwid, `addSec=${addSec}`);
            return json(res, 200, { ok: true, op, targetCode: target });
          }
          case "delete":
            db.prepare("DELETE FROM licenses WHERE code = ?").run(target);
            stmtAudit.run(now, "ADMIN_PANEL_DELETE", target, auth.adminHwid, `by=${auth.adminCode}`);
            return json(res, 200, { ok: true, op, targetCode: target });
          default:
            return json(res, 400, { ok: false, error: "UNKNOWN_OP" });
        }
      }

      return json(res, 404, { ok: false, error: "NOT_FOUND" });
    })
    .catch((err) => json(res, 400, { ok: false, error: err.message || "BAD_REQUEST" }));
}

const server = http.createServer((req, res) => {
  const url = (req.url || "/").split("?")[0];
  if (req.method === "GET" && url === "/health") {
    return json(res, 200, { ok: true, service: "hype-license", version: 2 });
  }
  if (req.method === "POST" && url === "/api/v1/activate") {
    return handleAuth(req, res, true);
  }
  if (req.method === "POST" && url === "/api/v1/verify") {
    return handleAuth(req, res, false);
  }
  if (req.method === "POST" && url.startsWith("/api/v1/admin/")) {
    return handleAdminRoute(req, res, url);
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
