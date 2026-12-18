// The Football page (football-page.js): the match list (status, scores), the empty page, and the Refresh Matches /
// Refresh Odds pop-ups with their usage box and cost boxes.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load, settle, plain } = require('./load-scripts');

// football.html's elements that the script uses
// (the page is built from the template's kit: its title and buttons, the filters, a card per day)
const HTML = '<div id="head"></div><div id="filters"></div><div id="list"></div><span id="navStake"></span>';

const HOUR = 3600000;
const at = (hours) => new Date(Date.now() + hours * HOUR).toISOString();

function game(id, hours, home, away, extra) {
  return Object.assign({ id: String(id), sportKey: 'soccer_epl', kickoffAt: at(hours), homeName: home, awayName: away,
    bookmakers: [], extrasFetchedAt: {}, homeTeamId: id * 10, awayTeamId: id * 10 + 1 }, extra || {});
}

/** The page with these games saved for the Premier League (none: nothing saved yet), plus any routes. */
function page(games, routes, storage, showCosts) {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'favourites.js', 'guide.js', 'football-page.js'], { html: HTML,
    before: win => { win.SHOW_API_COSTS = !!showCosts; }, routes: Object.assign({
    '/api/football/tournaments': { data: { items: [{ name: 'epl', key: 'soccer_epl', cached: games.length > 0 }] } },
    '/api/football/games/soccer_epl': { events: games, fetchedAt: null },
    '/api/football/teams/epl': { teams: [] },
    '/api/football/live': { usage: { limit: '1000', remaining: '583', reset: '1795910400' }, tracked: [], fixtures: [] },
    '/api/football/favourites': { teams: [] },
    '/api/settings': { odds: true, refresh: { saved: true, matchResult: true, scope: 'off', markets: [] } }
  }, routes || {}), storage: Object.assign({ 'ui.footballPhases': '["pre","live","post"]' }, storage || {}) });
  return w;
}
const $ = (w, id) => w.document.getElementById(id);
const rows = (w) => $(w, 'list').querySelectorAll('tbody tr');
const cells = (tr) => tr.querySelectorAll('td').map(td => td.textContent);
// the Refresh pop-up (the kit's UI.confirm): its usage box, its boxes, the note by the buttons, Refresh
const usageText = (w) => w.popUp().querySelector('.ui-usage').textContent;
const boxTexts = (w) => w.popUp().querySelectorAll('.col-md-6').map(c => c.children[0].textContent);
const foot = (w) => { const n = w.popUp().querySelector('.ui-modal-note'); return n ? n.textContent : ''; };
const okBtn = (w) => w.popUp().querySelectorAll('.modal-footer button')[1];
const title = (w) => w.popUp().querySelector('.modal-title').textContent;

test('nothing saved: "No Upcoming Matches", and its button opens Refresh Matches without calling GOAL API', async () => {
  const w = page([], stewardRoutes({ parts: PARTS(6, 0, 6, 18), historyLeagues: [] }));
  await settle();
  const none = $(w, 'list').querySelector('.ui-empty');
  assert.match(none.textContent, /^No Upcoming MatchesRefresh Matches fetches the upcoming matches\./);
  const btn = none.querySelector('button');
  assert.equal(btn.textContent, 'Refresh Matches');
  btn.click();
  await settle(); await settle();
  assert.equal(title(w), 'Refresh Matches', 'the same pop-up as the button');
  assert.ok(!w.calls.some(c => c.method === 'POST' && /stats\/refresh/.test(c.url)), 'opening the pop-up starts nothing (asking Steward the cost spends nothing)');
});

test('the list: Status is the last column; not started is Pre-Match, finished shows FT and its saved score', async () => {
  const w = page([game(1, -5, 'Arsenal', 'Chelsea', { result: '2–1' }), game(2, 20, 'Everton', 'Liverpool')]);
  await settle();
  const head = $(w, 'list').querySelector('thead tr').querySelectorAll('th').map(th => th.textContent);
  assert.deepEqual(head, ['', 'Time', 'Competition', 'Match', 'Home', 'Draw', 'Away', 'Status']);
  const [done, soon] = rows(w).map(cells);
  assert.match(done[3], /Arsenal.*v.*Chelsea/);
  assert.equal(done[7], 'FT2–1');
  assert.match(soon[3], /Everton.*v.*Liverpool/);
  assert.equal(soon[7], 'Pre-Match');
});

test('a finished game has no Home / Draw / Away prices in the list (the markets are closed); a game to come has them', async () => {
  const h2h = (h, d, a) => [{ key: 'skybet', title: 'Sky Bet', markets: [{ key: 'h2h', prices: [
    { name: 'Arsenal', price: h }, { name: 'Draw', price: d }, { name: 'Chelsea', price: a }] }] }];
  const w = page([game(1, -5, 'Arsenal', 'Chelsea', { result: '2–1', bookmakers: h2h(2.1, 3.4, 3.6) }),
    game(2, 20, 'Arsenal', 'Chelsea', { bookmakers: h2h(2.1, 3.4, 3.6) })]);
  await settle();
  const [done, soon] = rows(w).map(cells);
  assert.deepEqual(done.slice(4, 7), ['', '', ''], 'FT: no prices');
  assert.ok(soon.slice(4, 7).every(c => c !== ''), 'to come: prices');
});

test('GOAL API stuck "live" hours after a game: the list shows FT and its last score (like the match page)', async () => {
  const fx = { id: 'g1', gameId: '1', home: 'Crystal Palace', away: 'Hull', kickoff: at(-4.5), status: 'LIVE', live: true,
    elapsed: '90', extra: '34', minute: '90+', period: 'SECOND_HALF', homeScore: '2', awayScore: '3' };
  const w = page([game(1, -4.5, 'Crystal Palace', 'Hull')], { '/api/football/live': { usage: {}, tracked: [], fixtures: [fx] } });
  await settle();
  const status = rows(w)[0].querySelectorAll('td')[7];
  assert.equal(status.textContent, 'FT2–3');
  assert.match(status.querySelectorAll('span').find(x => x.title).title, /hasn't marked this game finished/);
});

test('the list labels a followed game Watching only while it\'s being played (not before kick-off, not after)', async () => {
  const fx = { id: 'g1', gameId: '1', home: 'Coventry', away: 'Ipswich', kickoff: at(-0.3), status: 'LIVE', live: true,
    elapsed: '18', minute: '18', homeScore: '0', awayScore: '0', updatedAt: new Date().toISOString() };
  const w = page([game(1, -0.3, 'Coventry City', 'Ipswich Town'), game(2, 2, 'Arsenal', 'Leeds'), game(3, 48, 'Spurs', 'Fulham')],
    { '/api/football/live': { usage: {}, tracked: ['g1'], fixtures: [fx], following: [{ gameId: '3' }] } });
  await settle();
  const names = rows(w).map(tr => tr.textContent);
  const tagOf = name => { const t = rows(w)[names.findIndex(x => x.includes(name))].querySelector('.following-live'); return t && t.textContent; };
  assert.equal(tagOf('Coventry'), 'Watching', 'followed and being played');
  assert.equal(tagOf('Spurs'), null, 'followed, not kicked off yet: no label');
  assert.equal(tagOf('Arsenal'), null);
  // followed, now finished: no label
  const done = Object.assign({}, fx, { status: 'FINISHED', homeScore: '2', awayScore: '1' });
  const w2 = page([game(1, -2.5, 'Coventry City', 'Ipswich Town')], { '/api/football/live': { usage: {}, tracked: ['g1'], fixtures: [done] } });
  await settle();
  assert.equal(rows(w2)[0].querySelector('.following-live'), null);
});

test('the Watching button beside ★ Favourites lists only the games followed live (remembered)', async () => {
  const fx = { id: 'g1', gameId: '1', home: 'Coventry', away: 'Ipswich', kickoff: at(-0.3), status: 'LIVE', live: true,
    elapsed: '18', minute: '18', homeScore: '0', awayScore: '0', updatedAt: new Date().toISOString() };
  const w = page([game(1, -0.3, 'Coventry City', 'Ipswich Town'), game(2, 2, 'Arsenal', 'Leeds'), game(3, 48, 'Spurs', 'Fulham')],
    { '/api/football/live': { usage: {}, tracked: ['g1'], fixtures: [fx], following: [{ gameId: '3' }] } },
    { 'ui.footballWatching': '["watch"]', 'ui.footballPhases': '["pre","live","post"]' });
  await settle();
  const names = rows(w).map(tr => tr.textContent);
  assert.equal(names.length, 2, 'only the two followed');
  assert.ok(names.some(t => t.includes('Coventry')) && names.some(t => t.includes('Spurs')));
  assert.ok(w.document.getElementById('filters').querySelectorAll('label').some(l => l.textContent === 'Watching'));
  // none followed: says how to follow one
  const none = page([game(2, 2, 'Arsenal', 'Leeds')], {}, { 'ui.footballWatching': '["watch"]', 'ui.footballPhases': '["pre","live","post"]' });
  await settle();
  assert.match($(none, 'list').querySelector('.ui-empty').textContent, /^Not Watching Any GamesOpen a match and press ▶ on its Live card/);
});

test('a finished game without a saved score yet shows FT from the clock, a dash for the score, and how to get it', async () => {
  const w = page([game(1, -5, 'Arsenal', 'Chelsea')]);
  await settle();
  assert.equal(cells(rows(w)[0])[7], 'FT–', 'not a bare FT that looks like a missing score');
  const ft = rows(w)[0].children[7].querySelectorAll('span').find(x => x.title);
  assert.equal(ft && ft.title, 'Score not saved yet: run Refresh Matches.');
});

// Steward's answers as the template gives them (/api/allowances/actions/{action}/estimate, POST /api/allowances/estimate): GOAL API 583 remaining of 1,000
const USAGE = { resource: 'goal-api', label: 'GOAL API', unit: 'calls', limit: 1000, spent: 417, remaining: 583, reserve: 50 };
const calls = n => n + (n === 1 ? ' call' : ' calls');
/** One part's offer: All, "6 calls · 533 remaining" ("up to" for squads and history, which can be cut down). */
const actionOf = url => decodeURIComponent(url.split('?')[0].split('/')[4]);   // /api/allowances/actions/{action}/estimate
// counts: Steward's calls lists, part by part (what calls=due prices); the page sends no counts of its own
const oneOffer = (url, counts) => {
  const q = new URLSearchParams(url.split('?')[1]), upTo = /squads|history/.test(actionOf(url));
  const n = q.has('calls') ? (counts || {})[actionOf(url)] || 0 : +q.get('units');
  return { ask: false, why: null, usage: USAGE,
    choices: [{ kind: 'ALL', units: n, cost: n, affordable: true, text: (upTo ? 'up to ' : '') + calls(n) + ' · 533 remaining', parts: [] }] };
};
const PARTS = (teams, squads, fixtures, results) => [{ action: 'teams', units: teams }, { action: 'fixtures', units: fixtures },
  { action: 'results', units: results }, { action: 'squads', units: squads }];
/** A plan's offer: All of these parts, or (doesn't fit) What Fits with these parts and Not Now. */
const planOffer = (parts, fits) => fits === undefined
  ? { ask: false, why: null, usage: USAGE, choices: [{ kind: 'ALL', units: 0, cost: 25, affordable: true, text: '25 calls · fits', parts }] }
  : { ask: true, why: '87 calls needed, 60 remaining', usage: USAGE,
      choices: [{ kind: 'WHAT_FITS', units: 0, cost: 60, affordable: true, text: '60 calls · squads 48 of the 75', parts: fits },
                { kind: 'NOT_NOW', units: 0, cost: 0, affordable: true, text: 'Not now: starts again at 00:00 UTC', parts: [] }] };
// est.parts: here, what Steward's calls lists hold (the page reads only est's History)
const stewardRoutes = (est, plan, history) => {
  const counts = {};
  (est.parts || []).forEach(p => { counts[p.action] = p.units; });
  return {
    '/api/football/stats/refresh': { running: false, done: 0, total: 0 },
    '/api/football/stats/estimate': est,
    'POST /api/allowances/estimate': plan || planOffer(est.parts),
    '/api/allowances/actions/*': url => /\/calls$/.test(url.split('?')[0]) ? { action: actionOf(url), amount: counts[actionOf(url)] || 0 }
      : /\/actions\/history\//.test(url) && history ? history : oneOffer(url, counts)
  };
};

test('Refresh Matches pop-up: Steward\'s usage box and choices, and each box with Steward\'s line for it', async () => {
  const est = { parts: PARTS(6, 2, 6, 11), historyLeagues: [] };
  const w = page([game(1, 20, 'Everton', 'Liverpool')], stewardRoutes(est));
  await settle();
  $(w, 'refreshStats').click();
  await settle(); await settle();
  assert.match(usageText(w), /^GOAL API/);
  assert.match(usageText(w), /417 of 1000 calls used · 583 remaining/);
  // in order: Teams, Squads, Fixtures, Results; the names and words agreed on; the cost beside the name is Steward's
  assert.deepEqual(boxTexts(w), ['Teams6 callsFetches the teams in each competition.',
    "Squads2 calls (max)Fetches each upcoming team's player stats.",
    'Fixtures6 callsFetches the fixtures in each competition for the next 30 days.',
    'Results11 callsFetches match results, league tables and top scorers.']);
  const plan = w.calls.find(c => c.method === 'POST' && c.url === '/api/allowances/estimate');
  assert.deepEqual(JSON.parse(plan.body), [{ action: 'teams' }, { action: 'fixtures' }, { action: 'results' }, { action: 'squads' }],
    'the plan priced by Steward from its own lists: no counts from the page');
  assert.ok(w.calls.some(c => c.url === '/api/allowances/actions/squads/estimate?calls=due'), 'each box: Steward\'s list');
  const choices = w.popUp().querySelectorAll('input[type=radio]').map(r => r.closest('label').textContent);
  assert.deepEqual(choices, ['All25 calls · fits'], 'it fits: All, shown every time');
  assert.equal(w.popUp().querySelectorAll('input[type=checkbox]').length, 0, 'no History to offer: no tick boxes');
  okBtn(w).click();
  await settle();
  assert.ok(w.calls.some(c => c.method === 'POST' && c.url === '/api/football/stats/refresh'), 'All: everything that\'s due');
});

test('Refresh Matches pop-up: when it doesn\'t all fit, What Fits runs the squads that fit (soonest games first); Not Now runs nothing', async () => {
  const est = { parts: PARTS(0, 75, 6, 6), historyLeagues: [] };
  const fits = [{ action: 'teams', units: 0 }, { action: 'fixtures', units: 6 }, { action: 'results', units: 6 }, { action: 'squads', units: 48 }];
  const w = page([game(1, 20, 'Everton', 'Liverpool')], stewardRoutes(est, planOffer(est.parts, fits)));
  await settle();
  $(w, 'refreshStats').click();
  await settle(); await settle();
  assert.match(w.popUp().textContent, /87 calls needed, 60 remaining/, 'Steward\'s why');
  const radios = w.popUp().querySelectorAll('input[type=radio]');
  assert.deepEqual(radios.map(r => r.closest('label').textContent), ['What Fits60 calls · squads 48 of the 75', 'Not NowNot now: starts again at 00:00 UTC']);
  okBtn(w).click();
  await settle();
  assert.ok(w.calls.some(c => c.method === 'POST' && c.url === '/api/football/stats/refresh?squadsLimit=48'), 'the 48 that fit');

  const w2 = page([game(1, 20, 'Everton', 'Liverpool')], stewardRoutes(est, planOffer(est.parts, fits)));
  await settle();
  $(w2, 'refreshStats').click();
  await settle(); await settle();
  const notNow = w2.popUp().querySelectorAll('input[type=radio]')[1];
  notNow.checked = true; notNow.dispatchEvent(new w2.Event('change'));
  okBtn(w2).click();
  await settle();
  assert.ok(!w2.calls.some(c => c.method === 'POST' && /stats\/refresh/.test(c.url)), 'Not Now: nothing fetched');
});

test('spec 001: Refresh Matches offers History (last season), with Steward\'s line and its calls per league; off unless ticked', async () => {
  const est = { parts: PARTS(0, 0, 3, 9), historyCalls: 11, reserveCalls: 50,
    historyLeagues: [{ code: 'PL', name: 'Premier League', calls: 4, done: false }, { code: 'EL1', name: 'League One', calls: 7, done: false },
                     { code: 'CL', name: 'UEFA Champions League', calls: 0, done: true }] };
  const w = page([game(1, 20, 'Everton', 'Liverpool')], stewardRoutes(est));
  await settle();
  $(w, 'refreshStats').click();
  await settle(); await settle();
  const tick = w.popUp().querySelector('#historyTick');
  assert.ok(tick, 'a History tick box');
  assert.equal(tick.checked, false, 'off unless ticked');
  const tile = tick.closest('label').textContent;
  assert.match(tile, /^History11 calls \(max\)/);
  assert.match(tile, /Premier League \(4 calls\), League One \(7 calls\)\. Once a season\./);
  assert.doesNotMatch(tile, /Champions League/, 'a league already fetched isn\'t listed');
  okBtn(w).click();
  await settle();
  assert.ok(w.calls.some(c => c.method === 'POST' && c.url === '/api/football/stats/refresh'), 'untouched: no history asked for');

  const w2 = page([game(1, 20, 'Everton', 'Liverpool')], stewardRoutes(est));
  await settle();
  $(w2, 'refreshStats').click();
  await settle(); await settle();
  const t2 = w2.popUp().querySelector('#historyTick');
  t2.checked = true;
  t2.dispatchEvent(new w2.Event('change'));
  okBtn(w2).click();
  await settle();
  assert.ok(w2.calls.some(c => c.method === 'POST' && c.url === '/api/football/stats/refresh?history=true'));
});

test('spec 001: History is greyed out when Steward says it doesn\'t fit (optional work), and gone once fetched', async () => {
  const est = { parts: PARTS(0, 0, 1, 3), historyCalls: 4, reserveCalls: 50,
    historyLeagues: [{ code: 'PL', name: 'Premier League', calls: 4, done: false }] };
  const no = { ask: true, why: 'up to 4 calls needed, 0 remaining for optional work', usage: USAGE,
    choices: [{ kind: 'NOT_NOW', units: 0, cost: 0, affordable: true, text: 'Not now: starts again at 00:00 UTC', parts: [] }] };
  const w = page([game(1, 20, 'Everton', 'Liverpool')], stewardRoutes(est, null, no));
  await settle();
  $(w, 'refreshStats').click();
  await settle(); await settle();
  const tick = w.popUp().querySelector('#historyTick');
  assert.equal(tick.disabled, true);
  assert.match(tick.closest('label').textContent, /Not enough calls left today: up to 4 calls needed, 0 remaining for optional work/);

  const done = Object.assign({}, est, { historyLeagues: [{ code: 'PL', name: 'Premier League', calls: 0, done: true }], historyCalls: 0 });
  const w2 = page([game(1, 20, 'Everton', 'Liverpool')], stewardRoutes(done));
  await settle();
  $(w2, 'refreshStats').click();
  await settle(); await settle();
  assert.equal(w2.popUp().querySelector('#historyTick'), null, 'nothing left to fetch: no tick box');
});

test('Refresh Matches: when the run finishes the list reloads, so the new matches show', async () => {
  const w = page([], {
    ...stewardRoutes({ parts: PARTS(6, 80, 6, 18), historyLeagues: [] }),
    'POST /api/football/stats/refresh': { running: true, done: 3, total: 12 },
    '/api/football/stats/refresh': { running: false, done: 12, total: 12, errors: [] }
  });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const before = w.calls.filter(c => c.url === '/api/football/tournaments').length;
  okBtn(w).click();
  await settle();
  assert.match(w.progressed.stats, /^Refreshing matches from GOAL API: 3 of ~12 calls/, 'the blue Steps pop-up');
  assert.deepEqual(plain(w.progressedDone.stats), [3, 12], 'its bar a quarter full');
  assert.equal($(w, 'refreshStats').disabled, true, 'Refresh Matches is busy while it runs');
  w.tick();   // the page's next poll (every 2 s while it runs): finished
  await settle();
  assert.ok(w.calls.filter(c => c.url === '/api/football/tournaments').length > before, 'reloaded after the refresh');
  assert.ok(w.notes.some(x => /Matches refreshed/.test(x.message)));
  assert.equal(w.progressed.stats, null, 'the progress pop-up closes');
  assert.equal($(w, 'refreshStats').disabled, false, 'and free again');
});

const ODDS_USAGE = { resource: 'odds-api', label: 'The Odds API', unit: 'credits', limit: 500, spent: 150, remaining: 350, reserve: 20 };
// Steward's offer: for units, or (calls=due) from its calls list's amount (amounts: the lists' totals)
const oddsOffer = (url, amounts) => {
  const q = new URLSearchParams(url.split('?')[1]), upTo = actionOf(url) === 'extra-markets';
  const n = q.has('calls') ? (amounts || {})[actionOf(url)] || 0 : +q.get('units');
  return { ask: false, why: null, usage: ODDS_USAGE,
    choices: [{ kind: 'ALL', units: n, cost: n, affordable: true, text: (upTo ? 'up to ' : '') + n + (n === 1 ? ' credit' : ' credits') + ' · 330 remaining', parts: [] }] };
};
// calls: Steward's calls lists of what the server fetches (due, and their total: 2 a competition, a credit per market)
const oddsRoutes = (settings, extra, plan, calls = { odds: 1, extra: 1 }) => {
  const amounts = { odds: 2 * calls.odds, 'extra-markets': calls.extra * ((settings.refresh && settings.refresh.markets) || []).length };
  return {
  '/api/allowances/actions/odds/calls': { action: 'odds', due: calls.odds, total: calls.odds, amount: amounts.odds, calls: [] },
  '/api/allowances/actions/extra-markets/calls': { action: 'extra-markets', due: calls.extra, total: calls.extra,
    amount: amounts['extra-markets'], calls: [] },
  '/api/odds/cache/extra-markets': extra, '/api/settings': settings,
  '/api/football/favourites': { teams: [{ name: 'Everton', shortName: 'Everton' }] },
  'POST /api/allowances/estimate': (url, opts) => plan || { ask: false, why: null, usage: ODDS_USAGE,
    // as Steward answers: each part with its units (a part priced from its list: the list's credits)
    choices: [{ kind: 'ALL', units: 0, cost: 4, affordable: true, text: '4 credits · fits', parts: JSON.parse(opts.body)
      .map(p => ({ action: p.action, units: p.units != null ? p.units : amounts[p.action] })) }] },
  '/api/allowances/actions/*': url => oddsOffer(url, amounts)
  };
};

test('Refresh Odds pop-up: Steward\'s usage box and choices, Match Result and Extra Markets with Steward\'s lines, the Settings link', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool'), game(2, 30, 'Arsenal', 'Chelsea')], oddsRoutes(
    { odds: true, refresh: { saved: true, matchResult: true, scope: 'favs', markets: ['btts', 'alternate_totals'] } },
    { skybet: ['btts', 'alternate_totals'] }));
  await settle();
  $(w, 'refresh').click();
  await settle(); await settle();
  assert.match(usageText(w), /^The Odds API/);
  assert.match(usageText(w), /150 of 500 credits used · 350 remaining/);
  const plan = JSON.parse(w.calls.find(c => c.method === 'POST' && c.url === '/api/allowances/estimate').body);
  // no units: Steward prices its own lists (2 credits: 1 competition with games; 2 markets x Everton's match)
  assert.deepEqual(plan, [{ action: 'odds' }, { action: 'extra-markets' }]);
  assert.ok(w.calls.some(c => c.url === '/api/allowances/actions/odds/estimate?calls=due'), 'each box: Steward\'s list');
  const boxes = boxTexts(w);
  assert.match(boxes[0], /^Match Result2 credits.*from Sky Bet, for every match\./);
  assert.match(boxes[1], /^Extra Markets2 credits \(max\)/);
  assert.equal(foot(w), 'Change these in Settings');
  assert.deepEqual(w.popUp().querySelectorAll('input[type=radio]').map(r => r.closest('label').textContent), ['All4 credits · fits']);
});

test('Refresh Odds: Extra Markets only for favourite teams\' matches, also with the old "every match" setting; basic odds for all', async () => {
  const routes = oddsRoutes({ odds: true, refresh: { saved: true, matchResult: true, scope: 'all', markets: ['btts'] } }, { skybet: ['btts'] },
    null, { odds: 1, extra: 0 });   // the server lists no favourite's match
  routes['/api/football/favourites'] = { teams: [] };
  const w = page([game(1, 20, 'Everton', 'Liverpool'), game(2, 30, 'Arsenal', 'Chelsea')], routes);
  await settle();
  $(w, 'refresh').click();
  await settle(); await settle();
  assert.match(boxTexts(w)[0], /for every match\./, 'the match result: every match');
  const plan = JSON.parse(w.calls.find(c => c.method === 'POST' && c.url === '/api/allowances/estimate').body);
  assert.deepEqual(plan, [{ action: 'odds' }], 'no favourites: no match gets the extra markets');
});

test('Refresh Odds: nothing to fetch says so, and nothing opens or is asked', async () => {
  const w = page([], oddsRoutes({ odds: true, refresh: { saved: true, matchResult: false, scope: 'off', markets: [] } }, { skybet: [] }));
  await settle();
  $(w, 'refresh').click();
  await settle(); await settle();
  assert.equal(w.popUp(), null, 'no pop-up');
  assert.ok(w.notes.some(n => /Nothing to fetch/.test(n.message)), 'says so');
  assert.ok(!w.calls.some(c => /allowances\/offer/.test(c.url)), 'Steward isn\'t asked');
});

test('the Bookmaker set to Off in Settings disables Refresh Odds', async () => {
  const w = page([], { '/api/settings': { odds: false } });
  await settle();
  assert.equal($(w, 'refresh').disabled, true);
  assert.match($(w, 'refresh').title, /Bookmaker: Off/);
});

// odds-key-optional: no Odds API key, no odds; the button says how to turn them on
test('no Odds API key disables Refresh Odds with how to add one', async () => {
  const w = page([], { '/api/settings': { odds: true, oddsKey: false } });
  await settle();
  assert.equal($(w, 'refresh').disabled, true);
  assert.equal($(w, 'refresh').title, 'Add a key for The Odds API in Settings to get odds');
});

test('no Watch Live button: following a game and Post-Match are on its match page', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool')]);
  await settle();
  assert.equal($(w, 'liveBtn'), null);
});

// ---------------------------------------------------------------- built from the template's kit

test('the page: its title, then the filters with Guide, Favourites, Refresh Matches and Refresh Odds on the right of their line', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool')]);
  await settle();
  const head = w.document.querySelector('.page-head');
  assert.equal(head.querySelector('h1').textContent, 'Football Matches');
  assert.equal(head.querySelectorAll('button').length, 0, 'no buttons beside the title');
  const filters = $(w, 'filters');
  const right = $(w, 'guideBtn').parentNode;
  assert.equal(right.parentNode, $(w, 'filterComp').parentNode, 'the same line as the competitions drop-down');
  assert.ok(right.classList.contains('ms-auto'), 'on the right');
  assert.deepEqual(right.querySelectorAll('button').map(b => b.textContent), ['Guide', 'Favourites', 'Refresh Matches', 'Refresh Odds']);
  assert.deepEqual($(w, 'filterComp').querySelectorAll('option').map(o => o.textContent), ['All competitions', 'Premier League']);
  assert.deepEqual(filters.querySelectorAll('label').map(l => l.textContent), ['★ Favourites', 'Watching', 'Pre-Match', 'Live', 'Post-Match']);
});

test('a card per day: the day as its title, its matches in a table with the same column widths, a row opens the match', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool'), game(2, 50, 'Arsenal', 'Chelsea')]);
  await settle();
  const cards = $(w, 'list').querySelectorAll('.card');
  assert.ok(cards.every(c => c.getAttribute('data-ui') === 'Card Table'), 'each a Card Table (the template), not a Card with a table put in it');
  assert.equal(cards.length, 2, 'two days');
  assert.match(cards[0].querySelector('.card-header').textContent, /^[A-Z][a-z]+day \d+ [A-Z]/);
  const widths = c => c.querySelectorAll('col').map(x => x.style.width || 'auto');
  assert.deepEqual(widths(cards[0]), ['1.5rem', '3.5rem', '10rem', 'auto', '5.5rem', '5.5rem', '5.5rem', '6.5rem']);
  assert.deepEqual(widths(cards[1]), widths(cards[0]), 'the columns line up from one day to the next');
  rows(w)[1].click();
  assert.equal(w.location.href, '/football/match/2');
});

test('the filters: Post-Match off hides a finished game; the choice is remembered; old ticks move across once', async () => {
  const w = page([game(1, -5, 'Arsenal', 'Chelsea', { result: '2–1' }), game(2, 20, 'Everton', 'Liverpool')]);
  await settle();
  assert.equal(rows(w).length, 2);
  $(w, 'footballPhases-post').click();
  assert.equal(rows(w).length, 1, 'only the game to come');
  assert.equal(w.store['ui.footballPhases'], '["pre","live"]');
  // the ticks kept before the toggle ({filterPre, filterLive, filterPost})
  const old = page([game(1, -5, 'Arsenal', 'Chelsea', { result: '2–1' })], {}, { 'ui.footballPhases': undefined,
    listPhases: JSON.stringify({ filterPre: true, filterLive: false, filterPost: true }) });
  delete old.store['ui.footballPhases'];
  await settle();
  assert.equal(old.store.listPhases, undefined, 'the old key is gone');
  assert.equal($(old, 'footballPhases-post').checked, true);
  assert.equal($(old, 'footballPhases-live').checked, false);
});

test('★ Favourites with none picked says so, and its button opens Favourites', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool')], { '/api/football/favourites/options': { groups: [] } });
  await settle();
  $(w, 'footballFavs-fav').click();
  const none = $(w, 'list').querySelector('.ui-empty');
  assert.match(none.textContent, /^No Favourites YetPick your teams in Favourites\./);
  none.querySelector('button').click();
  assert.equal(title(w), 'Favourites');
});

test('Guide opens the guide to every badge: odds, chance and price verdict, in their colours', async () => {
  const w = page([]);
  await settle();
  $(w, 'guideBtn').click();
  assert.equal(title(w), 'Guide to Labels and Colours');
  assert.deepEqual(w.popUp().querySelectorAll('.ui-heading').map(h => h.textContent), ['Stake', 'Odds', 'Chance', 'Price Verdict']);
  assert.ok(w.popUp().querySelector('.badge.odds-very-good'));
  assert.ok(w.popUp().querySelector('.badge.chance-moonshot'));
});

test('Show API Costs: Refresh Matches and Refresh Odds carry Steward\'s price for their plans; off: nothing asked', async () => {
  const routes = Object.assign({}, stewardRoutes({ parts: PARTS(0, 2, 6, 11), historyLeagues: [] }),
    oddsRoutes({ odds: true, refresh: { saved: true, matchResult: true, scope: 'favs', markets: ['btts'] } }, { skybet: ['btts'] }));
  const plans = [];
  routes['POST /api/allowances/estimate'] = (url, opts) => {
    const parts = JSON.parse(opts.body); plans.push(parts.map(p => p.action).join(','));
    const odds = parts[0].action === 'odds';
    return { ask: false, why: null, usage: odds ? ODDS_USAGE : USAGE,
      choices: [{ kind: 'ALL', units: 0, cost: odds ? 3 : 19, affordable: true, text: odds ? '3 credits · fits' : '19 calls · fits', parts }] };
  };
  const w = page([game(1, 20, 'Everton', 'Liverpool')], routes, null, true);
  for (let i = 0; i < 4; i++) await settle();
  assert.equal($(w, 'refreshStats').getAttribute('data-cost-text'), '19 calls', 'the plan Refresh Matches would offer');
  assert.equal($(w, 'refresh').getAttribute('data-cost-text'), '3 credits', 'and Refresh Odds');
  assert.deepEqual(plans.sort(), ['odds,extra-markets', 'teams,fixtures,results,squads'], 'each priced as one plan');

  const off = page([game(1, 20, 'Everton', 'Liverpool')], routes, null, false);
  for (let i = 0; i < 4; i++) await settle();
  assert.equal($(off, 'refreshStats').getAttribute('data-cost-text'), null);
  assert.ok(!off.calls.some(c => /allowances\/offer/.test(c.url)), 'off: Steward isn\'t asked');
});

test('Refresh Odds: the server decides what to fetch; the page sends only the choice, no match ids or markets', async () => {
  const routes = oddsRoutes({ odds: true, refresh: { saved: true, matchResult: true, scope: 'favs', markets: ['btts'] } }, { skybet: ['btts'] },
    null, { odds: 1, extra: 3 });
  routes['/api/football/refresh-odds*'] = { results: [{ sport: 'soccer_epl', status: 'refreshed', events: 10, credits: 2 }],
    extras: [{ sport: 'soccer_epl', bookmaker: 'skybet', matches: 3, credits: 3, markets: { btts: 3 }, errors: 0 }] };
  const w = page([game(1, 20, 'Everton', 'Liverpool')], routes);
  await settle();
  $(w, 'refresh').click();
  await settle(); await settle();
  const plan = JSON.parse(w.calls.find(c => c.method === 'POST' && c.url === '/api/allowances/estimate').body);
  assert.deepEqual(plan, [{ action: 'odds' }, { action: 'extra-markets' }], 'priced by Steward from its lists: no counts');
  okBtn(w).click();
  for (let i = 0; i < 4; i++) await settle();
  const run = w.calls.find(c => c.method === 'POST' && /^\/api\/football\/refresh-odds/.test(c.url));
  assert.ok(run, 'Refresh Odds asked the server');
  assert.match(run.url, /\?matchResult=true&credits=3$/);
  assert.ok(!w.calls.some(c => /refresh-markets|ids=|markets=/.test(c.url)), 'no ids or markets from the page');
});

