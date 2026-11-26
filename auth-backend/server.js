import crypto from 'node:crypto';
import http from 'node:http';
import net from 'node:net';
import tls from 'node:tls';

const EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const OTP_REGEX = /^\d{8}$/;

export const DEFAULT_OTP_TTL_MS = 5 * 60 * 1000; // 5 minutes
export const DEFAULT_RESEND_COOLDOWN_MS = 60 * 1000; // 60 seconds
export const DEFAULT_RATE_WINDOW_MS = 15 * 60 * 1000; // 15 minutes
export const DEFAULT_MAX_REQUESTS_PER_WINDOW = 5;
export const DEFAULT_MAX_VERIFY_ATTEMPTS = 5;
export const DEFAULT_LOCKOUT_MS = 15 * 60 * 1000; // 15 minutes
export const DEFAULT_ACCESS_TTL_MS = 15 * 60 * 1000; // 15 minutes
export const DEFAULT_REFRESH_TTL_MS = 30 * 24 * 60 * 60 * 1000; // 30 days

function hashSecret(value, salt, serverSecret) {
  return crypto
    .createHmac('sha256', `${serverSecret}:${salt}`)
    .update(value)
    .digest();
}

function normalizeEmail(raw) {
  return typeof raw === 'string' ? raw.trim().toLowerCase() : '';
}

function defaultDisplayName(email) {
  const local = email.split('@')[0] || 'User';
  return local
    .split(/[._-]+/)
    .filter(Boolean)
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ')
    .ifEmptyOrBlank?.() || 'LinkUp User';
}

function formatJoinedDate(nowMs) {
  return new Intl.DateTimeFormat('en-US', {
    month: 'short',
    day: '2-digit',
    year: 'numeric'
  }).format(new Date(nowMs));
}

function sanitizeHeaderValue(v) {
  return String(v || '').replace(/[\r\n]+/g, ' ').trim();
}

/**
 * Minimal SMTP over TLS (port 465) / STARTTLS (port 587) sender using Node built-in modules.
 * Credentials are read strictly from server environment variables.
 */
export async function sendEmailViaConfiguredTransport({ to, code }) {
  const resendApiKey = process.env.RESEND_API_KEY?.trim();
  const from = sanitizeHeaderValue(process.env.EMAIL_FROM || process.env.SMTP_USER || 'LinkUp <no-reply@linkup.app>');
  const subject = 'Your LinkUp 8-digit verification code';
  const textBody = [
    'LinkUp Verification Code',
    '',
    `Your 8-digit verification code is: ${code}`,
    '',
    'This code expires in 5 minutes and can only be used once.',
    'If you did not request this code, you can safely ignore this email.'
  ].join('\n');

  if (resendApiKey) {
    const resp = await fetch('https://api.resend.com/emails', {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${resendApiKey}`,
        'Content-Type': 'application/json'
      },
      body: JSON.stringify({
        from,
        to: [to],
        subject,
        text: textBody
      })
    });
    if (!resp.ok) {
      const errBody = await resp.text().catch(() => '');
      throw new Error(`Email provider rejected delivery (${resp.status}): ${errBody}`);
    }
    return;
  }

  const smtpHost = process.env.SMTP_HOST?.trim();
  const smtpUser = process.env.SMTP_USER?.trim();
  const smtpPass = process.env.SMTP_PASS;
  const smtpPort = Number(process.env.SMTP_PORT || 465);
  const smtpSecure = process.env.SMTP_SECURE !== 'false' && smtpPort === 465;

  if (!smtpHost || !smtpUser || !smtpPass) {
    throw new Error('Server email delivery transport is not configured (set SMTP_HOST/SMTP_USER/SMTP_PASS or RESEND_API_KEY).');
  }

  await sendSmtpMail({
    host: smtpHost,
    port: smtpPort,
    secure: smtpSecure,
    user: smtpUser,
    pass: smtpPass,
    from,
    to,
    subject,
    text: textBody
  });
}

async function sendSmtpMail({ host, port, secure, user, pass, from, to, subject, text }) {
  const createLineReader = (socket) => {
    let buffer = '';
    const waiters = [];
    socket.on('data', (chunk) => {
      buffer += chunk.toString('utf8');
      while (waiters.length > 0) {
        const match = buffer.match(/^((?:.*\r?\n)*?\d{3} [^\r\n]*\r?\n)/);
        if (!match) break;
        const response = match[1];
        buffer = buffer.slice(response.length);
        const resolve = waiters.shift();
        resolve(response);
      }
    });
    return () =>
      new Promise((resolve, reject) => {
        const match = buffer.match(/^((?:.*\r?\n)*?\d{3} [^\r\n]*\r?\n)/);
        if (match) {
          const response = match[1];
          buffer = buffer.slice(response.length);
          resolve(response);
          return;
        }
        waiters.push(resolve);
        socket.once('error', reject);
        socket.once('close', () => reject(new Error('SMTP connection closed unexpectedly')));
      });
  };

  let socket = secure
    ? await new Promise((resolve, reject) => {
        const s = tls.connect({ host, port, servername: host }, () => resolve(s));
        s.once('error', reject);
      })
    : await new Promise((resolve, reject) => {
        const s = net.connect({ host, port }, () => resolve(s));
        s.once('error', reject);
      });

  socket.setTimeout(12_000, () => {
    socket.destroy(new Error('SMTP timeout'));
  });

  let readResponse = createLineReader(socket);
  const sendCmd = async (cmd, expectedPrefix) => {
    socket.write(`${cmd}\r\n`);
    const resp = await readResponse();
    if (!resp.startsWith(expectedPrefix)) {
      throw new Error(`SMTP error for command: ${resp.trim()}`);
    }
    return resp;
  };

  try {
    const greeting = await readResponse();
    if (!greeting.startsWith('220')) {
      throw new Error(`SMTP rejected connection: ${greeting.trim()}`);
    }

    const ehloResp = await sendCmd('EHLO linkup.app', '250');
    if (!secure && ehloResp.includes('STARTTLS')) {
      await sendCmd('STARTTLS', '220');
      socket = await new Promise((resolve, reject) => {
        const upgraded = tls.connect({ socket, servername: host }, () => resolve(upgraded));
        upgraded.once('error', reject);
      });
      readResponse = createLineReader(socket);
      await sendCmd('EHLO linkup.app', '250');
    }

    await sendCmd('AUTH LOGIN', '334');
    await sendCmd(Buffer.from(user, 'utf8').toString('base64'), '334');
    await sendCmd(Buffer.from(pass, 'utf8').toString('base64'), '235');

    const envelopeFrom = sanitizeHeaderValue(user);
    const cleanTo = sanitizeHeaderValue(to);
    await sendCmd(`MAIL FROM:<${envelopeFrom}>`, '250');
    await sendCmd(`RCPT TO:<${cleanTo}>`, '250');
    await sendCmd('DATA', '354');

    const payload = [
      `From: ${sanitizeHeaderValue(from)}`,
      `To: <${cleanTo}>`,
      `Subject: ${sanitizeHeaderValue(subject)}`,
      `Date: ${new Date().toUTCString()}`,
      'MIME-Version: 1.0',
      'Content-Type: text/plain; charset=UTF-8',
      '',
      text.replace(/\r?\n/g, '\r\n').replace(/^\./gm, '..'),
      '.'
    ].join('\r\n');

    socket.write(`${payload}\r\n`);
    const dataResp = await readResponse();
    if (!dataResp.startsWith('250')) {
      throw new Error(`SMTP DATA rejected: ${dataResp.trim()}`);
    }
    socket.write('QUIT\r\n');
  } finally {
    socket.end();
  }
}

export function createAuthServer({
  sendMail = sendEmailViaConfiguredTransport,
  now = () => Date.now(),
  tokenSecret = process.env.TOKEN_SECRET || crypto.randomBytes(32).toString('hex'),
  otpTtlMs = DEFAULT_OTP_TTL_MS,
  resendCooldownMs = DEFAULT_RESEND_COOLDOWN_MS,
  rateWindowMs = DEFAULT_RATE_WINDOW_MS,
  maxRequestsPerWindow = DEFAULT_MAX_REQUESTS_PER_WINDOW,
  maxVerifyAttempts = DEFAULT_MAX_VERIFY_ATTEMPTS,
  lockoutMs = DEFAULT_LOCKOUT_MS,
  accessTtlMs = DEFAULT_ACCESS_TTL_MS,
  refreshTtlMs = DEFAULT_REFRESH_TTL_MS
} = {}) {
  const usersByEmail = new Map();
  const activeOtpsByEmail = new Map();
  const requestTimestampsByEmail = new Map();
  const lockoutUntilByEmail = new Map();
  const refreshTokens = new Map();

  function issueSessionTokens(user) {
    const currentMs = now();
    const sessionId = crypto.randomUUID();
    const accessExpiresAt = currentMs + accessTtlMs;
    const refreshExpiresAt = currentMs + refreshTtlMs;

    const payload = Buffer.from(
      JSON.stringify({
        sub: user.id,
        email: user.email,
        sid: sessionId,
        exp: accessExpiresAt
      })
    ).toString('base64url');
    const sig = crypto
      .createHmac('sha256', tokenSecret)
      .update(payload)
      .digest('base64url');
    const accessToken = `${payload}.${sig}`;
    const refreshToken = crypto.randomBytes(40).toString('base64url');

    refreshTokens.set(refreshToken, {
      userId: user.id,
      email: user.email,
      sessionId,
      expiresAt: refreshExpiresAt,
      revoked: false
    });

    return {
      accessToken,
      refreshToken,
      expiresAtEpochMs: accessExpiresAt,
      refreshExpiresAtEpochMs: refreshExpiresAt,
      user: {
        id: user.id,
        email: user.email,
        fullName: user.fullName,
        username: user.username,
        dateJoined: user.dateJoined,
        isVerified: true
      }
    };
  }

  function sendJson(res, statusCode, body) {
    const raw = JSON.stringify(body);
    res.writeHead(statusCode, {
      'Content-Type': 'application/json; charset=utf-8',
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff'
    });
    res.end(raw);
  }

  function parseJsonBody(req) {
    return new Promise((resolve, reject) => {
      let total = 0;
      const chunks = [];
      req.on('data', (chunk) => {
        total += chunk.length;
        if (total > 16 * 1024) {
          reject(Object.assign(new Error('Payload too large'), { statusCode: 413 }));
          req.destroy();
          return;
        }
        chunks.push(chunk);
      });
      req.on('end', () => {
        try {
          const text = Buffer.concat(chunks).toString('utf8').trim();
          resolve(text ? JSON.parse(text) : {});
        } catch {
          reject(Object.assign(new Error('Invalid JSON payload'), { statusCode: 400 }));
        }
      });
      req.on('error', reject);
    });
  }

  async function handleRequestCode(req, res) {
    const body = await parseJsonBody(req);
    const email = normalizeEmail(body.email);
    const currentMs = now();

    if (!email || email.length > 254 || !EMAIL_REGEX.test(email)) {
      return sendJson(res, 400, {
        errorCode: 'INVALID_EMAIL',
        message: 'Please enter a valid Gmail or email address.'
      });
    }

    const lockoutUntil = lockoutUntilByEmail.get(email) || 0;
    if (currentMs < lockoutUntil) {
      const retryAfterSeconds = Math.max(1, Math.ceil((lockoutUntil - currentMs) / 1000));
      return sendJson(res, 429, {
        errorCode: 'TOO_MANY_ATTEMPTS',
        message: `Too many failed verification attempts. Please wait ${retryAfterSeconds} seconds before requesting a new code.`,
        retryAfterSeconds
      });
    }

    const existingOtp = activeOtpsByEmail.get(email);
    if (existingOtp && currentMs - existingOtp.issuedAt < resendCooldownMs) {
      const retryAfterSeconds = Math.max(
        1,
        Math.ceil((resendCooldownMs - (currentMs - existingOtp.issuedAt)) / 1000)
      );
      return sendJson(res, 429, {
        errorCode: 'RATE_LIMITED',
        message: `Please wait ${retryAfterSeconds} seconds before requesting another verification code.`,
        retryAfterSeconds
      });
    }

    const recentRequests = (requestTimestampsByEmail.get(email) || []).filter(
      (ts) => currentMs - ts < rateWindowMs
    );
    if (recentRequests.length >= maxRequestsPerWindow) {
      const oldest = recentRequests[0];
      const retryAfterSeconds = Math.max(1, Math.ceil((rateWindowMs - (currentMs - oldest)) / 1000));
      return sendJson(res, 429, {
        errorCode: 'RATE_LIMITED',
        message: 'Too many code requests. Please wait before trying again.',
        retryAfterSeconds
      });
    }

    // Invalidate any previous code immediately before issuing a new one
    activeOtpsByEmail.delete(email);

    const code = String(crypto.randomInt(10_000_000, 100_000_000));
    const salt = crypto.randomBytes(16).toString('hex');
    const digest = hashSecret(code, salt, tokenSecret);

    const otpRecord = {
      salt,
      digest,
      issuedAt: currentMs,
      expiresAt: currentMs + otpTtlMs,
      attempts: 0,
      used: false
    };

    try {
      await sendMail({ to: email, code });
    } catch (err) {
      return sendJson(res, 502, {
        errorCode: 'EMAIL_DELIVERY_FAILED',
        message: 'Could not send the verification email. Please check your address or try again shortly.'
      });
    }

    activeOtpsByEmail.set(email, otpRecord);
    recentRequests.push(currentMs);
    requestTimestampsByEmail.set(email, recentRequests);

    return sendJson(res, 200, {
      status: 'CODE_SENT',
      email,
      expiresInSeconds: Math.floor(otpTtlMs / 1000),
      resendCooldownSeconds: Math.floor(resendCooldownMs / 1000)
    });
  }

  async function handleVerifyCode(req, res) {
    const body = await parseJsonBody(req);
    const email = normalizeEmail(body.email);
    const code = typeof body.code === 'string' ? body.code.trim() : '';
    const currentMs = now();

    if (!email || email.length > 254 || !EMAIL_REGEX.test(email)) {
      return sendJson(res, 400, {
        errorCode: 'INVALID_EMAIL',
        message: 'Please enter a valid email address.'
      });
    }

    if (!OTP_REGEX.test(code)) {
      return sendJson(res, 400, {
        errorCode: 'INVALID_CODE_FORMAT',
        message: 'Please enter all 8 digits of your verification code.'
      });
    }

    const lockoutUntil = lockoutUntilByEmail.get(email) || 0;
    if (currentMs < lockoutUntil) {
      const retryAfterSeconds = Math.max(1, Math.ceil((lockoutUntil - currentMs) / 1000));
      return sendJson(res, 429, {
        errorCode: 'TOO_MANY_ATTEMPTS',
        message: `Too many failed attempts. Try again in ${retryAfterSeconds} seconds.`,
        retryAfterSeconds
      });
    }

    const otpRecord = activeOtpsByEmail.get(email);
    if (!otpRecord || otpRecord.used) {
      return sendJson(res, 401, {
        errorCode: 'CODE_INVALID_OR_USED',
        message: 'This verification code is invalid or has already been used. Please request a new code.'
      });
    }

    if (currentMs > otpRecord.expiresAt) {
      activeOtpsByEmail.delete(email);
      return sendJson(res, 401, {
        errorCode: 'CODE_EXPIRED',
        message: 'Verification code has expired (valid for 5 minutes). Please request a new code.'
      });
    }

    const candidateDigest = hashSecret(code, otpRecord.salt, tokenSecret);
    const isMatch =
      candidateDigest.length === otpRecord.digest.length &&
      crypto.timingSafeEqual(candidateDigest, otpRecord.digest);

    if (!isMatch) {
      otpRecord.attempts += 1;
      if (otpRecord.attempts >= maxVerifyAttempts) {
        activeOtpsByEmail.delete(email);
        lockoutUntilByEmail.set(email, currentMs + lockoutMs);
        return sendJson(res, 429, {
          errorCode: 'TOO_MANY_ATTEMPTS',
          message: 'Too many incorrect attempts. Please request a new verification code later.',
          retryAfterSeconds: Math.floor(lockoutMs / 1000)
        });
      }
      const remaining = maxVerifyAttempts - otpRecord.attempts;
      return sendJson(res, 401, {
        errorCode: 'INVALID_CODE',
        message: `Incorrect verification code. ${remaining} attempt(s) remaining.`,
        remainingAttempts: remaining
      });
    }

    // Consume code cleanly (single-use)
    otpRecord.used = true;
    activeOtpsByEmail.delete(email);
    lockoutUntilByEmail.delete(email);

    let user = usersByEmail.get(email);
    let isNewUser = false;
    if (!user) {
      isNewUser = true;
      const localPart = (email.split('@')[0] || 'linkup_user').toLowerCase();
      const friendlyName = localPart
        .split(/[._-]+/)
        .filter(Boolean)
        .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
        .join(' ') || 'LinkUp User';
      user = {
        id: crypto.randomUUID(),
        email,
        fullName: friendlyName,
        username: localPart,
        dateJoined: formatJoinedDate(currentMs)
      };
      usersByEmail.set(email, user);
    }

    const session = issueSessionTokens(user);
    return sendJson(res, 200, {
      status: 'AUTHENTICATED',
      isNewUser,
      ...session
    });
  }

  async function handleRefresh(req, res) {
    const body = await parseJsonBody(req);
    const token = typeof body.refreshToken === 'string' ? body.refreshToken.trim() : '';
    const currentMs = now();

    if (!token) {
      return sendJson(res, 401, {
        errorCode: 'SESSION_EXPIRED',
        message: 'Your session has expired. Please sign in again.'
      });
    }

    const record = refreshTokens.get(token);
    if (!record || record.revoked || currentMs > record.expiresAt) {
      if (record) {
        // Replay protection: revoke active session tokens for this user if an old token is replayed
        for (const [k, v] of refreshTokens.entries()) {
          if (v.sessionId === record.sessionId) {
            refreshTokens.delete(k);
          }
        }
      }
      return sendJson(res, 401, {
        errorCode: 'SESSION_EXPIRED',
        message: 'Your session has expired. Please sign in again.'
      });
    }

    const user = usersByEmail.get(record.email);
    if (!user) {
      refreshTokens.delete(token);
      return sendJson(res, 401, {
        errorCode: 'SESSION_EXPIRED',
        message: 'Your session is no longer valid. Please sign in again.'
      });
    }

    // Rotate refresh token (invalidate the old token immediately)
    refreshTokens.delete(token);
    const nextSession = issueSessionTokens(user);
    return sendJson(res, 200, {
      status: 'REFRESHED',
      ...nextSession
    });
  }

  async function handleLogout(req, res) {
    const body = await parseJsonBody(req);
    const token = typeof body.refreshToken === 'string' ? body.refreshToken.trim() : '';
    if (token) {
      const record = refreshTokens.get(token);
      if (record) {
        for (const [k, v] of refreshTokens.entries()) {
          if (v.sessionId === record.sessionId) {
            refreshTokens.delete(k);
          }
        }
      }
      refreshTokens.delete(token);
    }
    return sendJson(res, 200, { status: 'LOGGED_OUT' });
  }

  return http.createServer(async (req, res) => {
    try {
      const url = new URL(req.url || '/', 'http://localhost');
      if (req.method === 'GET' && url.pathname === '/health') {
        return sendJson(res, 200, { ok: true });
      }
      if (req.method === 'POST' && url.pathname === '/api/auth/request-code') {
        return await handleRequestCode(req, res);
      }
      if (req.method === 'POST' && url.pathname === '/api/auth/verify-code') {
        return await handleVerifyCode(req, res);
      }
      if (req.method === 'POST' && url.pathname === '/api/auth/refresh') {
        return await handleRefresh(req, res);
      }
      if (req.method === 'POST' && url.pathname === '/api/auth/logout') {
        return await handleLogout(req, res);
      }
      return sendJson(res, 404, {
        errorCode: 'NOT_FOUND',
        message: 'Endpoint not found.'
      });
    } catch (err) {
      const status = err?.statusCode || 500;
      return sendJson(res, status, {
        errorCode: status === 400 ? 'BAD_REQUEST' : 'INTERNAL_ERROR',
        message: status === 400 ? 'Invalid request.' : 'Internal authentication error.'
      });
    }
  });
}

if (import.meta.url === `file://${process.argv[1]}`) {
  const port = Number(process.env.PORT || 8787);
  const server = createAuthServer();
  server.listen(port, '0.0.0.0', () => {
    console.log(`LinkUp Auth Backend listening on port ${port}`);
  });
}
