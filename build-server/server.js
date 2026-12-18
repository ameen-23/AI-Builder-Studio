'use strict';
// AI Builder Studio remote build server. No npm dependencies. Run behind HTTPS.
const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');
const crypto = require('crypto');
const { spawn, execFileSync } = require('child_process');

const cfg = {
  port: +process.env.PORT || 8787,
  token: process.env.BUILD_TOKEN || '',
  maxUpload: (+process.env.MAX_UPLOAD_MB || 100) * 1024 * 1024,
  timeoutMs: (+process.env.JOB_TIMEOUT_MIN || 20) * 60 * 1000,
  keepMs: (+process.env.KEEP_MIN || 60) * 60 * 1000,
  logLimit: 200 * 1024,
  workRoot: process.env.WORK_DIR || path.join(os.tmpdir(), 'abs-build'),
  gradle: process.env.GRADLE_CMD || 'gradle',
  keystore: process.env.SIGN_KEYSTORE || '',
  keystorePass: process.env.SIGN_KEYSTORE_PASS || '',
  keyAlias: process.env.SIGN_KEY_ALIAS || 'key0',
};
const TYPES = ['apk', 'aab', 'sign', 'pages'];
const jobs = new Map();
const queue = [];
let running = false;

function safeEq(a, b) {
  const x = crypto.createHash('sha256').update(a).digest();
  const y = crypto.createHash('sha256').update(b).digest();
  return crypto.timingSafeEqual(x, y);
}

function send(res, code, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(code, { 'content-type': 'application/json', 'content-length': Buffer.byteLength(body) });
  res.end(body);
}

function append(job, text) {
  job.log += text;
  if (job.log.length > cfg.logLimit) job.log = '[log truncated]\n' + job.log.slice(-cfg.logLimit);
}

function run(job, cmd, args, opts = {}) {
  return new Promise((resolve, reject) => {
    append(job, `$ ${cmd} ${args.join(' ')}\n`);
    const p = spawn(cmd, args, { cwd: opts.cwd, env: opts.env || process.env, detached: true });
    job.proc = p;
    const kill = () => { try { process.kill(-p.pid, 'SIGKILL'); } catch (e) { /* already gone */ } };
    const timer = setTimeout(() => { job.timedOut = true; kill(); }, cfg.timeoutMs);
    const on = d => append(job, d.toString());
    p.stdout.on('data', on); p.stderr.on('data', on);
    p.on('error', e => { clearTimeout(timer); reject(e); });
    p.on('close', code => {
      clearTimeout(timer);
      if (job.timedOut) reject(new Error('Job timed out'));
      else if (code !== 0) reject(new Error(`${cmd} exited with code ${code}`));
      else resolve();
    });
  });
}

function listEntries(zip) {
  return execFileSync('unzip', ['-Z1', zip], { maxBuffer: 64 * 1024 * 1024 }).toString().split('\n').filter(Boolean);
}

function checkZip(zip) {
  const entries = listEntries(zip);
  if (entries.length > 30000) throw new Error('Archive has too many files');
  for (const e of entries) {
    if (e.startsWith('/') || e.includes('\\') || e.split('/').includes('..')) throw new Error('Unsafe path in ZIP: ' + e);
  }
  // Uncompressed size check from the summary line
  const out = execFileSync('unzip', ['-Zt', zip]).toString();
  const m = out.match(/(\d+) files?, (\d+) bytes uncompressed/);
  if (m && +m[2] > 1024 * 1024 * 1024) throw new Error('Archive expands beyond 1 GB');
}

function findFirst(dir, re) {
  const stack = [dir];
  while (stack.length) {
    const d = stack.pop();
    for (const f of fs.readdirSync(d, { withFileTypes: true })) {
      const p = path.join(d, f.name);
      if (f.isDirectory()) stack.push(p);
      else if (re.test(f.name)) return p;
    }
  }
  return null;
}

function androidTool(name) {
  const sdk = process.env.ANDROID_HOME || process.env.ANDROID_SDK_ROOT;
  if (!sdk) throw new Error('ANDROID_HOME is not set on the build server');
  const bt = path.join(sdk, 'build-tools');
  const versions = fs.readdirSync(bt).sort().reverse();
  for (const v of versions) { const p = path.join(bt, v, name); if (fs.existsSync(p)) return p; }
  throw new Error(`${name} not found in ${bt}`);
}

async function execute(job) {
  const src = path.join(job.dir, 'src');
  fs.mkdirSync(src, { recursive: true });
  checkZip(job.zip);
  await run(job, 'unzip', ['-q', job.zip, '-d', src]);
  job.progress = 15;
  // Single top-level folder inside the ZIP is treated as the project root
  let root = src;
  const top = fs.readdirSync(src);
  if (top.length === 1 && fs.statSync(path.join(src, top[0])).isDirectory()) root = path.join(src, top[0]);

  if (job.type === 'apk' || job.type === 'aab') {
    if (!fs.existsSync(path.join(root, 'settings.gradle.kts')) && !fs.existsSync(path.join(root, 'settings.gradle')))
      throw new Error('No settings.gradle(.kts) found in the project');
    const wrapper = path.join(root, 'gradlew');
    let cmd = cfg.gradle;
    if (fs.existsSync(wrapper)) { fs.chmodSync(wrapper, 0o755); cmd = wrapper; }
    const task = job.type === 'apk' ? 'assembleDebug' : 'bundleRelease';
    await run(job, cmd, [task, '--no-daemon', '--console=plain', '-Dorg.gradle.jvmargs=-Xmx2g'], { cwd: root });
    job.progress = 90;
    const found = findFirst(root, job.type === 'apk' ? /\.apk$/ : /\.aab$/);
    if (!found) throw new Error('Build finished but no ' + job.type.toUpperCase() + ' was produced');
    job.artifact = found;
  } else if (job.type === 'sign') {
    // Unsigned APK was uploaded as a ZIP of its contents: re-zip it first
    const unsigned = path.join(job.dir, 'unsigned.apk');
    await run(job, 'zip', ['-qr', '-X', unsigned, '.'], { cwd: root });
    const aligned = path.join(job.dir, 'aligned.apk');
    await run(job, androidTool('zipalign'), ['-f', '-p', '4', unsigned, aligned]);
    let ks = cfg.keystore, pass = cfg.keystorePass, alias = cfg.keyAlias;
    if (!ks) {
      ks = path.join(job.dir, 'temp.jks'); pass = crypto.randomBytes(12).toString('hex'); alias = 'temp';
      await run(job, 'keytool', ['-genkeypair', '-keystore', ks, '-storepass', pass, '-keypass', pass, '-alias', alias,
        '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000', '-dname', 'CN=AI Builder Studio MOD']);
      append(job, 'No SIGN_KEYSTORE configured: signed with a throwaway key. Android will treat it as a different app from the original.\n');
    }
    const out = path.join(job.dir, 'signed.apk');
    const env = { ...process.env, KS_PASS: pass };
    await run(job, androidTool('apksigner'), ['sign', '--ks', ks, '--ks-pass', 'env:KS_PASS', '--ks-key-alias', alias, '--out', out, aligned], { env });
    await run(job, androidTool('apksigner'), ['verify', out]);
    job.artifact = out;
  } else if (job.type === 'pages') {
    if (!job.cf.token || !job.cf.account || !job.cf.project) throw new Error('Missing Cloudflare headers');
    if (!/^[a-z0-9][a-z0-9-]{0,56}$/.test(job.cf.project)) throw new Error('Invalid project name');
    const pub = path.join(root, 'public');
    if (!fs.existsSync(pub)) throw new Error('Project has no public/ folder');
    const env = { ...process.env, CLOUDFLARE_API_TOKEN: job.cf.token, CLOUDFLARE_ACCOUNT_ID: job.cf.account };
    try { await run(job, 'npx', ['--yes', 'wrangler@3', 'pages', 'project', 'create', job.cf.project, '--production-branch', 'main'], { env }); }
    catch (e) { append(job, '(project may already exist, continuing)\n'); }
    await run(job, 'npx', ['--yes', 'wrangler@3', 'pages', 'deploy', pub, '--project-name', job.cf.project, '--branch', 'main', '--commit-dirty=true'], { env });
    job.url = `https://${job.cf.project}.pages.dev`;
    job.log = job.log.split(job.cf.token).join('***');
  }
  job.progress = 100;
}

async function pump() {
  if (running) return;
  const job = queue.shift();
  if (!job) return;
  running = true;
  job.status = 'running'; job.progress = 5;
  try { await execute(job); job.status = 'succeeded'; }
  catch (e) { append(job, 'ERROR: ' + e.message + '\n'); job.status = 'failed'; }
  finally {
    job.proc = null; job.finished = Date.now();
    for (const d of ['src']) fs.rmSync(path.join(job.dir, d), { recursive: true, force: true });
    fs.rmSync(job.zip, { force: true });
    if (job.cf) job.cf = null;
    running = false;
    pump();
  }
}

function cleanup() {
  const now = Date.now();
  for (const [id, j] of jobs) {
    if (j.finished && now - j.finished > cfg.keepMs) { fs.rmSync(j.dir, { recursive: true, force: true }); jobs.delete(id); }
  }
}

function createJob(req, res, type) {
  if (queue.length >= 20) return send(res, 429, { error: 'Queue is full. Try again later.' });

  const id = crypto.randomBytes(8).toString('hex');
  const dir = path.join(cfg.workRoot, id);
  fs.mkdirSync(dir, { recursive: true });
  const zip = path.join(dir, 'upload.zip');
  const out = fs.createWriteStream(zip);
  let size = 0;
  let aborted = false;
  let responseSent = false;

  // A write stream opens its file asynchronously. Never remove its parent
  // directory until the stream emits "close", or the delayed open can fail
  // with ENOENT after an oversized upload is rejected.
  const cleanupAbortedUpload = () => {
    if (aborted) fs.rmSync(dir, { recursive: true, force: true });
  };

  out.on('error', err => {
    if (!aborted) {
      aborted = true;
      req.unpipe(out);
      if (!responseSent && !res.headersSent) {
        responseSent = true;
        send(res, 500, { error: 'Could not save uploaded file' });
      }
      req.resume();
    }
  });

  out.on('close', cleanupAbortedUpload);

  const rejectUpload = (status, message) => {
    if (aborted) return;
    aborted = true;
    req.unpipe(out);
    out.destroy();
    if (!responseSent && !res.headersSent) {
      responseSent = true;
      send(res, status, { error: message });
    }
    // Drain the remaining request body without writing it to disk.
    req.resume();
  };

  req.on('aborted', () => rejectUpload(400, 'Upload was interrupted'));
  req.on('error', () => rejectUpload(400, 'Upload request failed'));
  req.on('data', chunk => {
    if (aborted) return;
    size += chunk.length;
    if (size > cfg.maxUpload) rejectUpload(413, 'Upload too large');
  });

  out.on('finish', () => {
    if (aborted) return;
    const h = req.headers;
    const job = {
      id, type, dir, zip, status: 'queued', progress: 0, log: '',
      artifact: null, url: '', created: Date.now(),
      cf: type === 'pages' ? {
        token: String(h['x-cf-token'] || ''),
        account: String(h['x-cf-account'] || ''),
        project: String(h['x-project'] || '')
      } : null
    };
    jobs.set(id, job);
    queue.push(job);
    if (!responseSent && !res.headersSent) {
      responseSent = true;
      send(res, 202, { id });
    }
    pump();
  });

  req.pipe(out);
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url, 'http://x');
  if (url.pathname === '/health') return send(res, 200, { ok: true });
  const auth = (req.headers.authorization || '').replace(/^Bearer /, '');
  if (!cfg.token || !safeEq(auth, cfg.token)) return send(res, 401, { error: 'Unauthorized' });
  if (req.method === 'POST' && url.pathname === '/v1/jobs') {
    const type = url.searchParams.get('type');
    if (!TYPES.includes(type)) return send(res, 400, { error: 'type must be one of ' + TYPES.join(', ') });
    return createJob(req, res, type);
  }
  const m = url.pathname.match(/^\/v1\/jobs\/([a-f0-9]{16})(\/artifact)?$/);
  const job = m && jobs.get(m[1]);
  if (!job) return send(res, 404, { error: 'Not found' });
  if (m[2]) {
    if (job.status !== 'succeeded' || !job.artifact) return send(res, 409, { error: 'No artifact' });
    res.writeHead(200, { 'content-type': 'application/octet-stream', 'content-length': fs.statSync(job.artifact).size });
    return fs.createReadStream(job.artifact).pipe(res);
  }
  send(res, 200, { id: job.id, status: job.status, progress: job.progress, log: job.log, url: job.url,
    artifact: job.artifact ? path.basename(job.artifact) : '' });
});

if (require.main === module) {
  if (!cfg.token || cfg.token.length < 24) { console.error('Set BUILD_TOKEN to a random string of at least 24 characters.'); process.exit(1); }
  fs.mkdirSync(cfg.workRoot, { recursive: true });
  setInterval(cleanup, 60 * 1000).unref();
  server.listen(cfg.port, () => console.log('Build server listening on ' + cfg.port));
}
module.exports = { server, cfg };
