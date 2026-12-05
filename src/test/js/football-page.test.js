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
function page(games, routes, storage) {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'favourites.js', 'guide.js', 'football-page.js'], { html: HTML, routes: Object.assign({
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
  const w = page([]);
  await settle();
  const none = $(w, 'list').querySelector('.ui-empty');
  assert.match(none.textContent, /^No Upcoming MatchesRefresh Matches fetches the upcoming matches\./);
  const btn = none.querySelector('button');
  assert.equal(btn.textContent, 'Refresh Matches');
  btn.click();
  await settle();
  assert.equal(title(w), 'Refresh Matches', 'the same pop-up as the button');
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

test('Refresh Matches pop-up: the GOAL API usage box and each box\'s calls, added up in the bar', async () => {
  const w = page([game(1, 20, 'Everton', 'Liverpool')], {
    '/api/football/stats/refresh': { running: false, done: 0, total: 0 },
    '/api/football/stats/estimate': { competitions: 6, active: 3, statsCalls: 11, squads: 0, players: 2, gamesKnown: true, calls: 25 }
  });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const status = usageText(w);
  assert.match(status, /^GOAL APIFree Plan/);
  assert.match(status, /417 of 1,000 calls used today · 583 left/);
  assert.match(status, /Estimated cost: 25 calls/);
  const boxes = boxTexts(w);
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
  assert.equal(w.popUp().querySelectorAll('input[type=checkbox]').length, 0, 'everything is needed: no tick boxes');
  assert.equal(foot(w), '', 'no note by the buttons');
});

test('spec 001: Refresh Matches offers History (last season), with its calls per league; off unless ticked', async () => {
  const history = { historyLeagues: [{ code: 'PL', name: 'Premier League', calls: 4, done: false },
                                     { code: 'EL1', name: 'League One', calls: 7, done: false },
                                     { code: 'CL', name: 'UEFA Champions League', calls: 0, done: true }],
                    historyCalls: 11, reserveCalls: 50 };
  const est = Object.assign({ competitions: 3, active: 3, statsCalls: 9, squads: 0, players: 0, gamesKnown: true, calls: 15 }, history);
  const w = page([game(1, 20, 'Everton', 'Liverpool')], {
    '/api/football/stats/refresh': { running: false, done: 0, total: 0 }, '/api/football/stats/estimate': est });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const tick = w.popUp().querySelector('#historyTick');
  assert.ok(tick, 'a History tick box');
  assert.equal(tick.checked, false, 'off unless ticked');
  const tile = tick.closest('label').textContent;
  assert.match(tile, /^HistoryAbout 11 calls/);
  assert.match(tile, /Premier League \(4 calls\), League One \(7 calls\)\. Once a season\./);
  assert.doesNotMatch(tile, /Champions League/, 'a league already fetched isn\'t listed');
  assert.equal(boxTexts(w).length, 4, 'the four boxes are as before');
  // untouched: a normal refresh
  okBtn(w).click();
  await settle();
  assert.ok(w.calls.some(c => c.method === 'POST' && c.url === '/api/football/stats/refresh'), 'no history asked for');

  // ticked: asked for
  const w2 = page([game(1, 20, 'Everton', 'Liverpool')], {
    '/api/football/stats/refresh': { running: false, done: 0, total: 0 }, '/api/football/stats/estimate': est });
  await settle();
  $(w2, 'refreshStats').click();
  await settle();
  const t2 = w2.popUp().querySelector('#historyTick');
  t2.checked = true;
  t2.dispatchEvent(new w2.Event('change'));
  okBtn(w2).click();
  await settle();
  assert.ok(w2.calls.some(c => c.method === 'POST' && c.url === '/api/football/stats/refresh?history=true'));
});

test('spec 001: History is greyed out when the calls left would eat into the live reserve, and gone once fetched', async () => {
  const est = { competitions: 1, active: 1, statsCalls: 3, squads: 0, players: 0, gamesKnown: true, calls: 5,
                historyLeagues: [{ code: 'PL', name: 'Premier League', calls: 4, done: false }], historyCalls: 4, reserveCalls: 50 };
  const w = page([game(1, 20, 'Everton', 'Liverpool')], {
    '/api/football/stats/refresh': { running: false, done: 0, total: 0 }, '/api/football/stats/estimate': est,
    '/api/football/live': { usage: { limit: '1000', remaining: '52' }, tracked: [], fixtures: [] } });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const tick = w.popUp().querySelector('#historyTick');
  assert.equal(tick.disabled, true);
  assert.match(tick.closest('label').textContent, /Not enough calls left today: 52 left, 50 kept for live games/);

  const done = Object.assign({}, est, { historyLeagues: [{ code: 'PL', name: 'Premier League', calls: 0, done: true }], historyCalls: 0 });
  const w2 = page([game(1, 20, 'Everton', 'Liverpool')], {
    '/api/football/stats/refresh': { running: false, done: 0, total: 0 }, '/api/football/stats/estimate': done });
  await settle();
  $(w2, 'refreshStats').click();
  await settle();
  assert.equal(w2.popUp().querySelector('#historyTick'), null, 'nothing left to fetch: no tick box');
});

test('Refresh Matches pop-up after Clear Data: squads and players are estimated', async () => {
  const w = page([], {
    '/api/football/stats/refresh': { running: false, done: 0, total: 0 },
    '/api/football/stats/estimate': { competitions: 6, active: 6, statsCalls: 18, squads: 80, players: 20, gamesKnown: false, calls: 130 }
  });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const boxes = boxTexts(w);
  // nothing known yet: the most each can cost
  assert.match(boxes[3], /^ResultsUp to 18 calls/);
  assert.match(boxes[1], /^SquadsUp to 100 calls/, '80 squads + 20 missing players');
  assert.match(usageText(w), /Maximum cost: 130 calls/);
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
    const boxes = boxTexts(w);
    assert.ok(boxes[0].startsWith('Teams' + teams + ' calls'), boxes[0]);
    assert.ok(boxes[2].startsWith('Fixtures' + fixtures + ' calls'), boxes[2]);
    assert.match(usageText(w), new RegExp('Estimated cost: ' + (teams + fixtures) + ' calls'));
  }
});

test('Refresh Matches pop-up on an app not restarted (no estimate): the boxes keep their rule of thumb', async () => {
  const w = page([], { '/api/football/stats/refresh': { running: false, done: 0, total: 0 } });
  await settle();
  $(w, 'refreshStats').click();
  await settle();
  const boxes = boxTexts(w);
  assert.match(boxes[0], /^Teams1 call per competition/);
  assert.match(boxes[2], /^Fixtures1 call per competition/);
  assert.match(usageText(w), /Estimated cost: 30–60 calls/);
});

test('Refresh Matches: when the run finishes the list reloads, so the new matches show', async () => {
  const w = page([], {
    'POST /api/football/stats/refresh': { running: true, done: 3, total: 12 },
    '/api/football/stats/refresh': { running: false, done: 12, total: 12, errors: [] },
    '/api/football/stats/estimate': { competitions: 6, active: 6, statsCalls: 18, squads: 80, players: 20, gamesKnown: false, calls: 130 }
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
  const status = usageText(w);
  assert.match(status, /^The Odds APIFree Plan/);
  assert.match(status, /150 of 500 credits used this month · 350 left · resets on the 1st/);
  assert.match(status, /Estimated cost: up to 4 credits/);   // 2 (match result, every match) + 2 markets x 1 favourite's match
  const boxes = boxTexts(w);
  assert.match(boxes[0], /^Match Result2 × 1 competition = 2 credits.*from Sky Bet, for every match\./);
  assert.match(boxes[1], /^Extra Markets2 markets × 1 match = up to 2 credits/, 'only the favourite team\'s match (Everton)');
  assert.equal(foot(w), 'Change these in Settings');
  assert.equal(okBtn(w).disabled, false);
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
  const boxes = boxTexts(w);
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
  assert.match(usageText(w), /Nothing to fetch/);
  const boxes = boxTexts(w);
  assert.match(boxes[0], /^Match Result0 creditsOff in Settings\./);
  assert.match(boxes[1], /^Extra Markets0 creditsOff in Settings\./);
  assert.equal(okBtn(w).disabled, true);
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
