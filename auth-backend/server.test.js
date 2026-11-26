import assert from 'node:assert/strict';
import test from 'node:test';
import { createAuthServer } from './server.js';

async function startTestServer(overrides = {}) {
  const sentEmails = [];
  let nowMs = 1_760_000_000_000;
  let shouldFailEmail = false;

  const server = createAuthServer({
    now: () => nowMs,
    tokenSecret: 'test-server-secret-value-for-otp-hmac',
    sendMail: async ({ to, code }) => {
      if (shouldFailEmail) {
        throw new Error('SMTP delivery refused');
      }
      sentEmails.push({ to, code });
    },
    ...overrides
  });

  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  const baseUrl = `http://127.0.0.1:${port}`;

  return {
    baseUrl,
    sentEmails,
    advanceMs: (delta) => {
      nowMs += delta;
    },
    setFailEmail: (fail) => {
      shouldFailEmail = fail;
    },
    close: () => new Promise((resolve) => server.close(resolve))
  };
}

async function postJson(url, body) {
  const res = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  });
  return { status: res.status, data: await res.json() };
}

test('full 8-digit OTP registration, login, refresh rotation, and logout lifecycle', async () => {
  const ctx = await startTestServer();
  try {
    // 1. Invalid email rejected
    const badEmail = await postJson(`${ctx.baseUrl}/api/auth/request-code`, { email: 'not-an-email' });
    assert.equal(badEmail.status, 400);
    assert.equal(badEmail.data.errorCode, 'INVALID_EMAIL');

    // 2. Request code for new user -> generates 8-digit OTP
    const req1 = await postJson(`${ctx.baseUrl}/api/auth/request-code`, { email: 'Alice.Gmail@gmail.com' });
    assert.equal(req1.status, 200);
    assert.equal(req1.data.expiresInSeconds, 300);
    assert.equal(ctx.sentEmails.length, 1);
    const firstCode = ctx.sentEmails[0].code;
    assert.match(firstCode, /^\d{8}$/);

    // 3. Rate limit blocks immediate resend
    const immediateResend = await postJson(`${ctx.baseUrl}/api/auth/request-code`, { email: 'alice.gmail@gmail.com' });
    assert.equal(immediateResend.status, 429);
    assert.equal(immediateResend.data.errorCode, 'RATE_LIMITED');

    // 4. Advance past cooldown and request new code -> invalidates first code
    ctx.advanceMs(61_000);
    const req2 = await postJson(`${ctx.baseUrl}/api/auth/request-code`, { email: 'alice.gmail@gmail.com' });
    assert.equal(req2.status, 200);
    assert.equal(ctx.sentEmails.length, 2);
    const secondCode = ctx.sentEmails[1].code;

    if (firstCode !== secondCode) {
      const oldAttempt = await postJson(`${ctx.baseUrl}/api/auth/verify-code`, {
        email: 'alice.gmail@gmail.com',
        code: firstCode
      });
      assert.equal(oldAttempt.status, 401);
      assert.equal(oldAttempt.data.errorCode, 'INVALID_CODE');
    }

    // 5. Verify second code succeeds & creates new user
    const verify1 = await postJson(`${ctx.baseUrl}/api/auth/verify-code`, {
      email: 'alice.gmail@gmail.com',
      code: secondCode
    });
    assert.equal(verify1.status, 200);
    assert.equal(verify1.data.isNewUser, true);
    assert.ok(verify1.data.accessToken);
    assert.ok(verify1.data.refreshToken);

    // 6. Reusing verified code is rejected
    const reuse = await postJson(`${ctx.baseUrl}/api/auth/verify-code`, {
      email: 'alice.gmail@gmail.com',
      code: secondCode
    });
    assert.equal(reuse.status, 401);
    assert.equal(reuse.data.errorCode, 'CODE_INVALID_OR_USED');

    // 7. Refresh rotates token & invalidates old refresh token
    const refreshed = await postJson(`${ctx.baseUrl}/api/auth/refresh`, {
      refreshToken: verify1.data.refreshToken
    });
    assert.equal(refreshed.status, 200);
    assert.notEqual(refreshed.data.refreshToken, verify1.data.refreshToken);

    const replayRefresh = await postJson(`${ctx.baseUrl}/api/auth/refresh`, {
      refreshToken: verify1.data.refreshToken
    });
    assert.equal(replayRefresh.status, 401);
    assert.equal(replayRefresh.data.errorCode, 'SESSION_EXPIRED');

    // 8. Existing user logs in via same OTP flow (isNewUser = false)
    ctx.advanceMs(61_000);
    await postJson(`${ctx.baseUrl}/api/auth/request-code`, { email: 'alice.gmail@gmail.com' });
    const thirdCode = ctx.sentEmails[2].code;
    const verifyExisting = await postJson(`${ctx.baseUrl}/api/auth/verify-code`, {
      email: 'alice.gmail@gmail.com',
      code: thirdCode
    });
    assert.equal(verifyExisting.status, 200);
    assert.equal(verifyExisting.data.isNewUser, false);

    // 9. Logout revokes session
    const logoutRes = await postJson(`${ctx.baseUrl}/api/auth/logout`, {
      refreshToken: verifyExisting.data.refreshToken
    });
    assert.equal(logoutRes.status, 200);
    const afterLogoutRefresh = await postJson(`${ctx.baseUrl}/api/auth/refresh`, {
      refreshToken: verifyExisting.data.refreshToken
    });
    assert.equal(afterLogoutRefresh.status, 401);
  } finally {
    await ctx.close();
  }
});

test('enforces 5-minute code expiration, attempt lockout, and email delivery error handling', async () => {
  const ctx = await startTestServer();
  try {
    // Email delivery failure returns 502 without hanging
    ctx.setFailEmail(true);
    const mailFail = await postJson(`${ctx.baseUrl}/api/auth/request-code`, { email: 'bob@gmail.com' });
    assert.equal(mailFail.status, 502);
    assert.equal(mailFail.data.errorCode, 'EMAIL_DELIVERY_FAILED');

    ctx.setFailEmail(false);
    await postJson(`${ctx.baseUrl}/api/auth/request-code`, { email: 'bob@gmail.com' });

    // 5 failed attempts lock out and invalidate code
    for (let i = 0; i < 4; i++) {
      const bad = await postJson(`${ctx.baseUrl}/api/auth/verify-code`, {
        email: 'bob@gmail.com',
        code: '00000000' === ctx.sentEmails[0].code ? '99999999' : '00000000'
      });
      assert.equal(bad.status, 401);
      assert.equal(bad.data.errorCode, 'INVALID_CODE');
    }
    const fifthBad = await postJson(`${ctx.baseUrl}/api/auth/verify-code`, {
      email: 'bob@gmail.com',
      code: '00000000' === ctx.sentEmails[0].code ? '99999999' : '00000000'
    });
    assert.equal(fifthBad.status, 429);
    assert.equal(fifthBad.data.errorCode, 'TOO_MANY_ATTEMPTS');

    // Expired code rejected after 5 minutes
    ctx.advanceMs(16 * 60 * 1000);
    await postJson(`${ctx.baseUrl}/api/auth/request-code`, { email: 'bob@gmail.com' });
    const freshCode = ctx.sentEmails[1].code;
    ctx.advanceMs(5 * 60 * 1000 + 1000);
    const expired = await postJson(`${ctx.baseUrl}/api/auth/verify-code`, {
      email: 'bob@gmail.com',
      code: freshCode
    });
    assert.equal(expired.status, 401);
    assert.equal(expired.data.errorCode, 'CODE_EXPIRED');
  } finally {
    await ctx.close();
  }
});
