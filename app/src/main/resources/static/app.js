// Tablewise demo UI. Plain JavaScript, no build step. All user content is escaped before rendering.
const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => [...root.querySelectorAll(sel)];
const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const fmt = new Intl.NumberFormat('en', { maximumFractionDigits: 1 });
const money = new Intl.NumberFormat('en', { style: 'currency', currency: 'EUR', maximumFractionDigits: 0 });
let restaurants = [];

async function api(path, options = {}) {
  const res = await fetch(path, {
    headers: { 'Content-Type': 'application/json' },
    ...options,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  });
  const text = await res.text();
  const data = text ? JSON.parse(text) : null;
  if (!res.ok) {
    const err = new Error(data?.detail || data?.error || res.statusText);
    err.data = data;
    throw err;
  }
  return data;
}

function toast(message, error = false) {
  const t = $('#toast');
  t.textContent = message;
  t.className = 'toast show' + (error ? ' error' : '');
  clearTimeout(t._timer);
  t._timer = setTimeout(() => (t.className = 'toast'), 3500);
}

async function busy(button, fn) {
  if (button) button.disabled = true;
  try { return await fn(); } catch (e) { toast(e.message, true); throw e; } finally { if (button) button.disabled = false; }
}

const restaurantName = (id) => restaurants.find((r) => r.id === id)?.name ?? id;
const status = (s) => `<span class="status ${esc(s)}">${esc(s)}</span>`;
const formData = (form) => Object.fromEntries(new FormData(form).entries());

// ---- tabs -------------------------------------------------------------------------------
$$('#tabs button').forEach((b) => b.addEventListener('click', () => {
  $$('#tabs button').forEach((x) => x.classList.toggle('active', x === b));
  $$('.tab').forEach((t) => t.classList.toggle('active', t.id === 'tab-' + b.dataset.tab));
  ({ reservations: loadReservations, insights: loadInsights, reviews: loadReviews, ops: loadOps })[b.dataset.tab]?.();
}));

// ---- status badges: which provider serves each capability ---------------------------------
async function refreshStatus() {
  try {
    const s = await api('/api/platform/status');
    const badge = $('#mode-badge');
    const onDbx = s.capabilities.filter((c) => c.configured === 'DATABRICKS').length;
    badge.textContent = s.databricksConfigured ? `Databricks · ${onDbx}/${s.capabilities.length} features` : 'Local mode';
    badge.classList.toggle('dbx', s.databricksConfigured);
    for (const el of $$('.cap')) {
      const c = s.capabilities.find((x) => x.capability === el.dataset.cap);
      if (!c) continue;
      const served = c.lastProvider ?? c.configured;
      el.className = 'cap ' + served;
      el.textContent = `${c.databricksFeature} · ${served === 'DATABRICKS' ? 'Databricks' : 'local'}`;
      el.title = c.reason + (c.lastError ? `\nLast error: ${c.lastError}` : '');
    }
    return s;
  } catch (e) { return null; }
}

// ---- restaurants ------------------------------------------------------------------------
async function loadRestaurants() {
  restaurants = await api('/api/restaurants');
  for (const sel of $$('.restaurant-select')) {
    const all = sel.dataset.all ? '<option value="">all restaurants</option>' : '';
    sel.innerHTML = all + restaurants.map((r) => `<option value="${esc(r.id)}">${esc(r.name)} – ${esc(r.cuisine)}, ${esc(r.city)}</option>`).join('');
  }
}

// ---- booking ----------------------------------------------------------------------------
function renderReservation(r) {
  return `<div class="result box">${status(r.status)} <b>${esc(restaurantName(r.restaurantId))}</b>, ${esc(r.reservationTime.replace('T', ' ').slice(0, 16))}, ${esc(r.partySize)} guests
No-show risk: <b>${esc(Math.round(r.riskScore * 100))}%</b>${r.status === 'PENDING' ? ' – guest must confirm' : ''}
${r.confirmationMessage ? '\n' + esc(r.confirmationMessage) : ''}</div>`;
}

async function nlBook(dryRun) {
  const form = $('#nl-form');
  const data = { ...formData(form), dryRun };
  const out = $('#nl-result');
  const result = await busy(form.querySelector('button'), () => api('/api/assistant/book', { method: 'POST', body: data }));
  const i = result.intent;
  const intent = `Understood: ${i.restaurantId ? restaurantName(i.restaurantId) : '?'} · ${i.date ?? '?'} · ${i.time?.slice(0, 5) ?? '?'} · ${i.partySize ?? '?'} guests${i.specialRequests ? ' · ' + i.specialRequests : ''} (confidence ${Math.round(i.confidence * 100)}%)`;
  let html = `<div class="result box">${status(result.status)} ${esc(intent)}\n\n${esc(result.message)}`;
  if (result.alternatives?.length) html += `\n\nFree nearby: ${result.alternatives.map((a) => esc(a.slice(11, 16))).join(', ')}`;
  html += '</div>';
  if (result.reservation) html += renderReservation(result.reservation);
  out.innerHTML = html;
  refreshStatus();
}
$('#nl-form').addEventListener('submit', (e) => { e.preventDefault(); nlBook(false); });
$('#nl-parse').addEventListener('click', () => nlBook(true));

$('#book-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const d = formData(e.target);
  const body = {
    restaurantId: d.restaurantId, guestName: d.guestName, guestEmail: d.guestEmail || null,
    partySize: Number(d.partySize), reservationTime: `${d.date}T${d.time}:00`, channel: d.channel, specialRequests: d.specialRequests,
  };
  try {
    const r = await busy(e.target.querySelector('button[type=submit]'), () => api('/api/reservations', { method: 'POST', body }));
    $('#book-result').innerHTML = renderReservation(r);
  } catch (err) {
    const alt = err.data?.alternatives?.map((a) => a.slice(11, 16)).join(', ');
    $('#book-result').innerHTML = `<div class="result box">${esc(err.message)}${alt ? '\nFree nearby: ' + esc(alt) : ''}</div>`;
  }
  refreshStatus();
});

// ---- reservations -----------------------------------------------------------------------
const ACTIONS = { PENDING: ['confirm', 'cancel', 'no-show'], CONFIRMED: ['seat', 'cancel', 'no-show'], SEATED: ['complete'] };
async function loadReservations() {
  const q = new URLSearchParams({ limit: 100 });
  if ($('#res-restaurant').value) q.set('restaurantId', $('#res-restaurant').value);
  if ($('#res-date').value) q.set('date', $('#res-date').value);
  if ($('#res-status').value) q.set('status', $('#res-status').value);
  const rows = await api('/api/reservations?' + q);
  $('#res-table').innerHTML = `<tr><th>Time</th><th>Restaurant</th><th>Guest</th><th class="num">Party</th><th>Channel</th><th class="num">Risk</th><th>Status</th><th></th></tr>` +
    rows.map((r) => `<tr><td>${esc(r.reservationTime.replace('T', ' ').slice(0, 16))}</td><td>${esc(restaurantName(r.restaurantId))}</td>
      <td>${esc(r.guestName)}${r.specialRequests ? `<div class="meta">${esc(r.specialRequests)}</div>` : ''}</td>
      <td class="num">${esc(r.partySize)}</td><td>${esc(r.channel)}</td><td class="num">${r.riskScore != null ? Math.round(r.riskScore * 100) + '%' : ''}</td>
      <td>${status(r.status)}</td><td class="actions">${(ACTIONS[r.status] ?? []).map((a) => `<button class="secondary" data-id="${esc(r.id)}" data-action="${a}">${a}</button>`).join('')}</td></tr>`).join('');
}
$('#res-load').addEventListener('click', loadReservations);
$('#res-table').addEventListener('click', async (e) => {
  const b = e.target.closest('button[data-action]');
  if (!b) return;
  await busy(b, () => api(`/api/reservations/${b.dataset.id}/${b.dataset.action}`, { method: 'POST' }));
  toast(`Reservation ${b.dataset.action}`);
  loadReservations();
});

// ---- concierge --------------------------------------------------------------------------
$('#ask-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const d = formData(e.target);
  const r = await busy(e.target.querySelector('button'), () => api('/api/concierge/ask', { method: 'POST', body: { question: d.question, restaurantId: d.restaurantId || null } }));
  $('#ask-result').innerHTML = `<div class="result box">${esc(r.answer)}<div class="sources">Sources: ${r.sources.map((s, i) => `[${i + 1}] ${esc(s.title)} – ${esc(s.section)} (${fmt.format(s.score)})`).join(' · ') || 'none'}</div></div>`;
  refreshStatus();
});

// ---- insights ---------------------------------------------------------------------------
async function loadInsights() {
  const rid = $('#ins-restaurant').value;
  const days = $('#ins-days').value;
  const q = new URLSearchParams({ days });
  if (rid) q.set('restaurantId', rid);
  const [d, forecast] = await Promise.all([
    api('/api/insights/dashboard?' + q),
    api('/api/insights/forecast?' + new URLSearchParams(rid ? { restaurantId: rid, days: 14 } : { days: 14 })),
  ]);
  const k = d.kpis;
  $('#kpis').innerHTML = [
    ['Reservations', fmt.format(k.reservations)], ['Seated covers', fmt.format(k.seatedCovers)], ['Revenue', money.format(k.revenue)],
    ['No-show rate', Math.round(k.noShowRate * 1000) / 10 + '%'], ['Cancellations', fmt.format(k.cancellations)], ['Avg. risk score', Math.round(k.avgRiskScore * 100) + '%'],
  ].map(([l, v]) => `<div class="kpi"><span>${l}</span><b>${esc(v)}</b></div>`).join('');

  const byDate = {};
  for (const m of d.daily) byDate[m.date] = (byDate[m.date] ?? 0) + m.bookedCovers;
  const dates = Object.keys(byDate).sort();
  const max = Math.max(1, ...Object.values(byDate));
  $('#chart').innerHTML = dates.map((date) => {
    const dow = new Date(date + 'T12:00:00').getDay();
    return `<div class="bar ${dow === 5 || dow === 6 ? 'weekend' : ''}" style="height:${(byDate[date] / max) * 100}%" title="${esc(date)}: ${byDate[date]} covers"></div>`;
  }).join('');

  $('#leaderboard').innerHTML = `<tr><th>Restaurant</th><th class="num">Bookings</th><th class="num">Covers</th><th class="num">No-show</th><th class="num">Occupancy</th><th class="num">Revenue</th></tr>` +
    d.leaderboard.map((r) => `<tr><td>${esc(r.restaurantName)}</td><td class="num">${fmt.format(r.reservations)}</td><td class="num">${fmt.format(r.seatedCovers)}</td>
      <td class="num">${Math.round(r.noShowRate * 1000) / 10}%</td><td class="num">${Math.round(r.occupancy * 100)}%</td><td class="num">${money.format(r.revenue)}</td></tr>`).join('');

  $('#forecast').innerHTML = `<tr><th>Date</th><th>Restaurant</th><th class="num">Expected covers</th><th class="num">Range</th><th class="num">Servers</th><th class="num">Cooks</th></tr>` +
    (forecast.length ? forecast.map((p) => `<tr><td>${esc(p.forecast.date)}</td><td>${esc(restaurantName(p.forecast.restaurantId))}</td>
      <td class="num">${fmt.format(p.forecast.expectedCovers)}</td><td class="num">${fmt.format(p.forecast.lowerCovers)}–${fmt.format(p.forecast.upperCovers)}</td>
      <td class="num">${p.servers}</td><td class="num">${p.cooks}</td></tr>`).join('') : '<tr><td colspan="6">No forecast yet – run the refresh job.</td></tr>');
  refreshStatus();
}
$('#ins-load').addEventListener('click', loadInsights);

async function askData(question, button) {
  const r = await busy(button, () => api('/api/insights/ask', { method: 'POST', body: { question } }));
  const table = r.result?.columns?.length
    ? `<table class="data"><tr>${r.result.columns.map((c) => `<th>${esc(c)}</th>`).join('')}</tr>${r.result.rows.map((row) => `<tr>${row.map((v) => `<td>${esc(typeof v === 'number' ? fmt.format(v) : v)}</td>`).join('')}</tr>`).join('')}</table>` : '';
  $('#data-result').innerHTML = `<div class="result box"><b>${esc(r.answer)}</b>\n<span class="hint">Engine: ${esc(r.engine)}</span>${r.sql ? `\n<details><summary>SQL</summary><pre class="mono">${esc(r.sql)}</pre></details>` : ''}</div>${table}`;
  refreshStatus();
}
$('#data-form').addEventListener('submit', (e) => { e.preventDefault(); askData(formData(e.target).question, e.target.querySelector('button')); });
$$('.chip').forEach((c) => c.addEventListener('click', () => { $('#data-form [name=question]').value = c.textContent; askData(c.textContent, c); }));

// ---- reviews ----------------------------------------------------------------------------
async function loadReviews() {
  const list = await api('/api/reviews?limit=20');
  $('#review-list').innerHTML = list.map((r) => `<div>${status(r.sentiment)} ${'★'.repeat(r.rating)}${'☆'.repeat(5 - r.rating)} <b>${esc(restaurantName(r.restaurantId))}</b>
    <div>${esc(r.text)}</div><div class="meta">${esc(r.summary)} · topics: ${esc(r.topics.join(', ') || '–')} · analysed by ${esc(r.analyzedBy)}</div></div>`).join('');
}
$('#review-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const d = formData(e.target);
  const r = await busy(e.target.querySelector('button'), () => api('/api/reviews', { method: 'POST', body: { ...d, rating: Number(d.rating) } }));
  $('#review-result').innerHTML = `<div class="result box">${status(r.sentiment)} score ${esc(r.sentimentScore)} · ${esc(r.summary)}\nTopics: ${esc(r.topics.join(', ') || '–')} · analysed by ${esc(r.analyzedBy)}</div>`;
  loadReviews();
  refreshStatus();
});

// ---- operations -------------------------------------------------------------------------
async function loadOps() {
  const s = await refreshStatus();
  if (s) {
    const w = s.workspace;
    $('#platform').innerHTML = `<p class="hint">Mode <b>${esc(s.mode)}</b> · fallback on error: <b>${s.fallbackOnError}</b> · Databricks: <b>${esc(s.databricksReason)}</b>
${w ? ` · workspace ${esc(w.host)} as ${esc(w.user ?? '?')} (${esc(w.authType ?? '')})${w.edition ? ` · <b>${w.edition === 'FREE' ? 'Free Edition' : 'paid workspace'}</b>` : ''} · warehouse ${esc(w.warehouseName ?? '-')} ${esc(w.warehouseState ?? '')}${w.error ? ' · ' + esc(w.error) : ''}` : ''}
 · target ${esc(s.targets.catalog)}.${esc(s.targets.schema)} · pending events: ${s.pendingOutboxEvents} · local no-show model: ${esc(s.localNoShowModel)}</p>
${w && w.hints && w.hints.length ? `<ul class="hint">${w.hints.map((h) => `<li>${esc(h)}</li>`).join('')}</ul>` : ''}`;
    $('#capabilities').innerHTML = `<tr><th>Capability</th><th>Databricks feature</th><th>Configured</th><th>Reason</th><th class="num">Databricks calls</th><th class="num">Local calls</th><th class="num">Fallbacks</th><th>Last error</th></tr>` +
      s.capabilities.map((c) => `<tr><td>${esc(c.capability)}</td><td>${esc(c.databricksFeature)}</td><td><span class="cap ${esc(c.configured)}">${esc(c.configured)}</span></td>
        <td>${esc(c.reason)}</td><td class="num">${c.databricksCalls}</td><td class="num">${c.localCalls}</td><td class="num">${c.fallbacks}</td><td class="meta">${esc(c.lastError ?? '')}</td></tr>`).join('');
  }
  loadJobs();
  loadLanding();
}

async function loadJobs() {
  const jobs = await api('/api/jobs');
  $('#jobs').innerHTML = jobs.map((j) => `<div><b>${esc(j.name)}</b> ${j.jobId ? `<span class="meta">#${esc(j.jobId)}</span>` : ''}
    <button class="secondary" style="float:right" data-job="${esc(j.key)}">Run</button>
    <div class="meta">${esc(j.description)}</div>
    ${j.recentRuns.map((r) => `<div class="meta">run ${r.url ? `<a href="${esc(r.url)}" target="_blank" rel="noopener">${esc(r.runId)}</a>` : esc(r.runId)}: ${status(r.result ?? r.state)} ${r.startTime ? new Date(r.startTime).toLocaleString() : ''} ${esc(r.message ?? '')}</div>`).join('')}</div>`).join('');
}
$('#jobs').addEventListener('click', async (e) => {
  const b = e.target.closest('button[data-job]');
  if (!b) return;
  const run = await busy(b, () => api(`/api/jobs/${b.dataset.job}/run`, { method: 'POST', body: {} }));
  toast(`Started run ${run.runId}`);
  pollRun(run.runId);
});
async function pollRun(runId, attempts = 60) {
  loadJobs();
  if (attempts <= 0) return;
  const run = await api(`/api/jobs/runs/${runId}`).catch(() => null);
  if (run && run.state !== 'TERMINATED' && run.state !== 'INTERNAL_ERROR' && run.state !== 'SKIPPED') {
    setTimeout(() => pollRun(runId, attempts - 1), 3000);
  } else {
    loadJobs();
  }
}

async function loadLanding() {
  const top = await api('/api/landing').catch(() => []);
  const lines = [];
  for (const entry of top) {
    lines.push(`${entry.directory ? '📁' : '📄'} ${esc(entry.path)}${entry.size != null ? ` (${entry.size} B)` : ''}`);
    if (entry.directory) {
      const children = await api('/api/landing?dir=' + encodeURIComponent(entry.path)).catch(() => []);
      for (const c of children.slice(-5)) lines.push(`&nbsp;&nbsp;${c.directory ? '📁' : '📄'} ${esc(c.path)}${c.size != null ? ` (${c.size} B)` : ''}`);
    }
  }
  $('#landing').innerHTML = lines.map((l) => `<div>${l}</div>`).join('') || '<div class="meta">empty</div>';
}
$$('[data-publish]').forEach((b) => b.addEventListener('click', async () => {
  const r = await busy(b, () => api(`/api/publish/${b.dataset.publish}`, { method: 'POST' }));
  $('#publish-result').innerHTML = `<div class="result box mono">${esc(JSON.stringify(r, null, 2))}</div>`;
  loadLanding();
  refreshStatus();
}));

// ---- start ------------------------------------------------------------------------------
(async () => {
  const d = new Date();
  d.setDate(d.getDate() + ((9 - d.getDay()) % 7 || 7)); // next Tuesday
  $('#book-form [name=date]').value = d.toISOString().slice(0, 10);
  await loadRestaurants();
  refreshStatus();
})();
