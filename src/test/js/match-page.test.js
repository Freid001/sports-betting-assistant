// The match page (match-page.js) header and Recommended Bets: a finished game's saved score, and the note when
// there's little history behind the chances.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load, settle } = require('./load-scripts');

// football-match.html's page (its cards are built by match-cards.js, from the template's kit)
const html = (id) => '<div id="page" data-match-id="' + id + '"><div id="notFound"></div>' +
  '<div id="header"><span id="homeLogo"></span><h1 id="teams"></h1><span id="awayLogo"></span><div id="meta"></div>' +
  '<div id="score"></div><div id="kickoff"></div><div id="timeline"></div></div>' +
  '<div id="leftCards"><div><div id="checklist"></div></div></div>' +
  '<div id="rightCards"><div><span id="timelineFilter"></span><div id="players"></div></div><div id="keyPlayers"></div>' +
  '<div id="valueCheck"></div></div></div><span id="navStake"></span>';

const HOUR = 3600000;
function game(extra) {
  return Object.assign({ id: '191', sportKey: 'soccer_england_league1', kickoffAt: new Date(Date.now() - 8 * HOUR).toISOString(),
    homeName: 'Milton Keynes Dons', awayName: 'Notts County', bookmakers: [], extrasFetchedAt: {},
    homeTeamId: 1, awayTeamId: 2 }, extra || {});
}
function page(ev, fetchedAt) {
  return load(['match-cards.js', 'football-data.js', 'value-check.js', 'value-check-card.js', 'prediction-log.js', 'match-stats.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-players.js', 'match-explain.js', 'match-media.js', 'match-bets.js', 'match-scorelines.js', 'match-prediction.js', 'match-windows.js', 'match-page.js'], { html: html(ev.id), routes: {
      '/api/football/tournaments': { data: { items: [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }] } },
      '/api/football/games/soccer_england_league1': { events: [ev], fetchedAt: fetchedAt || null },
      '/api/football/teams/england_league1': { teams: [] },
      '/api/football/live': { usage: {}, tracked: [], fixtures: [] }
    } });
}

test('no odds: before Refresh Odds it says how to get them; after, when none came, just "No odds found" (the template\'s Empty)', async () => {
  const before = page(game({ kickoffAt: new Date(Date.now() + 20 * HOUR).toISOString() }));
  await settle();
  assert.equal($(before, 'bestBets').textContent, 'No odds to check yetRefresh Odds on the Football page.', 'how to get them');
  assert.match($(before, 'markets').textContent, /Refresh Odds/);
  const after = page(game({ kickoffAt: new Date(Date.now() + 20 * HOUR).toISOString() }), new Date().toISOString());
  await settle();
  assert.match($(after, 'bestBets').textContent, /^No odds found/);
  assert.match($(after, 'markets').textContent, /^No .* odds found$/);
  assert.equal($(after, 'marketsNote').textContent, 'Updated just now', 'when Refresh Odds last looked');
  assert.equal($(before, 'marketsNote').textContent, '');
});
const $ = (w, id) => w.document.getElementById(id);

test('a finished game shows its saved score and FT in the header, without following it live', async () => {
  const w = page(game({ result: '0–0' }));
  await settle();
  assert.equal($(w, 'teams').textContent, 'Milton Keynes Dons v Notts County');
  assert.equal($(w, 'score').textContent, '0–0');
  assert.ok(!$(w, 'score').classList.contains('d-none'));
  assert.match($(w, 'kickoff').textContent, /· FT$/);
});

test('a game not played yet shows no score', async () => {
  const w = page(game({ kickoffAt: new Date(Date.now() + 20 * HOUR).toISOString() }));
  await settle();
  assert.equal($(w, 'score').textContent, '');
  assert.ok($(w, 'score').classList.contains('d-none'));
});

test('an unknown match id says not found', async () => {
  const w = load(['match-cards.js', 'football-data.js', 'value-check.js', 'value-check-card.js', 'prediction-log.js', 'match-stats.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-players.js', 'match-explain.js', 'match-media.js', 'match-bets.js', 'match-scorelines.js', 'match-prediction.js', 'match-windows.js', 'match-page.js'], { html: html('999'), routes: {
      '/api/football/tournaments': { data: { items: [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }] } },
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
  return { data: { items: matches } };
}
function withHistory(n, noOdds, extra) {
  const ev = noOdds ? game({ kickoffAt: new Date(Date.now() + 20 * HOUR).toISOString() }) : game({ kickoffAt: new Date(Date.now() + 20 * HOUR).toISOString(), bookmakers: [{ key: 'skybet', title: 'Sky Bet',
    markets: [{ key: 'h2h', prices: [{ name: 'Milton Keynes Dons', price: 2.5 }, { name: 'Draw', price: 3.2 }, { name: 'Notts County', price: 2.9 }] }] }] });
  return load(['match-cards.js', 'football-data.js', 'value-check.js', 'value-check-card.js', 'prediction-log.js', 'match-stats.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-players.js', 'match-explain.js', 'match-media.js', 'match-bets.js', 'match-scorelines.js', 'match-prediction.js', 'match-windows.js', 'match-page.js'], { html: html(ev.id), routes: {
      '/api/football/tournaments': { data: { items: [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }] } },
      '/api/football/games/soccer_england_league1': { events: [ev], fetchedAt: null },
      '/api/football/teams/england_league1': { teams: [{ id: 1, name: 'Milton Keynes Dons' }, { id: 2, name: 'Notts County' }] },
      '/api/football/data/teams/1/matches': results(1, n), '/api/football/data/teams/2/matches': results(2, n, noOdds),
      '/api/football/live': { usage: {}, tracked: [], fixtures: [] }, ...(extra || {})
    } });
}

test('little history (e.g. a Champions League club\'s few games): Recommended Bets says so and how it\'s handled', async () => {
  const w = withHistory(3);
  await settle(); await settle();
  const note = $(w, 'bestBets').querySelector('.alert');
  assert.ok(note, 'the note is shown');
  assert.match(note.textContent, /^Little history3 games each \(confidence Very Low\), so our stats move the bookmaker's chances by at most 2 points/);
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
  assert.match($(w, 'bestBets').textContent, /^No odds to check yet/);
});

// ---- Consistency: these rules hold on every match page (keep them when changing the cards) ----

/** A Goals tab row's cells as [home, label, away], with * on the bold side. */
function goalsRow(w, label) {
  const tr = $(w, 'stats').querySelectorAll('tr').find(r => r.children.length === 3 && r.children[1].textContent.trim() === label);
  return tr && tr.children.map(td => (td.classList.contains('fw-bold') ? '*' : '') + td.textContent.trim());
}

test('Goals tab: the better side of each row is bold (more scored, fewer conceded, fewer failures to score)', async () => {
  const w = withHistory(16, true);   // home side wins every game 1-0, the away side loses every game 0-1
  await settle(); await settle();
  assert.match(goalsRow(w, 'Avg scored')[0], /^\*/, 'more scored');
  assert.match(goalsRow(w, 'Avg conceded')[0], /^\*/, 'fewer conceded is better');
  assert.match(goalsRow(w, 'Clean sheets')[0], /^\*/, 'more clean sheets');
  assert.match(goalsRow(w, 'Failed to score')[0], /^\*/, 'failing to score less often is better');
  assert.doesNotMatch(goalsRow(w, 'Avg scored')[2], /^\*/, 'only one side bold');
});

test('Goals tab: Predicted Goals is there with odds too', async () => {
  const w = withHistory(16);
  await settle(); await settle();
  assert.ok(goalsRow(w, 'Predicted Goals'), 'the Predicted Goals row');
});

test('Prediction: a settled call is coloured all through, percentages and player names included', async () => {
  const kickoff = new Date(Date.now() - 20 * HOUR).toISOString();
  const fixture = { id: 'g1', gameId: '191', eventId: null, home: 'Milton Keynes Dons', away: 'Notts County', tournament: 'england_league1',
    kickoff, status: 'FINISHED', live: false, homeScore: '2', awayScore: '0', saved: true };
  const w = withHistory(16, false, {
    '/api/football/live': { usage: {}, tracked: [], fixtures: [fixture] },
    '/api/football/live/match/g1': { fixture, refreshMinutes: 5, events: [],
      stats: { updatedAt: kickoff, final: true, rows: [], homePlayers: [], awayPlayers: [] },
      snapshots: [{ period: '30', homeScore: '1', awayScore: '0', rows: [] }, { period: 'FT', homeScore: '2', awayScore: '0', rows: [] }] }
  });
  await settle(); await settle(); await settle();
  const lines = $(w, 'prediction').querySelectorAll('td div').filter(d => /[✓✗]$/.test(d.textContent));
  assert.ok(lines.length > 0, 'some calls are settled');
  lines.forEach(d => {
    assert.ok(d.classList.contains('text-success') || d.classList.contains('text-danger'), d.textContent + ': green or red');
    d.querySelectorAll('a').forEach(a => {
      assert.ok(!a.classList.contains('link-body-emphasis'), d.textContent + ': its links aren\'t forced black');
      assert.equal(a.style.color, 'inherit', d.textContent + ': its links take the line\'s colour');
    });
  });
  // grouped in a reading order, each group a tab of the Card Table (the template's tabs): Score | Goals | Cards
  const card = $(w, 'prediction').closest('.card');
  assert.equal(card.getAttribute('data-ui'), 'Card Table', 'the template, not a Card with tables put in it');
  const tabs = card.querySelectorAll('.card-header .nav-link');
  assert.deepEqual(tabs.map(t => t.textContent), ['Score', 'Goals', 'Cards']);
  const groups = id => $(w, id).querySelectorAll('.ui-table').map(b => b.getAttribute('data-group'));
  assert.deepEqual(groups('predScore'), ['Score']);
  assert.deepEqual(groups('predGoals'), ['Goals']);
  assert.ok($(w, 'prediction').querySelector('thead').classList.contains('d-none'), 'no heading row: each line says what it is');
  tabs[1].click();
  assert.equal(w.store.predictionTab, 'Goals', 'remembered for next time');
  // the 30' window's in-play lines sit in their group, not at the end; each group in its reading order
  const ORDER = ['HT Score', 'FT Score', 'Result', 'Goals', 'Both teams to score', 'Another goal', 'Next goal', 'Likely scorers',
    'Most fouls', 'Most cards', 'Another yellow card', 'Likely booked'];
  const labels = $(w, 'prediction').querySelectorAll('tbody tr')   // (not the tables' headings)
    .map(tr => tr.children[0].childNodes[0].textContent).filter(l => ORDER.includes(l));
  assert.ok(labels.includes('Another goal'), 'the 30\' lines are there: ' + labels.join(', '));
  assert.deepEqual(labels, ORDER.filter(l => labels.includes(l)), 'in reading order');
  // which prediction each line is: a plain label ("Pre-Match", "30'"), not "(30' Prediction)"
  const tags = $(w, 'prediction').querySelectorAll('[data-from]').map(t => t.textContent);
  assert.ok(tags.includes('Pre-Match') && tags.includes('30\''), tags.join(', '));
  assert.ok(tags.every(t => !/Prediction|\(/.test(t)), 'just the point');
  // no explanation note under the card
  assert.doesNotMatch($(w, 'prediction').textContent, /Going into|How the prediction finished|Rest of game/);
  // the footer: when what it's worked out from last changed (here the full-time stats, 20 hours ago)
  assert.equal($(w, 'predictionNote').textContent, 'Updated 20 hours ago');
});

test('Live Match: Stats and Commentary are tabs of one card; the footer note follows the tab shown', async () => {
  const w = page(game({ result: '0–0' }));
  await settle();
  assert.equal($(w, 'liveStats').closest('.card'), $(w, 'commentary').closest('.card'), 'one card');
  const [statsTab, talkTab] = $(w, 'liveCard').querySelectorAll('[data-bs-toggle="tab"]');
  // (Bootstrap moves "active" and fires shown.bs.tab)
  statsTab.classList.remove('active'); talkTab.classList.add('active');
  talkTab.dispatchEvent(new w.Event('shown.bs.tab'));
  assert.ok($(w, 'liveNote').classList.contains('d-none'));
  assert.ok(!$(w, 'commentaryNote').classList.contains('d-none'));
  talkTab.classList.remove('active'); statsTab.classList.add('active');
  statsTab.dispatchEvent(new w.Event('shown.bs.tab'));
  assert.ok(!$(w, 'liveNote').classList.contains('d-none'));
  assert.ok($(w, 'commentaryNote').classList.contains('d-none'));
});

test('player pop-up: This match, from the game\'s feeds and stats (accurate) and his Commentary lines, then his season', async () => {
  const ev = game({ result: '2–1' });
  const fixture = { id: 'g1', gameId: '191', saved: true, status: 'FINISHED', minute: 'FT', period: 'FULL_TIME', homeScore: '2', awayScore: '1',
    home: 'Milton Keynes Dons', away: 'Notts County', kickoff: ev.kickoffAt, live: false };
  const at = (min, o) => Object.assign({ minute: min + "'", order: 100000 + min * 100, source: 'api' }, o);   // (half, minute, extra)
  const events = [
    at(12, { kind: 'attack', side: 'home', player: 'A Smith', info: 'commentary' }),
    at(20, { kind: 'danger', side: 'home', player: 'A Smith', info: 'commentary' }),
    at(31, { kind: 'goal', side: 'home', player: 'Alex Smith', assist: 'B Jones', score: '1 - 0' }),
    at(40, { kind: 'shot', side: 'home', player: 'A Smith', info: 'commentary' }),
    at(55, { kind: 'yellow', side: 'home', player: 'Alex Smith' }),
    at(70, { kind: 'sub', side: 'home', player: 'C Brown', info: 'for Alex Smith' }),
    at(60, { kind: 'attack', side: 'away', player: 'A Smith', info: 'commentary' })   // their A Smith: not him
  ];
  const w = load(['match-cards.js', 'football-data.js', 'value-check.js', 'value-check-card.js', 'prediction-log.js', 'match-stats.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-players.js', 'match-explain.js', 'match-media.js', 'match-bets.js', 'match-scorelines.js', 'match-prediction.js', 'match-windows.js', 'match-page.js'], { html: html(ev.id), routes: {
      '/api/football/tournaments': { data: { items: [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }] } },
      '/api/football/games/soccer_england_league1': { events: [ev], fetchedAt: null },
      '/api/football/teams/england_league1': { teams: [] },
      '/api/football/live': { usage: {}, tracked: ['g1'], fixtures: [fixture] },
      '/api/football/live/match/g1/commentary': { updatedAt: null, lines: [{ minute: "8'", sec: 100480, side: 'home', player: 'B Jones', kind: 'attack', text: 'attack' }, { minute: "12'", sec: 100720, side: 'home', player: 'A Smith', kind: 'attack', text: 'attack' }, { minute: "20'", sec: 101200, side: 'home', player: 'A Smith', kind: 'danger', text: 'danger' }, { minute: "40'", sec: 102400, side: 'home', player: 'A Smith', kind: 'shot', text: 'shot' }, { minute: "45'", sec: 102700, side: 'home', player: 'A Smith', kind: 'miss', text: 'miss' }, { minute: "60'", sec: 103600, side: 'away', player: 'A Smith', kind: 'attack', text: 'attack' }] },
      '/api/football/live/match/g1': { fixture, events, snapshots: [], refreshMinutes: 5,
        // (saved when only the top shooters were kept: 4 of the side's 10 shots listed)
        stats: { final: true, rows: [{ label: 'Shots', home: '10', away: '3' }], homePlayers: [{ name: 'A. Smith', shots: 4, onTarget: 2, goals: 1 }], awayPlayers: [] } }
    } });
  const him = { name: 'Alex Smith', position: 'Attacker', stats: { matchPlayed: '10', goals: '3', shotsTotal: '15', yellowCards: '1', image: 'https://media.goal-api.com/p/1.png' } };
  const jones = { name: 'Ben Jones', position: 'Midfielder', stats: { matchPlayed: '5' } };   // set up the goal, didn't score
  w.TopScorers = { home: { team: 'MK Dons', squad: [him, jones] }, away: { team: 'Notts County', squad: [] } };
  await settle(); await settle();
  // his name in the commentary opens his pop-up (the kit's Detailed pop-up)
  $(w, 'commentary').querySelectorAll('a[data-player]').find(x => x.textContent === 'A Smith').click();
  let body = w.popUp();
  assert.equal(body.querySelector('.modal-title').textContent, 'Alex Smith');
  // at the top: his photo, his team (short name), what GOAL API has of position, shirt, age, games and rating
  assert.equal(body.querySelector('.ui-avatar img').src, 'https://media.goal-api.com/p/1.png');
  const head = body.querySelector('.ui-details-head');
  assert.match(head.textContent, /MK/);
  assert.match(head.textContent, /Position Attacker/);
  assert.match(head.textContent, /Games 10/);
  // two tabs: This Match shown first, Season a click away
  const tabs = body.querySelectorAll('.ui-body-tabs button');
  assert.deepEqual(tabs.map(t => t.textContent), ['This Match', 'Season']);
  assert.ok(tabs[0].classList.contains('active'));
  const panes = body.querySelectorAll('.tab-pane');
  assert.ok(panes[0].querySelector('[data-stat]'), 'This Match: the game\'s stats');
  assert.ok(panes[1].querySelector('.ui-figures'), 'Season: his boxes of figures');
  // the season's sections each in a box
  assert.deepEqual(body.querySelectorAll('.ui-figures').map(x => x.children[0].textContent), ['Attacking', 'Discipline'], '(games and rating are at the top)');
  // the match stats as boxes: the number, what it is, a note
  const tiles = body.querySelectorAll('[data-stat]').map(r => r.textContent);
  assert.deepEqual(tiles, ['1Goals', '0Assists', '4Shots', '2On target', '2Off target', '1Yellow cards', '0Red cards',
    '70\'Went offfor C Brown'], 'every stat, 0 too');
  assert.ok(!tiles.some(r => /Attacks/.test(r)), 'no commentary counts: they\'d only be a sample');
  // Match Performance: his game against his season, for the 70 minutes he played (went off at 70')
  const review = body.querySelector('[data-review]');
  assert.equal(review.querySelector('[data-verdict]').textContent, 'Good');
  assert.equal(review.title, 'Against his season so far, for the 70 minutes he played', 'on hover only');
  assert.doesNotMatch(review.textContent, /Against his season/);
  assert.deepEqual(review.querySelectorAll('tr').map(r => r.textContent), [
    'Goals1usually 0.2Average',        // 3 in 10 games: 0.23 for 70 minutes; 1 isn't a clear gap
    'Shots4usually 1.2Good',          // 1.5 a game: 1.17 for 70 minutes
    'Yellow cards1usually 0.1Average']);
  assert.doesNotMatch(body.textContent, /only names some moments/, 'no note');
  // his lines in the Commentary card, his side only, with the feeds' goal, card and sub, newest first like the card
  // drawn like the Commentary card: minute, crest, face (initials without a photo), what happened · who; newest first
  const moments = body.querySelectorAll('.cm-line').map(r => r.textContent);
  assert.deepEqual(moments, ["70'MKCBSubstitution · C Brown for Alex Smith", "55'MKYellow card · Alex Smith",
    "45'MKShot off goal · A Smith", "40'MKShot on goal · A Smith", "31'MKGoal · Alex Smith 1 - 0",
    "20'MKDangerous attack · A Smith", "12'MKAttack · A Smith"], 'no team name: it\'s his pop-up');
  assert.doesNotMatch(body.textContent, /60'Attack/, 'their A Smith');
  // a player who didn't score still has his Goals box, at 0 (and his assist)
  $(w, 'commentary').querySelectorAll('a[data-player]').find(x => x.textContent === 'B Jones').click();
  body = w.popUp();
  // Match Performance and Moments are always there; without enough to go on, they say why
  assert.match(body.querySelector('[data-review]').textContent, /^Match PerformanceGOAL API has no season stats for him to compare with\.$/);
  assert.match(body.querySelector('[data-moments]').textContent, /^Commentary Moments8'/);
  // no picture: a circle with his initials
  assert.equal(body.querySelector('.ui-avatar').textContent, 'BJ');
  assert.match(body.querySelector('.ui-details-head').textContent, /Position Midfielder.*Games 5/);
  assert.deepEqual(body.querySelectorAll('[data-stat]').map(r => r.textContent),
    ['0Goals', '1Assists', '–Shots', '–On target', '–Off target', '0Yellow cards', '0Red cards'],
    'not listed, but his side\'s listed shots don\'t add up to its total: not known, not 0');
});

test('Live card: ■ during the game stops its refresh bar at once and the LIVE button goes, ▶ comes back', async () => {
  const kickoff = new Date(Date.now() - 1 * HOUR).toISOString();
  const fixture = { id: 'g1', gameId: '191', eventId: null, home: 'Coventry', away: 'Ipswich', tournament: 'england_league1',
    kickoff, status: 'LIVE', live: true, elapsed: '45', minute: '45', period: 'FIRST_HALF', homeScore: '1', awayScore: '0',
    updatedAt: new Date().toISOString() };
  let followed = true;
  const state = () => ({ usage: {}, refreshMinutes: 2, lastRefresh: new Date().toISOString(), tracked: followed ? ['g1'] : [], fixtures: [fixture] });
  const routes = {
    '/api/football/live': () => state(),
    '/api/football/live/match/g1': () => ({ fixture, tracked: followed, refreshMinutes: 2, events: [], snapshots: [],
      stats: { updatedAt: kickoff, final: false, rows: [{ label: 'Shots', home: '4', away: '1' }], homePlayers: [], awayPlayers: [] } }),
    '/api/football/live/match/g1/commentary': { lines: [], updatedAt: null },
    '/api/football/live/follow*': () => { followed = false; return state(); }
  };
  const w = withHistory(16, false, routes);
  await settle(); await settle(); await settle();
  const bar = () => w.document.getElementById('liveCard').querySelector('.card-refresh-bar[data-for="liveStats"]');
  const btn = (sel) => $(w, 'timeline').querySelector(sel);
  assert.ok(bar() && !bar().classList.contains('d-none'), 'followed and live: the refresh bar runs');
  assert.ok(btn('button[data-period="LIVE"]'));
  btn('button[data-follow="off"]').click();
  await settle(); await settle(); await settle();
  assert.ok(bar().classList.contains('d-none'), 'stopped: no refresh bar, at once');
  assert.equal(btn('button[data-period="LIVE"]'), null, 'no LIVE: not refreshed any more');
  assert.ok(btn('button[data-follow="on"]'), '▶ to follow again');
});

test('Live card: a game linked to The Odds API at its first bet window (after the page opened) gets its odds without a reload', async () => {
  const kickoff = new Date(Date.now() - 1 * HOUR).toISOString();
  const fixture = { id: 'g1', gameId: '191', eventId: null, home: 'Milton Keynes Dons', away: 'Notts County', tournament: 'england_league1',
    kickoff, status: 'LIVE', live: true, elapsed: '61', minute: '61', period: 'SECOND_HALF', homeScore: '1', awayScore: '0',
    updatedAt: new Date().toISOString() };
  let lists = 0;   // the games list: no Odds API id when the page opens; the HT window has linked it by the next read
  const ev = game({ kickoffAt: kickoff });
  const w = load(['match-cards.js', 'football-data.js', 'value-check.js', 'value-check-card.js', 'prediction-log.js', 'match-stats.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-players.js', 'match-explain.js', 'match-media.js', 'match-bets.js', 'match-scorelines.js', 'match-prediction.js', 'match-windows.js', 'match-page.js'], { html: html(ev.id), routes: {
      '/api/football/tournaments': { data: { items: [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }] } },
      '/api/football/games/soccer_england_league1': () => ({ events: [lists++ === 0 ? ev : Object.assign({}, ev, { oddsId: 'o1' })], fetchedAt: null }),
      '/api/football/teams/england_league1': { teams: [] },
      '/api/football/live': () => ({ usage: {}, refreshMinutes: 2, lastRefresh: new Date().toISOString(), tracked: ['g1'], fixtures: [fixture] }),
      '/api/football/live/match/g1': () => ({ fixture, tracked: true, refreshMinutes: 2, events: [],
        snapshots: [{ period: 'HT', homeScore: '1', awayScore: '0', rows: [] }, { period: '60', homeScore: '1', awayScore: '0', rows: [] }],
        stats: { updatedAt: kickoff, final: false, rows: [], homePlayers: [], awayPlayers: [] } }),
      '/api/football/live/match/g1/commentary': { lines: [], updatedAt: null },
      '/api/odds/cache/events/o1/live*': { points: { HT: { fetchedAt: kickoff, credits: 3, markets: [] }, 60: { fetchedAt: kickoff, credits: 3,
        markets: [{ key: 'h2h', prices: [{ name: 'Milton Keynes Dons', price: 1.44 }, { name: 'Draw', price: 4.2 }, { name: 'Notts County', price: 7.5 }] }] } } }
    } });
  for (let i = 0; i < 6; i++) await settle();
  assert.ok(lists >= 2, 'the games list read again (no API call) for the id the window saved');
  assert.ok(w.calls.some(c => /\/api\/odds\/cache\/events\/o1\/live/.test(c.url || c)), 'then its saved bet-window odds');
  // no pre-match odds at all (Refresh Odds never run): 60' still shows the odds its window saved
  $(w, 'timeline').querySelectorAll('button').find(b => b.textContent === "60'").click();
  for (let i = 0; i < 3; i++) await settle();
  assert.match($(w, 'markets').textContent, /Milton Keynes Dons4\/9/, "60': the window's own odds (1.44 as 4/9), not 'No Sky Bet odds yet'");
  assert.doesNotMatch($(w, 'markets').textContent, /odds yet/);
  assert.match($(w, 'marketsTitle').textContent, /60/);
});

test('Highlights: only at FT, in Bets\' place (Bets hidden then); any other point hides it', async () => {
  // (the card scripts on their own: the whole page at FT with made-up points doesn't settle in this fake page)
  const w = load(['match-cards.js', 'football-data.js', 'match-media.js'], { html: html('191'), routes: {
    '/api/football/live/match/g1/highlights': { url: null, checkedAt: null } } });
  const M = w.MatchPage, hidden = () => $(w, 'highlightsCard').classList.contains('d-none');
  M.liveView = { period: 'FT' };
  M.showHighlights('g1');   // a finished game: its highlights (none yet: the button to look)
  await settle(); await settle();
  assert.ok(!hidden(), 'FT: Highlights shown');
  const left = Array.from($(w, 'leftCards').children), bets = left.indexOf($(w, 'bestBets').closest('.card'));
  assert.equal(left.indexOf($(w, 'highlightsCard')), bets + 1, 'right under Bets, which FT hides');
  for (const view of [{ period: 'HT' }, { period: '60' }, null]) {   // another point, or Pre-Match
    M.liveView = view;
    M.placeHighlights();
    assert.ok(hidden(), (view ? view.period : 'Pre-Match') + ': no Highlights');
  }
  M.liveView = { period: 'FT' };
  M.placeHighlights();
  assert.ok(!hidden(), 'back to FT: shown again');
});

test('Live card: a new commentary read re-reads the stats and timeline at once, so the tabs move together', async () => {
  const kickoff = new Date(Date.now() - 1 * HOUR).toISOString();
  const fixture = { id: 'g1', gameId: '191', eventId: null, home: 'Coventry', away: 'Ipswich', tournament: 'england_league1',
    kickoff, status: 'LIVE', live: true, elapsed: '50', minute: '50', period: 'SECOND_HALF', homeScore: '0', awayScore: '0',
    updatedAt: new Date().toISOString() };
  let readAt = '2026-12-01T20:00:00Z';
  const routes = {
    '/api/football/live': { usage: {}, refreshMinutes: 2, lastRefresh: new Date().toISOString(), tracked: ['g1'], fixtures: [fixture] },
    '/api/football/live/match/g1': { fixture, tracked: true, refreshMinutes: 2, events: [], snapshots: [],
      stats: { updatedAt: kickoff, final: false, rows: [{ label: 'Shots', home: '4', away: '1' }], homePlayers: [], awayPlayers: [] } },
    '/api/football/live/match/g1/commentary': () => ({ lines: [], updatedAt: readAt, everySeconds: 120 })
  };
  const w = withHistory(16, false, routes);
  await settle(); await settle(); await settle();
  const matchReads = () => w.calls.filter(c => /\/live\/match\/g1$/.test(c.url)).length;
  const before = matchReads();
  await w.Commentary.start(w.document.getElementById('commentary'), w.document.getElementById('commentaryNote'),
    () => 'g1', () => true, w.MatchPage.commentaryOpts);
  await settle();
  assert.equal(matchReads(), before, 'the same commentary read: no extra stats read');
  readAt = '2026-12-01T20:02:00Z';   // the server's next refresh (commentary and stats together)
  await w.Commentary.start(w.document.getElementById('commentary'), w.document.getElementById('commentaryNote'),
    () => 'g1', () => true, w.MatchPage.commentaryOpts);
  await settle(); await settle();
  assert.equal(matchReads(), before + 1, 'a new commentary read: the stats and timeline re-read at once');
});

test('Live card: the BBC tab has the radio (or TV) button while the game is live and BBC has it; says so when not', async () => {
  const kickoff = new Date(Date.now() - 1 * HOUR).toISOString();
  const fixture = { id: 'g1', gameId: '191', eventId: null, home: 'Milton Keynes Dons', away: 'Notts County', tournament: 'england_league1',
    kickoff, status: 'LIVE', live: true, elapsed: '50', minute: '50', period: 'SECOND_HALF', homeScore: '0', awayScore: '0' };
  const routes = {
    '/api/football/live': { usage: {}, tracked: ['g1'], fixtures: [fixture] },
    '/api/football/live/match/g1': { fixture, refreshMinutes: 5, events: [], snapshots: [],
      stats: { updatedAt: kickoff, final: false, rows: [], homePlayers: [], awayPlayers: [] } },
    '/api/football/live/match/g1/commentary': { lines: [], updatedAt: null },
    '/api/football/live/match/g1/bbc': { url: 'https://www.bbc.co.uk/sport/football/live/abc123', station: 'BBC Radio 5 Live', kind: 'radio' }
  };
  const w = withHistory(16, false, routes);
  await settle(); await settle(); await settle();
  const link = $(w, 'bbc').querySelector('#bbcLink') || $(w, 'bbc').querySelector('a');
  assert.ok(link, 'the button');
  assert.equal(link.textContent, '🎧 Listen live on BBC Radio 5 Live');
  assert.equal(link.href, 'https://www.bbc.co.uk/sport/football/live/abc123');
  assert.equal(link.target, '_blank');
  // checked, BBC has nothing (and has given up): it says so, no button
  const none = withHistory(16, false, Object.assign({}, routes, { '/api/football/live/match/g1/bbc': { checks: 4, checkedAt: kickoff, done: true } }));
  await settle(); await settle(); await settle();
  assert.equal($(none, 'bbc').querySelector('a'), null);
  assert.equal($(none, 'bbc').textContent, 'BBC doesn\'t have this game on the radio or TV.');
  // checked but not given up yet: says so, and that it looks again
  const yet = withHistory(16, false, Object.assign({}, routes, { '/api/football/live/match/g1/bbc': { checks: 1, checkedAt: new Date().toISOString(), done: false } }));
  await settle(); await settle(); await settle();
  assert.match($(yet, 'bbc').textContent, /^BBC doesn't have this game on the radio or TV yet \(checked just now; .*checked again for a few minutes\)\.$/);
  // no note under the button
  assert.doesNotMatch($(w, 'bbc').textContent, /Opens BBC Sport/);
});

test('Live card: on the TV & Radio tab the footer\'s "Updated" notes are hidden (they\'re about the stats and the timeline)', async () => {
  const w = page(game({ result: '0–0' }));
  await settle();
  const tabs = $(w, 'liveCard').querySelectorAll('[data-bs-toggle="tab"]');
  const bbcTab = tabs.find(t => t.getAttribute('data-bs-target') === '#bbc');
  assert.ok(bbcTab, 'the tab');
  tabs.forEach(t => t.classList.remove('active')); bbcTab.classList.add('active');
  bbcTab.dispatchEvent(new w.Event('shown.bs.tab'));
  assert.ok($(w, 'liveNote').classList.contains('d-none'));
  assert.ok($(w, 'commentaryNote').classList.contains('d-none'));
});

test('Prediction at full time: every line is settled, green ✓ or red ✗ (result, scorers, cards, fouls), none left open', async () => {
  const kickoff = new Date(Date.now() - 20 * HOUR).toISOString();
  // 1-1 at full time; a home player scored, an away player was booked; the away side committed more fouls and cards
  const fixture = { id: 'g1', gameId: '191', eventId: null, home: 'Milton Keynes Dons', away: 'Notts County', tournament: 'england_league1',
    kickoff, status: 'FINISHED', live: false, homeScore: '1', awayScore: '1', saved: true };
  const at = (min, o) => Object.assign({ minute: min + "'", order: 100000 + min * 100, half: 1, elapsed: min, source: 'api' }, o);
  const w = withHistory(16, false, {
    '/api/football/live': { usage: {}, tracked: [], fixtures: [fixture] },
    '/api/football/live/match/g1': { fixture, refreshMinutes: 5,
      events: [at(20, { kind: 'goal', side: 'home', player: 'Somebody Else', score: '1 - 0' }),
               at(30, { kind: 'goal', side: 'away', player: 'Another One', score: '1 - 1' }),
               at(35, { kind: 'yellow', side: 'away', player: 'Card Man' })],
      stats: { updatedAt: kickoff, final: true, homePlayers: [], awayPlayers: [],
        rows: [{ label: 'Yellow cards', home: '0', away: '1' }, { label: 'Fouls', home: '8', away: '12' }] },
      snapshots: [{ period: 'FT', homeScore: '1', awayScore: '1', rows: [] }] }
  });
  await settle(); await settle(); await settle();
  // the squads (as Refresh Matches gives them): season cards and fouls, and goals, so the card and scorer lines are made
  const player = (name, pos, o) => ({ name, position: pos, stats: Object.assign({ matchPlayed: '12', minutes: '1000' }, o) });
  const squad = (n, fouls, cards) => [player(n + ' Striker', 'Attacker', { goals: '6', shotsTotal: '30' }),
    player(n + ' Hardman', 'Midfielder', { foulsCommitted: String(fouls), yellowCards: String(cards) }),
    player(n + ' Keeper', 'Goalkeeper', {})];
  const team = (n, fouls, cards) => ({ team: n, squad: squad(n, fouls, cards), players: [n + ' Striker'],
    scorers: [{ id: 1, name: n + ' Striker', goals: 6, assists: 0, games: 12, position: 'Forward', shots: 30, shotGames: 12, pens: 0 }] });
  w.TopScorers = { home: team('Dons', 30, 6), away: team('County', 10, 2) };
  w.onTopScorers();   // (as when the squads come in)
  await settle(); await settle(); await settle();
  // every tab's lines (hidden ones too): the call and each player marked
  const open = $(w, 'prediction').querySelectorAll('tbody tr').map(tr => tr.children[1]).filter(v => v)
    .flatMap(v => v.querySelectorAll('div').length ? v.querySelectorAll('div') : [v])
    .filter(d => !/[✓✗]$/.test(d.textContent.trim()));
  assert.deepEqual(open.map(d => d.textContent), [], 'nothing left open at full time');
  const marked = $(w, 'prediction').querySelectorAll('td div').filter(d => /[✓✗]$/.test(d.textContent));
  assert.ok(marked.length >= 8, 'the lines were there to check: ' + marked.length + ' ' + $(w, 'prediction').textContent);
  const text = $(w, 'prediction').textContent;
  assert.match(text, /Most fouls[^✓✗]*[✓✗]/, 'fouls settled');
  assert.match(text, /Most cards[^✓✗]*[✓✗]/, 'cards settled');
  // a wrong call is red, the players who didn't score or weren't booked too
  const wrong = $(w, 'prediction').querySelectorAll('td div').filter(d => /✗$/.test(d.textContent));
  assert.ok(wrong.length > 0 && wrong.every(d => d.classList.contains('text-danger')), 'red');
});

test('header score: a game not followed shows the same score as the Football list (GOAL API\'s live list), before its result is saved', async () => {
  const kickoff = new Date(Date.now() - 4 * HOUR).toISOString();
  const ev = game({ kickoffAt: kickoff });   // no saved result
  const fixture = { id: 'g1', gameId: '191', eventId: null, home: 'Milton Keynes Dons', away: 'Notts County', tournament: 'england_league1',
    kickoff, status: 'FINISHED', live: false, homeScore: '0', awayScore: '1' };
  const open = fx => load(['match-cards.js', 'football-data.js', 'value-check.js', 'value-check-card.js', 'prediction-log.js', 'match-stats.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-players.js', 'match-explain.js', 'match-media.js', 'match-bets.js', 'match-scorelines.js', 'match-prediction.js', 'match-windows.js', 'match-page.js'], { html: html(ev.id), routes: {
      '/api/football/tournaments': { data: { items: [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }] } },
      '/api/football/games/soccer_england_league1': { events: [ev], fetchedAt: null },
      '/api/football/teams/england_league1': { teams: [] },
      '/api/football/live': { usage: {}, tracked: [], fixtures: [fx] }   // not followed
    } });
  const w = open(fixture);
  await settle();
  await settle(); await settle();
  assert.equal($(w, 'score').textContent, '0–1');
  assert.match($(w, 'kickoff').textContent, /· FT$/);
  // still playing (kicked off an hour ago): its live score and minute
  const ko2 = new Date(Date.now() - 1 * HOUR).toISOString();
  ev.kickoffAt = ko2;
  const w2 = open(Object.assign({}, fixture, { kickoff: ko2, status: 'LIVE', live: true, elapsed: '61', minute: '61', period: 'SECOND_HALF' }));
  await settle(); await settle(); await settle();
  assert.equal($(w2, 'score').textContent, '0–1');
  assert.match($(w2, 'kickoff').textContent, /61/);
  // GOAL API stuck on "live" hours after the game (Crystal Palace v Hull, 29 Nov: "LIVE 90+" at 6pm): its last score, as FT
  ev.kickoffAt = kickoff;
  const w3 = open(Object.assign({}, fixture, { status: 'LIVE', live: true, elapsed: '90', extra: '34', minute: '90+', period: 'SECOND_HALF',
    homeScore: '2', awayScore: '3' }));
  await settle(); await settle(); await settle();
  assert.equal($(w3, 'score').textContent, '2–3');
  assert.match($(w3, 'kickoff').textContent, /· FT$/);
  assert.match($(w3, 'score').title, /hasn't marked this game finished/);
});

test('the cards are the kit\'s: left Prediction, Bets and Highlights (hidden), right Live, Team Profile, Players', () => {
  const w = load(['match-cards.js'], { html: html('1') });
  const titles = id => Array.from(w.document.getElementById(id).children).filter(c => c.classList.contains('card'))
    .map(c => c.querySelector('.card-header .ui-title').textContent);
  assert.deepEqual(titles('leftCards'), ['Prediction', 'Bets', 'Highlights'], 'Highlights where Bets is: shown at FT, when Bets isn\'t');
  assert.deepEqual(titles('rightCards'), ['Live', 'Team Profile', 'Players']);
  assert.ok(w.document.getElementById('highlightsCard').classList.contains('d-none'), 'only at FT (its video, or a button to look for one)');
  // their tables in the card's body, in its padding, as the template's Card Table's (not edge to edge)
  for (const id of ['prediction', 'bestBets', 'markets', 'form', 'stats', 'discipline', 'topScorers']) {
    assert.ok(!w.document.getElementById(id).classList.contains('ui-flush'), id + ': in the card\'s body');
  }
  const tabs = id => w.document.getElementById(id).closest('.card').querySelectorAll('.card-header .nav-link').map(t => t.textContent);
  assert.deepEqual(tabs('bestBets'), ['Recommended', 'Markets']);
  assert.deepEqual(tabs('liveStats'), ['Stats', 'Timeline', 'TV & Radio']);
  assert.deepEqual(tabs('form'), ['Form', 'H2H', 'Goals', 'Discipline']);
  assert.deepEqual(tabs('topScorers'), ['Line-ups', 'Top Scorers', 'Top Foulers', 'Top Defenders']);
  const made = id => w.document.getElementById(id).closest('.card').getAttribute('data-ui');
  assert.equal(made('bestBets'), 'Card Table', 'Bets: the template, not a Card with tables put in it');
  assert.equal(made('topScorers'), 'Card Table', 'Top Players too');
  assert.equal(made('form'), 'Card Table', 'Team Profile too (tables and comparisons)');
  // each footer: the page's note on the left, the source on the right
  const foot = id => w.document.getElementById(id).closest('.card').querySelector('.card-footer').textContent;
  assert.equal(foot('bestBets'), 'Test: Fetch Live OddsSource: the-odds-api.com');
  assert.equal(foot('liveStats'), 'Source: goal-api.com');
  assert.equal(foot('prediction'), 'Source: our model · goal-api.com');
  for (const id of ['predictionTitle', 'predScore', 'predGoals', 'predCards', 'predictionNote', 'marketsTitle', 'marketsNote', 'testLiveOdds',
    'liveCard', 'liveNote', 'commentaryNote', 'highlights', 'h2h', 'stats', 'discipline', 'topFoulers', 'topDefenders']) {
    assert.ok(w.document.getElementById(id), id + ': the page fills it in');
  }
});

test('Top Players is the kit\'s table (a top 5, click a number to rank by it); Discipline is the kit\'s comparison', async () => {
  const w = page(game());
  await settle();
  const pl = (id, name, st) => ({ id, name, position: 'Attacker', stats: Object.assign({ matchPlayed: '10' }, st) });
  w.TopScorers = {
    home: { team: 'Milton Keynes Dons', scorers: [{ id: 1, name: 'Alex Smith', goals: 6, assists: 1 }],
      squad: [pl(1, 'Alex Smith', { shotsTotal: '30', goals: '6', foulsCommitted: '12', yellowCards: '2' }),
              pl(2, 'Ben Jones', { shotsTotal: '8', goals: '2', foulsCommitted: '20', yellowCards: '4' })] },
    away: { team: 'Notts County', scorers: [{ id: 3, name: 'Carl Brown', goals: 4, assists: 3 }],
      squad: [pl(3, 'Carl Brown', { shotsTotal: '10', goals: '4', foulsCommitted: '5', yellowCards: '1' })] } };
  w.onTopScorers();
  const scorers = $(w, 'topScorers');
  assert.ok(scorers.querySelector('.ui-table'), 'the kit\'s table');
  assert.deepEqual(scorers.querySelectorAll('th').map(th => th.textContent), ['Player', 'Goals', 'Assists', 'Shots', 'Per game', 'Conv.'], 'team and position under the name (it fits the card)');
  const names = () => scorers.querySelectorAll('tbody tr').map(tr => tr.children[0].children[0].childNodes[0].textContent);
  assert.match(scorers.querySelector('tbody tr').children[0].textContent, /^Alex Smith.+/, 'his team under his name');
  assert.deepEqual(names(), ['Alex Smith', 'Carl Brown', 'Ben Jones'], 'most goals first');
  scorers.querySelectorAll('th')[2].click();   // Assists: highest first
  assert.deepEqual(names(), ['Carl Brown', 'Alex Smith', 'Ben Jones']);
  assert.match(scorers.querySelectorAll('th')[5].title, /^Conversion/);
  // Discipline: home | a game | away, the higher in bold, Predicted Cards in bold
  const d = $(w, 'discipline').querySelector('.ui-compare');
  assert.ok(d, 'the kit\'s comparison');
  assert.strictEqual(d.querySelectorAll('thead th')[1].textContent, '', 'no "A game" heading in the middle');
  const fouls = d.querySelectorAll('tbody tr')[0].children;
  assert.deepEqual(fouls.map(td => td.textContent), ['3.2', 'Fouls', '0.5']);
  assert.ok(fouls[0].classList.contains('fw-bold'));
  const last = d.querySelectorAll('tbody tr').pop();
  assert.equal(last.children[1].textContent, 'Predicted Cards');
  assert.ok(last.classList.contains('fw-bold'));
});

function withLineups(lineups) {
  const ev = game({ kickoffAt: new Date(Date.now() + HOUR / 2).toISOString() });
  return load(['match-cards.js', 'football-data.js', 'value-check.js', 'value-check-card.js', 'prediction-log.js', 'match-stats.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'commentary.js', 'in-play.js',
    'goal-alert.js', 'match-players.js', 'match-explain.js', 'match-media.js', 'match-bets.js', 'match-scorelines.js', 'match-prediction.js', 'match-windows.js', 'match-page.js'], { html: html(ev.id), routes: {
      '/api/football/tournaments': { data: { items: [{ name: 'england_league1', key: 'soccer_england_league1', cached: true }] } },
      '/api/football/games/soccer_england_league1': { events: [ev], fetchedAt: null },
      '/api/football/teams/england_league1': { teams: [] },
      '/api/football/live': { usage: {}, tracked: [], fixtures: [] },
      ['/api/football/live/game/' + ev.id + '/lineups']: lineups
    } });
}

test('Players › Line-ups: not out yet says so; once in, each side\'s starting XI, subs and missing side by side', async () => {
  const before = withLineups({ announced: false, from: new Date(Date.now() + HOUR).toISOString() });
  await settle(); await settle();
  const empty = $(before, 'lineups').querySelector('.ui-empty');
  assert.match(empty.textContent, /^No Line-ups Yet.*about an hour before kick-off.*Follow the game \(▶ on the Live card\)/, 'says how to get them');
  assert.equal(empty.querySelectorAll('button').length, 0, 'no Fetch Line-ups button: ▶ (following the game) gets them');
  assert.ok(!before.calls.some(c => /lineups/.test(c.url || c) && /POST/i.test(c.method || '')), 'opening the page fetches nothing');
  const w = withLineups({ announced: true, players: [
    { side: 'home', role: 'start', name: 'Matz Sels', number: '26', position: 'Goalkeepers' },
    { side: 'home', role: 'start', name: 'Jair', number: null, position: null },
    { side: 'away', role: 'start', name: 'R. Sanchez', number: '1', position: 'Goalkeepers' },
    { side: 'away', role: 'sub', name: 'Ben Jones', number: '12', position: null }] });
  await settle(); await settle();
  const box = $(w, 'lineups');
  assert.equal(box.closest('.card').querySelector('.card-header .ui-title').textContent, 'Players');
  assert.deepEqual(box.querySelectorAll('.ui-heading').map(h => h.textContent), ['Starting XI', 'Subs'], 'no Missing: none listed');
  const first = box.querySelector('tbody tr').children.map(td => td.textContent);
  assert.deepEqual(first, ['Matz Sels#26 · Goalkeepers', 'R. Sanchez#1 · Goalkeepers'], 'home | away, his number and position under his name');
  assert.equal(box.querySelectorAll('table')[0].querySelectorAll('tbody tr')[1].children[1].textContent, '', 'one side shorter: blank');
});

test('a live point keeps the Players card, on its Line-ups (only the top 10s are pre-match); Pre-Match brings them back', async () => {
  const w = page(game({ result: '0–0' }));
  await settle();
  const players = $(w, 'playersCard'), profile = $(w, 'form').closest('.card');
  const topTabs = () => ['topScorers', 'topFoulers', 'topDefenders']
    .map(id => w.document.querySelector('[data-bs-target="#' + id + '"]').classList.contains('d-none'));
  w.onLiveCards(true);   // a point in the match: 10', HT, LIVE...
  assert.ok(!players.classList.contains('d-none'), 'the line-ups are wanted live: the card stays');
  assert.ok(!w.document.querySelector('[data-bs-target="#lineups"]').classList.contains('d-none'), 'Line-ups tab shown');
  assert.deepEqual(topTabs(), [true, true, true], 'the season top 10s are pre-match');
  assert.ok(profile.classList.contains('d-none'), 'Team Profile is pre-match only, as before');
  assert.ok(!$(w, 'liveStats').closest('.card').classList.contains('d-none'));
  w.onLiveCards(false);   // back to Pre-Match
  assert.deepEqual(topTabs(), [false, false, false]);
  assert.ok(!profile.classList.contains('d-none'));
  assert.ok(!players.classList.contains('d-none'));
});

test('Players › Line-ups: once the squads load, each player is a link to his pop-up (the line-ups may come first)', async () => {
  const w = withLineups({ announced: true, players: [
    { side: 'home', role: 'start', name: 'Bobby Thomas', number: '4', position: 'Defenders' },
    { side: 'away', role: 'start', name: 'Nobody Known', number: '1', position: 'Goalkeepers' }] });
  await settle(); await settle();
  assert.equal($(w, 'lineups').querySelectorAll('a').length, 0, 'no squads yet: plain names');
  w.TopScorers = { home: { team: 'Coventry', squad: [{ id: 1, name: 'Bobby Thomas', position: 'Defender', stats: { matchPlayed: '12' } }] },
                   away: { team: 'Ipswich', squad: [] } };
  w.onTopScorers();
  await settle();
  const links = $(w, 'lineups').querySelectorAll('a');
  assert.deepEqual(links.map(a => a.textContent), ['Bobby Thomas'], 'a link once his season stats are in; unknown players stay plain');
  links[0].click();
  await settle();
  assert.match(w.popUp().textContent, /Bobby Thomas/, 'opens his pop-up');
});

test('opening a match page asks no API for anything: every call is the user\'s (no POST, no fetch of line-ups or highlights)', async () => {
  const w = withLineups({ announced: false, from: new Date(Date.now() - HOUR).toISOString(), calls: 1 });
  await settle(); await settle(); await settle();
  assert.deepEqual(w.calls.filter(c => c.method && c.method !== 'GET').map(c => c.method + ' ' + c.url), [], 'only reads of what\'s saved');
});

test('empty spots say how to get their data: the teams not saved: run Refresh Matches; TV & Radio: follow the game', async () => {
  const w = withLineups({ announced: false });
  await settle(); await settle();
  for (const id of ['topScorers', 'topFoulers', 'topDefenders', 'discipline', 'predScore']) {
    assert.match($(w, id).textContent, /run Refresh Matches on the Football page/, id);
  }
  assert.match($(w, 'bbc').textContent, /followed \(▶/);
});

test('a match page asks the server for each thing once (the cards share the tables, squads and games)', async () => {
  const w = withLineups({ announced: false });
  await settle(); await settle(); await settle();
  const gets = w.calls.filter(c => !c.method || c.method === 'GET').map(c => c.url);
  const twice = gets.filter((u, i) => gets.indexOf(u) !== i);
  assert.deepEqual([...new Set(twice)], [], 'asked for more than once');
});

test('the match page does its sums once as it opens (not once per piece of data that arrives)', async () => {
  const w = withHistory(8);
  let sums = 0;
  const analyse = w.ValueCheck.analyse;
  w.ValueCheck.analyse = function () { sums++; return analyse.apply(this, arguments); };
  await settle(); await settle(); await settle();
  assert.ok(sums <= 2, 'worked out ' + sums + ' times (once as it opens, once when the stats are in: was 3+)');
});
