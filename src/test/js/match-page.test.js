// The match page (match-page.js) header and Recommended Bets: a finished game's saved score, and the note when
// there's little history behind the chances.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load, settle } = require('./load-scripts');

// football-match.html's elements that the scripts use (each in a card, as on the page)
const IDS = ['header', 'homeLogo', 'awayLogo', 'meta', 'teams', 'score', 'kickoff', 'timeline', 'notFound', 'highlights',
  'highlightsCard', 'prediction', 'predictionTabs', 'predictionTitle', 'markets', 'marketsNote', 'marketsTitle', 'bestBets',
  'liveStats', 'liveNote', 'checklist', 'players', 'commentary', 'commentaryNote', 'form', 'stats', 'discipline', 'h2h',
  'topScorers', 'topFoulers', 'topDefenders', 'testLiveOdds', 'marketModal', 'marketModalBody', 'marketModalTitle',
  'playerModal', 'playerModalBody', 'playerModalSub', 'playerModalTitle', 'navStake', 'keyPlayers', 'valueCheck', 'timelineFilter'];
const html = (id) => '<div id="page" data-match-id="' + id + '">' +
  IDS.map(x => '<div class="card"><div id="' + x + '"></div></div>').join('') + '</div>';

const HOUR = 3600000;
function game(extra) {
  return Object.assign({ id: '191', sport_key: 'soccer_england_league1', commence_time: new Date(Date.now() - 8 * HOUR).toISOString(),
    home_team: 'Milton Keynes Dons', away_team: 'Notts County', bookmakers: [], extras_fetched_at: {},
    home_team_id: 1, away_team_id: 2 }, extra || {});
}
function page(ev) {
  return load(['football-data.js', 'value-check.js', 'match-stats.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-page.js'], { html: html(ev.id), routes: {
      '/api/football/tournaments': [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }],
      '/api/football/games/soccer_england_league1': { events: [ev], fetchedAt: null },
      '/api/football/teams/england_league1': { teams: [] },
      '/api/football/live': { usage: {}, tracked: [], fixtures: [] }
    } });
}
const $ = (w, id) => w.document.getElementById(id);

test('a finished game shows its saved score and FT in the header, without Watch Live', async () => {
  const w = page(game({ result: '0–0' }));
  await settle();
  assert.equal($(w, 'teams').textContent, 'Milton Keynes Dons v Notts County');
  assert.equal($(w, 'score').textContent, '0–0');
  assert.ok(!$(w, 'score').classList.contains('d-none'));
  assert.match($(w, 'kickoff').textContent, /· FT$/);
});

test('a game not played yet shows no score', async () => {
  const w = page(game({ commence_time: new Date(Date.now() + 20 * HOUR).toISOString() }));
  await settle();
  assert.equal($(w, 'score').textContent, '');
  assert.ok($(w, 'score').classList.contains('d-none'));
});

test('an unknown match id says not found', async () => {
  const w = load(['football-data.js', 'value-check.js', 'match-stats.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-page.js'], { html: html('999'), routes: {
      '/api/football/tournaments': [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }],
      '/api/football/games/soccer_england_league1': { events: [game()], fetchedAt: null } } });
  await settle();
  assert.ok(!$(w, 'notFound').classList.contains('d-none'));
});

/** n finished games for a team (id), alternating home and away, 1-0 wins (or 0-1 losses). */
function results(id, n, lose) {
  const matches = [];
  for (let i = 0; i < n; i++) {
    const home = i % 2 === 0;
    matches.push({ id: id * 100 + i, status: 'FINISHED', utcDate: new Date(Date.now() - (i + 2) * 7 * 24 * HOUR).toISOString(),
      homeTeam: { id: home ? id : 99, name: home ? 'Us' : 'Them' }, awayTeam: { id: home ? 99 : id, name: home ? 'Them' : 'Us' },
      score: { fullTime: { home: home !== !!lose ? 1 : 0, away: home !== !!lose ? 0 : 1 }, halfTime: { home: 0, away: 0 } }, competition: { code: 'EL1' } });
  }
  return { matches };
}
function withHistory(n, noOdds) {
  const ev = noOdds ? game({ commence_time: new Date(Date.now() + 20 * HOUR).toISOString() }) : game({ commence_time: new Date(Date.now() + 20 * HOUR).toISOString(), bookmakers: [{ key: 'skybet', title: 'Sky Bet',
    markets: [{ key: 'h2h', outcomes: [{ name: 'Milton Keynes Dons', price: 2.5 }, { name: 'Draw', price: 3.2 }, { name: 'Notts County', price: 2.9 }] }] }] });
  return load(['football-data.js', 'value-check.js', 'match-stats.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-page.js'], { html: html(ev.id), routes: {
      '/api/football/tournaments': [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }],
      '/api/football/games/soccer_england_league1': { events: [ev], fetchedAt: null },
      '/api/football/teams/england_league1': { teams: [{ id: 1, name: 'Milton Keynes Dons' }, { id: 2, name: 'Notts County' }] },
      '/api/football/data/teams/1/matches': results(1, n), '/api/football/data/teams/2/matches': results(2, n, noOdds),
      '/api/football/live': { usage: {}, tracked: [], fixtures: [] }
    } });
}

test('little history (e.g. a Champions League club\'s few games): Recommended Bets says so and how it\'s handled', async () => {
  const w = withHistory(3);
  await settle(); await settle();
  const note = $(w, 'bestBets').querySelector('.alert');
  assert.ok(note, 'the note is shown');
  assert.match(note.textContent, /^Little history: 3 games each \(confidence Very Low\), so our stats move the bookmaker's chances by at most 2 points/);
});

test('enough history (8 home games for the home side, 8 away for the away side): no note', async () => {
  const w = withHistory(16);
  await settle(); await settle();
  assert.equal($(w, 'bestBets').querySelector('.alert'), null);
});

test('no odds saved yet: Team Profile\'s Goals tab still has Predicted Goals, with the better side in bold', async () => {
  const w = withHistory(16, true);
  await settle(); await settle();
  const rows = $(w, 'stats').querySelectorAll('tr');
  const predicted = rows.find(r => /Predicted Goals/.test(r.textContent));
  assert.ok(predicted, 'the Predicted Goals row');
  assert.ok(rows.some(r => r.querySelector('.fw-bold')), 'the better side of a row in bold');
  assert.equal($(w, 'bestBets').textContent, 'No odds to check yet.');
});
