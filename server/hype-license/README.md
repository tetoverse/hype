# hype-license

Zero-dependency Node.js 24 license server for `hype` using built-in `node:sqlite` and Ed25519 signed 24-hour offline verification tokens.

## Endpoints
- `GET /health`
- `POST /api/v1/activate` (`{ code, hwid, modVersion }`)
- `POST /api/v1/verify` (`{ code, hwid, modVersion }`)

## Admin CLI
```bash
hype-admin create --note "owner"
hype-admin create --days 30 --plan pro --note "customer-1"
hype-admin list
hype-admin info HYPE-XXXX-XXXX-XXXX
hype-admin reset-hwid HYPE-XXXX-XXXX-XXXX
hype-admin revoke HYPE-XXXX-XXXX-XXXX
```
