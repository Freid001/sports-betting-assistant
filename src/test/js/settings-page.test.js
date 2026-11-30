// The betting app's parts of the Settings page (settings-page.js), from the template's kit: the APIs card (API Keys,
// Odds Data, Live Data tabs) and its footer's usage boxes (UI.usage). The template's own settings.js is stood in for
// (window.Settings): it's tested in the template.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load, settle } = require('./load-scripts');

const HTML = '<span id="navStake"></span><div id="apisCard"></div>' +
  '<div id="stakeBar"></div><div id="animations"></div><div id="sounds"></div><div id="alertTests"></div>';

function page(routes) {
  let onLoad = null;
  const shown = [];
  const w = load(['football-data.js', 'favourites.js', 'goal-alert.js', 'settings-page.js'], { html: HTML,
    before: win => {
      win.Settings = { keys: { 'odds-api': { name: 'odds-api', label: 'The Odds API' }, 'goal-api': { name: 'goal-api', label: 'GOAL API' } },
        keyValid: {}, onLoad: fn => { onLoad = fn; }, showInfo: k => shown.push(k.name),
        onOff: (id, on) => { win.document.getElementById(id).textContent = on ? 'On' : 'Off'; } };
    },
    routes: Object.assign({
      '/api/settings': { odds: true, liveRefresh: 5, liveCommentary: true, liveOdds: true, betWindows: ['HT', '60'],
        refresh: { saved: true, matchResult: true, scope: 'favs', markets: [] } },
      '/api/odds/cache/quota': { ok: true, remaining: '350', used: '150' },
      '/api/football/live': { usage: { limit: '1000', remaining: '900' }, tracked: [], fixtures: [] },
      '/api/odds/cache/tournaments': [{ name: 'epl' }],
      '/api/odds/cache/tournaments/all': [],
      '/api/odds/cache/extra-markets': { skybet: [] },
      '/api/football/tournaments': [],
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
  assert.deepEqual(card.querySelectorAll('.card-header .nav-link').map(t => t.textContent), ['API Keys', 'Odds Data', 'Live Data']);
  assert.equal($(w, 'keys').getAttribute('data-info'), 'app', 'so the template leaves the ⓘ off the key rows');
  assert.ok($(w, 'refreshBox') && $(w, 'liveUsage'));
  // Live Data: the kit's rows, each with its toggle and note
  assert.deepEqual($(w, 'liveData').querySelectorAll('.ui-rows tr').map(r => r.children[0].textContent),
    ['Data Refresh', 'Bet Windows', 'Live Odds', 'Live Commentary']);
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

test('Stake Bar, Animations and Sounds use the template\'s On | Off; Try them are the kit\'s buttons', async () => {
  const w = page();
  await settle();
  w.settingsLoaded({ stakeBar: false, animations: true, sounds: true });
  assert.equal($(w, 'stakeBar').textContent, 'Off');
  assert.equal($(w, 'animations').textContent, 'On');
  const tries = $(w, 'alertTests').querySelectorAll('button');
  assert.ok(tries.length >= 9);
  assert.ok(tries.every(b => b.classList.contains('btn-outline-theme') && b.classList.contains('btn-sm')));
});
