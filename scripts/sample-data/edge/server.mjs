import { createServer } from 'node:http';
import { readFile, unlink } from 'node:fs/promises';
import { pipeline } from 'node:stream/promises';
import { setTimeout as delay } from 'node:timers/promises';
import { allow, sessions, validRequest } from './session.mjs';

/** @import { IncomingMessage, ServerResponse } from 'node:http' */
/** @import { Session, Scope } from './session.mjs' */
/** @typedef {{id:string, email:string, role:string, lmsCode?:string}} Account */
/** @typedef {Scope & {hash:string, accounts:Account[], upstreamOrigin:string}} Edge */

const targets = { gateway: 'http://api-gateway:8080', campus: 'http://mock:9000', web: 'http://web:3000' };
const login = /^\/api\/v1\/auth\/(login|sso)$/;
const api = /^\/api\/v1\/(assessment|evaluation-templates|evaluations|mentor|profiles?|me|files|skills|staff|score-weights|companies|company|recruitment|reports|candidates|learning|target-positions|jobs|public|internship|ai|cvs|ai-drafts)(\/|$)/;

/** @param {string} path */
export function destination(path) {
  if (!/^\/[A-Za-z0-9_./@~-]*$/.test(path) || path.includes('//')
      || /(^|\/)(\.{1,2}|internal|admin|dev|actuator)(\/|$)/i.test(path)) return null;
  if (api.test(path) || login.test(path) || /^\/api\/v1\/auth\/(me|logout|refresh|change-password)$/.test(path)) return 'gateway';
  if (/^\/lms-demo\/(login|portal\.css|portal\.js|session|authorize|logout)$/.test(path)) return 'campus';
  if (path === '/' || /^\/(login|sso-callback|change-password|hr|candidate|mentor|staff|profile|jobs|companies|_next\/static|images|icons|fonts|favicon\.ico)(\/|$)/.test(path)) return 'web';
  return null;
}

/** @param {Account[]} accounts @param {{accessToken:string, user:Account}} response */
export function businessLogin(accounts, response) {
  return /^web-[a-f0-9-]{36}$/.test(response?.accessToken)
    && accounts.some(a => a.id === response.user?.id && a.role === response.user?.role
      && ['HR','STAFF','MENTOR','CANDIDATE'].includes(a.role));
}

const form = `<!doctype html><html lang="vi"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>Mở bản sao</title>
<style>body{background:#f6f7fa;color:#18233a;font:16px/1.5 system-ui;margin:16px}
main{max-width:24rem;margin:12vh auto;background:white;padding:24px;border-radius:16px}
h1{font-size:24px}label,button{display:block;font-weight:600;margin-top:16px}
input,button{font:inherit;width:100%;padding:10px;box-sizing:border-box;border:1px solid #64748b;border-radius:8px}
button{background:#b4232d;color:white;border:0;cursor:pointer}button:hover{background:#941c25}</style>
<main><h1>Mở bản sao kiểm thử</h1><form method="post" action="/_sample">
<label>Tài khoản kiểm thử<input name="subject" autocomplete="username" required></label>
<label>Mật khẩu<input type="password" name="password" autocomplete="current-password" required></label>
<button>Mở bản sao</button></form></main></html>`;

/** @param {IncomingMessage} req */
async function body(req) {
  const chunks = [];
  let length = 0;
  for await (const chunk of req) {
    if ((length += chunk.length) > 8192) throw new Error('BAD_BODY');
    chunks.push(chunk);
  }
  return Buffer.concat(chunks).toString();
}

function health() {
  let checked = 0;
  let pending;
  return async () => {
    if (Date.now() - checked < 1000) return;
    pending ??= Promise.all([targets.web + '/', targets.campus + '/lms-demo/session',
      ...Array.from(['api-gateway','identity-service','profile-service','recruitment-service',
        'learning-service','company-service','internship-service','assessment-service','ai-service'],
      (name, i) => 'http://' + name + ':' + (8080 + i) + '/actuator/health/readiness')].map(async url => {
      const result = await fetch(url, { redirect: 'error', signal: AbortSignal.timeout(4000) });
      await result.body?.cancel();
      if (!result.ok) throw new Error('UNHEALTHY');
    })).then(() => { checked = Date.now(); }).finally(() => { pending = undefined; });
    await pending;
  };
}

/** @param {IncomingMessage} req @param {ServerResponse} res @param {Edge} run
 * @param {Session} session @param {(status:number)=>void} deny */
async function proxy(req, res, run, session, deny) {
  if (!req.url || !req.method) return deny(400);
  const path = req.url.split('?')[0];
  const target = destination(path);
  const read = ['GET','HEAD'].includes(req.method);
  if (!target || (!read && (target === 'web' || !['POST','PUT','PATCH','DELETE'].includes(req.method)))) return deny(403);
  /** @type {Record<string,string>} */
  const headers = {};
  for (const key of ['accept','content-type','range','rsc','next-router-state-tree','next-router-prefetch']) {
    if (typeof req.headers[key] === 'string') headers[key] = req.headers[key];
  }
  /** @type {BodyInit | undefined} */
  let payload = read ? undefined : /** @type {BodyInit} */ (/** @type {unknown} */ (req));
  const cookies = (req.headers.cookie ?? '').split(';').map(s => s.trim());
  const loggingIn = login.test(path);
  if (target === 'gateway') {
    if (loggingIn) {
      if (req.method !== 'POST' || !headers['content-type']?.startsWith('application/json')) return deny(403);
      const input = JSON.parse(await body(req));
      if (path.endsWith('/login') && !run.accounts.some(a => a.role === 'HR' && a.email === input.email)) return deny(403);
      payload = JSON.stringify(input);
      headers['x-web-session'] = '1';
    } else {
      if (!session.reference || req.headers.authorization !== 'Bearer ' + session.reference) return deny(401);
      headers.authorization = req.headers.authorization;
      headers.cookie = cookies.filter(c => /^__Host-rikkei(-refresh)?=/.test(c)).join('; ');
    }
  }
  if (target === 'campus') {
    headers.origin = run.upstreamOrigin;
    headers.cookie = cookies.filter(c => c.startsWith('__Secure-rj-lms=')).join('; ');
    if (path === '/lms-demo/authorize' && !read) {
      const input = JSON.parse(await body(req));
      if (input.resume !== true && !run.accounts.some(a => a.lmsCode && [a.email, a.lmsCode].includes(input.account))) return deny(403);
      payload = JSON.stringify(input);
    }
  }
  /** @type {RequestInit & {duplex:'half'}} */
  const init = { method: req.method, headers, body: payload,
    duplex: 'half', redirect: 'manual', signal: AbortSignal.timeout(60000) };
  const upstream = await fetch(targets[target] + req.url, init);
  let json;
  if (upstream.ok && loggingIn) {
    json = await upstream.json();
    if (!businessLogin(run.accounts, json)) return deny(403);
    session.reference = json.accessToken;
  }
  if (upstream.ok && target === 'campus' && ['/lms-demo/session','/lms-demo/authorize'].includes(path)) {
    json = await upstream.json();
    if (json.jobs) json.jobs = run.origin;
    if (json.callback) json.callback = json.callback.replace(run.upstreamOrigin, run.origin);
  }
  if (upstream.ok && path === '/api/v1/auth/logout') delete session.reference;
  const permitted = target === 'gateway' ? /^__Host-rikkei(-refresh)?=/ : /^__Secure-rj-lms=/;
  const set = upstream.headers.getSetCookie().filter(c => permitted.test(c) && !/;\s*domain=/i.test(c));
  if (set.length && target !== 'web') res.setHeader('Set-Cookie', set);
  for (const key of ['content-type','content-disposition','content-range','content-security-policy','x-frame-options']) {
    const value = upstream.headers.get(key);
    if (value) res.setHeader(key, value);
  }
  const location = upstream.headers.get('location');
  if (location && /^\/[^/\\]/.test(location)) res.setHeader('Location', location);
  res.writeHead(upstream.status);
  if (json) return res.end(JSON.stringify(json));
  if (!upstream.body) return res.end();
  await pipeline(upstream.body, res);
}

/** @param {Edge} run @param {()=>Promise<boolean>} grant */
export function edgeServer(run, grant, healthy = health()) {
  const auth = sessions(run, run.hash);
  return createServer(async (req, res) => {
    res.setHeader('Cache-Control','no-store');
    res.setHeader('Referrer-Policy','same-origin');
    res.setHeader('X-Content-Type-Options','nosniff');
    res.setHeader('X-Frame-Options','DENY');
    /** @param {number} status */
    const deny = status => res.writeHead(status).end();
    try {
      if (!validRequest(req, run) || !await grant()) return deny(403);
      await healthy();
      if (req.url === '/_sample' && req.method === 'POST') {
        const fields = new URLSearchParams(await body(req));
        const cookie = await auth.login(fields.get('subject'), fields.get('password'));
        if (!cookie) return res.writeHead(401, { 'Content-Type': 'text/html; charset=utf-8' })
          .end(form.replace('<form', '<p role="alert">Tài khoản hoặc mật khẩu không đúng.</p><form'));
        return res.writeHead(303, { 'Set-Cookie': cookie, Location: '/login' }).end();
      }
      const session = auth.read(req.headers.cookie);
      if (!session || !allow(req, run, session)) {
        if (req.method !== 'GET' || !req.headers.accept?.includes('text/html')) return deny(401);
        return res.writeHead(401, { 'Content-Type': 'text/html; charset=utf-8',
          'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; form-action 'self'; frame-ancestors 'none'" }).end(form);
      }
      await proxy(req, res, run, session, deny);
    } catch (error) {
      if (res.headersSent) res.destroy();
      else deny(error instanceof Error && error.message === 'LIMIT' ? 429 : error instanceof SyntaxError ? 400 : 503);
    }
  });
}

if (import.meta.main) {
  // Bootstrap is delivered once over stdin to docker exec. No secret in argv, image or logs.
  let input;
  for (let i = 0; i < 300 && !input; i++) {
    input = await readFile('/tmp/config', 'utf8').catch(() => null);
    if (!input) await delay(100);
  }
  try {
    const run = JSON.parse(input ?? '');
    await unlink('/tmp/config');
    const server = edgeServer(run, async () => await readFile('/grant/ready', 'utf8') === run.grant);
    server.listen(8080);
    process.on('SIGTERM', () => server.close(() => process.exit(0)));
  } catch { process.exit(1); }
}
