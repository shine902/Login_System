// 轻量压测脚本：node loadtest.js <write|read> <concurrency> <seconds>
const http = require('http');

const mode = process.argv[2] || 'write';
const concurrency = Number(process.argv[3] || 50);
const duration = Number(process.argv[4] || 8);
const HOST = '127.0.0.1';
const PORT = 8080;

const weights = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2];
const codes = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2'];
const areas = ['110105', '320102', '330106', '440106', '510107', '370102', '420106', '610102'];
const reasons = [1, 2, 3];

function makeIdCard(n) {
  const year = 1985 + (n % 20);
  const month = String(1 + (n % 12)).padStart(2, '0');
  const day = String(1 + (n % 27)).padStart(2, '0');
  const body = areas[n % areas.length] + year + month + day + String((n % 899) + 1).padStart(3, '0');
  let sum = 0;
  for (let i = 0; i < 17; i += 1) sum += Number(body[i]) * weights[i];
  return body + codes[sum % 11];
}

function request(method, path, headers, body) {
  return new Promise((resolve) => {
    const started = process.hrtime.bigint();
    const req = http.request({ host: HOST, port: PORT, method, path, headers, agent }, (res) => {
      let data = '';
      res.setEncoding('utf8');
      res.on('data', (chunk) => { data += chunk; });
      res.on('end', () => {
        const ms = Number(process.hrtime.bigint() - started) / 1e6;
        let json = null;
        try { json = JSON.parse(data); } catch (e) { /* ignore */ }
        resolve({ status: res.statusCode, code: json ? json.code : null, ms, body: json });
      });
    });
    req.setTimeout(15000, () => req.destroy(new Error('timeout')));
    req.on('error', (err) => {
      const ms = Number(process.hrtime.bigint() - started) / 1e6;
      resolve({ status: 0, code: null, ms, error: err.code || err.message });
    });
    if (body) req.write(body);
    req.end();
  });
}

let agent = new http.Agent({ keepAlive: true, maxSockets: concurrency });

async function login() {
  const body = JSON.stringify({ username: 'admin', password: 'Admin@123456' });
  const res = await request('POST', '/api/admin/login', {
    'Content-Type': 'application/json',
    'Content-Length': Buffer.byteLength(body)
  }, body);
  if (!res.body || !res.body.data) throw new Error('login failed: ' + JSON.stringify(res));
  return res.body.data.token;
}

function percentile(sorted, p) {
  if (!sorted.length) return 0;
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.ceil((p / 100) * sorted.length) - 1));
  return sorted[idx];
}

(async () => {
  let token = '';
  if (mode === 'read') token = await login();
  const deadline = Date.now() + duration * 1000;
  const stats = { total: 0, ok: 0, failed: 0, statuses: {}, codes: {}, errors: {}, latencies: [] };
  let seq = 0;

  async function worker(workerId) {
    while (Date.now() < deadline) {
      seq += 1;
      const n = seq;
      let res;
      const xff = '10.' + ((n >> 16) & 255) + '.' + ((n >> 8) & 255) + '.' + (n & 255);
      if (mode === 'write') {
        const now = new Date();
        const pad = (v) => String(v).padStart(2, '0');
        const time = now.getFullYear() + '-' + pad(now.getMonth() + 1) + '-' + pad(now.getDate()) + ' ' +
          pad(now.getHours()) + ':' + pad(now.getMinutes()) + ':' + pad(now.getSeconds());
        const body = JSON.stringify({
          name: '压测' + workerId + '-' + n,
          idCardNo: makeIdCard(n),
          reasonId: reasons[n % reasons.length],
          entryTime: time,
          entryTimestamp: now.getTime(),
          source: 'load-test'
        });
        res = await request('POST', '/api/entries', {
          'Content-Type': 'application/json',
          'Content-Length': Buffer.byteLength(body),
          'X-Forwarded-For': xff
        }, body);
      } else {
        res = await request('GET', '/api/admin/entries?page=1&pageSize=10', {
          Authorization: 'Bearer ' + token
        });
      }

      stats.total += 1;
      stats.latencies.push(res.ms);
      const statusKey = String(res.status);
      stats.statuses[statusKey] = (stats.statuses[statusKey] || 0) + 1;
      const codeKey = String(res.code);
      stats.codes[codeKey] = (stats.codes[codeKey] || 0) + 1;
      if (res.error) stats.errors[res.error] = (stats.errors[res.error] || 0) + 1;
      if (res.status >= 200 && res.status < 300 && (res.code === 0 || res.code === null)) stats.ok += 1;
      else stats.failed += 1;
    }
  }

  const startedAt = Date.now();
  await Promise.all(Array.from({ length: concurrency }, (_, i) => worker(i)));
  const elapsed = (Date.now() - startedAt) / 1000;

  const sorted = stats.latencies.sort((a, b) => a - b);
  const sum = sorted.reduce((a, b) => a + b, 0);
  const result = {
    mode,
    concurrency,
    duration: Number(elapsed.toFixed(2)),
    requests: stats.total,
    rps: Number((stats.total / elapsed).toFixed(1)),
    ok: stats.ok,
    failed: stats.failed,
    errorRate: Number(((stats.failed / Math.max(stats.total, 1)) * 100).toFixed(2)),
    statuses: stats.statuses,
    codes: stats.codes,
    errors: stats.errors,
    latencyMs: {
      avg: Number((sum / Math.max(sorted.length, 1)).toFixed(1)),
      p50: Number(percentile(sorted, 50).toFixed(1)),
      p95: Number(percentile(sorted, 95).toFixed(1)),
      p99: Number(percentile(sorted, 99).toFixed(1)),
      max: Number(percentile(sorted, 100).toFixed(1))
    }
  };
  console.log(JSON.stringify(result));
  agent.destroy();
})().catch((e) => { console.error(e); process.exit(1); });