// The Bets page (bets-page.js), built from the template's kit: its title and filters, a card per day with the bets
// in a table, and the Model Accuracy card. (The value check itself is tested in value-check.test.js: here it's stood in
// for, so these tests are about the page.)
const test = require('node:test');
const assert = require('node:assert/strict');
const { load, settle } = require('./load-scripts');

const HTML = '<div id="head"></div><div id="filters"></div><div id="list"></div><div id="accuracyCard"></div><span id="navStake"></span>';
const HOUR = 3600000;
const at = (hours) => new Date(Date.now() + hours * HOUR).toISOString();
const game = (id, hours, home, away) => ({ id: String(id), sportKey: 'soccer_epl', kickoffAt: at(hours), homeName: home,
  awayName: away, bookmakers: [], extrasFetchedAt: {}, homeTeamId: id * 10, awayTeamId: id * 10 + 1 });

/** The page with these games, each with one recommended bet (a Draw at 7/2), unless worth = false. */
function page(games, opts) {
  opts = opts || {};
  const w = load(['football-data.js', 'value-check.js', 'value-check-card.js', 'prediction-log.js', 'match-stats.js', 'favourites.js', 'bets-page.js'], { html: HTML, routes: {
    '/api/football/tournaments': { data: { items: [{ name: 'epl', key: 'soccer_epl', cached: true }] } },
    '/api/football/games/soccer_epl': { events: games, fetchedAt: null },
    '/api/football/teams/epl': { teams: games.flatMap(g => [{ id: g.homeTeamId, name: g.homeName }, { id: g.awayTeamId, name: g.awayName }]) },
    '/api/football/favourites': { teams: [] },
    '/api/predictions?pageIndex=1&itemsPerPage=500': { data: { items: [], totalItems: 0, itemsPerPage: 500, pageIndex: 1, totalPages: 1 } }
  } });
  // the value check, stood in for: one bet a game
  w.MatchStats.loadViews = () => Promise.resolve({ homeVenue: {}, awayVenue: {} });
  w.ValueCheck.analyse = () => opts.worth === false ? null : ({ level: { name: 'High' }, markets: [],
    rows: [{ name: 'Draw', price: 4.5, fair: 0.22, ours: 0.3, tag: 'Outsider', verdict: 'Good Value', ret: 22.5 }] });
  w.ValueCheck.recommend = list => list;
  w.ValueCheck.log = () => {};
  w.ValueCheck.record = () => ({});
  if (opts.report) w.ValueCheck.report = () => opts.report;
  return w;
}
const $ = (w, id) => w.document.getElementById(id);

test('the page: its title, then the competition and ★ Favourites filters', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool')]);
  await settle(); await settle();
  assert.equal(w.document.querySelector('.page-head h1').textContent, 'Recommended Bets');
  assert.deepEqual($(w, 'filterComp').querySelectorAll('option').map(o => o.textContent), ['All competitions', 'Premier League']);
  assert.deepEqual($(w, 'filters').querySelectorAll('label').map(l => l.textContent), ['★ Favourites']);
});

test('a card per day: the bets in the kit\'s table, its sources in the footer, a row opens the match', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool')]);
  await settle(); await settle();
  const card = $(w, 'list').querySelector('.card');
  assert.strictEqual(card.getAttribute('data-ui'), 'Card Table', 'a Card Table (the template), not a Card with a table put in it');
  assert.match(card.querySelector('.card-header').textContent, /day \d+ /);
  assert.deepEqual(card.querySelectorAll('th').map(th => th.textContent),
    ['', 'Time', 'Event', 'Bet', 'Suggested Stake', 'Odds', 'Chance', 'Verdict']);
  assert.deepEqual(card.querySelectorAll('col').map(c => c.style.width || 'auto'),
    ['1.5rem', '3.5rem', 'auto', '10rem', '7.25rem', '5.5rem', '6rem', '7rem'], 'the same widths every day');
  const row = card.querySelector('tbody tr');
  assert.match(row.textContent, /Everton.*v.*Liverpool.*Football · Premier League.*Draw.*Match Result/);
  assert.equal(card.querySelector('.card-footer').textContent, 'Source: the-odds-api.com · goal-api.com');
  row.click();
  assert.equal(w.location.href, '/football/match/1');
});

test('nothing worth a bet: the card says No Bets', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool')], { worth: false });
  await settle(); await settle();
  assert.match($(w, 'list').querySelector('.ui-empty').textContent, /^No Bets/);
});

test('Model Accuracy: a Card Table, a tab each (Match Result, Calibration, Recommended Bets); its note and model version in the footer; nothing logged says so', async () => {
  const w = page([]);
  await settle();
  const card = $(w, 'accuracy');
  assert.equal(card.getAttribute('data-ui'), 'Card Table', 'the template, not a Card with tables put in it');
  assert.equal(card.querySelector('.card-header .ui-title').textContent, 'Model Accuracy');
  assert.deepEqual(card.querySelectorAll('.card-header .nav-link').map(b => b.textContent), ['Match Result', 'Calibration', 'Recommended Bets']);
  assert.match(card.querySelector('.card-footer').textContent, /Model version \d{4}-\d\d-\d\d$/);
  assert.match(card.querySelector('.tab-pane').querySelector('.ui-empty').textContent, /^Nothing Logged Yet/);
});

test('Model Accuracy with results: Match Result and Calibration tables, and the Recommended Bets\' profit', async () => {
  const report = { pending: 0,
    points: [{ point: 'PRE', games: 12, right: 0.5, bookRight: 0.42, logLoss: 0.98, bookLogLoss: 1.01 }],
    calibration: [{ from: 0.4, to: 0.5, n: 20, said: 0.45, happened: 0.5 }],
    bets: { n: 4, won: 2, profit: 1.5, unsettled: 0 } };
  const w = page([], { report });
  await settle();
  const card = $(w, 'accuracy'), panes = card.querySelectorAll('.tab-pane');
  const first = panes[0].querySelector('tbody tr').querySelectorAll('td').map(td => td.textContent);
  assert.deepEqual(first, ['Pre-Match', '12', '50%', '42%', '0.980', '1.010', 'Ours better']);
  const tab = name => card.querySelectorAll('.card-header .nav-link').find(b => b.textContent === name);
  tab('Calibration').click();
  await settle();
  assert.deepEqual(panes[1].querySelector('tbody tr').querySelectorAll('td').map(td => td.textContent), ['40–50%', '20', '45%', '50%']);
  tab('Recommended Bets').click();
  await settle();
  assert.deepEqual(panes[2].querySelector('tbody tr').querySelectorAll('td').map(td => td.textContent), ['4', '2', '+£1.50', '+38%', '0']);
});

test('Horse Racing: the kit\'s page title and a Coming Soon card', () => {
  const w = load(['football-data.js', 'horse-racing-page.js'], { html: '<div id="page"></div><span id="navStake"></span>' });
  assert.equal(w.document.querySelector('.page-head h1').textContent, 'Horse Racing');
  assert.match(w.document.querySelector('.card .ui-empty').textContent, /^Coming SoonToday's UK and Irish races/);
});
