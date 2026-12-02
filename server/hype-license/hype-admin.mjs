#!/usr/bin/env node
import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { DatabaseSync } from "node:sqlite";

const BASE_DIR = process.env.HYPE_BASE_DIR || "/opt/hype-license";
const DATA_DIR = path.join(BASE_DIR, "data");
const DB_PATH = path.join(DATA_DIR, "licenses.db");
const ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

fs.mkdirSync(DATA_DIR, { recursive: true });
const db = new DatabaseSync(DB_PATH);
db.exec(`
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
  } catch {}
}
ensureColumn("ALTER TABLE licenses ADD COLUMN bound_hwids_json TEXT NOT NULL DEFAULT '[]'");
ensureColumn("ALTER TABLE licenses ADD COLUMN max_hwids INTEGER NOT NULL DEFAULT 1");
ensureColumn("ALTER TABLE licenses ADD COLUMN is_trial INTEGER NOT NULL DEFAULT 0");
ensureColumn("ALTER TABLE licenses ADD COLUMN is_admin INTEGER NOT NULL DEFAULT 0");
ensureColumn("ALTER TABLE licenses ADD COLUMN duration_sec INTEGER");
ensureColumn("ALTER TABLE licenses ADD COLUMN redeem_deadline INTEGER");

const PRESETS = {
  trial2h:  { durationSec: 2 * 3600,      plan: "trial",    isTrial: true,  prefix: "TRL",  devices: 1 },
  trial24h: { durationSec: 24 * 3600,     plan: "trial",    isTrial: true,  prefix: "TRL",  devices: 1 },
  "3d":     { durationSec: 3 * 86400,     plan: "trial",    isTrial: true,  prefix: "TRL",  devices: 1 },
  "7d":     { durationSec: 7 * 86400,     plan: "weekly",   isTrial: false, prefix: "HYPE", devices: 1 },
  "30d":    { durationSec: 30 * 86400,    plan: "monthly",  isTrial: false, prefix: "HYPE", devices: 1 },
  "90d":    { durationSec: 90 * 86400,    plan: "quarterly",isTrial: false, prefix: "HYPE", devices: 1 },
  "365d":   { durationSec: 365 * 86400,   plan: "yearly",   isTrial: false, isAdmin: false, prefix: "HYPE", devices: 2 },
  lifetime: { durationSec: null,          plan: "lifetime", isTrial: false, isAdmin: false, prefix: "HYPE", devices: 1 },
  owner:    { durationSec: null,          plan: "owner",    isTrial: false, isAdmin: true,  prefix: "OWN",  devices: 1 },
};

function randomGroup(len) {
  let out = "";
  for (let i = 0; i < len; i++) {
    out += ALPHABET[crypto.randomInt(0, ALPHABET.length)];
  }
  return out;
}

function generateCode(prefix = "HYPE") {
  const cleanPrefix = String(prefix || "HYPE").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 6) || "HYPE";
  return `${cleanPrefix}-${randomGroup(4)}-${randomGroup(4)}-${randomGroup(4)}`;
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

function fmtDuration(sec) {
  if (sec === null || sec === undefined) return "LIFETIME";
  const s = Math.max(0, Math.floor(sec));
  if (s < 3600) return `${Math.max(1, Math.floor(s / 60))}m`;
  if (s < 86400) {
    const h = Math.floor(s / 3600);
    const m = Math.floor((s % 3600) / 60);
    return m > 0 ? `${h}h${m}m` : `${h}h`;
  }
  const d = Math.floor(s / 86400);
  const h = Math.floor((s % 86400) / 3600);
  return h > 0 ? `${d}d${h}h` : `${d}d`;
}

function resolveDurationSec(flags, preset) {
  const mins = Number(flags.minutes || 0);
  const hrs = Number(flags.hours || 0);
  const days = Number(flags.days || 0);
  const total = Math.round(mins * 60 + hrs * 3600 + days * 86400);
  if (total > 0) return total;
  return preset ? preset.durationSec : null;
}

function parseHwids(row) {
  const set = new Set();
  if (row.bound_hwid) set.add(String(row.bound_hwid));
  if (row.bound_hwids_json) {
    try {
      const arr = JSON.parse(row.bound_hwids_json);
      if (Array.isArray(arr)) {
        for (const h of arr) if (typeof h === "string" && h.trim()) set.add(h.trim());
      }
    } catch {}
  }
  return Array.from(set);
}

function rowStatus(r, now) {
  if (r.revoked) return "REVOKED";
  if (!r.activated_at && r.redeem_deadline && now > r.redeem_deadline) return "CLM_EXP";
  if (r.expires_at && now > r.expires_at) return "EXPIRED";
  const hwids = parseHwids(r);
  if (hwids.length > 0 || r.activated_at) return "ACTIVE";
  return "UNBOUND";
}

const [, , cmd, ...rest] = process.argv;
const { flags, positional } = parseFlags(rest);
const now = Math.floor(Date.now() / 1000);

switch (cmd) {
  case "create": {
    const presetKey = flags.preset ? String(flags.preset).toLowerCase() : null;
    const preset = presetKey ? PRESETS[presetKey] : null;
    if (presetKey && !preset) {
      console.error("Unknown preset:", presetKey, "Available:", Object.keys(PRESETS).join(", "));
      process.exit(1);
    }
    const count = Math.max(1, Number(flags.count || 1));
    const durationSec = resolveDurationSec(flags, preset);
    const isTrial = flags.trial === "true" || (preset ? preset.isTrial : false);
    const isAdmin = flags.admin === "true" || Boolean(preset && preset.isAdmin);
    const plan = String(flags.plan || (preset ? preset.plan : (isAdmin ? "owner" : (isTrial ? "trial" : (durationSec ? "timed" : "lifetime")))));
    const prefix = String(flags.prefix || (preset ? preset.prefix : (isAdmin ? "OWN" : (isTrial ? "TRL" : "HYPE"))));
    const devices = Math.max(1, Number(flags.devices || (preset ? preset.devices : 1)));
    const fixedExpiry = flags["fixed-expiry"] === "true";
    const claimDays = flags["claim-days"] ? Number(flags["claim-days"]) : null;
    const redeemDeadline = claimDays && claimDays > 0 ? now + Math.round(claimDays * 86400) : null;
    const note = String(flags.note || "");

    const fixedExpiresAt = fixedExpiry && durationSec ? now + durationSec : null;
    const storedDurationSec = fixedExpiry ? null : durationSec;

    const insert = db.prepare(`
      INSERT INTO licenses (code, max_hwids, plan, is_trial, is_admin, duration_sec, redeem_deadline, note, created_at, expires_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    `);
    const audit = db.prepare(
      "INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_CREATE', ?, NULL, ?)"
    );
    for (let i = 0; i < count; i++) {
      const code = generateCode(prefix);
      insert.run(code, devices, plan, isTrial ? 1 : 0, isAdmin ? 1 : 0, storedDurationSec, redeemDeadline, note, now, fixedExpiresAt);
      audit.run(now, code, `plan=${plan} trial=${isTrial} admin=${isAdmin} dur=${fmtDuration(durationSec)} dev=${devices} fixed=${fixedExpiry} note=${note}`);
      console.log(`${code}  (${plan}${isAdmin ? ", OWNER-ADMIN" : ""}, ${fmtDuration(durationSec)}, ${devices} PC${fixedExpiry ? ", fixed" : ", on-first-use"})`);
    }
    break;
  }

  case "list": {
    let rows = db.prepare("SELECT * FROM licenses ORDER BY created_at DESC").all();
    if (flags.status) {
      const want = String(flags.status).toUpperCase();
      rows = rows.filter((r) => rowStatus(r, now) === want);
    }
    if (flags.plan) {
      const wantP = String(flags.plan).toLowerCase();
      rows = rows.filter((r) => String(r.plan || "").toLowerCase() === wantP);
    }
    if (rows.length === 0) {
      console.log("(no matching licenses)");
      break;
    }
    for (const r of rows) {
      const status = rowStatus(r, now);
      const hwids = parseHwids(r);
      const devStr = `${hwids.length}/${r.max_hwids || 1}`;
      const rem = r.expires_at
        ? (r.expires_at > now ? `${fmtDuration(r.expires_at - now)} left` : "expired")
        : (r.duration_sec ? `${fmtDuration(r.duration_sec)} (on use)` : "LIFETIME");
      const trialTag = r.is_trial ? "*" : " ";
      console.log(
        `${r.code} | ${status.padEnd(7)} | ${r.plan.padEnd(9)}${trialTag} | dev=${devStr.padEnd(4)} | ${rem.padEnd(15)} | note=${r.note || ""}`
      );
    }
    break;
  }

  case "expiring": {
    const withinHours = Math.max(1, Number(flags.hours || 48));
    const cutoff = now + withinHours * 3600;
    const rows = db.prepare("SELECT * FROM licenses WHERE expires_at IS NOT NULL AND expires_at > ? AND expires_at <= ? AND revoked = 0 ORDER BY expires_at ASC").all(now, cutoff);
    if (rows.length === 0) {
      console.log(`(none expiring within ${withinHours}h)`);
      break;
    }
    for (const r of rows) {
      console.log(`${r.code} | ${r.plan.padEnd(9)} | left=${fmtDuration(r.expires_at - now)} | exp=${fmtDate(r.expires_at)} | note=${r.note || ""}`);
    }
    break;
  }

  case "stats": {
    const rows = db.prepare("SELECT * FROM licenses").all();
    let active = 0, unbound = 0, revoked = 0, expired = 0, trials = 0;
    for (const r of rows) {
      if (r.is_trial) trials++;
      const st = rowStatus(r, now);
      if (st === "REVOKED") revoked++;
      else if (st === "EXPIRED" || st === "CLM_EXP") expired++;
      else if (st === "ACTIVE") active++;
      else unbound++;
    }
    const since = now - 86400;
    const recentAct = db.prepare("SELECT COUNT(*) AS c FROM audit_log WHERE ts >= ? AND action IN ('ACTIVATE_BIND', 'ACTIVATE_OK')").get(since).c;
    const recentMismatch = db.prepare("SELECT COUNT(*) AS c FROM audit_log WHERE ts >= ? AND action = 'HWID_MISMATCH'").get(since).c;
    const recentTrialBlocked = db.prepare("SELECT COUNT(*) AS c FROM audit_log WHERE ts >= ? AND action = 'TRIAL_DENIED'").get(since).c;
    console.log(`Total=${rows.length} (Trials=${trials}) | Active=${active} | Unbound=${unbound} | Revoked=${revoked} | Expired=${expired}`);
    console.log(`Last 24h: Activations=${recentAct} | HWID_Mismatches=${recentMismatch} | Trial_Blocked=${recentTrialBlocked}`);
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
    const addSec = resolveDurationSec(flags, null) || Number(positional[1] || 0) * 86400;
    if (!code || !addSec || addSec <= 0) {
      console.error("Usage: hype-admin extend <code> --days N [--hours N] [--minutes N]");
      process.exit(1);
    }
    const row = db.prepare("SELECT * FROM licenses WHERE code = ?").get(code);
    if (!row) {
      console.error("Not found:", code);
      process.exit(1);
    }
    if (!row.activated_at && row.expires_at === null && row.duration_sec !== null) {
      const nextDur = Number(row.duration_sec) + addSec;
      db.prepare("UPDATE licenses SET duration_sec = ? WHERE code = ?").run(nextDur, code);
      db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_EXTEND', ?, NULL, ?)").run(now, code, `duration+=${addSec}s`);
      console.log(`Extended unactivated duration for ${code} to ${fmtDuration(nextDur)}`);
    } else {
      const base = row.expires_at && row.expires_at > now ? row.expires_at : now;
      const nextExp = base + addSec;
      db.prepare("UPDATE licenses SET expires_at = ? WHERE code = ?").run(nextExp, code);
      db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_EXTEND', ?, NULL, ?)").run(now, code, `addSec=${addSec}`);
      console.log(`Extended ${code} until ${fmtDate(nextExp)} (+${fmtDuration(addSec)})`);
    }
    break;
  }

  case "set-plan": {
    const code = (positional[0] || "").trim().toUpperCase();
    const plan = String(flags.plan || positional[1] || "").trim();
    if (!code || !plan) {
      console.error("Usage: hype-admin set-plan <code> --plan <name>");
      process.exit(1);
    }
    const res = db.prepare("UPDATE licenses SET plan = ? WHERE code = ?").run(plan, code);
    db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_PLAN', ?, NULL, ?)").run(now, code, `plan=${plan}`);
    console.log(res.changes ? `Plan set to ${plan} for ${code}` : `Not found: ${code}`);
    break;
  }

  case "set-devices": {
    const code = (positional[0] || "").trim().toUpperCase();
    const devices = Math.max(1, Number(flags.devices || positional[1] || 1));
    if (!code) {
      console.error("Usage: hype-admin set-devices <code> --devices N");
      process.exit(1);
    }
    const res = db.prepare("UPDATE licenses SET max_hwids = ? WHERE code = ?").run(devices, code);
    db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_DEVICES', ?, NULL, ?)").run(now, code, `max=${devices}`);
    console.log(res.changes ? `Max devices set to ${devices} for ${code}` : `Not found: ${code}`);
    break;
  }

  case "set-admin": {
    const code = (positional[0] || "").trim().toUpperCase();
    const flag = Number(positional[1] ?? (flags.enable === "false" ? 0 : 1)) ? 1 : 0;
    if (!code) {
      console.error("Usage: hype-admin set-admin <code> <1|0>");
      process.exit(1);
    }
    const res = db.prepare("UPDATE licenses SET is_admin = ? WHERE code = ?").run(flag, code);
    db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_ROLE', ?, NULL, ?)").run(now, code, `isAdmin=${flag}`);
    console.log(res.changes ? `Admin flag set to ${flag} for ${code}` : `Not found: ${code}`);
    break;
  }

  case "info": {
    const code = (positional[0] || "").trim().toUpperCase();
    const row = db.prepare("SELECT * FROM licenses WHERE code = ?").get(code);
    if (!row) {
      console.error("Not found:", code);
      process.exit(1);
    }
    const logs = db.prepare("SELECT ts, action, hwid, detail FROM audit_log WHERE code = ? ORDER BY id DESC LIMIT 10").all(code);
    console.log(JSON.stringify({ status: rowStatus(row, now), license: row, recentAudit: logs }, null, 2));
    break;
  }

  case "reset-hwid": {
    const code = (positional[0] || "").trim().toUpperCase();
    const res = db.prepare("UPDATE licenses SET bound_hwid = NULL, bound_hwids_json = '[]', activated_at = NULL WHERE code = ?").run(code);
    db.prepare("INSERT INTO audit_log (ts, action, code, hwid, detail) VALUES (?, 'ADMIN_RESET_HWID', ?, NULL, '')").run(now, code);
    console.log(res.changes ? `HWID slots cleared for ${code}` : `Not found: ${code}`);
    break;
  }

  case "reset-trial": {
    const hwid = (positional[0] || "").trim();
    if (!hwid) {
      console.error("Usage: hype-admin reset-trial <hwid>");
      process.exit(1);
    }
    const res = db.prepare("DELETE FROM trial_claims WHERE hwid = ?").run(hwid);
    console.log(res.changes ? `Cleared trial history for ${hwid}` : `No trial record for ${hwid}`);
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

  case "purge-expired": {
    const res = db.prepare("DELETE FROM licenses WHERE expires_at IS NOT NULL AND expires_at < ?").run(now);
    console.log(`Purged ${res.changes} expired license(s).`);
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
  hype-admin create --preset <${Object.keys(PRESETS).join("|")}> [--count N] [--note "..."]
  hype-admin create [--days N] [--hours N] [--minutes N] [--trial] [--devices N] [--claim-days N] [--fixed-expiry] [--prefix HYPE|TRL] [--plan name] [--note "..."] [--count N]
  hype-admin list [--status unbound|active|expired|revoked] [--plan name]
  hype-admin expiring [--hours 48]
  hype-admin stats
  hype-admin audit [limit]
  hype-admin extend <code> [--days N] [--hours N] [--minutes N]
  hype-admin set-plan <code> --plan <name>
  hype-admin set-devices <code> --devices N
  hype-admin set-admin <code> <1|0>
  hype-admin info <code>
  hype-admin reset-hwid <code>
  hype-admin reset-trial <hwid>
  hype-admin revoke <code>
  hype-admin unrevoke <code>
  hype-admin purge-expired
  hype-admin delete <code>`);
}
