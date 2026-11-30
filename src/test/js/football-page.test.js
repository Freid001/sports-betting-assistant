// The Football page (football-page.js): the match list (status, scores), the empty page, and the Refresh Matches /
// Refresh Odds pop-ups with their usage box and cost boxes.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load, settle } = require('./load-scripts');

// football.html's elements that the script uses
const HTML = '<select id="filterComp"><option value="">All competitions</option></select>' +
  '<input type="checkbox" id="filterFav"><input type="checkbox" id="filterPre" checked>' +
  '<input type="checkbox" id="filterLive" checked><input type="checkbox" id="filterPost" checked>' +
  '<button id="favBtn">Favourites</button><button id="refreshStats">Refresh Matches</button>' +
  '<button id="refresh">Refresh Odds</button>' +
  '<div id="confirmModal"><h2 id="confirmTitle"></h2><div id="confirmStatus"></div><div id="confirmBody"></div>' +
  '<span id="confirmFoot"></span><button id="confirmOk">Refresh</button></div>' +
  '<div id="favModal"></div><div id="list"></div><span id="navStake"></span>';

const HOUR = 3600000;
const at = (hours) => new Date(Date.now() + hours * HOUR).toISOString();

function game(id, hours, home, away, extra) {
  return Object.assign({ id: String(id), sport_key: 'soccer_epl', commence_time: at(hours), home_team: home, away_team: away,
    bookmakers: [], extras_fetched_at: {}, home_team_id: id * 10, away_team_id: id * 10 + 1 }, extra || {});
}

/** The page with these games saved for the Premier League (none: nothing saved yet), plus any routes. */
function page(games, routes) {
  const w = load(['football-data.js', 'live.js', 'favourites.js', 'football-page.js'], { html: HTML, routes: Object.assign({
    '/api/football/tournaments': [{ name: 'epl', key: 'soccer_epl', cached: games.length > 0 }],
    '/api/football/games/soccer_epl': { events: games, fetchedAt: null },
    '/api/football/teams/epl': { teams: [] },
    '/api/football/live': { usage: { limit: '1000', remaining: '583', reset: '1795910400' }, tracked: [], fixtures: [] },
    '/api/football/favourites': { teams: [] },
    '/api/settings': { odds: true, refresh: { saved: true, matchResult: true, scope: 'off', markets: [] } }
  }, routes || {}) });
  return w;
}
const $ = (w, id) => w.document.getElementById(id);
const rows = (w) => $(w, 'list').querySelectorAll('tbody tr');
const cells = (tr) => tr.querySelectorAll('td').map(td => td.textContent);

test('nothing saved: "No upcoming matches", and its link opens Refresh Matches without calling GOAL API', async () => {
  const w = page([]);
  await settle();
  assert.match($(w, 'list').textContent, /^No upcoming matches/);
  assert.match($(w, 'list').textContent, /Click refresh matches to fetch upcoming matches\./);
  const link = $(w, 'list').querySelector('a');
  assert.equal(link.textContent, 'refresh matches');
  link.click();
  await settle();
  assert.equal($(w, 'confirmTitle').textContent, 'Refresh Matches', 'the same pop-up as the button');
  assert.ok(!w.calls.some(c => c.method === 'POST'), 'opening the pop-up starts nothing');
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
  const h2h = (h, d, a) => [{ key: 'skybet', title: 'Sky Bet', markets: [{ key: 'h2h', outcomes: [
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
  assert.match(status.querySelector('span').title, /hasn't marked this game finished/);
});

test('a finished game without a saved score yet shows FT from the clock, with no score', async () => {
  const w = page([game(1, -5, 'Arsenal', 'Chelsea')]);
  await settle();
  assert.equal(cells(rows(w)[0])[7], 'FT');
});

test('Refresh Matches pop-up: the GOAL API usage box and each box\'s calls, added up in the bar', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool')], {
    '/api/football/stats/refresh': { running: false, done: 0, total: 0 },
    '/api/football/stats/estimate': { competitions: 6, active: 3, statsCalls: 11, squads: 0, players: 2, gamesKnown: true, calls: 25 }
  });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const status = $(w, 'confirmStatus').textContent;
  assert.match(status, /^GOAL APIFree plan/);
  assert.match(status, /417 of 1,000 calls used today · 583 left/);
  assert.match(status, /Estimated cost: 25 calls/);
  const boxes = $(w, 'confirmBody').querySelectorAll('.border').map(b => b.textContent);
  assert.equal(boxes.length, 4);
  // name, what it fetches, its cost; Squads include the missing players; nothing to untick
  // the cost beside the name (like Settings' Extra Markets), then what it fetches
  // in order: Teams, Squads, Fixtures, Results (an estimate without the teams/fixtures split: 1 each per competition)
  assert.equal(boxes[0], 'Teams6 callsFetches the teams in each competition.');
  assert.equal(boxes[1], "Squads2 callsFetches each upcoming team's player stats.");
  assert.equal(boxes[2], 'Fixtures6 callsFetches the fixtures in each competition for the next 30 days.');
  assert.match(boxes[3], /^Results11 calls/);
  // the names and words agreed on: Teams, Squads, Fixtures, Results (not "Match Results"; no "once a season")
  assert.deepEqual(boxes.map(b => b.replace(/(Up to )?\d+ calls?/, ' | ')), [
    'Teams | Fetches the teams in each competition.',
    "Squads | Fetches each upcoming team's player stats.",
    'Fixtures | Fetches the fixtures in each competition for the next 30 days.',
    'Results | Fetches match results, league tables and top scorers.']);
  assert.equal($(w, 'confirmBody').querySelectorAll('input[type=checkbox]').length, 0, 'everything is needed: no tick boxes');
  assert.equal($(w, 'confirmFoot').textContent, '', 'no note by the buttons');
});

test('Refresh Matches pop-up after Clear Data: squads and players are estimated', async () => {
  const w = page([], {
    '/api/football/stats/refresh': { running: false, done: 0, total: 0 },
    '/api/football/stats/estimate': { competitions: 6, active: 6, statsCalls: 18, squads: 80, players: 20, gamesKnown: false, calls: 130 }
  });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const boxes = $(w, 'confirmBody').querySelectorAll('.border').map(b => b.textContent);
  // nothing known yet: the most each can cost
  assert.match(boxes[3], /^ResultsUp to 18 calls/);
  assert.match(boxes[1], /^SquadsUp to 100 calls/, '80 squads + 20 missing players');
  assert.match($(w, 'confirmStatus').textContent, /Maximum cost: 130 calls/);
});

test('Refresh Matches pop-up: Teams and Fixtures count only what is due (teams once a season, fixtures after 6 hours)', async () => {
  for (const [teams, fixtures] of [[0, 0], [0, 6], [6, 6]]) {
    const w = page([game(1, 20, 'Everton', 'Liverpool')], {
      '/api/football/stats/refresh': { running: false, done: 0, total: 0 },
      '/api/football/stats/estimate': { competitions: 6, active: 3, teamsCalls: teams, fixturesCalls: fixtures, statsCalls: 0,
        squads: 0, players: 0, gamesKnown: true, calls: teams + fixtures }
    });
    await settle();
    $(w, 'refreshStats').click();
    await settle();
    const boxes = $(w, 'confirmBody').querySelectorAll('.border').map(b => b.textContent);
    assert.ok(boxes[0].startsWith('Teams' + teams + ' calls'), boxes[0]);
    assert.ok(boxes[2].startsWith('Fixtures' + fixtures + ' calls'), boxes[2]);
    assert.match($(w, 'confirmStatus').textContent, new RegExp('Estimated cost: ' + (teams + fixtures) + ' calls'));
  }
});

test('Refresh Matches pop-up on an app not restarted (no estimate): the boxes keep their rule of thumb', async () => {
  const w = page([], { '/api/football/stats/refresh': { running: false, done: 0, total: 0 } });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const boxes = $(w, 'confirmBody').querySelectorAll('.border').map(b => b.textContent);
  assert.match(boxes[0], /^Teams1 call per competition/);
  assert.match(boxes[2], /^Fixtures1 call per competition/);
  assert.match($(w, 'confirmStatus').textContent, /Estimated cost: 30–60 calls/);
});

test('Refresh Matches: when the run finishes the list reloads, so the new matches show', async () => {
  let n = 0;
  const w = page([], {
    'POST /api/football/stats/refresh': { running: true, done: 0, total: 12 },
    '/api/football/stats/refresh': () => ({ running: ++n < 2, done: 12, total: 12, errors: [] }),
    '/api/football/stats/estimate': { competitions: 6, active: 6, statsCalls: 18, squads: 80, players: 20, gamesKnown: false, calls: 130 }
  });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const before = w.calls.filter(c => c.url === '/api/football/tournaments').length;
  $(w, 'confirmOk').click();
  await settle();
  assert.match(w.progressed.stats, /^Refreshing matches from GOAL API: 12 of ~12 calls/, 'the blue progress pop-up');
  w.tick();   // the page's next poll (every 2 s while it runs): finished
  await settle();
  assert.ok(w.calls.filter(c => c.url === '/api/football/tournaments').length > before, 'reloaded after the refresh');
  assert.ok(w.notes.some(x => /Matches refreshed/.test(x.message)));
  assert.equal(w.progressed.stats, null, 'the progress pop-up closes');
});

test('Refresh Odds pop-up: The Odds API usage box, Match Result and Extra Markets boxes, and the Settings link', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool'), game(2, 30, 'Arsenal', 'Chelsea')], {
    '/api/odds/cache/quota': { remaining: '350', used: '150', ok: true },
    '/api/odds/cache/extra-markets': { skybet: ['btts', 'alternate_totals'] },
    '/api/settings': { odds: true, refresh: { saved: true, matchResult: true, scope: 'favs', markets: ['btts', 'alternate_totals'] } },
    '/api/football/favourites': { teams: [{ name: 'Everton', shortName: 'Everton' }] }
  });
  await settle();
  $(w, 'refresh').click();
  await settle();
  const status = $(w, 'confirmStatus').textContent;
  assert.match(status, /^The Odds APIFree plan/);
  assert.match(status, /150 of 500 credits used this month · 350 left · resets on the 1st/);
  assert.match(status, /Estimated cost: up to 4 credits/);   // 2 (match result, every match) + 2 markets x 1 favourite's match
  const boxes = $(w, 'confirmBody').querySelectorAll('.border').map(b => b.textContent);
  assert.match(boxes[0], /^Match Result2 × 1 competition = 2 credits.*from Sky Bet, for every match\./);
  assert.match(boxes[1], /^Extra Markets2 markets × 1 match = up to 2 credits/, 'only the favourite team\'s match (Everton)');
  assert.equal($(w, 'confirmFoot').textContent, 'Change these in Settings');
  assert.equal($(w, 'confirmOk').disabled, false);
});

test('Refresh Odds: Extra Markets only for favourite teams\' matches, also with the old "every match" setting; basic odds for all', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool'), game(2, 30, 'Arsenal', 'Chelsea')], {
    '/api/odds/cache/quota': { remaining: '350', used: '150', ok: true },
    '/api/odds/cache/extra-markets': { skybet: ['btts'] },
    '/api/settings': { odds: true, refresh: { saved: true, matchResult: true, scope: 'all', markets: ['btts'] } },
    '/api/football/favourites': { teams: [] }
  });
  await settle();
  $(w, 'refresh').click();
  await settle();
  const boxes = $(w, 'confirmBody').querySelectorAll('.border').map(b => b.textContent);
  assert.match(boxes[0], /for every match\./, 'the match result: every match');
  assert.doesNotMatch(boxes[1], /× 2 matches/, 'no favourites: no match gets the extra markets');
});

test('Refresh Odds pop-up: nothing to fetch says so and Refresh stays off', async () => {
  const w = page([], {
    '/api/odds/cache/quota': { remaining: '350', used: '150', ok: true },
    '/api/odds/cache/extra-markets': { skybet: [] },
    '/api/settings': { odds: true, refresh: { saved: true, matchResult: false, scope: 'off', markets: [] } }
  });
  await settle();
  $(w, 'refresh').click();
  await settle();
  assert.match($(w, 'confirmStatus').textContent, /Nothing to fetch/);
  const boxes = $(w, 'confirmBody').querySelectorAll('.border').map(b => b.textContent);
  assert.match(boxes[0], /^Match Result0 creditsOff in Settings\./);
  assert.match(boxes[1], /^Extra Markets0 creditsOff in Settings\./);
  assert.equal($(w, 'confirmOk').disabled, true);
});

test('the Bookmaker set to Off in Settings disables Refresh Odds', async () => {
  const w = page([], { '/api/settings': { odds: false } });
  await settle();
  assert.equal($(w, 'refresh').disabled, true);
  assert.match($(w, 'refresh').title, /Bookmaker: Off/);
});

test('no Watch Live button: following a game and Post-Match are on its match page', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool')]);
  await settle();
  assert.equal($(w, 'liveBtn'), null);
});
