const test = require('node:test');
const assert = require('node:assert/strict');
const { load, settle, quiet, plain } = require('./load-scripts');

const NOW = new Date().toISOString();
const fx = (id, extra) => Object.assign({ id, eventId: 'e1', home: 'Tottenham', away: 'Ipswich', tournament: 'epl', leagueId: 'L1',
  date: NOW.slice(0, 10), kickoff: NOW, status: 'SCHEDULED', live: false, homeScore: null, awayScore: null }, extra);
const state = (extra) => Object.assign({ configured: true, refreshMinutes: 5, maxGames: 2, warning: null, lastRefresh: null,
  usage: { limit: '1000', remaining: '973', reset: '1795132800' }, tracked: [], fixtures: [] }, extra);

test('LIVE badge shows the minute as of the last refresh and the score; FT when finished', () => {
  const { Live } = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  assert.equal(Live.badge(fx('a', { live: true, status: 'LIVE', elapsed: '23', extra: '2', homeScore: 1, awayScore: 0 })).textContent, 'LIVE 23+2\'1–0');
  assert.equal(Live.badge(fx('a', { live: 'true', status: 'LIVE', elapsed: null, minute: 'Half Time', homeScore: '0', awayScore: '0' })).textContent, 'HT0–0');
  assert.equal(Live.badge(fx('a', { live: true, status: 'LIVE', elapsed: 'null', minute: '67' })).textContent, 'LIVE 67');
  assert.equal(Live.badge(fx('a', { status: 'FINISHED', homeScore: 2, awayScore: 1 })).textContent, 'FT2–1');
  assert.equal(Live.badge(fx('a', { status: 'SCHEDULED' })), null);
  assert.equal(Live.badge(null), null);
  assert.equal(Live.badge(fx('a', { status: 'FINISHED', homeScore: 'null' })).textContent, 'FT');
});

test('getState explains when the app needs a restart', async () => {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes: {} });
  await assert.rejects(w.Live.getState(), /restart/);
  const ok = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes: { '/api/football/live': state() } });
  assert.equal((await ok.Live.getState()).maxGames, 2);
});

function card(routes, st) {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes });
  const box = w.document.createElement('div');
  const foot = w.document.createElement('span');
  const ev = { id: 'e1', homeName: 'Tottenham Hotspur', awayName: 'Ipswich Town', kickoffAt: NOW };
  return { w, box, foot, run: () => w.Live.renderCard(box, foot, st, ev) };
}

test('match card: not ticked explains how to follow the game', async () => {
  const c = card({}, state({ fixtures: [fx('a')] }));
  assert.equal(await c.run(), null);
  assert.match(c.box.textContent, /^(Match Not Started|No Live Stats)$/);
});

test('match card: followed but not started shows Pre-Match and a stop button (points appear as the game reaches them)', async () => {
  const c = card({ '/api/football/live/match/a': { fixture: fx('a'), tracked: true, stats: null, refreshMinutes: 5 } },
    state({ tracked: ['a'], fixtures: [fx('a')] }));
  await c.run();
  const buttons = c.box.querySelectorAll('.live-timeline button');
  assert.deepEqual(buttons.map(b => b.textContent), ['Pre-Match', '■']);
  assert.deepEqual(buttons.map(b => b.disabled), [false, false]);
  assert.match(c.box.textContent, /Match Not Started/);
  assert.equal(c.foot.textContent, '');
});

test('match card: live stats table with xG first, the bigger number in bold, and players with shots', async () => {
  const live = fx('a', { live: true, status: 'LIVE', elapsed: '34', homeScore: 1, awayScore: 0 });
  const stats = { updatedAt: NOW, final: false,
    rows: [{ label: 'xG (est.)', home: '1.34', away: '0.79' }, { label: 'Corners', home: '2', away: '5' }],
    homePlayers: [{ name: 'Kane', shots: 4, onTarget: 3, goals: 1 }], awayPlayers: [] };
  const c = card({ '/api/football/live/match/a': { fixture: live, stats, refreshMinutes: 5 } },
    state({ tracked: ['a'], fixtures: [live] }));
  await c.run();

  const live34 = c.box.querySelector('.live-timeline button[data-period="LIVE"]');
  assert.equal(live34.textContent, 'LIVE 34\'', 'a LIVE point for the latest stats');
  assert.ok(live34.classList.contains('active'), 'opens on LIVE');
  const rows = c.box.querySelectorAll('.stats-table')[0].querySelectorAll('tbody tr');   // the stats (the players' table follows)
  assert.equal(rows.length, 2);
  // the team columns the same width, so the stat names are in the middle (a long team name doesn't push them over)
  const table = c.box.querySelectorAll('.stats-table')[0];
  assert.equal(table.style.tableLayout, 'fixed');
  assert.deepEqual(table.querySelectorAll('col').map(c => c.style.width), ['22%', '56%', '22%']);
  assert.equal(table.querySelectorAll('thead th').length, 1, 'the team names across the top, not squeezing the columns');
  assert.equal(rows[0].children[1].textContent, 'xG (est.)');
  assert.match(rows[0].children[1].getAttribute('data-bs-title'), /0\.12 per shot inside the box/);
  assert.ok(rows[0].children[0].classList.contains('fw-semibold'));
  assert.ok(rows[1].children[2].classList.contains('fw-semibold'));
  assert.match(c.box.textContent, /Kane 3 \(4\) ⚽/);
  assert.match(c.box.textContent, /Shots on target/);
  assert.match(c.foot.textContent, /^Updated /, 'when the stats were last refreshed');
});

test('match card: the footer says when the stats were last refreshed (full time too)', async () => {
  const done = fx('a', { status: 'FINISHED', homeScore: 2, awayScore: 2 });
  const c = card({ '/api/football/live/match/a': { fixture: done, refreshMinutes: 5,
    stats: { updatedAt: new Date(Date.now() - 20 * 60000).toISOString(), final: 'true', rows: [{ label: 'Shots', home: '9', away: '9' }], homePlayers: [], awayPlayers: [] } } },
    state({ tracked: ['a'], fixtures: [done] }));
  await c.run();
  assert.equal(c.foot.textContent, 'Updated 20 minutes ago', 'the same wording as the Commentary tab');
  assert.doesNotMatch(c.box.textContent, /FT2–2/, 'the score is in the page header');
});

// ---- checklist, windows and the snapshot timeline ----

const ROWS_HT = [{ label: 'xG (est.)', home: '1.39', away: '0.31' }, { label: 'Shots on target', home: '7', away: '2' },
  { label: 'Dangerous attacks', home: '41', away: '16' }, { label: 'Corners', home: '5', away: '2' }];
const ROWS_FT = [{ label: 'xG (est.)', home: '1.99', away: '0.81' }, { label: 'Shots on target', home: '9', away: '3' },
  { label: 'Dangerous attacks', home: '59', away: '41' }, { label: 'Corners', home: '8', away: '6' }];

test('checklist: who leads each item, the leader needs 3 and more than the other side, 4 is a strong signal', () => {
  const { Live } = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const c = Live.checklist(ROWS_HT);
  assert.equal(c.home, 4); assert.equal(c.away, 0); assert.equal(c.of, 4);
  assert.equal(c.leader, 'home'); assert.equal(c.signal, 'strong');
  const split = Live.checklist([{ label: 'xG (est.)', home: '1', away: '2' }, { label: 'Corners', home: '3', away: '1' },
    { label: 'Shots on target', home: '2', away: '2' }, { label: 'Dangerous attacks', home: '9', away: '4' }]);
  assert.equal(split.leader, null); assert.equal(split.signal, 'none');
  assert.equal(Live.checklist([]).of, 0);
});

test('setup: is the better team winning, drawing or losing?', () => {
  const { Live } = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const c = Live.checklist(ROWS_HT);
  assert.equal(Live.setup(c, '1', '0'), 'winning');
  assert.equal(Live.setup(c, 0, 0), 'drawing');
  assert.equal(Live.setup(c, '0', '1'), 'losing');
  assert.equal(Live.setup(Live.checklist([]), 0, 0), null);
});

test('windows follow the framework minutes', () => {
  const { Live } = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const at = e => Live.windowFor({ live: true, status: 'LIVE', elapsed: String(e) });
  assert.deepEqual([10, 30, 40, 50, 65, 75, 88].map(at), ['WATCH', '25', 'HT', '45', '60', '70', '80']);
  assert.equal(Live.windowFor({ live: true, status: 'LIVE', minute: 'Half Time' }), 'HT');
  assert.equal(Live.windowFor({ status: 'FINISHED' }), 'FT');
  assert.equal(Live.windowFor({ status: 'SCHEDULED' }), null);
});

test('match card: a played game not followed offers to load its stats once (after the pop-up)', async () => {
  const past = '2026-11-21T15:00:00Z';
  const replayed = { fixture: fx('g1', { status: 'FINISHED', homeScore: '2', awayScore: '0', kickoff: past }), refreshMinutes: 5,
    stats: { updatedAt: NOW, final: true, rows: ROWS_FT, homePlayers: [], awayPlayers: [] },
    snapshots: [{ period: 'FT', homeScore: '2', awayScore: '0', rows: ROWS_FT }] };
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes: { '/api/football/live/replay*': replayed } });
  const box = w.document.createElement('div'), foot = w.document.createElement('span');
  const ev = { id: 'e9', sportKey: 'soccer_epl', homeName: 'Tottenham Hotspur', awayName: 'Ipswich Town', kickoffAt: past };
  await w.Live.renderCard(box, foot, state(), ev);
  const btn = box.querySelector('button');
  assert.equal(btn.textContent, 'Post-Match Analysis');
  btn.click();
  await settle();
  w.popUp().querySelectorAll('.modal-footer button')[1].click();   // Load, in the pop-up (the kit's confirm)
  await settle();
  const call = w.calls.find(c => c.url.startsWith('/api/football/live/replay'));
  assert.equal(call.method, 'POST');
  assert.equal(call.url, '/api/football/live/replay?eventId=e9&events=true&commentary=true');   // (both ticked by default)
  assert.ok(box.querySelector('.live-timeline'), 'the timeline is shown');
  assert.equal(w.notes[0].type, 'success');
});

test('match card: snapshots give a timeline; HT shows its checklist and stats', async () => {
  const done = fx('g1', { status: 'FINISHED', homeScore: '2', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: done, refreshMinutes: 5,
    stats: { updatedAt: NOW, final: true, rows: ROWS_FT, homePlayers: [{ name: 'Solanke', shots: 4, onTarget: 2, goals: 1 }], awayPlayers: [] },
    snapshots: [{ period: 'HT', homeScore: '0', awayScore: '0', rows: ROWS_HT }, { period: 'FT', homeScore: '2', awayScore: '0', rows: ROWS_FT }] } },
    state({ fixtures: [Object.assign({}, done, { saved: true })] }));   // saved but no longer ticked still shows
  await c.run();
  const buttons = c.box.querySelectorAll('.live-timeline button');
  assert.deepEqual(buttons.map(b => b.textContent), ['Pre-Match', 'HT', 'FT'], 'points not saved in a finished game are hidden');
  assert.ok(buttons[2].classList.contains('active'), 'latest first');
  assert.doesNotMatch(c.box.textContent, /Full time|Settle/, 'no window notes');
  assert.match(c.box.textContent, /Tottenham Hotspur 4\/4/);
  assert.doesNotMatch(c.box.textContent, /better side|signal|Golden Rule/, 'just the checklist, no comments');
  assert.match(c.box.textContent, /Solanke 2 \(4\) ⚽/);

  buttons[1].click();
  assert.ok(buttons[1].classList.contains('active'));
  assert.doesNotMatch(c.box.textContent, /Half-time window/);
  assert.doesNotMatch(c.box.textContent, /Ideal setup/);
  assert.doesNotMatch(c.box.textContent, /Solanke/, 'shooters are full-time only');

  const picked = [];
  c.w.onLiveView = x => picked.push(x.period);
  buttons[0].click();
  assert.match(c.box.textContent, /Match Not Started/);
  assert.deepEqual([...picked], ['PRE'], 'the page switches Best Bets to the pre-match bets');
});

// ---- momentum ----

const P_HT = [{ label: 'Shots', home: '13', away: '4' }, { label: 'Shots on target', home: '7', away: '2' },
  { label: 'Dangerous attacks', home: '41', away: '16' }, { label: 'Corners', home: '5', away: '2' }, { label: 'Possession', home: '67%', away: '33%' }];
const P_FT = [{ label: 'Shots', home: '18', away: '11' }, { label: 'Shots on target', home: '9', away: '3' },
  { label: 'Dangerous attacks', home: '59', away: '41' }, { label: 'Corners', home: '8', away: '6' }, { label: 'Possession', home: '63%', away: '37%' }];

test('momentum: weighted pressure from attacking actions, and the second half from FT minus HT', () => {
  const { Live } = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const ht = Live.momentum(P_HT);
  assert.equal(ht.home, 41 + 13 * 3 + 7 * 5 + 5 * 2);
  assert.equal(ht.away, 16 + 4 * 3 + 2 * 5 + 2 * 2);
  const second = Live.since(P_FT, P_HT);
  assert.deepEqual(second.map(r => r.label + ' ' + r.home + '-' + r.away),
    ['Shots 5-7', 'Shots on target 2-1', 'Dangerous attacks 18-25', 'Corners 3-4']);
  const m2 = Live.momentum(second);
  assert.ok(m2.homeShare < 0.5, 'Ipswich had more of the second half');
  assert.equal(Live.momentum([]), null);
  // a little action doesn't swing it all the way: 10-0 is 75%, not 100%
  assert.equal(Live.momentum([{ label: 'Dangerous attacks', home: '5', away: '0' }, { label: 'Shots', home: '1', away: '0' },
    { label: 'Corners', home: '1', away: '0' }]).homeShare, 0.75);
  const names = ['Spurs', 'Ipswich'];
  assert.equal(Live.momentumLabel({ homeShare: 0.75 }, names), 'Spurs on top');
  assert.equal(Live.momentumLabel({ homeShare: 0.43 }, names), 'Ipswich edging it');
  assert.equal(Live.momentumLabel({ homeShare: 0.52 }, names), 'Even');
});

test('match card: one momentum bar, since the last point (or the match so far when there is none)', async () => {
  const done = fx('g1', { status: 'FINISHED', homeScore: '2', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: done, refreshMinutes: 5,
    stats: { updatedAt: NOW, final: true, rows: P_FT, homePlayers: [], awayPlayers: [] },
    snapshots: [{ period: 'HT', homeScore: '1', awayScore: '0', rows: P_HT }, { period: 'FT', homeScore: '2', awayScore: '0', rows: P_FT }] } },
    state({ tracked: ['g1'], fixtures: [done] }));
  await c.run();
  const bars = c.box.querySelectorAll('.momentum-bar');
  assert.equal(bars.length, 1);
  // just who's on top (easy to read); what it covers on hover
  const label = () => c.box.querySelector('.momentum-bar').parentNode.querySelectorAll('span')[1];
  assert.equal(label().textContent, 'Even');   // 49 v 59 pressure: close, after smoothing
  assert.equal(label().title, 'Since HT');
  assert.doesNotMatch(c.box.textContent, /Since HT|Match so far/, 'not in the text');
  c.box.querySelectorAll('.live-timeline button[data-period="HT"]')[0].click();   // HT: no earlier point
  assert.equal(c.box.querySelectorAll('.momentum-bar').length, 1);
  assert.equal(label().textContent, 'Tottenham Hotspur on top');
  assert.equal(label().title, 'Match so far');
});

test('status: the minute while live, FT when finished, nothing before kick-off; the match page header gets it', async () => {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  assert.equal(w.Live.status(fx('a', { live: true, status: 'LIVE', elapsed: '61' })), "61'");
  assert.equal(w.Live.status(fx('a', { live: true, status: 'LIVE', elapsed: null, minute: 'Half Time' })), 'HT');
  assert.equal(w.Live.status(fx('a', { status: 'FINISHED' })), 'FT');
  assert.equal(w.Live.status(fx('a', { status: 'SCHEDULED' })), null);

  const live = fx('a', { live: true, status: 'LIVE', elapsed: '61', homeScore: 1, awayScore: 0 });
  const c = card({ '/api/football/live/match/a': { fixture: live, stats: { updatedAt: NOW, rows: [] }, refreshMinutes: 5 } },
    state({ tracked: ['a'], fixtures: [live] }));
  const seen = [];
  c.w.onLiveFixture = x => seen.push(x);
  await c.run();
  assert.deepEqual({ ...seen[0] }, { status: "61'", score: '1–0', cards: null });
});

test('match card: the timeline can go elsewhere on the page (the match page header)', async () => {
  const done = fx('g1', { status: 'FINISHED', homeScore: '2', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: done, refreshMinutes: 5,
    stats: { updatedAt: NOW, final: true, rows: ROWS_FT, homePlayers: [], awayPlayers: [] },
    snapshots: [{ period: 'FT', homeScore: '2', awayScore: '0', rows: ROWS_FT }] } },
    state({ fixtures: [Object.assign({}, done, { saved: true })] }));
  const host = c.w.document.createElement('div');
  c.w.Live.setTimelineHost(host);
  await c.run();
  assert.equal(c.box.querySelectorAll('.live-timeline').length, 0);
  assert.equal(host.querySelectorAll('.live-timeline button').length, 2);
  host.querySelectorAll('.live-timeline button')[0].click();
  assert.match(c.box.textContent, /Match Not Started/, 'the buttons still drive the card');
});

test('timeline during a live game: only the points reached, then LIVE', async () => {
  const live = fx('g1', { live: true, status: 'LIVE', elapsed: '50', homeScore: '1', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: live, refreshMinutes: 5,
    stats: { updatedAt: NOW, rows: ROWS_HT, homePlayers: [], awayPlayers: [] },
    snapshots: [{ period: 'HT', homeScore: '1', awayScore: '0', rows: ROWS_HT }] } },
    state({ tracked: ['g1'], fixtures: [live] }));
  await c.run();
  const buttons = c.box.querySelectorAll('.live-timeline button');
  assert.deepEqual(buttons.map(b => b.textContent), ['Pre-Match', 'HT', 'LIVE 50\'']);
  assert.deepEqual(buttons.map(b => b.disabled), [false, false, false]);
});

// Steward for GOAL API work: a part's price (/price: stats 1, 2 with the look-up; events 3; commentary 1), and its offer
// (/confirmation, units or post-match's fields): 973 of 1,000 remaining; All, "6 calls · 917 remaining"
const PART = { 'post-match-stats': q => q.get('lookup') === 'true' ? 2 : 1, 'post-match-events': () => 3, 'post-match-commentary': () => 1 };
const PM = q => PART['post-match-stats'](q) + (q.get('events') === 'true' ? 3 : 0) + (q.get('commentary') === 'true' ? 1 : 0);
const GOAL_OFFER = url => {
  const q = new URLSearchParams(url.split('?')[1] || ''), path = url.split('?')[0], a = path.split('/')[4];
  if (/\/price$/.test(path)) { const p = (PART[a] || (() => 1))(q); return { cost: p, unit: 'calls', text: p + (p === 1 ? ' call' : ' calls') }; }
  const n = q.has('units') ? +q.get('units') : a === 'post-match' ? PM(q) : 1;
  return { ask: false, why: null, usage: { resource: 'goal-api', label: 'GOAL API', unit: 'calls', limit: 1000, spent: 27, remaining: 973, reserve: 50 },
    choices: [{ kind: 'ALL', units: n, cost: n, fits: true, text: n + (n === 1 ? ' call' : ' calls') + ' · 917 remaining', parts: [] }] };
};

test('match card: with the timeline in the page header, the Load button goes there and the timeline replaces it', async () => {
  const past = '2026-11-21T15:00:00Z';
  const replayed = { fixture: fx('g1', { status: 'FINISHED', homeScore: '2', awayScore: '0', kickoff: past }), refreshMinutes: 5,
    stats: { updatedAt: NOW, final: true, rows: ROWS_FT, homePlayers: [], awayPlayers: [] },
    snapshots: [{ period: 'FT', homeScore: '2', awayScore: '0', rows: ROWS_FT }] };
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes: { '/api/allowances/actions/*': GOAL_OFFER, '/api/football/live/replay*': replayed, '/api/football/live': state() } });
  const box = w.document.createElement('div'), foot = w.document.createElement('span'), host = w.document.createElement('div');
  w.Live.setTimelineHost(host);
  await w.Live.renderCard(box, foot, state(), { sportKey: 'soccer_epl', homeName: 'Tottenham Hotspur', awayName: 'Ipswich Town', kickoffAt: past });
  assert.equal(box.querySelector('button'), null);
  assert.deepEqual(host.querySelectorAll('button').map(b => b.textContent), ['Pre-Match', 'Post-Match Analysis'], 'played: Pre-Match, and Post-Match Analysis to load it');
  assert.ok(!host.querySelectorAll('button')[1].title, 'no hover text: the pop-up explains');
  host.querySelectorAll('button')[1].click();
  await settle(); await settle();
  // first a pop-up: GOAL API's usage, what it fetches and costs; nothing is fetched until Load
  const pop = w.popUp();
  assert.ok(pop, 'the Post-Match pop-up');
  assert.match(pop.querySelector('[data-pm-no-odds]').textContent, /^No odds fetched: .*pre-match odds and any bet-window odds/,
    'no odds after the game: only what was saved');
  const usage = () => pop.querySelector('[data-pm-usage]').textContent;
  // (no saved result here: stats are 2 calls, 1 to find the game)
  assert.match(usage(), /^GOAL APIFree Plan.*27 of 1,000 calls used today.*Estimated cost: 6 calls/, 'everything ticked: 2 + 3 + 1');
  // tick tiles like Settings' Extra Markets: name and cost, Stats always ticked
  assert.deepEqual(pop.querySelectorAll('[data-pm-parts] .fw-semibold').map(x => x.textContent),
    ['Stats2 calls', 'Goals, cards and subs3 calls', 'Commentary1 call']);
  assert.ok(pop.querySelector('[data-pm-stats]').checked && pop.querySelector('[data-pm-stats]').disabled, 'Stats: always');
  assert.equal(pop.querySelectorAll('[data-pm-parts] label').length, 3, 'each tile is its tick box\'s label');
  assert.ok(w.calls.some(c => c.url === '/api/allowances/actions/post-match/confirmation?lookup=true&events=true&commentary=true'),
    'the whole: post-match with what\'s ticked, priced by Steward');
  assert.ok(w.calls.some(c => c.url === '/api/allowances/actions/post-match-events/price'), 'each part: Steward\'s price');
  // untick goals, cards and subs: stats and commentary, 3 calls
  pop.querySelector('[data-pm-events]').click();
  await settle();
  assert.match(usage(), /Estimated cost: 3 calls/);
  pop.querySelector('[data-pm-commentary]').click();
  await settle();
  assert.match(usage(), /Estimated cost: 2 calls$/, 'stats only');
  pop.querySelector('[data-pm-commentary]').click();
  await settle();
  assert.ok(!w.calls.some(c => c.url.startsWith('/api/football/live/replay')), 'not loaded yet');
  const told = [];
  w.Live.onReplayed(m => told.push(m.fixture.id));   // the match page: shows the commentary etc. without a reload
  pop.querySelectorAll('.modal-footer button')[1].click();
  await settle();
  assert.deepEqual(told, ['g1'], 'the page is told once it has loaded');
  const call = w.calls.find(c => c.url.startsWith('/api/football/live/replay') && c.method === 'POST');
  assert.ok(call.url.endsWith('&events=false&commentary=true'), 'what was ticked');
  assert.equal(w.store.postMatchParts, '{"events":false,"commentary":true}', 'remembered for next time');
  assert.deepEqual(host.querySelectorAll('button').map(b => b.textContent), ['Pre-Match', 'FT']);
});

test('match card: Checklist and player shots in cards of their own', async () => {
  const done = fx('g1', { status: 'FINISHED', homeScore: '2', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: done, refreshMinutes: 5,
    stats: { updatedAt: NOW, final: true, rows: ROWS_FT, homePlayers: [{ name: 'Solanke', shots: 4, onTarget: 2, goals: 1 }], awayPlayers: [] },
    snapshots: [{ period: 'HT', homeScore: '1', awayScore: '0', rows: ROWS_HT }, { period: 'FT', homeScore: '2', awayScore: '0', rows: ROWS_FT }] } },
    state({ fixtures: [Object.assign({}, done, { saved: true })] }));
  const d = c.w.document, timeline = d.createElement('div'), checklist = d.createElement('div'), players = d.createElement('div');
  c.w.Live.setTimelineHost(timeline);
  c.w.Live.setHosts({ checklist, players });
  await c.run();
  assert.match(checklist.textContent, /Tottenham Hotspur 4\/4/);
  assert.doesNotMatch(c.box.textContent, /Checklist|Solanke/, 'not in the stats card');
  assert.match(players.textContent, /No timeline for this game/);   // not followed live: no events
  timeline.querySelector('button[data-period="HT"]').click();
  assert.match(players.textContent, /No timeline for this game/);
  timeline.querySelector('button[data-period="PRE"]').click();
  assert.equal(checklist.textContent, 'Match Not Started');
  assert.equal(players.textContent, 'Match Not Started');
});

test('pointFor: the last timeline point a live game has passed', () => {
  const { Live } = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const at = (elapsed, extra) => Object.assign(fx('a', { live: true, status: 'LIVE', elapsed }), extra || {});
  assert.equal(Live.pointFor(at('5')), null);
  assert.equal(Live.pointFor(at('12')), null);   // no 10' window
  assert.equal(Live.pointFor(at('27')), null);
  assert.equal(Live.pointFor(at('30')), '30');
  assert.equal(Live.pointFor(at(null, { minute: 'Half Time' })), 'HT');
  assert.equal(Live.pointFor(at('52')), 'HT');
  assert.equal(Live.pointFor(at('65')), '60');
  assert.equal(Live.pointFor(at('88')), '80');
  assert.equal(Live.pointFor(fx('a', { status: 'FINISHED' })), null);
});

test('match card: an upcoming game not followed shows Pre-Match and a play button that follows it', async () => {
  const ko = new Date(Date.now() + 3 * 86400000).toISOString();
  const ev = { id: 'e7', sportKey: 'soccer_epl', homeName: 'Tottenham Hotspur', awayName: 'Ipswich Town', kickoffAt: ko };
  const following = { following: [{ gameId: 7, eventId: 'e7', tournament: 'epl', kickoff: ko, home: 'Tottenham', away: 'Ipswich' }] };
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes: { '/api/football/live/follow*': state(following) } });
  const box = w.document.createElement('div'), foot = w.document.createElement('span'), host = w.document.createElement('div');
  w.Live.setTimelineHost(host);
  await w.Live.renderCard(box, foot, state(), ev);
  assert.deepEqual(host.querySelectorAll('button').map(b => b.textContent), ['Pre-Match', '▶']);
  assert.equal(box.textContent, 'Match Not Started');

  host.querySelector('button[data-follow="on"]').click();
  await settle();
  const call = w.calls.find(c => c.url.startsWith('/api/football/live/follow'));
  assert.equal(call.method, 'POST');
  assert.equal(call.url, '/api/football/live/follow?eventId=e7&on=true');
  assert.deepEqual(host.querySelectorAll('button').map(b => b.textContent), ['Pre-Match', '■']);
  assert.equal(w.notes[0].type, 'success');
});

test('the play button says what a whole match costs (Steward\'s count) and how many more fit today', async () => {
  const ko = new Date(Date.now() + 3 * 86400000).toISOString();
  const ev = { id: 'e7', sportKey: 'soccer_epl', homeName: 'Tottenham Hotspur', awayName: 'Ipswich Town', kickoffAt: ko };
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'],
    { routes: { '/api/football/live': state({ matchCost: { each: 72, left: 850, more: 11 } }) } });
  const box = w.document.createElement('div'), foot = w.document.createElement('span'), host = w.document.createElement('div');
  w.Live.setTimelineHost(host);
  await w.Live.renderCard(box, foot, state(), ev);
  await settle();
  const play = host.querySelector('button[data-follow="on"]');
  assert.equal(play.getAttribute('data-cost-text'), '~72 calls', 'its Show API Costs badge: Steward\'s learnt match');
  assert.match(play.title, /A full match: about 72 GOAL API calls · 11 more today$/);
});

test('match card: a game being played that isn\'t followed still offers the play button', async () => {
  const ko = new Date(Date.now() - 80 * 60000).toISOString();   // kicked off 80 minutes ago
  const ev = { id: 'e8', sportKey: 'soccer_epl', homeName: 'Leeds United', awayName: 'Coventry City', kickoffAt: ko };
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes: { '/api/football/live/follow*': state() } });
  const box = w.document.createElement('div'), foot = w.document.createElement('span'), host = w.document.createElement('div');
  w.Live.setTimelineHost(host);
  await w.Live.renderCard(box, foot, state(), ev);
  assert.deepEqual(host.querySelectorAll('button').map(b => b.textContent), ['Pre-Match', '▶']);
  assert.equal(box.textContent, 'No Live Stats');
  host.querySelector('button[data-follow="on"]').click();
  await settle();
  assert.ok(w.calls.some(c => c.url === '/api/football/live/follow?eventId=e8&on=true'));
});

test('match card: a point picked by hand stays picked when the stats are re-read', async () => {
  const live = fx('g1', { live: true, status: 'LIVE', elapsed: '50', homeScore: '1', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: live, refreshMinutes: 5,
    stats: { updatedAt: NOW, rows: ROWS_HT, homePlayers: [], awayPlayers: [] },
    snapshots: [{ period: 'HT', homeScore: '1', awayScore: '0', rows: ROWS_HT }] } },
    state({ tracked: ['g1'], fixtures: [live] }));
  await c.run();
  const active = () => c.box.querySelector('.live-timeline button.active').getAttribute('data-period');
  assert.equal(active(), 'LIVE');
  c.box.querySelector('.live-timeline button[data-period="HT"]').click();
  await c.run();   // the minute-by-minute re-read
  assert.equal(active(), 'HT');
});

test('match card: the page hides its live cards before kick-off and on Pre-Match, and shows them for a point', async () => {
  const done = fx('g1', { status: 'FINISHED', homeScore: '2', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: done, refreshMinutes: 5,
    stats: { updatedAt: NOW, final: true, rows: ROWS_FT, homePlayers: [], awayPlayers: [] },
    snapshots: [{ period: 'FT', homeScore: '2', awayScore: '0', rows: ROWS_FT }] } },
    state({ fixtures: [Object.assign({}, done, { saved: true })] }));
  const shown = [];
  c.w.onLiveCards = x => shown.push(x);
  await c.run();
  c.box.querySelector('.live-timeline button[data-period="PRE"]').click();
  assert.deepEqual(shown, [true, false]);

  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const seen = [];
  w.onLiveCards = x => seen.push(x);
  const ev = { sportKey: 'soccer_epl', homeName: 'A', awayName: 'B', kickoffAt: new Date(Date.now() + 86400000).toISOString() };
  await w.Live.renderCard(w.document.createElement('div'), w.document.createElement('span'), state(), ev);
  assert.deepEqual(seen, [false], 'not started: hidden');
});

test('a game last seen live long ago is not shown as LIVE (nothing refreshes games nobody follows)', () => {
  const { Live } = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const ago = h => new Date(Date.now() - h * 3600000).toISOString();
  assert.ok(Live.isLive(fx('a', { live: true, status: 'LIVE', elapsed: '68', kickoff: ago(1), updatedAt: ago(0.1) })));
  assert.equal(Live.isLive(fx('a', { live: true, status: 'LIVE', elapsed: '68', kickoff: ago(1.5), updatedAt: ago(0.5) })), false, 'not refreshed for 30 min');
  assert.equal(Live.isLive(fx('a', { live: true, status: 'LIVE', elapsed: '68', kickoff: ago(16) })), false, 'kicked off yesterday');
  assert.equal(Live.badge(fx('a', { live: true, status: 'LIVE', elapsed: '68', kickoff: ago(16), homeScore: 1, awayScore: 2 })), null,
    'no stale LIVE 68\' badge: the list falls back to FT from the clock');
});

test('status labels are the same colours everywhere: a minute red, HT yellow, FT dark green', () => {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const cls = t => w.Football.statusBadge(t) && w.Football.statusBadge(t).className;
  assert.match(cls('34\''), /status-live/);
  assert.match(cls('45+2\''), /status-live/);
  assert.match(cls('LIVE 34\''), /status-live/);
  assert.match(cls('HT'), /status-ht/);
  assert.match(cls('FT'), /status-ft/);
  assert.match(cls('Pre-Match'), /status-pre/);
  assert.equal(w.Football.statusBadge('Kicks off in 3 h'), null);
  const b = l => w.Live.badge(fx('a', l)).children[0].className;
  assert.match(b({ live: true, status: 'LIVE', elapsed: '34' }), /status-live/);
  assert.match(b({ live: true, status: 'LIVE', minute: 'HT' }), /status-ht/);
  assert.match(b({ status: 'FINISHED' }), /status-ft/);
});

test('Timeline card: newest first, home left / away right, and only what had happened by the point picked', async () => {
  const live = fx('g1', { status: 'FINISHED', homeScore: '2', awayScore: '1' });
  const events = [
    { kind: 'kickoff', minute: "0'", half: 1, elapsed: 0, order: 0 },
    { kind: 'goal', side: 'home', player: 'Solanke', score: '1–0', minute: "23'", half: 1, elapsed: 23, order: 102300 },
    { kind: 'yellow', side: 'away', player: 'Mumba', minute: "40'", half: 1, elapsed: 40, order: 104000 },
    { kind: 'red', side: 'away', player: 'Mumba', minute: "40'", half: 1, elapsed: 40, order: 104000 },
    { kind: 'ht', score: '1–0', minute: 'HT', half: 1, elapsed: 45, order: 104501 },
    { kind: 'shot', side: 'away', player: 'Delap', minute: "55'", half: 2, elapsed: 55, order: 205500 },
    { kind: 'goal', side: 'away', player: null, score: '1–1', minute: "70'", half: 2, elapsed: 70, order: 207000 },
    { kind: 'goal', side: 'home', player: 'Kudus', assist: 'Maddison', info: 'Penalty', score: '2–1', minute: "88'", half: 2, elapsed: 88, order: 208800 },
    { kind: 'ft', score: '2–1', minute: 'FT', half: 2, elapsed: 90, order: 209002 }];
  const c = card({ '/api/football/live/match/g1': { fixture: live, refreshMinutes: 1, events,
    stats: { updatedAt: NOW, final: true, rows: ROWS_FT, homePlayers: [{ name: 'Solanke', shots: 4, onTarget: 2, goals: 1 }], awayPlayers: [] },
    snapshots: [{ period: 'HT', homeScore: '1', awayScore: '0', rows: ROWS_HT }, { period: '60', homeScore: '1', awayScore: '0', rows: ROWS_HT },
      { period: 'FT', homeScore: '2', awayScore: '1', rows: ROWS_FT }] } },
    state({ fixtures: [Object.assign({}, live, { saved: true })] }));
  const d = c.w.document, timeline = d.createElement('div'), checklist = d.createElement('div'), players = d.createElement('div');
  c.w.Live.setTimelineHost(timeline);
  c.w.Live.setHosts({ checklist, players });
  await c.run();
  const t = players.textContent;
  assert.match(t, /FT2–1/);
  assert.match(t, /GOAL2–1Tottenham Hotspur|GOAL2–1Spurs|GOAL2–1/);
  assert.ok(t.indexOf('Kudus') < t.indexOf('Solanke'), 'newest first');
  assert.ok(t.indexOf('RED') < t.indexOf('YELLOW'), 'same minute: the red (after the second yellow) on top');
  assert.match(t, /SOT.*Delap/);
  assert.match(t, /Scorer not known yet/);
  assert.match(t, /Kudus\(pen\)Assist: Maddison/);
  assert.doesNotMatch(t, /Solanke 2 \(4\)/, 'the timeline, not the shooters table');
  timeline.querySelector('button[data-period="HT"]').click();
  assert.match(players.textContent, /Solanke/);
  assert.match(players.textContent, /HT1–0/);
  assert.doesNotMatch(players.textContent, /Delap|Kudus/);
  timeline.querySelector('button[data-period="60"]').click();
  assert.match(players.textContent, /Delap/);
  assert.doesNotMatch(players.textContent, /Kudus|FT2/);
});

test('match card: kicked off with no stats from GOAL API yet still shows the live cards, not the pre-match ones', async () => {
  const live = fx('g1', { live: true, status: 'LIVE', elapsed: '1', homeScore: 0, awayScore: 0 });
  const c = card({ '/api/football/live/match/g1': { fixture: live, refreshMinutes: 1, stats: null, snapshots: [] } },
    state({ tracked: ['g1'], fixtures: [live] }));
  const shown = [];
  c.w.onLiveCards = x => shown.push(x);
  await c.run();
  assert.deepEqual(shown, [true]);
  assert.match(c.box.textContent, /no stats from GOAL API yet/);
});

test('match card: ▶ pressed after kick-off shows the Live card loading at once, not the pre-match cards', async () => {
  // Coventry v Ipswich: followed at 18', the saved game still said SCHEDULED until the next refresh, so no Live card
  const ko = new Date(Date.now() - 5 * 60000).toISOString();   // (5' here: past 10' it's a late kick-off, below)
  const saved = fx('g1', { kickoff: ko });
  const c = card({ '/api/football/live/match/g1': { fixture: saved, tracked: true, refreshMinutes: 2, stats: null, snapshots: [] } },
    state({ tracked: ['g1'], fixtures: [saved] }));
  const shown = [];
  c.w.onLiveCards = x => shown.push(x);
  await c.run();
  assert.deepEqual(shown, [true]);
  assert.match(c.box.textContent, /Loading the live stats/);
  assert.doesNotMatch(c.box.textContent, /Match Not Started/);
});

test('match card: 10 minutes past kick-off and still not started says it may be a late kick-off', async () => {
  const saved = fx('g1', { kickoff: new Date(Date.now() - 25 * 60000).toISOString() });
  const c = card({ '/api/football/live/match/g1': { fixture: saved, tracked: true, refreshMinutes: 2, stats: null, snapshots: [] } },
    state({ tracked: ['g1'], fixtures: [saved] }));
  await c.run();
  assert.match(c.box.textContent, /late kick-off/);
  assert.doesNotMatch(c.box.textContent, /Loading/);
});

test('match card: a game abandoned part way says so (not loading), keeps its stats, and its badge says ABANDONED', async () => {
  const off = fx('g1', { kickoff: new Date(Date.now() - 70 * 60000).toISOString(), status: 'ABANDONED', live: false,
    elapsed: '63', homeScore: '1', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: off, tracked: true, refreshMinutes: 2,
    stats: { updatedAt: NOW, rows: [{ label: 'Shots', home: '5', away: '2' }] }, snapshots: [{ period: '30', homeScore: '1', awayScore: '0', rows: [{ label: 'Shots', home: '3', away: '1' }] }] } },
    state({ tracked: ['g1'], fixtures: [off] }));
  await c.run();
  assert.match(c.box.textContent, /Abandoned at 63' \(1–0\): no more refreshes/);
  assert.doesNotMatch(c.box.textContent, /Loading|late kick-off/);
  assert.match(c.w.Live.badge(off).textContent, /ABANDONED1–0/);
  const sus = Object.assign({}, off, { status: 'SUSPENDED' });
  assert.equal(c.w.Live.offWord(sus), 'Suspended');
});

test('match card: a game being played but not followed shows the pre-match cards with Pre-Match and ▶', async () => {
  const c = card({}, state({ fixtures: [fx('a', { live: true, status: 'LIVE', elapsed: '30' })] }));
  const host = c.w.document.createElement('div');
  c.w.Live.setTimelineHost(host);
  const shown = [];
  c.w.onLiveCards = x => shown.push(x);
  const ev = { id: 'e1', sportKey: 'soccer_epl', homeName: 'Tottenham Hotspur', awayName: 'Ipswich Town',
    kickoffAt: new Date(Date.now() - 30 * 60000).toISOString() };
  await c.w.Live.renderCard(c.box, c.foot, state({ fixtures: [fx('a', { live: true, status: 'LIVE', elapsed: '30' })] }), ev);
  assert.equal(shown[shown.length - 1], false, 'only Pre-Match can be picked: its cards');
  assert.ok(host.querySelector('button[data-follow="on"]'));
});

test('match card: a followed game being played has ■ to stop following it', async () => {
  const live = fx('g1', { live: true, status: 'LIVE', elapsed: '30', homeScore: '0', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: live, tracked: true, refreshMinutes: 2, stats: null, snapshots: [] } },
    state({ tracked: ['g1'], fixtures: [live] }));
  await c.run();
  assert.ok(c.box.querySelector('button[data-follow="off"]'), 'stop button while live');
  const done = fx('g1', { status: 'FINISHED', homeScore: '1', awayScore: '0' });
  const d = card({ '/api/football/live/match/g1': { fixture: done, tracked: true, refreshMinutes: 2, stats: null, snapshots: [] } },
    state({ tracked: ['g1'], fixtures: [done] }));
  await d.run();
  assert.equal(d.box.querySelector('button[data-follow="off"]'), null, 'finished: nothing to stop');
});

test('match card: after ■ during the game, no LIVE button (not refreshed any more) and ▶ to follow again', async () => {
  const live = fx('g1', { live: true, status: 'LIVE', elapsed: '40', homeScore: '1', awayScore: '0', saved: true });
  const c = card({ '/api/football/live/match/g1': { fixture: live, tracked: false, refreshMinutes: 2,
    stats: { updatedAt: NOW, rows: [{ label: 'Shots', home: '4', away: '1' }] },
    snapshots: [{ period: '30', homeScore: '1', awayScore: '0', rows: [{ label: 'Shots', home: '3', away: '1' }] }] } },
    state({ tracked: [], fixtures: [live] }));
  await c.run();
  assert.equal(c.box.querySelector('.live-timeline button[data-period="LIVE"]'), null);
  assert.ok(c.box.querySelector('button[data-follow="on"]'), '▶ to follow it again');
  assert.equal(c.box.querySelector('button[data-follow="off"]'), null);
});

test('match card: stopped following before full time, now finished: FT is offered to load its full-time stats', async () => {
  const done = fx('g1', { status: 'FINISHED', live: true, homeScore: '2', awayScore: '1', saved: true });
  const c = card({ '/api/football/live/match/g1': { fixture: done, tracked: false, refreshMinutes: 2, stats: null,
    snapshots: ['30', 'HT', '60', '80'].map(p => ({ period: p, homeScore: '1', awayScore: '0', rows: [{ label: 'Shots', home: '3', away: '1' }] })) } },
    state({ tracked: [], fixtures: [done] }));
  c.w.document.body.appendChild(c.box);
  await c.w.Live.renderCard(c.box, c.foot, state({ tracked: [], fixtures: [done] }),
    { id: 'e1', sportKey: 'soccer_epl', homeName: 'Tottenham Hotspur', awayName: 'Ipswich Town', kickoffAt: new Date(Date.now() - 2 * 3600000).toISOString() });
  const ft = c.box.querySelector('button[data-post-match]');
  assert.ok(ft, 'FT to load');
  assert.equal(ft.textContent, 'FT');
  assert.match(ft.title, /stopped following before full time/);
});

test('match card: the LIVE timeline button is the theme colour like the other points', async () => {
  const live = fx('g1', { live: true, status: 'LIVE', elapsed: '55', homeScore: '0', awayScore: '0' });
  const c = card({ '/api/football/live/match/g1': { fixture: live, tracked: true, refreshMinutes: 2, stats: null, snapshots: [] } },
    state({ tracked: ['g1'], fixtures: [live] }));
  await c.run();
  const b = c.box.querySelector('button[data-period="LIVE"]');
  assert.ok(b.classList.contains('btn-outline-theme'));
  assert.ok(!b.classList.contains('btn-outline-live'));
});

test('match card: stopped following at HT, a while ago: ▶ to follow again and the last score said as such', async () => {
  // Coventry v Ipswich: ■ at half time; 20 minutes on, its saved copy (HT 1–0) is stale: no score, no ▶
  const ko = new Date(Date.now() - 75 * 60000).toISOString();
  const stale = fx('g1', { kickoff: ko, status: 'HALF_TIME', live: true, minute: 'Half Time', elapsed: 45, period: 'HALF_TIME',
    homeScore: '1', awayScore: '0', updatedAt: new Date(Date.now() - 25 * 60000).toISOString(), saved: true });
  const c = card({ '/api/football/live/match/g1': { fixture: stale, tracked: false, refreshMinutes: 2, stats: null,
    snapshots: [{ period: '30', homeScore: '1', awayScore: '0', rows: [{ label: 'Shots', home: '3', away: '1' }] }] } },
    state({ tracked: [], fixtures: [stale] }));
  const said = [];
  c.w.onLiveLastScore = (sc, label) => said.push([sc, label]);
  await c.run();
  assert.ok(c.box.querySelector('button[data-follow="on"]'), '▶ to follow again');
  assert.deepEqual(said, [['1–0', 'score at HT, when you stopped following']]);
});

test('GOAL API stuck at 90+ over 2¼ hours after kick-off: not live (its last score as FT); extra time and 80\' still live', () => {
  const { Live } = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const ko = new Date(Date.now() - 150 * 60000).toISOString();
  const s = fx('a', { kickoff: ko, live: true, status: 'LIVE', elapsed: '90', minute: '90+', period: 'SECOND_HALF',
    homeScore: '2', awayScore: '2', updatedAt: new Date().toISOString() });
  assert.equal(Live.stuck(s), true);
  assert.equal(Live.isLive(s), false);
  assert.equal(Live.stuck(Object.assign({}, s, { period: 'EXTRA_TIME_SECOND_HALF' })), false);
  assert.equal(Live.stuck(Object.assign({}, s, { elapsed: '80' })), false);
  assert.equal(Live.stuck(Object.assign({}, s, { kickoff: new Date(Date.now() - 115 * 60000).toISOString() })), false, 'normal stoppage time');
});

test('Timeline: in-possession lines are left out (older games saved them)', () => {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const ev = { homeName: 'Ipswich', awayName: 'Aston Villa' };
  const box = w.Live.timelineBox([
    { kind: 'possession', side: 'home', player: 'J Enciso', minute: "3'", order: 100300 },
    { kind: 'attack', side: 'home', player: 'E Palacios', minute: "3'", order: 100300 },
    { kind: 'danger', side: 'away', player: 'N Jackson', minute: "2'", order: 100200 },
    { kind: 'goal', side: 'away', player: 'Alysson', score: '0–1', minute: "16'", order: 101600 }], ev);
  const text = box.textContent;
  assert.match(text, /DANGER/);
  assert.match(text, /ATTACK.*Palacios/s);
  assert.match(text, /GOAL/);
  assert.doesNotMatch(text, /BALL|Enciso/);
});

test('a match is found live by our game id (the Football page\'s), or by The Odds API\'s id for an odds-only match', () => {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js']);
  const st = { fixtures: [{ id: 'fx1', gameId: 7, eventId: 'odds1' }, { id: 'fx2', gameId: null, eventId: 'odds2' }],
               following: [{ gameId: 9, eventId: null }] };
  assert.equal(w.Live.findFor(st, { id: '7', oddsId: 'odds1' }).id, 'fx1');
  assert.equal(w.Live.findFor(st, { id: 'odds2', oddsId: 'odds2' }).id, 'fx2');
  assert.equal(w.Live.findFor(st, { id: '8', oddsId: null }), null);
  assert.ok(w.Live.followingFor(st, { id: '9' }));
  assert.equal(w.Live.followingFor(st, { id: '10' }), null);
});

test('the Stats and Commentary tabs say "Updated x ago" the same way', () => {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'commentary.js']);
  [2000, 40000, 60000, 3 * 60000, 3600000, 3 * 3600000].forEach(ms => {
    assert.equal(w.Commentary.ago(ms), w.Live.agoText(ms));
  });
  assert.equal(w.Live.agoText(3 * 60000), '3 minutes ago');
  assert.equal(w.Live.updatedText(new Date(Date.now() - 40000).toISOString()), 'Updated 40 seconds ago');
});

test('Post-Match Analysis: a game whose result Refresh Matches hasn\'t saved costs 1 more call to find', async () => {
  const past = '2026-11-21T15:00:00Z';
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes: { '/api/allowances/actions/*': GOAL_OFFER, '/api/football/live': state() } });
  const box = w.document.createElement('div'), foot = w.document.createElement('span'), host = w.document.createElement('div');
  w.Live.setTimelineHost(host);
  const ev = { id: 'e9', sportKey: 'soccer_epl', homeName: 'Tottenham Hotspur', awayName: 'Ipswich Town', kickoffAt: past };
  await w.Live.renderCard(box, foot, state(), ev);   // no saved result (ev.result)
  host.querySelectorAll('button')[1].click();
  await settle(); await settle();
  const pop = w.popUp();
  assert.match(pop.querySelector('[data-pm-parts]').textContent, /^Stats2 calls.*Its result isn't saved yet/);
  assert.match(pop.querySelector('[data-pm-usage]').textContent, /Estimated cost: 6 calls/, '2 + 3 + 1');

  const saved = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes: { '/api/allowances/actions/*': GOAL_OFFER, '/api/football/live': state() } });
  const h2 = saved.document.createElement('div');
  saved.Live.setTimelineHost(h2);
  await saved.Live.renderCard(saved.document.createElement('div'), saved.document.createElement('span'), state(), Object.assign({ result: '2–0' }, ev));
  h2.querySelectorAll('button')[1].click();
  await settle(); await settle();
  assert.match(saved.popUp().querySelector('[data-pm-usage]').textContent, /Estimated cost: 5 calls/);
});

test('Post-Match Analysis follows Settings: Live Commentary off greys out Commentary and it isn\'t asked for', async () => {
  const past = '2026-11-21T15:00:00Z';
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'], { routes: { '/api/allowances/actions/*': GOAL_OFFER, '/api/football/live': state(), '/api/settings': { liveCommentary: false },
    '/api/football/live/replay*': { fixture: fx('g1', { status: 'FINISHED', kickoff: past }), stats: null, snapshots: [] } } });
  const host = w.document.createElement('div');
  w.Live.setTimelineHost(host);
  await w.Live.renderCard(w.document.createElement('div'), w.document.createElement('span'), state(),
    { id: 'e9', result: '2–0', sportKey: 'soccer_epl', homeName: 'Tottenham Hotspur', awayName: 'Ipswich Town', kickoffAt: past });
  host.querySelectorAll('button')[1].click();
  await settle(); await settle();
  const pop = w.popUp(), talk = pop.querySelector('[data-pm-commentary]');
  assert.equal(talk.checked, false);
  assert.equal(talk.disabled, true);
  assert.ok(talk.closest('label').classList.contains('opacity-50'), 'greyed out');
  assert.match(talk.closest('label').textContent, /CommentaryOff in Settings/);
  assert.match(pop.querySelector('[data-pm-usage]').textContent, /Estimated cost: 4 calls/, '1 + 3, no commentary');
  pop.querySelectorAll('.modal-footer button')[1].click();
  await settle();
  assert.ok(w.calls.find(c => c.url.startsWith('/api/football/live/replay')).url.endsWith('&commentary=false'));
});

test('Look for Highlights (and any one GOAL API call asked for): its usage and cost are Steward\'s offer for that action', async () => {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js'],
    { routes: { '/api/allowances/actions/*': GOAL_OFFER, '/api/football/live': state() } });
  w.Live.confirmCalls({ title: 'Look for Highlights', action: 'highlights', ok: 'Look for Highlights',
    points: ['The game\'s highlights video (GOAL API, from YouTube)'] });
  await quiet(w); await settle();
  assert.ok(w.calls.some(c => c.url === '/api/allowances/actions/highlights/confirmation'), 'Steward asked for that action, no count from the page');
  assert.match(w.popUp().textContent, /27 of 1,000 calls used today.*Estimated cost: 1 call/);
});
