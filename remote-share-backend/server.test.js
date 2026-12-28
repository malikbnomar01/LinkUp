import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import test from 'node:test';
import { createRemoteShareServer } from './server.js';

function sha256(buf) {
  return crypto.createHash('sha256').update(buf).digest('hex');
}

async function startTestServer(extra = {}) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'linkup-rs-test-'));
  let now = Date.now();
  const instance = createRemoteShareServer({
    storageDir: dir,
    metaFile: path.join(dir, 'meta', 'sessions.json'),
    tokenHashSecret: 'test-secret-0123456789abcdef0123456789abcdef',
    sweepIntervalMs: 60_000,
    nowFn: () => now,
    ...extra
  });
  await new Promise((resolve) => instance.server.listen(0, '127.0.0.1', resolve));
  const addr = instance.server.address();
  const baseUrl = `http://127.0.0.1:${addr.port}`;
  return {
    baseUrl,
    dir,
    instance,
    advanceMs: (ms) => { now += ms; },
    cleanup: async () => {
      await instance.close();
      fs.rmSync(dir, { recursive: true, force: true });
    }
  };
}

test('chunked resumable upload, 8-hour cap, metadata lookup, accept/deny, and Range download with SHA-256', async () => {
  const srv = await startTestServer({ chunkSizeBytes: 16 * 1024 });
  try {
    const payload = crypto.randomBytes(45 * 1024); // ~45 KB across 3 chunks
    const expectedHash = sha256(payload);

    // Request 72h TTL; server MUST strictly cap at 8h
    const createRes = await fetch(`${srv.baseUrl}/api/v1/shares`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        ttlMs: 72 * 60 * 60 * 1000,
        files: [{
          clientFileId: 'f1',
          fileName: '../../etc/passwd/holiday_photo.jpg',
          sizeBytes: payload.length,
          mimeType: 'image/jpeg',
          sha256: expectedHash
        }]
      })
    });
    assert.equal(createRes.status, 201);
    const created = await createRes.json();
    assert.ok(created.sessionId);
    assert.ok(created.uploadToken);
    assert.equal(created.maxTtlMs, 8 * 60 * 60 * 1000);
    assert.equal(created.requestedTtlMs, 8 * 60 * 60 * 1000);
    assert.equal(created.files[0].fileName, 'holiday_photo.jpg');

    const fileId = created.files[0].fileId;

    // Upload chunk 0 (16 KB)
    const c0 = payload.subarray(0, 16384);
    const up0 = await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/files/${fileId}/chunks/0`, {
      method: 'PUT',
      headers: {
        Authorization: `Bearer ${created.uploadToken}`,
        'X-Chunk-SHA256': sha256(c0)
      },
      body: c0
    });
    assert.equal(up0.status, 200);
    assert.equal((await up0.json()).receivedBytes, 16384);

    // Query upload-status to simulate resume after interruption
    const statusRes = await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/upload-status`, {
      headers: { Authorization: `Bearer ${created.uploadToken}` }
    });
    assert.equal(statusRes.status, 200);
    assert.equal((await statusRes.json()).files[0].receivedBytes, 16384);

    // Reject unauthenticated finalize
    const unauthFinalize = await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/finalize`, { method: 'POST' });
    assert.equal(unauthFinalize.status, 401);

    // Reject finalize before upload finishes
    const earlyFinalize = await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/finalize`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${created.uploadToken}` }
    });
    assert.equal(earlyFinalize.status, 409);

    // Upload remaining bytes from offset 16384
    const c1 = payload.subarray(16384);
    const up1 = await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/files/${fileId}/chunks/16384`, {
      method: 'PUT',
      headers: {
        Authorization: `Bearer ${created.uploadToken}`,
        'X-Chunk-SHA256': sha256(c1)
      },
      body: c1
    });
    assert.equal(up1.status, 200);
    assert.equal((await up1.json()).complete, true);

    // Advance time by 30 minutes BEFORE finalize — 8h countdown MUST start at finalize, not create!
    srv.advanceMs(30 * 60 * 1000);
    const finRes = await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/finalize`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${created.uploadToken}` }
    });
    assert.equal(finRes.status, 200);
    const finalized = await finRes.json();
    assert.ok(finalized.shareToken && finalized.shareToken.length >= 43);
    assert.equal(finalized.ttlMs, 8 * 60 * 60 * 1000);
    assert.equal(finalized.expiresAt - finalized.finalizedAt, 8 * 60 * 60 * 1000);

    // Receiver looks up metadata
    const metaRes = await fetch(`${srv.baseUrl}/api/v1/shares/${finalized.shareToken}`);
    assert.equal(metaRes.status, 200);
    const meta = await metaRes.json();
    assert.equal(meta.fileCount, 1);
    assert.equal(meta.totalBytes, payload.length);
    assert.equal(meta.items[0].fileName, 'holiday_photo.jpg');
    assert.equal(meta.items[0].sha256, expectedHash);
    assert.equal(meta.uploadToken, undefined);

    // Receiver accepts
    const accRes = await fetch(`${srv.baseUrl}/api/v1/shares/${finalized.shareToken}/decision`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ decision: 'accept' })
    });
    assert.equal(accRes.status, 200);

    // Partial HTTP Range download (first 10000 bytes, then remainder)
    const part1Res = await fetch(`${srv.baseUrl}/api/v1/shares/${finalized.shareToken}/files/${fileId}/download`, {
      headers: { Range: 'bytes=0-9999' }
    });
    assert.equal(part1Res.status, 206);
    assert.equal(part1Res.headers.get('accept-ranges'), 'bytes');
    assert.equal(part1Res.headers.get('x-content-sha256'), expectedHash);
    assert.equal(part1Res.headers.get('cache-control')?.includes('no-store'), true);
    const part1 = Buffer.from(await part1Res.arrayBuffer());
    assert.equal(part1.length, 10000);

    const part2Res = await fetch(`${srv.baseUrl}/api/v1/shares/${finalized.shareToken}/files/${fileId}/download`, {
      headers: { Range: 'bytes=10000-' }
    });
    assert.equal(part2Res.status, 206);
    const part2 = Buffer.from(await part2Res.arrayBuffer());
    assert.equal(sha256(Buffer.concat([part1, part2])), expectedHash);

    // Verify no public directory listing
    const listRes = await fetch(`${srv.baseUrl}/blobs/`);
    assert.equal(listRes.status, 404);
    const rootRes = await fetch(`${srv.baseUrl}/`);
    assert.equal(rootRes.status, 404);
  } finally {
    await srv.cleanup();
  }
});

test('sender revocation and server-side 8-hour expiration permanently delete files', async () => {
  const srv = await startTestServer();
  try {
    // Session A: revoked by sender
    const payloadA = Buffer.from('secret remote share content A');
    const cA = await (await fetch(`${srv.baseUrl}/api/v1/shares`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ files: [{ fileName: 'secretA.txt', sizeBytes: payloadA.length, mimeType: 'text/plain' }] })
    })).json();
    const fA = cA.files[0].fileId;
    await fetch(`${srv.baseUrl}/api/v1/shares/${cA.sessionId}/files/${fA}/chunks/0`, {
      method: 'PUT',
      headers: { Authorization: `Bearer ${cA.uploadToken}` },
      body: payloadA
    });
    const finA = await (await fetch(`${srv.baseUrl}/api/v1/shares/${cA.sessionId}/finalize`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${cA.uploadToken}` }
    })).json();
    const blobPathA = path.join(srv.instance.blobsDir, cA.sessionId, `${fA}.bin`);
    assert.equal(fs.existsSync(blobPathA), true);

    // Unauthorized delete fails
    const badDel = await fetch(`${srv.baseUrl}/api/v1/shares/${cA.sessionId}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${'a'.repeat(44)}` }
    });
    assert.equal(badDel.status, 401);
    assert.equal(fs.existsSync(blobPathA), true);

    // Authorized delete permanently removes blob & returns 410
    const delRes = await fetch(`${srv.baseUrl}/api/v1/shares/${cA.sessionId}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${cA.uploadToken}` }
    });
    assert.equal(delRes.status, 200);
    assert.equal(fs.existsSync(blobPathA), false);

    const revokedLookup = await fetch(`${srv.baseUrl}/api/v1/shares/${finA.shareToken}`);
    assert.equal(revokedLookup.status, 410);
    assert.equal((await revokedLookup.json()).error, 'SHARE_REVOKED');

    // Session B: expires after 8 hours even if nobody opens the app
    const payloadB = Buffer.from('expiring remote share content B');
    const cB = await (await fetch(`${srv.baseUrl}/api/v1/shares`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ files: [{ fileName: 'secretB.txt', sizeBytes: payloadB.length, mimeType: 'text/plain' }] })
    })).json();
    const fB = cB.files[0].fileId;
    await fetch(`${srv.baseUrl}/api/v1/shares/${cB.sessionId}/files/${fB}/chunks/0`, {
      method: 'PUT',
      headers: { Authorization: `Bearer ${cB.uploadToken}` },
      body: payloadB
    });
    const finB = await (await fetch(`${srv.baseUrl}/api/v1/shares/${cB.sessionId}/finalize`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${cB.uploadToken}` }
    })).json();
    const blobPathB = path.join(srv.instance.blobsDir, cB.sessionId, `${fB}.bin`);
    assert.equal(fs.existsSync(blobPathB), true);

    // Advance 8 hours + 1 second and run sweeper
    srv.advanceMs(8 * 60 * 60 * 1000 + 1000);
    await srv.instance.sweepExpired();
    assert.equal(fs.existsSync(blobPathB), false);

    const expiredLookup = await fetch(`${srv.baseUrl}/api/v1/shares/${finB.shareToken}`);
    assert.equal(expiredLookup.status, 410);
    assert.equal((await expiredLookup.json()).error, 'SHARE_EXPIRED');

    const expiredDownload = await fetch(`${srv.baseUrl}/api/v1/shares/${finB.shareToken}/files/${fB}/download`);
    assert.equal(expiredDownload.status, 410);
  } finally {
    await srv.cleanup();
  }
});

test('invalid tokens and landing page HTML escaping', async () => {
  const srv = await startTestServer();
  try {
    const fakeToken = crypto.randomBytes(32).toString('base64url');
    const res = await fetch(`${srv.baseUrl}/api/v1/shares/${fakeToken}`);
    assert.equal(res.status, 404);

    // Upload file with XSS attempt in filename -> sanitized & escaped in /s/:token HTML
    const payload = Buffer.from('hello');
    const created = await (await fetch(`${srv.baseUrl}/api/v1/shares`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ files: [{ fileName: '<script>alert(1)</script>.txt', sizeBytes: payload.length }] })
    })).json();
    await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/files/${created.files[0].fileId}/chunks/0`, {
      method: 'PUT',
      headers: { Authorization: `Bearer ${created.uploadToken}` },
      body: payload
    });
    const fin = await (await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/finalize`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${created.uploadToken}` }
    })).json();
    const landingHtml = await (await fetch(`${srv.baseUrl}/s/${fin.shareToken}`)).text();
    assert.equal(landingHtml.includes('<script>'), false);
  } finally {
    await srv.cleanup();
  }
});

test('folder hierarchy, relativePath sanitization, emptyFolders preservation & scrubbing, and >100 files session', async () => {
  const srv = await startTestServer({ chunkSizeBytes: 16 * 1024 });
  try {
    const manifestFiles = [];
    for (let i = 0; i < 150; i += 1) {
      const rel = i === 0
        ? '../../escape/Trip/Photos/img_0.jpg'
        : `Trip/Sub${i % 5}/file_${i}.bin`;
      manifestFiles.push({
        clientFileId: `c-${i}`,
        fileName: `file_${i}.bin`,
        relativePath: rel,
        sizeBytes: 12,
        mimeType: 'application/octet-stream',
        sha256: sha256(Buffer.from(`payload-${String(i).padStart(4, '0')}`))
      });
    }

    const createRes = await fetch(`${srv.baseUrl}/api/v1/shares`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        files: manifestFiles,
        emptyFolders: [
          'Trip/EmptySub',
          '../../bad/EmptyNested/Leaf',
          'SoloEmpty'
        ]
      })
    });
    assert.equal(createRes.status, 201);
    const created = await createRes.json();
    assert.equal(created.files.length, 150);
    assert.equal(created.files[0].relativePath, 'escape/Trip/Photos/img_0.jpg');
    assert.equal(created.files[0].relativePath.includes('..'), false);
    assert.deepEqual(created.emptyFolders, [
      'Trip/EmptySub',
      'bad/EmptyNested/Leaf',
      'SoloEmpty'
    ]);

    for (let i = 0; i < 150; i += 1) {
      const body = Buffer.from(`payload-${String(i).padStart(4, '0')}`);
      const up = await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/files/${created.files[i].fileId}/chunks/0`, {
        method: 'PUT',
        headers: {
          Authorization: `Bearer ${created.uploadToken}`,
          'X-Chunk-SHA256': sha256(body)
        },
        body
      });
      assert.equal(up.status, 200);
    }

    const finRes = await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}/finalize`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${created.uploadToken}` }
    });
    assert.equal(finRes.status, 200);
    const finalized = await finRes.json();

    const metaRes = await fetch(`${srv.baseUrl}/api/v1/shares/${finalized.shareToken}`);
    assert.equal(metaRes.status, 200);
    const meta = await metaRes.json();
    assert.equal(meta.fileCount, 150);
    assert.equal(meta.items[0].relativePath, 'escape/Trip/Photos/img_0.jpg');
    assert.equal(meta.items[1].relativePath, 'Trip/Sub1/file_1.bin');
    assert.deepEqual(meta.emptyFolders, [
      'Trip/EmptySub',
      'bad/EmptyNested/Leaf',
      'SoloEmpty'
    ]);

    // Revoke and verify emptyFolders are scrubbed from persisted session metadata
    const delRes = await fetch(`${srv.baseUrl}/api/v1/shares/${created.sessionId}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${created.uploadToken}` }
    });
    assert.equal(delRes.status, 200);

    const sessionsJson = JSON.parse(fs.readFileSync(path.join(srv.dir, 'meta', 'sessions.json'), 'utf8'));
    const stored = Object.values(sessionsJson.sessions ?? sessionsJson).find((s) => s.sessionId === created.sessionId);
    assert.equal((stored?.emptyFolders ?? []).length, 0);
  } finally {
    await srv.cleanup();
  }
});
