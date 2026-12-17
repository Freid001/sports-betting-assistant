// The betting app's parts of the Settings page (settings-page.js), from the template's kit: the APIs card (API Keys,
// Odds Data, Live Data tabs) and its footer's usage boxes (UI.usage). The template's own settings.js is stood in for
// (window.Settings): it's tested in the template.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load, settle } = require('./load-scripts');

const HTML = '<span id="navStake"></span><div id="apisCard"></div><div id="alertTests"></div>';
/** GET /api/settings' declared settings (the template's AppSettings), as values. */
const APP = v => Object.keys(v).map(key => ({ key, value: v[key] }));
const LIVE = { 'live-refresh': '5', 'live-commentary': true, 'live-odds': true, 'bet-windows': ['HT', '60'] };

// Steward's offers (/api/allowances/actions/{action}/confirmation): All, "N calls" or "N credits" ("up to" for squads and extra markets)
// lists: Steward's Refresh Matches calls lists, part by part (what calls=all prices: every call, as from fresh)
const LISTS = { teams: 6, fixtures: 6, results: 18, squads: 40 };
const OFFER = (url, lists) => {
  const q = new URLSearchParams(url.split('?')[1]), a = decodeURIComponent(url.split('?')[0].split('/')[4]);
  const n = q.has('calls') ? (lists || LISTS)[a] || 0 : +q.get('units');
  const credits = /odds|markets|bet.window/.test(a), upTo = /squads|markets/.test(a);
  const text = (upTo ? 'up to ' : '') + n + (credits ? (n === 1 ? ' credit' : ' credits') : (n === 1 ? ' call' : ' calls')) + ' · 800 remaining';
  return { ask: false, why: null, usage: {}, choices: [{ kind: 'ALL', units: n, cost: n, fits: true, text, parts: [] }] };
};

// Steward's prices (/api/allowances/actions/{action}/price): a credit per market; a live refresh 2 calls, 3 with commentary
const PRICE = url => {
  const q = new URLSearchParams(url.split('?')[1] || ''), a = url.split('?')[0].split('/')[4], credits = a !== 'live-refresh';
  const n = credits ? (q.get('markets') || '').split(',').filter(Boolean).length : q.get('commentary') === 'true' ? 3 : 2;
  return { cost: n, unit: credits ? 'credits' : 'calls', text: n + (credits ? (n === 1 ? ' credit' : ' credits') : (n === 1 ? ' call' : ' calls')) };
};
// Steward's calls lists (/api/allowances/actions/{action}/calls): 1 competition (2 credits), no favourite's match, a
// call of 3 credits per bet window picked
const CALLS = {
  odds: { action: 'odds', unit: 'credits', due: 1, cost: '2 credits', amount: 2, calls: [{ order: 1, due: true, cost: 2, label: 'Premier League · match odds' }] },
  'extra-markets': { action: 'extra-markets', due: 0, cost: '0 credits', amount: 0, calls: [] },
  'bet-window': { action: 'bet-window', unit: 'credits', due: 2, cost: '6 credits', amount: 6,   // HT and 60 picked
    calls: [{ order: 1, due: true, cost: 3, label: 'Home / Draw / Away' }, { order: 2, due: true, cost: 3, label: 'Home / Draw / Away' }] }
};
const stewardWith = lists => url => /\/price(\?|$)/.test(url) ? PRICE(url) : /\/calls$/.test(url) ? CALLS[url.split('/')[4]] : OFFER(url, lists);
const STEWARD = stewardWith(LISTS);

// Steward's usage level (/api/allowances/{resource}/level): followed matches a period's allowance covers (odds 500, stats 1,000)
// (as Steward answers it: howMany a period covers, and left: how many more fit in what's left now, its reserve kept:
// 850 GOAL API calls, 330 credits)
const LEVEL = url => {
  const q = new URLSearchParams(url.split('?')[1]), each = +q.get('each'), low = +q.get('low'), medium = +q.get('medium');
  const odds = url.split('?')[0].split('/')[4] === 'odds-api', limit = odds ? 500 : 1000, left = odds ? 330 : 850;
  const times = each > 0 ? Math.floor(limit / each) : 1e9;
  return { kind: !(each > 0) ? 'NONE' : times >= low ? 'LOW' : times >= medium ? 'MEDIUM' : 'HIGH', howMany: times, each,
    left: each > 0 ? Math.floor(left / each) : 1e9,
    text: each > 0 ? 'about ' + times + (limit === 500 ? ' a month' : ' a day') + ' at ' + each + ' each' : 'costs nothing' };
};

function page(routes) {
  let onLoad = null;
  const shown = [];
  const w = load(['football-data.js', 'favourites.js', 'goal-alert.js', 'settings-page.js'], { html: HTML,
    before: win => {
      win.Settings = { keys: { 'odds-api': { name: 'odds-api', label: 'The Odds API' }, 'goal-api': { name: 'goal-api', label: 'GOAL API' } },
        keyValid: {}, onLoad: fn => { onLoad = fn; }, showInfo: k => shown.push(k.name),
        lockSetting: (key, locked, shown) => { win.locks[key] = locked ? shown : 'unlocked'; } };
      win.locks = {};
    },
    routes: Object.assign({
      '/api/settings': { odds: true, appSettings: APP(LIVE),
        refresh: { saved: true, matchResult: true, scope: 'favs', markets: [] } },
      '/api/odds/cache/quota': { ok: true, remaining: '350', used: '150' },
      '/api/football/live': { usage: { limit: '1000', remaining: '900' }, tracked: [], fixtures: [] },
      '/api/odds/cache/tournaments': { data: { items: [{ name: 'epl' }] } },
      '/api/odds/cache/tournaments/all': { data: { items: [] } },
      '/api/odds/cache/extra-markets': { skybet: [] },
      '/api/football/tournaments': { data: { items: [] } },
      '/api/football/favourites': { teams: [] },
      '/api/football/stats/estimate': { parts: [{ action: 'teams', units: 0 }, { action: 'fixtures', units: 1 },
        { action: 'results', units: 3 }, { action: 'squads', units: 0 }] },
      '/api/allowances/actions/*': STEWARD,
      '/api/allowances/*': LEVEL
    }, routes || {}) });
  w.shownInfo = shown;
  w.settingsLoaded = s => onLoad && onLoad(s);
  return w;
}
const $ = (w, id) => w.document.getElementById(id);

test('the APIs card is the kit\'s: API Keys, Odds Data and Live Data tabs; the keys\' ⓘ go on the usage boxes', async () => {
  const w = page();
  await settle();
  const card = $(w, 'keys').closest('.card');
  assert.equal(card.querySelector('.card-header .ui-title').textContent, 'APIs');
  assert.equal(card.getAttribute('data-ui'), 'Card Inputs', 'the template\'s card, its tabs kept by id (keys, refreshBox, liveData)');
  assert.deepEqual(card.querySelectorAll('.card-header .nav-link').map(t => t.textContent), ['API Keys', 'Odds Data', 'Live Data']);
  assert.equal($(w, 'keys').getAttribute('data-info'), 'app', 'so the template leaves the ⓘ off the key rows');
  assert.ok($(w, 'refreshBox') && $(w, 'liveUsage'));
  // Live Data: the kit's rows, each with the spot for its declared setting (the template draws it) and a note
  assert.deepEqual($(w, 'liveData').querySelectorAll('.ui-rows tr').map(r => r.children[0].textContent),
    ['Data Refresh', 'Bet Windows', 'Live Odds', 'Live Commentary']);
  ['live-refresh', 'bet-windows', 'live-odds', 'live-commentary'].forEach(k => assert.ok($(w, 'setting-' + k), k));
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  await settle();
  assert.match($(w, 'liveRefreshNote').textContent, /every 5 minutes · 3 calls per refresh/, 'Steward\'s price of a refresh (with Live Commentary on)');
});

test('the usage boxes (UI.usage): name, ⓘ, Low / Medium / High Usage, what each thing costs (none bold), the bar', async () => {
  const w = page();
  await settle();
  w.settingsLoaded({});   // the template's settings loaded: both APIs' usage is read
  await settle(); await settle();
  const boxes = $(w, 'liveUsage').querySelectorAll('.ui-usage');
  assert.equal($(w, 'liveUsage').children[0].getAttribute('data-ui'), 'Footer: Usage', 'the Usage footer template');
  assert.equal(boxes.length, 2);
  assert.match(boxes[0].textContent, /^The Odds API Usage/);
  assert.match(boxes[1].textContent, /^GOAL API Usage/);
  assert.match(boxes[0].textContent, /per match result refresh.*per extra markets refresh.*per bet window/);
  assert.match(boxes[1].textContent, /per teams refresh.*per squads refresh.*per fixtures refresh.*per results refresh.*per data refresh/);
  assert.equal($(w, 'liveUsage').querySelectorAll('.ui-usage td.fw-semibold').length, 0, 'no row is bold');
  assert.match(boxes[0].textContent, /150 of 500 credits used · 350 remaining · resets on the 1st/);
  assert.match(boxes[1].textContent, /100 of 1,000 calls used · 900 remaining/);
  assert.ok(boxes[1].querySelector('.badge').textContent.endsWith('Usage'), 'Low / Medium / High Usage');
  boxes[1].querySelector('.icon-button').click();
  assert.deepEqual(w.shownInfo, ['goal-api'], 'its ⓘ: the template\'s pop-up for that key');
});

test('the declared settings: a change takes effect straight away; Data Refresh off locks Live Data (shown Off / none)', async () => {
  const w = page();
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(Object.assign({ 'stake-bar': true }, LIVE)) });
  assert.deepEqual(JSON.parse(JSON.stringify(w.locks)), { 'live-commentary': 'unlocked', 'live-odds': 'unlocked', 'bet-windows': 'unlocked' });
  const changed = (key, value) => { const e = new w.Event('settings:changed'); e.detail = { key, value }; w.document.dispatchEvent(e); };
  changed('stake-bar', false);
  assert.ok($(w, 'navStake').classList.contains('d-none'), 'the Stake Bar hidden');
  changed('match-sounds', false);
  assert.equal(w.MATCH_ALERTS.sounds, false);
  changed('live-refresh', '0');
  assert.deepEqual(JSON.parse(JSON.stringify(w.locks)), { 'live-commentary': false, 'live-odds': false, 'bet-windows': [] });
  assert.match($(w, 'liveRefreshNote').textContent, /No live scores/);
  assert.match($(w, 'betWindowsNote').textContent, /while data refresh is off/);
  changed('live-refresh', '2');
  changed('live-odds', false);
  assert.deepEqual(JSON.parse(JSON.stringify(w.locks)), { 'live-commentary': 'unlocked', 'live-odds': 'unlocked', 'bet-windows': [] }, 'live odds off: no bet windows');
  assert.match($(w, 'betWindowsNote').textContent, /while live odds are off/);
});

test('Try them are the kit\'s buttons', async () => {
  const w = page();
  await settle();
  const tries = $(w, 'alertTests').querySelectorAll('button');
  assert.ok(tries.length >= 9);
  assert.ok(tries.every(b => b.classList.contains('btn-outline-theme') && b.classList.contains('btn-sm')));
});

test('the GOAL API box: how many more matches fit is Steward\'s count, and what Steward noticed goes under the bar', async () => {
  const w = page({
    '/api/football/live': { usage: { limit: '1000', remaining: '900' }, matchCost: { each: 72, left: 850, more: 11 }, tracked: [], fixtures: [] },
    '/api/allowances': [{ resource: 'goal-api', warnings: [{ text: 'GOAL API sent no usage headers lately', certain: false }] },
      { resource: 'odds-api', warnings: [] }] });
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  await settle(); await settle();
  const boxes = $(w, 'liveUsage').querySelectorAll('.ui-usage');
  assert.match(boxes[1].textContent, /11 more matches today/, 'Steward\'s level: 850 left at 72 a match');
  assert.ok(w.calls.some(c => c.url === '/api/allowances/goal-api/level?each=72&low=10&medium=5'));
  assert.match(boxes[1].textContent, /GOAL API sent no usage headers lately/);
  assert.doesNotMatch(boxes[0].textContent, /usage headers/);
});

test('the usage box prices each refresh from fresh: a teams list already saved still reads 6 calls (only the pop-up says 0)', async () => {
  const w = page();   // Steward's lists: 6 teams lists (none due now), 40 squads
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  for (let i = 0; i < 4; i++) await settle();
  const goal = $(w, 'liveUsage').querySelectorAll('.ui-usage')[1].textContent;
  assert.match(goal, /6 calls per teams refresh/);
  assert.doesNotMatch(goal, /\b0 calls per/);
  assert.ok(w.calls.some(c => c.url === '/api/allowances/actions/squads/confirmation?calls=all'), 'every call (from fresh), not what is due now');
  assert.ok(!w.calls.some(c => /\/(teams|fixtures|results|squads)\/confirmation\?units=/.test(c.url)), 'no counts from the page');
});

test('the usage boxes\' lines are Steward\'s (costs-from-steward): each refresh part, the odds, a followed match, and the badge by it', async () => {
  const w = page({
    '/api/football/live': { usage: { limit: '1000', remaining: '900' }, matchCost: { each: 170, left: 850, more: 5, refresh: 3 }, tracked: [], fixtures: [] },
    '/api/allowances/actions/*': stewardWith({ teams: 6, fixtures: 6, results: 6, squads: 75 }) });
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  for (let i = 0; i < 4; i++) await settle();
  const goal = $(w, 'liveUsage').querySelectorAll('.ui-usage')[1].textContent;
  assert.match(goal, /6 calls per teams refresh/);
  assert.match(goal, /75 calls \(max\) per squads refresh/, 'number first, as agreed');
  assert.match(goal, /6 calls per fixtures refresh.*6 calls per results refresh/);
  assert.match(goal, /(^|[^~])3 calls per data refresh \(170 per match\)/, 'Steward\'s refresh and match, like the odds\' bet window');
  assert.match(goal, /Medium Usage/, '1,000 a day covers about 5 matches at 170');
  const odds = $(w, 'liveUsage').querySelectorAll('.ui-usage')[0].textContent;
  assert.match(odds, /2 credits per match result refresh/, '1 competition: 2 credits');
  assert.ok(w.calls.some(c => c.url === '/api/allowances/actions/squads/confirmation?calls=all'), 'Steward asked for each part');
});

test('the four Refresh Matches rows name their part: the template makes each a link to its calls (call-breakdown)', async () => {
  const w = page({
    '/api/allowances/actions/*': stewardWith({ teams: 6, fixtures: 6, results: 18, squads: 3 }) });
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  for (let i = 0; i < 4; i++) await settle();
  const goal = $(w, 'liveUsage').querySelectorAll('.ui-usage')[1];
  assert.deepEqual(goal.querySelectorAll('a').map(a => a.textContent).slice(0, 4),
    ['6 calls per teams refresh', '3 calls (max) per squads refresh', '6 calls per fixtures refresh', '18 calls per results refresh']);
  // and a data refresh opens the calls one refresh of a game makes (live-refresh's list)
  const links = goal.querySelectorAll('a');
  assert.match(links[4].textContent, /per data refresh/);
  links[4].dispatchEvent(new w.Event('click'));
  await settle();
  assert.ok(w.calls.some(c => c.url === '/api/allowances/actions/live-refresh/calls'), 'its breakdown: Steward\'s list');
});

test('the Odds API rows name their action too: match result, extra markets and a bet window open their calls', async () => {
  const w = page();
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  for (let i = 0; i < 4; i++) await settle();
  const odds = $(w, 'liveUsage').querySelectorAll('.ui-usage')[0];
  const links = odds.querySelectorAll('a').map(a => a.textContent);
  assert.equal(links.length, 3);
  assert.match(links[0], /per match result refresh/);
  assert.match(links[1], /per extra markets refresh/);
  assert.match(links[2], /per bet window/);
});

test('the usage boxes draw Steward\'s answers: its bar line and warnings, and its level (usage-from-steward)', async () => {
  const reset = new Date(Date.now() + 3 * 3600000);
  const w = page({ '/api/allowances': [
    { resource: 'odds-api', unit: 'credits', limit: 500, spent: 150, remaining: 350, resetsAt: new Date(Date.now() + 20 * 86400000).toISOString(),
      mode: 'INDIVIDUAL', warnings: [{ text: 'At this rate it runs out around 24 Dec, 7 days before it resets.', certain: false }] },
    { resource: 'goal-api', unit: 'calls', limit: 1000, spent: 60, remaining: 940, resetsAt: reset.toISOString(), mode: 'INDIVIDUAL', warnings: [] }],
    '/api/football/live': { usage: { limit: '1000', remaining: '900' }, matchCost: { each: 170, left: 850, more: 5, refresh: 3 }, tracked: [], fixtures: [] } });
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  for (let i = 0; i < 5; i++) await settle();
  const boxes = $(w, 'liveUsage').querySelectorAll('.ui-usage');
  assert.match(boxes[0].textContent, /At this rate it runs out around 24 Dec, 7 days before it resets\./, 'Steward\'s warning under the bar');
  assert.ok(boxes[1].textContent.includes('60 of 1,000 calls used · 940 remaining · resets '
    + reset.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })), 'the bar line from Steward\'s numbers');
  const level = boxes[1].querySelectorAll('.badge').filter(b => /Usage$/.test(b.textContent))[0];
  assert.equal(level.textContent, 'Medium Usage', '1,000 a day covers 5 matches at 170');
  assert.equal(level.title, 'about 5 a day at 170 each', 'Steward\'s line as the tooltip');
  assert.ok(w.calls.some(c => c.url === '/api/allowances/goal-api/level?each=170&low=10&medium=5'));
});

test('every cost on the page is Steward\'s: rows from its calls lists, tile and note prices from /price', async () => {
  const w = page({ '/api/odds/cache/extra-markets': { skybet: ['btts', 'alternate_totals'] },
    '/api/settings': { odds: true, appSettings: APP(LIVE), refresh: { saved: true, matchResult: true, scope: 'favs', markets: ['btts'] } } });
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  for (let i = 0; i < 4; i++) await settle();
  const odds = $(w, 'liveUsage').querySelectorAll('.ui-usage')[0].textContent;
  assert.match(odds, /2 credits per match result refresh.*0 credits per extra markets refresh.*3 credits per bet window/, 'the lists\' totals');
  assert.match(odds, /\(6 per match\)/, 'Steward\'s list: a call per window picked (HT, 60), 3 credits each');
  const tile = $(w, 'refreshBox').textContent;
  assert.match(tile, /· 2 credits per competition/, 'Match Result: Steward\'s price of h2h and totals');
  assert.match(tile, /· 1 credit/, 'a market: Steward\'s price');
  assert.ok(w.calls.some(c => c.url === '/api/allowances/actions/extra-markets/price?markets=btts'));
  assert.ok(!w.calls.some(c => /odds\/price/.test(c.url)), 'the Match Result tile: a call of Steward\'s list, no markets known here');
  assert.ok(!w.calls.some(c => /\/actions\/(odds|extra-markets|bet-window)\/confirmation/.test(c.url)), 'no counts made by the page');
  assert.match($(w, 'liveCommentaryNote').textContent, /3 calls per refresh with it/);
});


// odds-key-optional: with no Odds API key the odds settings are off and say how to turn them on
test('no Odds API key: the bookmaker can\'t be picked, notes say why, the usage box says no key', async () => {
  const w = page({ '/api/settings': { odds: true, oddsKey: false, appSettings: APP(LIVE),
    refresh: { saved: true, matchResult: true, scope: 'favs', markets: [] } } });
  await settle();
  w.settingsLoaded({ odds: true, oddsKey: false, appSettings: APP(LIVE) });
  for (let i = 0; i < 4; i++) await settle();
  const tile = $(w, 'refreshBox');
  assert.match(tile.textContent, /Add a key for The Odds API in Settings to get odds/);
  const books = tile.querySelectorAll('input[name="bookmaker"]');
  assert.ok(books.length > 0 && books.every(i => i.disabled), 'no bookmaker to pick');
  assert.match($(w, 'liveUsage').querySelectorAll('.ui-usage')[0].textContent, /No key saved: odds are off\./);
  assert.match($(w, 'liveOddsNote').textContent, /No in-play odds while there's no Odds API key · 0 credits/);
});

// the usage boxes follow the API keys' order (the template lists required keys first: GOAL API, then The Odds API)
test('the usage boxes are in the API keys\' order', async () => {
  const w = page();
  w.Settings.keys = { 'goal-api': { name: 'goal-api', label: 'GOAL API' }, 'odds-api': { name: 'odds-api', label: 'The Odds API' } };
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  for (let i = 0; i < 4; i++) await settle();
  const boxes = $(w, 'liveUsage').querySelectorAll('.ui-usage');
  assert.match(boxes[0].textContent, /^GOAL API Usage/);
  assert.match(boxes[1].textContent, /^The Odds API Usage/);
});

// nothing followed live costs nothing: Data Refresh off is No Usage on GOAL API, odds off on The Odds API (not Low)
test('Data Refresh off and the bookmaker off: both usage boxes say No Usage', async () => {
  const off = Object.assign({}, LIVE, { 'live-refresh': '0' });
  const w = page({ '/api/settings': { odds: false, appSettings: APP(off), refresh: { saved: true, matchResult: true, scope: 'favs', markets: [] } } });
  await settle();
  w.settingsLoaded({ odds: false, appSettings: APP(off) });
  for (let i = 0; i < 4; i++) await settle();
  const levels = $(w, 'liveUsage').querySelectorAll('.ui-usage')
    .map(b => b.querySelectorAll('.badge').filter(x => /Usage$/.test(x.textContent)).map(x => x.textContent)[0]);
  assert.deepEqual(levels, ['No Usage', 'No Usage']);
});

// an "up to" from Steward's calls list reads number first, like squads: "45 credits (max) per extra markets refresh"
test('the extra markets row reads number first when Steward says up to', async () => {
  const lists = Object.assign({}, CALLS, { 'extra-markets': { action: 'extra-markets', due: 15, cost: 'up to 45 credits', amount: 45,
    calls: [{ order: 1, due: true, cost: 3, label: 'Liverpool v Tottenham Hotspur · Sat 19 Dec' }] } });
  const steward = url => /\/calls$/.test(url) ? lists[url.split('/')[4]] : STEWARD(url);
  const w = page({ '/api/allowances/actions/*': steward });
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  for (let i = 0; i < 4; i++) await settle();
  const odds = $(w, 'liveUsage').querySelectorAll('.ui-usage')[0].textContent;
  assert.match(odds, /45 credits \(max\) per extra markets refresh/);
  assert.doesNotMatch(odds, /up to/);
});

// the Data Refresh note follows Live Commentary: what a refresh reads, at Steward's price with or without it
test('the Data Refresh note says commentary and 3 calls with Live Commentary on, 2 without', async () => {
  const w = page();
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  for (let i = 0; i < 4; i++) await settle();
  assert.equal($(w, 'liveRefreshNote').textContent, 'Refreshes the live score, stats and commentary every 5 minutes · 3 calls per refresh');
  w.settingsLoaded({ odds: true, appSettings: APP(Object.assign({}, LIVE, { 'live-commentary': false })) });
  for (let i = 0; i < 4; i++) await settle();
  assert.equal($(w, 'liveRefreshNote').textContent, 'Refreshes the live score and stats every 5 minutes · 2 calls per refresh');
});
