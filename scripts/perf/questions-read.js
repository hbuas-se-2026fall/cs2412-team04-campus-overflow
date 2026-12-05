// PB-45 / #71：问题「列表 / 搜索 / 详情」读路径压测脚本（k6）。
//
// 目的：给出可复现的读路径基线与缓存命中基线，供 QS-01（详情 p95 ≤ 300ms）等指标回归。
// 只打公开读接口 + 一次登录，不写业务数据，因此可以对着 demo 数据集反复跑。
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
import { check } from 'k6';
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

export function setup() {
  const res = http.post(
    `${BASE}/api/v1/auth/login`,
    JSON.stringify({ username: USER, password: PASS }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'login' } },
  );
  check(res, { '登录成功': (r) => r.status === 200 });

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
