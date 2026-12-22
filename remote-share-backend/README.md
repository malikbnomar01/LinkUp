# LinkUp Remote Share Backend

Standalone zero-dependency Node.js (>= 18) backend for internet-based Remote Share transfers.

## Key Capabilities
- **Chunked & resumable uploads** (`POST /api/v1/shares`, `PUT /api/v1/shares/:sessionId/files/:fileId/chunks/:offset`, `GET /api/v1/shares/:sessionId/upload-status`, `POST /api/v1/shares/:sessionId/finalize`)
- **Unguessable 256-bit tokens** stored only as HMAC-SHA256 hashes and verified with constant-time comparison
- **Receiver review & Accept/Deny** (`GET /api/v1/shares/:shareToken`, `POST /api/v1/shares/:shareToken/decision`)
- **Streaming HTTP Range resumable downloads** (`GET /api/v1/shares/:shareToken/files/:fileId/download`) with SHA-256 verification headers
- **Strict 8-hour max retention** enforced server-side from upload completion (with immediate purge on startup, lazy check on every request, and background sweeper)
- **Immediate sender revocation** (`DELETE /api/v1/shares/:sessionId` with `Authorization: Bearer <uploadToken>`) permanently deleting files and metadata
- **No public directory listing** and private storage outside any static web root

## Deploy
1. Copy `.env.example` to `.env` and set a strong random `TOKEN_HASH_SECRET` (64 hex chars), `PUBLIC_BASE_URL` (your `https://` domain), `STORAGE_DIR`, and `META_FILE`.
2. Deploy with Docker or Node 18+ behind TLS (`TRUST_PROXY=true`):
   ```bash
   docker build -t linkup-remote-share ./remote-share-backend
   docker run -d -p 8788:8788 -v linkup_rs_data:/data \
     -e PUBLIC_BASE_URL=https://share.example.com \
     -e TOKEN_HASH_SECRET=$(openssl rand -hex 32) \
     -e TRUST_PROXY=true \
     linkup-remote-share
   ```
3. Set `LINKUP_REMOTE_SHARE_BASE_URL=https://share.example.com` in AI Studio Secrets (or root `.env`).

## Run Tests
```bash
node --test remote-share-backend/server.test.js
```
