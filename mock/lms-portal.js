const express = require('express');
const bcrypt = require('bcryptjs');
const { randomBytes } = require('node:crypto');
const path = require('node:path');
const { readFileSync } = require('node:fs');

const prefix = '/lms-demo';
const sessionMs = 15 * 60_000;
const legacy = new Map([
  ['lms-sv-001', 'CANDIDATE'], ['lms-sv-002', 'CANDIDATE'], ['lms-sv-003', 'CANDIDATE'],
  ['lms-mt-001', 'MENTOR'], ['lms-st-001', 'STAFF'], ['lms-ad-001', 'ADMIN'],
]);
const sampleRole = user => ['CANDIDATE', 'MENTOR', 'STAFF'].includes(user.role);
const hashFormat = /^\$2[aby]\$(10|11|12|13|14)\$[./0-9A-Za-z]{53}$/;

function origin(value) {
  const url = new URL(value);
  if (value !== url.origin || (url.protocol !== 'https:' &&
      !(url.protocol === 'http:' && ['localhost', '127.0.0.1'].includes(url.hostname)))) {
    throw new Error('LMS demo requires HTTPS or a local HTTP origin without a path.');
  }
  return url.origin;
}

// The mock owns its credentials and session. Jobs only receives a short-lived ticket.
function mountPortal(app, users, issueTicket, config = process.env, active = () => []) {
  const router = express.Router();
  app.use(prefix, router);
  if (!config.LMS_PORTAL_ORIGIN) {
    router.use((_req, res) => res.sendStatus(404));
    return () => {};
  }

  const lms = origin(config.LMS_PORTAL_ORIGIN);
  const jobs = origin(config.MOCK_WEB_ORIGIN);
  const hash = config.LMS_PORTAL_HASH;
  const adminHash = config.LMS_PORTAL_ADMIN_HASH;
  const staffHash = config.LMS_PORTAL_STAFF_HASH;
  const hashes = [hash, adminHash, staffHash].filter(Boolean);
  if (!hash || hashes.some(value => !hashFormat.test(value)) || new Set(hashes).size !== hashes.length) {
    throw new Error('Configure valid, separate LMS demo password hashes.');
  }
  // Optional per-account demo access, provisioned by the operator with an absolute expiry.
  // Also require the regular account to be enabled (including the separate Admin hash).
  const temporary = JSON.parse(config.LMS_PORTAL_TEMPORARY || '{}');
  for (const [id, entry] of Object.entries(temporary)) {
    if (!legacy.has(id) || !hashFormat.test(entry?.hash) || !Number.isSafeInteger(entry.expires)
        || entry.expires > Date.now() + 24 * 60 * 60_000) {
      throw new Error('Invalid temporary LMS demo credentials');
    }
  }
  const sessions = new Map();
  const attempts = new Map();
  const secure = lms.startsWith('https:');
  const cookie = secure ? '__Secure-rj-lms' : 'rj-lms-local';
  const options = { path: prefix, httpOnly: true, sameSite: 'lax', secure };
  const prune = () => {
    for (const store of [sessions, attempts]) {
      for (const [id, item] of store) if (item.until <= Date.now()) store.delete(id);
    }
  };
  const timer = setInterval(prune, 60_000);
  timer.unref();

  router.use((req, res, next) => {
    res.set({
      'Cache-Control': 'no-store',
      'Referrer-Policy': 'no-referrer',
      'X-Content-Type-Options': 'nosniff',
      'X-Frame-Options': 'DENY',
      'Content-Security-Policy': "default-src 'self'; img-src 'self' data:; font-src 'self' data:; base-uri 'none'; frame-ancestors 'none'; form-action 'self'; object-src 'none'",
    });
    if (req.method === 'POST' && (req.get('origin') !== lms || !req.is('application/json'))) {
      return res.sendStatus(403);
    }
    next();
  });
  // Mount before the general mock logger. Never put passwords or session IDs in /mock/requests.
  router.use(express.json({ limit: '2kb' }));
  // Keep the existing three static routes supported by the EC2 reverse proxy.
  // Resolve only the assets referenced in the local templates, once at startup.
  const read = file => readFileSync(path.join(__dirname, 'portal', file));
  const html = read('login.html').toString().replace(/\/lms-demo\/([a-z-]+\.webp)/g,
    (_, file) => 'data:image/webp;base64,' + read(file).toString('base64'));
  const css = read('login.css').toString().replace(/lexend-[a-z-]+\.woff2/g,
    file => 'data:font/woff2;base64,' + read(file).toString('base64'));
  router.get('/login', (_req, res) => res.type('html').send(html));
  router.get('/portal.css', (_req, res) => res.type('css').send(css));
  router.get('/portal.js', (_req, res) => res.sendFile(path.join(__dirname, 'portal', 'portal.js')));

  function sessionId(req) {
    const field = (req.headers.cookie || '').split(';').map(s => s.trim()).find(s => s.startsWith(cookie + '='));
    return field?.slice(cookie.length + 1);
  }
  function accountFor(id) {
    const matches = u => u.lmsUserId === id || u.email.toLowerCase() === id;
    return users().find(u => legacy.has(u.lmsUserId) && legacy.get(u.lmsUserId) === u.role && matches(u))
      || active().find(u => sampleRole(u) && !legacy.has(u.lmsUserId) && matches(u));
  }
  function sessionUser(req) {
    const current = sessions.get(sessionId(req));
    if (!current || current.until <= Date.now()) return null;
    // Catalog publication replaces the sample objects, even if an ID is reused.
    const user = accountFor(current.id);
    if (current.sample && current.sample !== user) return null;
    return user;
  }
  function clear(req, res) {
    sessions.delete(sessionId(req));
    res.clearCookie(cookie, options);
  }
  router.get('/session', (req, res) => {
    const u = sessionUser(req);
    res.json({ jobs, account: u ? { name: u.fullName, email: u.email } : null });
  });
  router.post('/logout', (req, res) => {
    clear(req, res);
    res.sendStatus(204);
  });

  router.post('/authorize', async (req, res, next) => {
    try {
      const { state, account, password, remember, resume } = req.body || {};
      if (typeof state !== 'string' || !/^[a-f0-9]{32}$/.test(state)) return res.sendStatus(400);
      let user;
      if (resume === true) {
        user = sessionUser(req);
        if (!user) return res.sendStatus(401);
      } else {
        if (typeof account !== 'string' || account.length > 100 || typeof password !== 'string' ||
            !password || bcrypt.truncates(password)) return res.sendStatus(400);
        const id = account.trim().toLowerCase();
        const found = accountFor(id);
        const admin = found?.lmsUserId === 'lms-ad-001';
        const staff = found?.role === 'STAFF' && !legacy.has(found.lmsUserId);
        const required = admin ? adminHash : staff ? staffHash : hash;
        const bucket = req.ip + ':' + (found?.lmsUserId || 'unknown');
        const now = Date.now();
        let limit = attempts.get(bucket);
        if (!limit || limit.until <= now) {
          limit = { count: 0, until: now + 60_000 };
          attempts.set(bucket, limit);
        }
        if (++limit.count > 6) return res.sendStatus(429);
        const entry = found && temporary[found.lmsUserId];
        const ok = await bcrypt.compare(password, required || hash)
          || (entry && entry.expires > Date.now() && await bcrypt.compare(password, entry.hash));
        if (!ok || !found || !required) return res.sendStatus(401);
        if ((admin || staff) && await bcrypt.compare(password, hash)) return res.sendStatus(401);
        if (admin && staffHash && await bcrypt.compare(password, staffHash)) return res.sendStatus(401);
        // A switch during bcrypt must not issue a ticket for a replacement identity.
        if (accountFor(id) !== found) return res.sendStatus(401);
        attempts.delete(bucket);
        user = found;
        if (remember === true) {
          sessions.delete(sessionId(req));
          const sid = randomBytes(32).toString('hex');
          const sample = legacy.has(user.lmsUserId) ? null : user;
          sessions.set(sid, { id: user.lmsUserId, sample, until: Date.now() + sessionMs });
          res.cookie(cookie, sid, { ...options, maxAge: sessionMs });
        } else {
          clear(req, res);
        }
      }
      const { ticket } = issueTicket(user.lmsUserId);
      const callback = new URL('/sso-callback', jobs);
      callback.hash = new URLSearchParams({ ticket, state }).toString();
      res.json({ callback: callback.href });
    } catch (error) { next(error); }
  });
  router.use((_req, res) => res.sendStatus(404));
  router.use((error, _req, res, _next) => res.sendStatus(error.status === 400 || error.status === 413 ? error.status : 500));
  return () => { sessions.clear(); attempts.clear(); };
}

module.exports = { mountPortal, sampleRole, legacy };
