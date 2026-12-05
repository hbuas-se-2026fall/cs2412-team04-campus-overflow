// PB-45 / #71：问题「列表 / 搜索 / 详情」读路径压测脚本（k6）。
//
// 目的：给出可复现的读路径基线与缓存命中基线，供 QS-01（详情 p95 ≤ 300ms）等指标回归。
// 只打公开读接口 + 一次登录，不写业务数据，因此可以对着 demo 数据集反复跑。
//
// 登录必须过 CSRF：先 GET /api/v1/auth/csrf 拿 XSRF-TOKEN（双提交 Cookie），
// 再把 token 放进 X-XSRF-TOKEN 头 POST /api/v1/auth/login。缺这一步登录会被 403 拦截；
// setup 里对此是 fail() 硬失败，不会用匿名会话把基线跑成「假绿」。
//
// 运行（见 scripts/perf/README.md 的完整步骤）：
//   docker run --rm -i --add-host=host.docker.internal:host-gateway \
//     -e BASE_URL=http://host.docker.internal:8080 \
//     -e PERF_USER=2023001 -e PERF_PASS=Campus2026 \
//     -v "$PWD/scripts/perf:/scripts" grafana/k6 run /scripts/questions-read.js
//
// 可调环境变量：
//   BASE_URL   后端地址，默认 http://localhost:8080
//   PERF_USER / PERF_PASS  演示账号，默认 2023001 / Campus2026
//   VUS        列表与详情各多少个并发虚拟用户，默认 20
//   DURATION   单场景时长，默认 2m
//   PAGE_SIZE  列表分页大小，默认 20

import http from 'k6/http';
import { check, fail } from 'k6';
import { Trend, Rate } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const USER = __ENV.PERF_USER || '2023001';
const PASS = __ENV.PERF_PASS || 'Campus2026';
const VUS = Number(__ENV.VUS || 20);
const DURATION = __ENV.DURATION || '2m';
const PAGE_SIZE = Number(__ENV.PAGE_SIZE || 20);

const listDuration = new Trend('qa_list_duration', true);
const searchDuration = new Trend('qa_search_duration', true);
const detailDuration = new Trend('qa_detail_duration', true);
const okRate = new Rate('qa_read_ok');
const searchTerms = ['数据结构', '算法', 'Spring', '数据库', '缓存'];

export const options = {
  scenarios: {
    // 列表：命中 Redis 列表缓存的主路径（cache-aside + 代际失效）
    list: {
      executor: 'constant-vus',
      exec: 'readList',
      vus: VUS,
      duration: DURATION,
      tags: { scenario: 'list' },
    },
    // 搜索：走 MySQL ngram 全文索引，无列表缓存，是读路径的下限
    search: {
      executor: 'constant-vus',
      exec: 'readSearch',
      vus: Math.max(1, Math.floor(VUS / 2)),
      duration: DURATION,
      startTime: '5s',
      tags: { scenario: 'search' },
    },
    // 详情：含回答/评论装配，QS-01 的考核对象
    detail: {
      executor: 'constant-vus',
      exec: 'readDetail',
      vus: VUS,
      duration: DURATION,
      startTime: '10s',
      tags: { scenario: 'detail' },
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    qa_read_ok: ['rate>0.99'],
    qa_list_duration: ['p(95)<200'],
    qa_search_duration: ['p(95)<400'],
    qa_detail_duration: ['p(95)<300'], // QS-01
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

/**
 * 取双提交 token：只能用 XSRF-TOKEN Cookie 里的原始值。
 *
 * <p>实测（Spring Security 6.2 + SpaCsrfTokenRequestHandler）：`/auth/csrf` 响应体里的
 * `{ token }` 是 XOR **掩码后**的展示值，放进 `X-XSRF-TOKEN` 会被判 403；只有 Cookie
 * 里的原始值能通过校验——前端 `api.ts` 也是读 Cookie 而不是读响应体。
 */
function csrfTokenOf(res) {
  const fromCookie = res.cookies['XSRF-TOKEN'];
  if (!fromCookie || fromCookie.length === 0 || !fromCookie[0].value) {
    return '';
  }
  return decodeURIComponent(fromCookie[0].value);
}

export function setup() {
  // 1) 先取 CSRF：POST /auth/login 是写操作，安全链要求 X-XSRF-TOKEN 头（双提交 Cookie）。
  //    GET /api/v1/auth/csrf 会下发 XSRF-TOKEN Cookie，前端 frontend/src/api.ts 也是从这里取值。
  const csrfRes = http.get(`${BASE}/api/v1/auth/csrf`, { tags: { name: 'csrf' } });
  if (!check(csrfRes, { 'CSRF token 获取成功': (r) => r.status === 200 })) {
    fail(`GET /api/v1/auth/csrf 返回 ${csrfRes.status}，无法继续：${csrfRes.body}`);
  }
  const csrfToken = csrfTokenOf(csrfRes);
  if (!csrfToken) {
    fail('CSRF token 为空：/auth/csrf 没有下发 XSRF-TOKEN Cookie（响应体里的 token 是掩码值，不能用于请求头）');
  }

  // 2) 带 X-XSRF-TOKEN 登录。k6 的 VU 自带 Cookie Jar，上一步的 XSRF-TOKEN 会随请求带上。
  const res = http.post(
    `${BASE}/api/v1/auth/login`,
    JSON.stringify({ username: USER, password: PASS }),
    {
      headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': csrfToken },
      tags: { name: 'login' },
    },
  );
  // 必须硬失败：公开读接口匿名也能 200，登录若只 check 不 fail，基线会带着匿名会话「跑绿」，
  // QS-01 的结论就是假的（评审 P1）。
  if (!check(res, { '登录成功': (r) => r.status === 200 })) {
    fail(
      `登录失败 HTTP ${res.status}：${res.body}\n` +
        '（403 AUTH-403-CSRF = 缺/错 X-XSRF-TOKEN；401 = 账号密码错；' +
        '若返回体为空请确认后端已启动并带 dev,demo profile 播了 DemoDataSeeder）',
    );
  }

  const jar = res.cookies || {};
  const cookie = Object.keys(jar)
    .map((name) => `${name}=${jar[name][0].value}`)
    .join('; ');

  // 从列表接口取一批真实 id（顺带预热列表缓存），供详情场景使用
  const listRes = http.get(`${BASE}/api/v1/questions?page=1&size=${PAGE_SIZE}`, {
    headers: { Cookie: cookie },
    tags: { name: 'warmup-list' },
  });
  const body = listRes.status === 200 ? listRes.json() : { items: [] };
  const ids = (body.items || []).map((item) => item.id);

  if (ids.length === 0) {
    console.warn('列表为空：详情场景将跳过，请先跑 dev,demo profile 的 DemoDataSeeder 数据');
  }
  return { cookie, ids };
}

export function readList(data) {
  const res = http.get(`${BASE}/api/v1/questions?page=1&size=${PAGE_SIZE}`, {
    headers: { Cookie: data.cookie },
    tags: { name: 'GET /questions' },
  });
  listDuration.add(res.timings.duration);
  okRate.add(res.status === 200);
  check(res, { '列表 200': (r) => r.status === 200 });
}

export function readSearch() {
  const term = searchTerms[Math.floor(Math.random() * searchTerms.length)];
  const res = http.get(
    `${BASE}/api/v1/search/questions?q=${encodeURIComponent(term)}&sort=newest&page=1&size=${PAGE_SIZE}`,
    { tags: { name: 'GET /search/questions' } },
  );
  searchDuration.add(res.timings.duration);
  okRate.add(res.status === 200);
  check(res, { '搜索 200': (r) => r.status === 200 });
}

export function readDetail(data) {
  if (!data.ids || data.ids.length === 0) {
    return;
  }
  const id = data.ids[Math.floor(Math.random() * data.ids.length)];
  // countView=false：压测不写浏览量，避免压测把浏览计数刷爆（计数走 Redis 异步回写）
  const res = http.get(`${BASE}/api/v1/questions/${id}?countView=false`, {
    headers: { Cookie: data.cookie },
    tags: { name: 'GET /questions/{id}' },
  });
  detailDuration.add(res.timings.duration);
  okRate.add(res.status === 200);
  check(res, { '详情 200': (r) => r.status === 200 });
}
