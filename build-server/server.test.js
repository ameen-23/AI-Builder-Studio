'use strict';
process.env.BUILD_TOKEN = 'test-token-test-token-test-token';
process.env.WORK_DIR = require('fs').mkdtempSync(require('path').join(require('os').tmpdir(), 'abs-test-'));
const test = require('node:test');
const assert = require('node:assert');
const { execFileSync } = require('child_process');
const fs = require('fs');
const path = require('path');
const { server } = require('./server.js');

let base;
test.before(async () => { await new Promise(r => server.listen(0, r)); base = 'http://127.0.0.1:' + server.address().port; });
test.after(() => server.close());
const H = { authorization: 'Bearer ' + process.env.BUILD_TOKEN };

async function submit(type, zipPath) {
  const r = await fetch(`${base}/v1/jobs?type=${type}`, { method: 'POST', headers: H, body: fs.readFileSync(zipPath) });
  return r;
}
async function finish(id) {
  for (let i = 0; i < 50; i++) {
    const j = await (await fetch(`${base}/v1/jobs/${id}`, { headers: H })).json();
    if (j.status === 'succeeded' || j.status === 'failed') return j;
    await new Promise(r => setTimeout(r, 100));
  }
  throw new Error('job never finished');
}
function makeZip(files) {
  const d = fs.mkdtempSync(path.join(process.env.WORK_DIR, 'z-'));
  for (const [n, c] of Object.entries(files)) { fs.mkdirSync(path.dirname(path.join(d, n)), { recursive: true }); fs.writeFileSync(path.join(d, n), c); }
  const z = d + '.zip';
  execFileSync('zip', ['-qr', z, '.'], { cwd: d });
  return z;
}

test('rejects missing or wrong token', async () => {
  assert.strictEqual((await fetch(base + '/v1/jobs/aaaaaaaaaaaaaaaa')).status, 401);
  assert.strictEqual((await fetch(base + '/v1/jobs/aaaaaaaaaaaaaaaa', { headers: { authorization: 'Bearer nope' } })).status, 401);
});
test('health needs no token', async () => assert.strictEqual((await fetch(base + '/health')).status, 200));
test('rejects unknown job type', async () => {
  const r = await fetch(base + '/v1/jobs?type=rm', { method: 'POST', headers: H, body: 'x' });
  assert.strictEqual(r.status, 400);
});
test('project without gradle settings fails cleanly', async () => {
  const r = await submit('apk', makeZip({ 'readme.txt': 'hi' }));
  assert.strictEqual(r.status, 202);
  const j = await finish((await r.json()).id);
  assert.strictEqual(j.status, 'failed');
  assert.match(j.log, /No settings\.gradle/);
});
test('zip path traversal is refused', async () => {
  const d = fs.mkdtempSync(path.join(process.env.WORK_DIR, 'evil-'));
  fs.writeFileSync(path.join(d, 'x.txt'), 'x');
  const z = d + '.zip';
  // Store an entry named ../evil using python's zipfile
  execFileSync('python3', ['-I', '-c', `import zipfile,sys;z=zipfile.ZipFile(sys.argv[1],'w');z.writestr('../evil.txt','x');z.close()`, z]);
  const r = await submit('apk', z);
  const j = await finish((await r.json()).id);
  assert.strictEqual(j.status, 'failed');
  assert.match(j.log, /Unsafe path/);
});
test('upload size limit', async () => {
  const cfg = require('./server.js').cfg;
  const old = cfg.maxUpload; cfg.maxUpload = 10;
  const r = await fetch(base + '/v1/jobs?type=apk', { method: 'POST', headers: H, body: Buffer.alloc(5000) }).catch(e => ({ status: 'closed' }));
  cfg.maxUpload = old;
  assert.ok(r.status === 413 || r.status === 'closed');
});
test('artifact is refused until a job succeeds', async () => {
  const r = await submit('apk', makeZip({ 'a.txt': 'a' }));
  const { id } = await r.json();
  await finish(id);
  assert.strictEqual((await fetch(`${base}/v1/jobs/${id}/artifact`, { headers: H })).status, 409);
});
