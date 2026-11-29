#!/usr/bin/env node
import crypto from "node:crypto";
import path from "node:path";
import { DatabaseSync } from "node:sqlite";

const BASE_DIR = process.env.HYPE_BASE_DIR || "/opt/hype-license";
const DB_PATH = path.join(BASE_DIR, "data", "licenses.db");
const ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

const db = new DatabaseSync(DB_PATH);
db.exec(`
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

function randomGroup(len) {
  let out = "";
  for (let i = 0; i < len; i++) {
    out += ALPHABET[crypto.randomInt(0, ALPHABET.length)];
  }
  return out;
}

function generateCode() {
  return `HYPE-${randomGroup(4)}-${randomGroup(4)}-${randomGroup(4)}`;
}

function parseFlags(args) {
  const flags = {};
  const positional = [];
  for (let i = 0; i < args.length; i++) {
    const a = args[i];
    if (a.startsWith("--")) {
      const k = a.slice(2);
      const v = i + 1 < args.length && !args[i + 1].startsWith("--") ? args[++i] : "true";
      flags[k] = v;
    } else {
      positional.push(a);
    }
  }
  return { flags, positional };
}

function fmtDate(epoch) {
  if (!epoch) return "-";
  return new Date(epoch * 1000).toISOString().replace("T", " ").slice(0, 19) + "Z";
}

const [, , cmd, ...rest] = process.argv;
const { flags, positional } = parseFlags(rest);
const now = Math.floor(Date.now() / 1000);

switch (cmd) {
  case "create": {
    const count = Math.max(1, Number(flags.count || 1));
    const days = flags.days ? Number(flags.days) : null;
    const plan = String(flags.plan || "standard");
    const note = String(flags.note || "");
    const expiresAt = days && days > 0 ? now + days * 86400 : null;
    const insert = db.prepare(
      "INSERT INTO licenses (code, plan, note, created_at, expires_at) VALUES (?, ?, ?, ?, ?)"
    );
    const audit = db.prepare(
      "INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_CREATE', ?, NULL, ?)"
    );
    for (let i = 0; i < count; i++) {
      const code = generateCode();
      insert.run(code, plan, note, now, expiresAt);
      audit.run(now, code, `plan=${plan} days=${days ?? "lifetime"} note=${note}`);
      console.log(code);
    }
    break;
  }

  case "list": {
    const rows = db.prepare("SELECT * FROM licenses ORDER BY created_at DESC").all();
    if (rows.length === 0) {
      console.log("(no licenses)");
      break;
    }
    for (const r of rows) {
      const status = r.revoked
        ? "REVOKED"
        : r.expires_at && now > r.expires_at
        ? "EXPIRED"
        : r.bound_hwid
        ? "ACTIVE"
        : "UNBOUND";
      const hwid = r.bound_hwid ? r.bound_hwid.slice(0, 12) + "..." : "-";
      console.log(
        `${r.code} | ${status.padEnd(7)} | ${r.plan.padEnd(8)} | hwid=${hwid.padEnd(15)} | exp=${fmtDate(r.expires_at)} | note=${r.note || ""}`
      );
    }
    break;
  }

  case "stats": {
    const rows = db.prepare("SELECT * FROM licenses").all();
    let active = 0, unbound = 0, revoked = 0, expired = 0;
    for (const r of rows) {
      if (r.revoked) revoked++;
      else if (r.expires_at && now > r.expires_at) expired++;
      else if (r.bound_hwid) active++;
      else unbound++;
    }
    const since = now - 86400;
    const recentAct = db.prepare("SELECT COUNT(*) AS c FROM audit_log WHERE ts >= ? AND action IN ('ACTIVATE_BIND', 'ACTIVATE_OK')").get(since).c;
    const recentMismatch = db.prepare("SELECT COUNT(*) AS c FROM audit_log WHERE ts >= ? AND action = 'HWID_MISMATCH'").get(since).c;
    console.log(`Total=${rows.length} | Active=${active} | Unbound=${unbound} | Revoked=${revoked} | Expired=${expired}`);
    console.log(`Last 24h: Activations=${recentAct} | HWID_Mismatches=${recentMismatch}`);
    break;
  }

  case "audit": {
    const limit = Math.max(1, Math.min(200, Number(positional[0] || flags.limit || 25)));
    const rows = db.prepare("SELECT * FROM audit_log ORDER BY id DESC LIMIT ?").all(limit);
    for (const r of rows) {
      const h = r.hwid ? r.hwid.slice(0, 12) + "..." : "-";
      console.log(`${fmtDate(r.ts)} | ${r.action.padEnd(14)} | ${(r.code || "-").padEnd(19)} | ${h.padEnd(15)} | ${r.detail || ""}`);
    }
    break;
  }

  case "extend": {
    const code = (positional[0] || "").trim().toUpperCase();
    const days = Number(flags.days || positional[1] || 0);
    if (!code || !days || days <= 0) {
      console.error("Usage: hype-admin extend <code> --days N");
      process.exit(1);
    }
    const row = db.prepare("SELECT * FROM licenses WHERE code = ?").get(code);
    if (!row) {
      console.error("Not found:", code);
      process.exit(1);
    }
    const base = row.expires_at && row.expires_at > now ? row.expires_at : now;
    const nextExp = base + days * 86400;
    db.prepare("UPDATE licenses SET expires_at = ? WHERE code = ?").run(nextExp, code);
    db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_EXTEND', ?, NULL, ?)").run(now, code, `days=${days}`);
    console.log(`Extended ${code} until ${fmtDate(nextExp)}`);
    break;
  }

  case "info": {
    const code = (positional[0] || "").trim().toUpperCase();
    const row = db.prepare("SELECT * FROM licenses WHERE code = ?").get(code);
    if (!row) {
      console.error("Not found:", code);
      process.exit(1);
    }
    console.log(JSON.stringify(row, null, 2));
    break;
  }

  case "reset-hwid": {
    const code = (positional[0] || "").trim().toUpperCase();
    const res = db.prepare("UPDATE licenses SET bound_hwid = NULL, activated_at = NULL WHERE code = ?").run(code);
    db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_RESET_HWID', ?, NULL, '')").run(now, code);
    console.log(res.changes ? `HWID reset for ${code}` : `Not found: ${code}`);
    break;
  }

  case "revoke": {
    const code = (positional[0] || "").trim().toUpperCase();
    const res = db.prepare("UPDATE licenses SET revoked = 1 WHERE code = ?").run(code);
    db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_REVOKE', ?, NULL, '')").run(now, code);
    console.log(res.changes ? `Revoked ${code}` : `Not found: ${code}`);
    break;
  }

  case "unrevoke": {
    const code = (positional[0] || "").trim().toUpperCase();
    const res = db.prepare("UPDATE licenses SET revoked = 0 WHERE code = ?").run(code);
    db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_UNREVOKE', ?, NULL, '')").run(now, code);
    console.log(res.changes ? `Unrevoked ${code}` : `Not found: ${code}`);
    break;
  }

  case "delete": {
    const code = (positional[0] || "").trim().toUpperCase();
    const res = db.prepare("DELETE FROM licenses WHERE code = ?").run(code);
    console.log(res.changes ? `Deleted ${code}` : `Not found: ${code}`);
    break;
  }

  default:
    console.log(`hype-admin usage:
  hype-admin create [--days N] [--plan standard] [--note "..."] [--count N]
  hype-admin list
  hype-admin stats
  hype-admin audit [limit]
  hype-admin extend <code> --days N
  hype-admin info <code>
  hype-admin reset-hwid <code>
  hype-admin revoke <code>
  hype-admin unrevoke <code>
  hype-admin delete <code>`);
}
