import crypto from 'node:crypto';
import fs from 'node:fs';
import fsp from 'node:fs/promises';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { pathToFileURL } from 'node:url';

const EIGHT_HOURS_MS = 8 * 60 * 60 * 1000;
const DEFAULT_PENDING_TTL_MS = 2 * 60 * 60 * 1000;
const DEFAULT_CHUNK_SIZE_BYTES = 2 * 1024 * 1024; // 2 MB
const DEFAULT_MAX_FILE_BYTES = Number.MAX_SAFE_INTEGER;
const DEFAULT_MAX_SESSION_BYTES = Number.MAX_SAFE_INTEGER;
const DEFAULT_MAX_FILES_PER_SESSION = Number.MAX_SAFE_INTEGER;
const DEFAULT_MAX_JSON_BYTES = 16 * 1024 * 1024; // 16 MB for manifests with thousands of files
const DEFAULT_MAX_CHUNK_BYTES = 8 * 1024 * 1024; // 8 MB per single HTTP chunk upload
const DEFAULT_SWEEP_INTERVAL_MS = 60 * 1000;
const TOMBSTONE_RETENTION_MS = 24 * 60 * 60 * 1000;
const TOKEN_REGEX = /^[A-Za-z0-9_-]{32,128}$/;
const UUID_REGEX = /^[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}$/i;
const SHA256_REGEX = /^[a-f0-9]{64}$/i;

function sanitizeFileName(raw) {
  let clean = String(raw ?? '').trim().replaceAll('\\', '/');
  clean = clean.slice(clean.lastIndexOf('/') + 1);
  clean = clean.replaceAll('..', '');
  clean = clean.replace(/[\\/:*?"<>|\u0000-\u001F\u007F]/g, '_').trim();
  if (!clean || clean === '.') {
    clean = 'shared_file';
  }
  if (clean.length > 180) {
    const extIdx = clean.lastIndexOf('.');
    if (extIdx > 0 && clean.length - extIdx <= 16) {
      const ext = clean.slice(extIdx);
      clean = `${clean.slice(0, 180 - ext.length)}${ext}`;
    } else {
      clean = clean.slice(0, 180);
    }
  }
  return clean;
}

function normalizePathSegments(raw) {
  let normalized = String(raw ?? '').trim().replaceAll('\\', '/');
  normalized = normalized.replace(/^[A-Za-z]:/, '');
  normalized = normalized.replace(/[\u0000-\u001F\u007F]/g, '');
  if (!normalized) return [];
  const out = [];
  for (const part of normalized.split('/')) {
    const trimmed = part.trim();
    if (!trimmed || trimmed === '.' || trimmed === '..') continue;
    const cleanSeg = trimmed.replace(/[\\/:*?"<>|\u0000-\u001F\u007F]/g, '_').trim().replace(/\.+$/, '');
    if (!cleanSeg || cleanSeg === '.' || cleanSeg === '..') continue;
    out.push(cleanSeg.length > 150 ? cleanSeg.slice(0, 150) : cleanSeg);
  }
  return out;
}

function sanitizeRelativePath(raw, fallbackFileName = 'shared_file') {
  const segs = normalizePathSegments(raw);
  if (segs.length === 0) return sanitizeFileName(fallbackFileName);
  return segs.join('/');
}

function sanitizeFolderRelativePath(raw) {
  return normalizePathSegments(raw).join('/');
}

function sanitizeMimeType(raw) {
  const clean = String(raw ?? '').trim().toLowerCase();
  if (/^[a-z0-9!#$&^_.+-]+\/[a-z0-9!#$&^_.+-]+$/.test(clean) && clean.length <= 127) {
    return clean;
  }
  return 'application/octet-stream';
}

function escapeHtml(value) {
  return String(value ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function formatBytes(bytes) {
  const value = Number(bytes) || 0;
  if (value <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let idx = 0;
  let num = value;
  while (num >= 1024 && idx < units.length - 1) {
    num /= 1024;
    idx += 1;
  }
  return idx === 0 ? `${Math.round(num)} B` : `${num.toFixed(idx >= 3 ? 2 : 1)} ${units[idx]}`;
}

function formatRemaining(ms) {
  const secs = Math.max(0, Math.ceil(ms / 1000));
  const h = Math.floor(secs / 3600);
  const m = Math.floor((secs % 3600) / 60);
  const s = secs % 60;
  if (h > 0) return `${h}h ${m}m`;
  if (m > 0) return `${m}m ${s}s`;
  return `${s}s`;
}

function safeResolveInside(rootDir, ...segments) {
  const resolvedRoot = path.resolve(rootDir);
  const resolvedTarget = path.resolve(resolvedRoot, ...segments);
  const rootPrefix = resolvedRoot.endsWith(path.sep) ? resolvedRoot : `${resolvedRoot}${path.sep}`;
  if (resolvedTarget !== resolvedRoot && !resolvedTarget.startsWith(rootPrefix)) {
    throw new Error('PATH_TRAVERSAL_BLOCKED');
  }
  return resolvedTarget;
}

function generateSecretToken() {
  return crypto.randomBytes(32).toString('base64url');
}

function hmacHex(secret, value) {
  return crypto.createHmac('sha256', secret).update(String(value)).digest('hex');
}

function timingSafeHexEqual(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string') return false;
  if (a.length !== b.length || a.length === 0) return false;
  try {
    return crypto.timingSafeEqual(Buffer.from(a, 'hex'), Buffer.from(b, 'hex'));
  } catch {
    return false;
  }
}

function parseBearerToken(req) {
  const auth = req.headers.authorization;
  if (!auth || typeof auth !== 'string') return null;
  if (!auth.startsWith('Bearer ')) return null;
  const token = auth.slice('Bearer '.length).trim();
  return TOKEN_REGEX.test(token) ? token : null;
}

function encodeContentDispositionFilename(fileName) {
  const safe = sanitizeFileName(fileName);
  const asciiFallback = safe.replace(/[^\x20-\x7E]/g, '_').replaceAll('"', '_');
  const encoded = encodeURIComponent(safe);
  return `attachment; filename="${asciiFallback}"; filename*=UTF-8''${encoded}`;
}

function parseByteRange(rangeHeader, totalSize) {
  if (!rangeHeader || typeof rangeHeader !== 'string') return null;
  if (totalSize <= 0) return 'unsatisfiable';
  const match = /^bytes=(\d*)-(\d*)$/i.exec(rangeHeader.trim());
  if (!match) return 'unsatisfiable';
  const [, startStr, endStr] = match;
  if (startStr === '' && endStr === '') return 'unsatisfiable';

  let start;
  let end;
  if (startStr === '') {
    const suffixLength = Number(endStr);
    if (!Number.isSafeInteger(suffixLength) || suffixLength <= 0) return 'unsatisfiable';
    start = Math.max(0, totalSize - suffixLength);
    end = totalSize - 1;
  } else {
    start = Number(startStr);
    end = endStr === '' ? totalSize - 1 : Number(endStr);
    if (!Number.isSafeInteger(start) || !Number.isSafeInteger(end)) return 'unsatisfiable';
    if (start < 0 || start >= totalSize || end < start) return 'unsatisfiable';
    end = Math.min(end, totalSize - 1);
  }
  return { start, end };
}

class SlidingWindowRateLimiter {
  constructor() {
    this.buckets = new Map();
  }

  allow(key, maxRequests, windowMs, now) {
    let entry = this.buckets.get(key);
    if (!entry || now - entry.windowStart >= windowMs) {
      entry = { windowStart: now, count: 0 };
      this.buckets.set(key, entry);
    }
    entry.count += 1;
    if (this.buckets.size > 5000) {
      for (const [k, v] of this.buckets.entries()) {
        if (now - v.windowStart >= windowMs) this.buckets.delete(k);
      }
    }
    return entry.count <= maxRequests;
  }
}

async function computeFileSha256AndSize(filePath) {
  return new Promise((resolve, reject) => {
    const hash = crypto.createHash('sha256');
    let size = 0;
    const stream = fs.createReadStream(filePath);
    stream.on('data', (chunk) => {
      size += chunk.length;
      hash.update(chunk);
    });
    stream.on('error', reject);
    stream.on('end', () => resolve({ sha256: hash.digest('hex'), size }));
  });
}

async function readJsonBody(req, maxBytes = DEFAULT_MAX_JSON_BYTES) {
  const chunks = [];
  let total = 0;
  for await (const chunk of req) {
    total += chunk.length;
    if (total > maxBytes) {
      const err = new Error('PAYLOAD_TOO_LARGE');
      err.statusCode = 413;
      throw err;
    }
    chunks.push(chunk);
  }
  if (total === 0) return {};
  try {
    return JSON.parse(Buffer.concat(chunks).toString('utf8'));
  } catch {
    const err = new Error('INVALID_JSON');
    err.statusCode = 400;
    throw err;
  }
}

function writeSecurityHeaders(res) {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('Cache-Control', 'no-store, no-cache, must-revalidate, private');
  res.setHeader('Pragma', 'no-cache');
  res.setHeader('Referrer-Policy', 'no-referrer');
  res.setHeader('X-Frame-Options', 'DENY');
}

function sendJson(res, statusCode, payload) {
  writeSecurityHeaders(res);
  const body = Buffer.from(JSON.stringify(payload), 'utf8');
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': body.length
  });
  res.end(body);
}

function sendError(res, statusCode, code, message) {
  sendJson(res, statusCode, { error: code, message });
}

export function createRemoteShareServer(options = {}) {
  const storageDir = path.resolve(
    options.storageDir || process.env.STORAGE_DIR || path.join(os.tmpdir(), 'linkup-remote-share-storage')
  );
  const blobsDir = safeResolveInside(storageDir, 'blobs');
  const metaFile = path.resolve(
    options.metaFile || process.env.META_FILE || path.join(storageDir, '.metadata', 'sessions.json')
  );
  const publicBaseUrl = String(options.publicBaseUrl ?? process.env.PUBLIC_BASE_URL ?? '').trim().replace(/\/+$/, '');
  const envMaxTtlHours = Number(process.env.MAX_TTL_HOURS || 8);
  const configuredMaxTtlMs = options.maxTtlMs ?? (Number.isFinite(envMaxTtlHours) && envMaxTtlHours > 0 ? envMaxTtlHours * 3600 * 1000 : EIGHT_HOURS_MS);
  // Hard invariant: never allow retention above 8 hours.
  const maxTtlMs = Math.min(Math.max(1000, configuredMaxTtlMs), EIGHT_HOURS_MS);
  const pendingUploadTtlMs = Math.max(1000, options.pendingUploadTtlMs ?? Number(process.env.PENDING_UPLOAD_TTL_HOURS || 2) * 3600 * 1000);
  const chunkSizeBytes = Math.max(16 * 1024, Math.min(options.chunkSizeBytes ?? DEFAULT_CHUNK_SIZE_BYTES, DEFAULT_MAX_CHUNK_BYTES));
  const maxChunkBytes = Math.max(chunkSizeBytes, options.maxChunkBytes ?? DEFAULT_MAX_CHUNK_BYTES);
  const envMaxFile = Number(process.env.MAX_FILE_BYTES);
  const maxFileBytes = options.maxFileBytes ?? (Number.isFinite(envMaxFile) && envMaxFile > 0 ? envMaxFile : DEFAULT_MAX_FILE_BYTES);
  const envMaxSession = Number(process.env.MAX_SESSION_BYTES);
  const maxSessionBytes = options.maxSessionBytes ?? (Number.isFinite(envMaxSession) && envMaxSession > 0 ? Math.max(maxFileBytes, envMaxSession) : DEFAULT_MAX_SESSION_BYTES);
  const envMaxFiles = Number(process.env.MAX_FILES_PER_SESSION);
  const maxFilesPerSession = options.maxFilesPerSession ?? (Number.isFinite(envMaxFiles) && envMaxFiles > 0 ? envMaxFiles : DEFAULT_MAX_FILES_PER_SESSION);
  const sweepIntervalMs = Math.max(250, options.sweepIntervalMs ?? DEFAULT_SWEEP_INTERVAL_MS);
  const trustProxy = String(options.trustProxy ?? process.env.TRUST_PROXY ?? 'false').toLowerCase() === 'true';
  const nowFn = options.nowFn || (() => Date.now());
  const tokenHashSecret = String(
    options.tokenHashSecret || process.env.TOKEN_HASH_SECRET || crypto.randomBytes(32).toString('hex')
  );

  const rateLimiter = new SlidingWindowRateLimiter();
  const sessions = new Map(); // sessionId -> session record
  const shareTokenIndex = new Map(); // shareTokenHash -> sessionId
  let persistChain = Promise.resolve();
  let initialized = false;

  fs.mkdirSync(blobsDir, { recursive: true, mode: 0o700 });
  fs.mkdirSync(path.dirname(metaFile), { recursive: true, mode: 0o700 });

  function getClientIp(req) {
    if (trustProxy) {
      const xff = req.headers['x-forwarded-for'];
      if (typeof xff === 'string' && xff.trim()) {
        return xff.split(',')[0].trim();
      }
    }
    return req.socket?.remoteAddress || 'unknown';
  }

  function resolveBaseUrl(req) {
    if (publicBaseUrl) return publicBaseUrl;
    const protoHeader = trustProxy ? String(req.headers['x-forwarded-proto'] || '').split(',')[0].trim() : '';
    const proto = protoHeader === 'https' || protoHeader === 'http'
      ? protoHeader
      : (req.socket?.encrypted ? 'https' : 'http');
    const host = String(req.headers.host || 'localhost').replace(/[^A-Za-z0-9.:[\]-]/g, '');
    return `${proto}://${host}`;
  }

  function loadMetadataSync() {
    if (initialized) return;
    initialized = true;
    if (!fs.existsSync(metaFile)) return;
    try {
      const raw = fs.readFileSync(metaFile, 'utf8');
      const parsed = JSON.parse(raw);
      if (parsed && Array.isArray(parsed.sessions)) {
        for (const s of parsed.sessions) {
          if (s && typeof s.sessionId === 'string' && UUID_REGEX.test(s.sessionId)) {
            sessions.set(s.sessionId, s);
            if (s.shareTokenHash) {
              shareTokenIndex.set(s.shareTokenHash, s.sessionId);
            }
          }
        }
      }
    } catch {
      // Corrupt metadata starts empty rather than exposing partial data.
    }
  }

  function schedulePersist() {
    const snapshot = JSON.stringify({ version: 1, sessions: Array.from(sessions.values()) });
    persistChain = persistChain.then(async () => {
      const tmp = `${metaFile}.tmp.${process.pid}.${Date.now()}`;
      await fsp.mkdir(path.dirname(metaFile), { recursive: true, mode: 0o700 });
      await fsp.writeFile(tmp, snapshot, { mode: 0o600 });
      await fsp.rename(tmp, metaFile);
    }).catch(() => {});
    return persistChain;
  }

  async function deleteSessionBlobs(sessionId) {
    const dir = safeResolveInside(blobsDir, sessionId);
    await fsp.rm(dir, { recursive: true, force: true }).catch(() => {});
  }

  async function destroySessionData(session, reasonStatus, now) {
    await deleteSessionBlobs(session.sessionId);
    session.status = reasonStatus; // 'EXPIRED' or 'REVOKED'
    session.storageDeleted = true;
    session.deletedAt = now;
    // Scrub private file metadata once storage is permanently deleted
    session.files = [];
    session.emptyFolders = [];
    session.totalBytes = 0;
    session.fileCount = 0;
    await schedulePersist();
  }

  async function ensureFreshStatus(session, now = nowFn()) {
    if (!session) return null;
    if (session.status === 'ACTIVE' && session.expiresAt && now >= session.expiresAt) {
      await destroySessionData(session, 'EXPIRED', now);
    } else if (session.status === 'UPLOADING' && session.pendingExpiresAt && now >= session.pendingExpiresAt) {
      await destroySessionData(session, 'EXPIRED', now);
    }
    return session;
  }

  async function sweepExpired() {
    const now = nowFn();
    let changed = false;
    for (const [id, session] of sessions.entries()) {
      if ((session.status === 'ACTIVE' && session.expiresAt && now >= session.expiresAt) ||
          (session.status === 'UPLOADING' && session.pendingExpiresAt && now >= session.pendingExpiresAt)) {
        await destroySessionData(session, 'EXPIRED', now);
        changed = true;
      } else if ((session.status === 'EXPIRED' || session.status === 'REVOKED') &&
                 session.deletedAt && now - session.deletedAt > TOMBSTONE_RETENTION_MS) {
        if (session.shareTokenHash) shareTokenIndex.delete(session.shareTokenHash);
        sessions.delete(id);
        changed = true;
      }
    }
    if (changed) {
      await schedulePersist();
    }
  }

  function findSessionByShareToken(rawToken) {
    if (!TOKEN_REGEX.test(rawToken)) return null;
    const candidateHash = hmacHex(tokenHashSecret, rawToken);
    const id = shareTokenIndex.get(candidateHash);
    if (!id) return null;
    const session = sessions.get(id);
    if (!session || !session.shareTokenHash) return null;
    if (!timingSafeHexEqual(session.shareTokenHash, candidateHash)) return null;
    return session;
  }

  function verifyUploadOwner(session, bearerToken) {
    if (!session || !bearerToken || !session.uploadTokenHash) return false;
    const candidateHash = hmacHex(tokenHashSecret, bearerToken);
    return timingSafeHexEqual(session.uploadTokenHash, candidateHash);
  }

  function toPublicMetadata(session, now) {
    const remainingMs = session.expiresAt ? Math.max(0, session.expiresAt - now) : 0;
    return {
      sessionId: session.sessionId,
      status: session.status,
      fileCount: session.files.length,
      totalBytes: session.totalBytes,
      createdAt: session.createdAt,
      finalizedAt: session.finalizedAt,
      expiresAt: session.expiresAt,
      remainingMs,
      maxTtlMs,
      items: session.files.map((f) => ({
        fileId: f.fileId,
        fileName: f.fileName,
        relativePath: f.relativePath || f.fileName,
        sizeBytes: f.declaredSizeBytes,
        mimeType: f.mimeType,
        sha256: f.sha256
      })),
      emptyFolders: Array.isArray(session.emptyFolders) ? session.emptyFolders : []
    };
  }

  function getFileBlobPath(sessionId, fileId) {
    return safeResolveInside(blobsDir, sessionId, `${fileId}.bin`);
  }

  loadMetadataSync();
  sweepExpired().catch(() => {});
  const sweeper = setInterval(() => {
    sweepExpired().catch(() => {});
  }, sweepIntervalMs);
  if (typeof sweeper.unref === 'function') sweeper.unref();

  const server = http.createServer(async (req, res) => {
    const now = nowFn();
    const clientIp = getClientIp(req);
    let url;
    try {
      url = new URL(req.url || '/', 'http://localhost');
    } catch {
      return sendError(res, 400, 'INVALID_URL', 'Malformed request URL.');
    }
    const pathname = url.pathname;
    const method = (req.method || 'GET').toUpperCase();

    try {
      // Health check
      if (method === 'GET' && pathname === '/healthz') {
        return sendJson(res, 200, {
          status: 'ok',
          maxTtlMs,
          maxTtlHours: Math.round((maxTtlMs / 3600000) * 100) / 100,
          chunkSizeBytes
        });
      }

      // Public read-only landing page for a specific share token (safe HTML-escaped, no directory listing)
      const landingMatch = method === 'GET' ? /^\/s\/([^/]+)$/.exec(pathname) : null;
      if (landingMatch) {
        if (!rateLimiter.allow(`lookup:${clientIp}`, 120, 15 * 60 * 1000, now)) {
          return sendError(res, 429, 'RATE_LIMITED', 'Too many requests. Please wait and try again.');
        }
        const token = decodeURIComponent(landingMatch[1]);
        const session = findSessionByShareToken(token);
        if (session) await ensureFreshStatus(session, now);

        res.setHeader('Content-Security-Policy', "default-src 'none'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'");
        writeSecurityHeaders(res);

        if (!session) {
          const html = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>LinkUp Share</title><style>body{font-family:system-ui,-apple-system,sans-serif;background:#0b1220;color:#e5e7eb;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:24px}.card{max-width:440px;width:100%;background:#111a2e;border:1px solid #243554;border-radius:16px;padding:24px}</style></head><body><div class="card"><h2>Link Not Found</h2><p>This LinkUp Remote Share link is invalid or no longer exists.</p></div></body></html>`;
          res.writeHead(404, { 'Content-Type': 'text/html; charset=utf-8' });
          return res.end(html);
        }
        if (session.status !== 'ACTIVE') {
          const reason = session.status === 'REVOKED' ? 'revoked by the sender' : 'expired (maximum 8-hour limit reached)';
          const html = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>LinkUp Share</title><style>body{font-family:system-ui,-apple-system,sans-serif;background:#0b1220;color:#e5e7eb;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:24px}.card{max-width:440px;width:100%;background:#111a2e;border:1px solid #243554;border-radius:16px;padding:24px}</style></head><body><div class="card"><h2>Link Unavailable</h2><p>This LinkUp Remote Share link has been ${escapeHtml(reason)} and its files were permanently deleted.</p></div></body></html>`;
          res.writeHead(410, { 'Content-Type': 'text/html; charset=utf-8' });
          return res.end(html);
        }

        const remainingText = formatRemaining(session.expiresAt - now);
        const listItems = session.files.map((f) => `<li>${escapeHtml(f.fileName)} (${escapeHtml(formatBytes(f.declaredSizeBytes))})</li>`).join('');
        const deepLink = `linkup://remote-share?token=${encodeURIComponent(token)}`;
        const html = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>LinkUp Remote Share</title><style>body{font-family:system-ui,-apple-system,sans-serif;background:#0b1220;color:#e5e7eb;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:24px}.card{max-width:460px;width:100%;background:#111a2e;border:1px solid #243554;border-radius:16px;padding:24px}h2{margin-top:0}ul{padding-left:18px;color:#cbd5e1}a.btn{display:inline-block;margin-top:16px;background:#2563eb;color:#fff;text-decoration:none;padding:12px 18px;border-radius:10px;font-weight:600}.meta{color:#94a3b8;font-size:14px}</style></head><body><div class="card"><h2>LinkUp Remote Share</h2><p class="meta">${escapeHtml(session.files.length)} file(s) &bull; ${escapeHtml(formatBytes(session.totalBytes))} &bull; Expires in ${escapeHtml(remainingText)}</p><ul>${listItems}</ul><p class="meta">Open LinkUp and paste this link in Remote Share &rarr; Receive to review and download.</p><a class="btn" href="${escapeHtml(deepLink)}">Open in LinkUp</a></div></body></html>`;
        res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
        return res.end(html);
      }

      // 1. Create pending upload session
      if (method === 'POST' && pathname === '/api/v1/shares') {
        if (!rateLimiter.allow(`create:${clientIp}`, 30, 15 * 60 * 1000, now)) {
          return sendError(res, 429, 'RATE_LIMITED', 'Too many share creation requests. Please try again later.');
        }
        const body = await readJsonBody(req);
        const rawFiles = Array.isArray(body.files) ? body.files : [];
        const rawEmptyFolders = Array.isArray(body.emptyFolders) ? body.emptyFolders : [];
        const emptyFolders = Array.from(new Set(
          rawEmptyFolders.map((d) => sanitizeFolderRelativePath(d)).filter((d) => d.length > 0)
        ));
        if (rawFiles.length === 0 && emptyFolders.length === 0) {
          return sendError(res, 400, 'EMPTY_FILE_LIST', 'At least one file or folder is required to create a share session.');
        }
        if (rawFiles.length > maxFilesPerSession) {
          return sendError(res, 400, 'TOO_MANY_FILES', `Maximum ${maxFilesPerSession} files per share session.`);
        }

        const requestedTtlMsRaw = Number(body.ttlMs);
        const requestedTtlMs = Number.isFinite(requestedTtlMsRaw) && requestedTtlMsRaw > 0
          ? Math.min(requestedTtlMsRaw, maxTtlMs)
          : maxTtlMs;

        const sessionId = crypto.randomUUID();
        const uploadToken = generateSecretToken();
        const files = [];
        let totalBytes = 0;

        for (const item of rawFiles) {
          const sizeBytes = Number(item?.sizeBytes);
          if (!Number.isSafeInteger(sizeBytes) || sizeBytes < 0) {
            return sendError(res, 400, 'INVALID_FILE_SIZE', 'Each file must specify a valid non-negative integer sizeBytes.');
          }
          if (sizeBytes > maxFileBytes) {
            return sendError(res, 413, 'FILE_TOO_LARGE', `File exceeds maximum allowed size of ${formatBytes(maxFileBytes)}.`);
          }
          totalBytes += sizeBytes;
          if (totalBytes > maxSessionBytes) {
            return sendError(res, 413, 'SESSION_TOO_LARGE', `Total transfer exceeds maximum allowed size of ${formatBytes(maxSessionBytes)}.`);
          }
          const rawSha = typeof item?.sha256 === 'string' ? item.sha256.trim().toLowerCase() : '';
          const cleanName = sanitizeFileName(item?.fileName);
          const cleanRelPath = item?.relativePath
            ? sanitizeRelativePath(item.relativePath, cleanName)
            : cleanName;
          files.push({
            fileId: crypto.randomUUID(),
            clientFileId: typeof item?.clientFileId === 'string' ? item.clientFileId.slice(0, 128) : '',
            fileName: cleanName,
            relativePath: cleanRelPath,
            declaredSizeBytes: sizeBytes,
            mimeType: sanitizeMimeType(item?.mimeType),
            expectedSha256: SHA256_REGEX.test(rawSha) ? rawSha : '',
            sha256: '',
            receivedBytes: 0,
            completed: sizeBytes === 0
          });
        }

        const sessionDir = safeResolveInside(blobsDir, sessionId);
        await fsp.mkdir(sessionDir, { recursive: true, mode: 0o700 });
        for (const f of files) {
          if (f.declaredSizeBytes === 0) {
            const p = getFileBlobPath(sessionId, f.fileId);
            await fsp.writeFile(p, Buffer.alloc(0), { mode: 0o600 });
          }
        }

        const session = {
          sessionId,
          uploadTokenHash: hmacHex(tokenHashSecret, uploadToken),
          shareTokenHash: null,
          status: 'UPLOADING',
          requestedTtlMs,
          createdAt: now,
          pendingExpiresAt: now + pendingUploadTtlMs,
          finalizedAt: null,
          expiresAt: null,
          deletedAt: null,
          storageDeleted: false,
          totalBytes,
          fileCount: files.length,
          acceptCount: 0,
          denyCount: 0,
          downloadCount: 0,
          emptyFolders,
          files
        };
        sessions.set(sessionId, session);
        await schedulePersist();

        return sendJson(res, 201, {
          sessionId,
          uploadToken,
          chunkSizeBytes,
          maxTtlMs,
          requestedTtlMs,
          emptyFolders,
          files: files.map((f) => ({
            fileId: f.fileId,
            clientFileId: f.clientFileId,
            fileName: f.fileName,
            relativePath: f.relativePath || f.fileName,
            sizeBytes: f.declaredSizeBytes,
            mimeType: f.mimeType,
            receivedBytes: f.receivedBytes,
            complete: f.completed
          }))
        });
      }

      // 2. Upload status (for resumable upload recovery)
      const uploadStatusMatch = method === 'GET' ? /^\/api\/v1\/shares\/([^/]+)\/upload-status$/.exec(pathname) : null;
      if (uploadStatusMatch) {
        const sessionId = uploadStatusMatch[1];
        if (!UUID_REGEX.test(sessionId)) return sendError(res, 404, 'NOT_FOUND', 'Session not found.');
        const session = sessions.get(sessionId);
        if (!session) return sendError(res, 404, 'NOT_FOUND', 'Session not found.');
        await ensureFreshStatus(session, now);
        if (!verifyUploadOwner(session, parseBearerToken(req))) {
          return sendError(res, 401, 'UNAUTHORIZED', 'Invalid upload authorization token.');
        }
        if (session.status === 'EXPIRED' || session.status === 'REVOKED') {
          return sendError(res, 410, `SHARE_${session.status}`, 'This upload session is no longer available.');
        }
        return sendJson(res, 200, {
          sessionId: session.sessionId,
          status: session.status,
          chunkSizeBytes,
          files: session.files.map((f) => ({
            fileId: f.fileId,
            fileName: f.fileName,
            sizeBytes: f.declaredSizeBytes,
            receivedBytes: f.receivedBytes,
            complete: f.completed
          }))
        });
      }

      // 3. Upload a file chunk at exact offset (streaming to disk)
      const chunkMatch = method === 'PUT' ? /^\/api\/v1\/shares\/([^/]+)\/files\/([^/]+)\/chunks\/(\d+)$/.exec(pathname) : null;
      if (chunkMatch) {
        if (!rateLimiter.allow(`chunk:${clientIp}`, 5000, 15 * 60 * 1000, now)) {
          return sendError(res, 429, 'RATE_LIMITED', 'Upload rate limit exceeded. Retrying shortly.');
        }
        const [, sessionId, fileId, offsetStr] = chunkMatch;
        if (!UUID_REGEX.test(sessionId) || !UUID_REGEX.test(fileId)) {
          return sendError(res, 404, 'NOT_FOUND', 'Upload target not found.');
        }
        const offset = Number(offsetStr);
        if (!Number.isSafeInteger(offset) || offset < 0) {
          return sendError(res, 400, 'INVALID_OFFSET', 'Invalid chunk offset.');
        }
        const session = sessions.get(sessionId);
        if (!session) return sendError(res, 404, 'NOT_FOUND', 'Upload session not found.');
        await ensureFreshStatus(session, now);
        if (!verifyUploadOwner(session, parseBearerToken(req))) {
          return sendError(res, 401, 'UNAUTHORIZED', 'Invalid upload authorization token.');
        }
        if (session.status !== 'UPLOADING') {
          const code = session.status === 'ACTIVE' ? 'ALREADY_FINALIZED' : `SHARE_${session.status}`;
          return sendError(res, 409, code, 'This upload session cannot accept new chunks.');
        }
        const fileEntry = session.files.find((f) => f.fileId === fileId);
        if (!fileEntry) return sendError(res, 404, 'FILE_NOT_FOUND', 'File not found in session.');

        // Enforce contiguous resume offset (or allow idempotent retry of already-written range)
        if (offset > fileEntry.receivedBytes) {
          return sendError(res, 409, 'OFFSET_MISMATCH', `Expected offset ${fileEntry.receivedBytes}.`);
        }

        const contentLengthHeader = Number(req.headers['content-length']);
        if (Number.isFinite(contentLengthHeader) && contentLengthHeader > maxChunkBytes) {
          return sendError(res, 413, 'CHUNK_TOO_LARGE', `Chunk exceeds maximum size of ${formatBytes(maxChunkBytes)}.`);
        }
        if (Number.isFinite(contentLengthHeader) && offset + contentLengthHeader > fileEntry.declaredSizeBytes) {
          return sendError(res, 400, 'EXCEEDS_DECLARED_SIZE', 'Chunk extends beyond declared file size.');
        }

        const blobPath = getFileBlobPath(sessionId, fileId);
        const fh = await fsp.open(blobPath, fs.existsSync(blobPath) ? 'r+' : 'w+');
        const chunkHash = crypto.createHash('sha256');
        let bytesWritten = 0;
        try {
          let position = offset;
          for await (const buf of req) {
            bytesWritten += buf.length;
            if (bytesWritten > maxChunkBytes) {
              const err = new Error('CHUNK_TOO_LARGE');
              err.statusCode = 413;
              throw err;
            }
            if (position + buf.length > fileEntry.declaredSizeBytes) {
              const err = new Error('EXCEEDS_DECLARED_SIZE');
              err.statusCode = 400;
              throw err;
            }
            await fh.write(buf, 0, buf.length, position);
            chunkHash.update(buf);
            position += buf.length;
          }
        } finally {
          await fh.close();
        }

        const computedChunkHash = chunkHash.digest('hex');
        const expectedChunkHash = typeof req.headers['x-chunk-sha256'] === 'string'
          ? req.headers['x-chunk-sha256'].trim().toLowerCase()
          : '';
        if (expectedChunkHash && SHA256_REGEX.test(expectedChunkHash) && !timingSafeHexEqual(computedChunkHash, expectedChunkHash)) {
          return sendError(res, 422, 'CHUNK_CHECKSUM_MISMATCH', 'Uploaded chunk checksum verification failed.');
        }

        const endOffset = offset + bytesWritten;
        if (endOffset > fileEntry.receivedBytes) {
          fileEntry.receivedBytes = endOffset;
        }
        fileEntry.completed = fileEntry.receivedBytes === fileEntry.declaredSizeBytes;
        session.pendingExpiresAt = now + pendingUploadTtlMs;
        await schedulePersist();

        return sendJson(res, 200, {
          fileId,
          receivedBytes: fileEntry.receivedBytes,
          sizeBytes: fileEntry.declaredSizeBytes,
          complete: fileEntry.completed,
          chunkSha256: computedChunkHash
        });
      }

      // 4. Finalize upload -> verify integrity & generate unguessable share token (starts <=8h countdown NOW)
      const finalizeMatch = method === 'POST' ? /^\/api\/v1\/shares\/([^/]+)\/finalize$/.exec(pathname) : null;
      if (finalizeMatch) {
        const sessionId = finalizeMatch[1];
        if (!UUID_REGEX.test(sessionId)) return sendError(res, 404, 'NOT_FOUND', 'Session not found.');
        const session = sessions.get(sessionId);
        if (!session) return sendError(res, 404, 'NOT_FOUND', 'Session not found.');
        await ensureFreshStatus(session, now);
        if (!verifyUploadOwner(session, parseBearerToken(req))) {
          return sendError(res, 401, 'UNAUTHORIZED', 'Invalid upload authorization token.');
        }
        if (session.status !== 'UPLOADING') {
          const code = session.status === 'ACTIVE' ? 'ALREADY_FINALIZED' : `SHARE_${session.status}`;
          return sendError(res, 409, code, 'This upload session cannot be finalized.');
        }

        // Verify all declared files finished uploading and compute authoritative SHA-256 on disk
        for (const f of session.files) {
          const blobPath = getFileBlobPath(sessionId, f.fileId);
          if (!fs.existsSync(blobPath)) {
            return sendError(res, 409, 'UPLOAD_INCOMPLETE', `File "${f.fileName}" has not been uploaded completely.`);
          }
          const { sha256, size } = await computeFileSha256AndSize(blobPath);
          if (size !== f.declaredSizeBytes) {
            return sendError(res, 409, 'UPLOAD_INCOMPLETE', `File "${f.fileName}" is incomplete (${size}/${f.declaredSizeBytes} bytes).`);
          }
          if (f.expectedSha256 && !timingSafeHexEqual(sha256, f.expectedSha256)) {
            await destroySessionData(session, 'REVOKED', now);
            return sendError(res, 422, 'CHECKSUM_MISMATCH', `Integrity verification failed for "${f.fileName}". Upload discarded.`);
          }
          f.sha256 = sha256;
          f.receivedBytes = size;
          f.completed = true;
        }

        const shareToken = generateSecretToken();
        const shareTokenHash = hmacHex(tokenHashSecret, shareToken);
        const finalizedAt = nowFn();
        const effectiveTtlMs = Math.min(session.requestedTtlMs || maxTtlMs, maxTtlMs);
        const expiresAt = finalizedAt + effectiveTtlMs;

        session.shareTokenHash = shareTokenHash;
        session.status = 'ACTIVE';
        session.finalizedAt = finalizedAt;
        session.expiresAt = expiresAt;
        session.pendingExpiresAt = null;
        shareTokenIndex.set(shareTokenHash, session.sessionId);
        await schedulePersist();

        const shareUrl = `${resolveBaseUrl(req)}/s/${shareToken}`;
        return sendJson(res, 200, {
          sessionId: session.sessionId,
          shareToken,
          shareUrl,
          status: 'ACTIVE',
          finalizedAt,
          expiresAt,
          ttlMs: effectiveTtlMs,
          remainingMs: effectiveTtlMs,
          maxTtlMs,
          ...toPublicMetadata(session, finalizedAt)
        });
      }

      // 5. Sender management status (requires owner uploadToken)
      const manageMatch = method === 'GET' ? /^\/api\/v1\/shares\/([^/]+)\/manage$/.exec(pathname) : null;
      if (manageMatch) {
        const sessionId = manageMatch[1];
        if (!UUID_REGEX.test(sessionId)) return sendError(res, 404, 'NOT_FOUND', 'Session not found.');
        const session = sessions.get(sessionId);
        if (!session) return sendError(res, 404, 'NOT_FOUND', 'Session not found.');
        await ensureFreshStatus(session, now);
        if (!verifyUploadOwner(session, parseBearerToken(req))) {
          return sendError(res, 401, 'UNAUTHORIZED', 'Invalid owner authorization token.');
        }
        return sendJson(res, 200, {
          sessionId: session.sessionId,
          status: session.status,
          storageDeleted: Boolean(session.storageDeleted),
          createdAt: session.createdAt,
          finalizedAt: session.finalizedAt,
          expiresAt: session.expiresAt,
          remainingMs: session.expiresAt ? Math.max(0, session.expiresAt - now) : 0,
          downloadCount: session.downloadCount,
          acceptCount: session.acceptCount,
          denyCount: session.denyCount,
          fileCount: session.fileCount,
          totalBytes: session.totalBytes
        });
      }

      // 6. Sender cancel/revoke (immediately invalidates link & deletes files from server)
      const deleteMatch = method === 'DELETE' ? /^\/api\/v1\/shares\/([^/]+)$/.exec(pathname) : null;
      if (deleteMatch) {
        const sessionId = deleteMatch[1];
        if (!UUID_REGEX.test(sessionId)) return sendError(res, 404, 'NOT_FOUND', 'Session not found.');
        const session = sessions.get(sessionId);
        if (!session) return sendError(res, 404, 'NOT_FOUND', 'Session not found.');
        if (!verifyUploadOwner(session, parseBearerToken(req))) {
          return sendError(res, 401, 'UNAUTHORIZED', 'Invalid owner authorization token.');
        }
        await destroySessionData(session, 'REVOKED', now);
        return sendJson(res, 200, {
          sessionId: session.sessionId,
          status: 'REVOKED',
          filesDeleted: true,
          revokedAt: now
        });
      }

      // 7. Receiver lookup metadata by unguessable shareToken
      const metadataMatch = method === 'GET' ? /^\/api\/v1\/shares\/([^/]+)$/.exec(pathname) : null;
      if (metadataMatch) {
        if (!rateLimiter.allow(`lookup:${clientIp}`, 120, 15 * 60 * 1000, now)) {
          return sendError(res, 429, 'RATE_LIMITED', 'Too many lookup requests. Please wait.');
        }
        const token = decodeURIComponent(metadataMatch[1]);
        const session = findSessionByShareToken(token);
        if (!session) return sendError(res, 404, 'INVALID_LINK', 'This Remote Share link is invalid or does not exist.');
        await ensureFreshStatus(session, now);
        if (session.status === 'EXPIRED') {
          return sendError(res, 410, 'SHARE_EXPIRED', 'This Remote Share link has expired and its files have been deleted.');
        }
        if (session.status === 'REVOKED') {
          return sendError(res, 410, 'SHARE_REVOKED', 'The sender cancelled this Remote Share link and its files have been deleted.');
        }
        if (session.status !== 'ACTIVE') {
          return sendError(res, 404, 'NOT_AVAILABLE', 'This share is not ready yet.');
        }
        return sendJson(res, 200, toPublicMetadata(session, now));
      }

      // 8. Receiver Accept / Deny decision
      const decisionMatch = method === 'POST' ? /^\/api\/v1\/shares\/([^/]+)\/decision$/.exec(pathname) : null;
      if (decisionMatch) {
        if (!rateLimiter.allow(`lookup:${clientIp}`, 120, 15 * 60 * 1000, now)) {
          return sendError(res, 429, 'RATE_LIMITED', 'Too many requests. Please wait.');
        }
        const token = decodeURIComponent(decisionMatch[1]);
        const session = findSessionByShareToken(token);
        if (!session) return sendError(res, 404, 'INVALID_LINK', 'This Remote Share link is invalid or does not exist.');
        await ensureFreshStatus(session, now);
        if (session.status !== 'ACTIVE') {
          const code = session.status === 'REVOKED' ? 'SHARE_REVOKED' : 'SHARE_EXPIRED';
          return sendError(res, 410, code, 'This Remote Share link is no longer available.');
        }
        const body = await readJsonBody(req);
        const decision = String(body.decision || '').trim().toLowerCase();
        if (decision !== 'accept' && decision !== 'deny') {
          return sendError(res, 400, 'INVALID_DECISION', 'Decision must be "accept" or "deny".');
        }
        if (decision === 'accept') {
          session.acceptCount += 1;
        } else {
          session.denyCount += 1;
        }
        await schedulePersist();
        return sendJson(res, 200, {
          decision,
          status: session.status,
          expiresAt: session.expiresAt,
          remainingMs: Math.max(0, session.expiresAt - now)
        });
      }

      // 9. Receiver streaming download with HTTP Range resume support
      const downloadMatch = method === 'GET' ? /^\/api\/v1\/shares\/([^/]+)\/files\/([^/]+)\/download$/.exec(pathname) : null;
      if (downloadMatch) {
        if (!rateLimiter.allow(`download:${clientIp}`, 300, 15 * 60 * 1000, now)) {
          return sendError(res, 429, 'RATE_LIMITED', 'Too many download requests. Please retry shortly.');
        }
        const token = decodeURIComponent(downloadMatch[1]);
        const fileId = downloadMatch[2];
        if (!UUID_REGEX.test(fileId)) return sendError(res, 404, 'FILE_NOT_FOUND', 'File not found.');

        const session = findSessionByShareToken(token);
        if (!session) return sendError(res, 404, 'INVALID_LINK', 'This Remote Share link is invalid or does not exist.');
        await ensureFreshStatus(session, now);
        if (session.status === 'EXPIRED') {
          return sendError(res, 410, 'SHARE_EXPIRED', 'This Remote Share link has expired and its files have been deleted.');
        }
        if (session.status === 'REVOKED') {
          return sendError(res, 410, 'SHARE_REVOKED', 'The sender cancelled this Remote Share link.');
        }
        if (session.status !== 'ACTIVE') {
          return sendError(res, 404, 'NOT_AVAILABLE', 'This share is not available.');
        }

        const fileEntry = session.files.find((f) => f.fileId === fileId);
        if (!fileEntry) return sendError(res, 404, 'FILE_NOT_FOUND', 'Requested file does not exist in this share.');

        const blobPath = getFileBlobPath(session.sessionId, fileEntry.fileId);
        if (!fs.existsSync(blobPath)) {
          return sendError(res, 410, 'FILE_DELETED', 'This file is no longer available on the server.');
        }
        const stat = await fsp.stat(blobPath);
        const totalSize = stat.size;
        const rangeHeader = req.headers.range;
        const parsedRange = parseByteRange(rangeHeader, totalSize);

        writeSecurityHeaders(res);
        res.setHeader('Accept-Ranges', 'bytes');
        res.setHeader('Content-Disposition', encodeContentDispositionFilename(fileEntry.fileName));
        res.setHeader('X-Content-SHA256', fileEntry.sha256);
        res.setHeader('ETag', `"${fileEntry.sha256}"`);

        if (parsedRange === 'unsatisfiable') {
          res.writeHead(416, { 'Content-Range': `bytes */${totalSize}` });
          return res.end();
        }

        if (parsedRange) {
          const { start, end } = parsedRange;
          const length = end - start + 1;
          res.writeHead(206, {
            'Content-Type': fileEntry.mimeType || 'application/octet-stream',
            'Content-Length': length,
            'Content-Range': `bytes ${start}-${end}/${totalSize}`
          });
          const stream = fs.createReadStream(blobPath, { start, end });
          stream.on('error', () => {
            if (!res.headersSent) sendError(res, 500, 'READ_ERROR', 'Failed to read file.');
            else res.destroy();
          });
          stream.pipe(res);
          return;
        }

        session.downloadCount += 1;
        await schedulePersist();

        res.writeHead(200, {
          'Content-Type': fileEntry.mimeType || 'application/octet-stream',
          'Content-Length': totalSize
        });
        if (totalSize === 0) return res.end();
        const stream = fs.createReadStream(blobPath);
        stream.on('error', () => {
          if (!res.headersSent) sendError(res, 500, 'READ_ERROR', 'Failed to read file.');
          else res.destroy();
        });
        stream.pipe(res);
        return;
      }

      // Default: strictly no public directory listing or unknown endpoint leakage
      return sendError(res, 404, 'NOT_FOUND', 'Endpoint not found.');
    } catch (err) {
      if (err && err.statusCode) {
        return sendError(res, err.statusCode, err.message || 'REQUEST_ERROR', 'Request could not be processed.');
      }
      return sendError(res, 500, 'INTERNAL_ERROR', 'Internal server error.');
    }
  });

  async function close() {
    clearInterval(sweeper);
    await persistChain;
    await new Promise((resolve) => server.close(() => resolve()));
  }

  return {
    server,
    storageDir,
    blobsDir,
    metaFile,
    maxTtlMs,
    sweepExpired,
    close
  };
}

const isMain = process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href;
if (isMain) {
  const port = Number(process.env.PORT || 8788);
  const instance = createRemoteShareServer();
  instance.server.listen(port, '0.0.0.0', () => {
    // Log only non-sensitive startup config (never log tokens, filenames, or secrets).
    console.log(`LinkUp Remote Share backend listening on port ${port} (max TTL: ${Math.round(instance.maxTtlMs / 3600000)}h)`);
  });
  const shutdown = () => {
    instance.close().finally(() => process.exit(0));
  };
  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}
