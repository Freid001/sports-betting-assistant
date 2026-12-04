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
      '/api/football/stats/estimate': { competitions: 1, squads: 0, players: 0, statsCalls: 3 }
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
  assert.match($(w, 'liveRefreshNote').textContent, /every 5 minutes · 2 calls per refresh/);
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
  assert.match(boxes[0].textContent, /150 of 500 credits used · 350 left · resets on the 1st/);
  assert.match(boxes[1].textContent, /100 of 1,000 calls used · 900 left/);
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
    '/api/allowances': { data: { items: [{ resource: 'goal-api', warnings: [{ text: 'GOAL API sent no usage headers lately', certain: false }] },
      { resource: 'odds-api', warnings: [] }] } } });
  await settle();
  w.settingsLoaded({ odds: true, appSettings: APP(LIVE) });
  await settle(); await settle();
  const boxes = $(w, 'liveUsage').querySelectorAll('.ui-usage');
  assert.match(boxes[1].textContent, /11 more matches today/);
  assert.match(boxes[1].textContent, /GOAL API sent no usage headers lately/);
  assert.doesNotMatch(boxes[0].textContent, /usage headers/);
});
