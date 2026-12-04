// Spec 001 (specs/001-value-check-model-v3): Shin's method for the bookmaker's margin, confidence from every game in
// the last year, and games weighted by how recent they are. The numbers are the spec's worked examples.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load-scripts');

const w = load(['football-data.js', 'value-check.js', 'value-check-card.js', 'prediction-log.js', 'match-stats.js'], { routes: {} });
const F = w.Football, VC = w.ValueCheck, MS = w.MatchStats;

const near = (actual, expected, tol, what) =>
  assert.ok(Math.abs(actual - expected) <= tol, (what || '') + ' expected ' + expected + ', got ' + actual);
const nearAll = (actual, expected, tol, what) => expected.forEach((e, i) => near(actual[i], e, tol, (what || '') + '[' + i + ']'));

// ---- US2: Shin's method -------------------------------------------------------------------------------------

test('spec 001 US2: Shin takes more of the margin off long shots (2.0 / 3.5 / 4.0 and 1.25 / 6.0 / 15.0)', () => {
  const a = F.fairChances([2.0, 3.5, 4.0]);
  nearAll(a.chances, [0.4867, 0.2743, 0.2389], 0.0005, '2.0/3.5/4.0');
  near(a.margin, 0.0357, 0.0005, 'the margin is still the prices\' total over 100%');
  const b = F.fairChances([1.25, 6.0, 15.0]);
  nearAll(b.chances, [0.7851, 0.1569, 0.0580], 0.0005, '1.25/6.0/15.0');
  [a, b].forEach(x => near(x.chances.reduce((t, p) => t + p, 0), 1, 1e-9, 'adds up to 100%'));
});

test('spec 001 US2: two-way markets, and prices with no margin are just scaled to 100%', () => {
  nearAll(F.fairChances([1.91, 1.91]).chances, [0.5, 0.5], 1e-9, '1.91/1.91');
  nearAll(F.fairChances([1.8, 2.0]).chances, [0.5278, 0.4722], 0.0005, '1.8/2.0');
  nearAll(F.fairChances([2.0, 2.0]).chances, [0.5, 0.5], 1e-9, 'exactly 100%');
  nearAll(F.fairChances([2.1, 2.1]).chances, [0.5, 0.5], 1e-9, 'under 100% (no margin)');
  nearAll(F.fairChances([2.1, 3.0]).chances, [3.0 / 5.1, 2.1 / 5.1], 1e-9, 'under 100%: scaled evenly');
});

test('spec 001 US2: a long shot nudged by our model no longer reads Great Value', () => {
  // odds 1.25 / 6.0 / 15.0, model 60% / 20% / 20%, Medium confidence (cap 5 points)
  const rows = VC.assess(['Home', 'Draw', 'Away'], [1.25, 6.0, 15.0], [0.6, 0.2, 0.2], 0.05, 'Medium', 5);
  nearAll(rows.map(r => r.ours), [0.7487, 0.1817, 0.0696], 0.0005, 'our chances');
  near(rows[2].ret, 0.044, 0.001, 'the 15.0 shot returns about +4.4%');
  assert.equal(rows[2].verdict.text, 'Fair Price', 'was Great Value (+16.1%) with the even split');
  assert.equal(rows[1].verdict.text, 'Good Value');
  assert.equal(rows[0].verdict.text, 'Small Cost', '74.9% and -6.4%: likely, slightly short (Framework 5.3)');
});

test('spec 001 US2: a modest edge on the favourite holds (2.0 / 3.5 / 4.0, model 60 / 22 / 18)', () => {
  const rows = VC.assess(['Home', 'Draw', 'Away'], [2.0, 3.5, 4.0], [0.6, 0.22, 0.18], 0.05, 'Medium', 5);
  near(rows[0].ours, 0.5367, 0.0005, 'home');
  near(rows[0].ret, 0.073, 0.001, 'home return');
  assert.equal(rows[0].verdict.text, 'Good Value');
});

// ---- US1 / US3: every game in the last year, weighted by how recent it is --------------------------------------

const KICKOFF = '2026-12-03T15:00:00Z';
const daysBefore = d => new Date(Date.parse(KICKOFF) - d * 86400000).toISOString();
/** A team's finished games (newest first) as MatchStats builds them: {home, gf, ga, m: {utcDate}}. */
function views(spec) {
  return spec.map(([d, home, gf, ga]) => ({ home, gf, ga, m: { utcDate: daysBefore(d) } }))
    .sort((a, b) => b.m.utcDate.localeCompare(a.m.utcDate));
}
const many = (n, home, gap) => Array.from({ length: n }, (_, i) => [(i + 1) * (gap || 7), home, 1, 1]);

test('spec 001 US3: a game counts e^(-0.0065 x days before kick-off)', () => {
  [[0, 1], [30, 0.823], [107, 0.499], [200, 0.273], [365, 0.093]].forEach(([d, wt]) =>
    near(MS.weight(daysBefore(d), KICKOFF), wt, 0.0015, d + ' days'));
});

test('spec 001 US3: goals of 3, 1 and 0, played 7, 60 and 200 days ago, average 1.86 weighted (1.33 plain)', () => {
  const v = MS.modelViews(views([[7, true, 3, 0], [60, true, 1, 0], [200, true, 0, 0]]), views(many(3, false)), KICKOFF);
  // too few venue games for the away side: any venue, every game kept
  const mean = v.homeVenue.reduce((t, x) => t + x.w * x.gf, 0) / v.homeVenue.reduce((t, x) => t + x.w, 0);
  near(mean, 1.86, 0.005, 'weighted mean');
  assert.ok(v.homeVenue.every(x => x.w > 0 && x.w <= 1));
});

test('spec 001 US3: the goals model uses the weights (a recent big win counts more than an old one)', () => {
  const recentWin = views([[3, true, 4, 0], [300, true, 0, 0]]);
  const oldWin = views([[3, true, 0, 0], [300, true, 4, 0]]);
  const away = views(many(2, false));
  const a = VC.model(MS.modelViews(recentWin, away, KICKOFF).homeVenue, MS.modelViews(recentWin, away, KICKOFF).awayVenue);
  const b = VC.model(MS.modelViews(oldWin, away, KICKOFF).homeVenue, MS.modelViews(oldWin, away, KICKOFF).awayVenue);
  assert.ok(a.lh > b.lh, 'recent form weighs more: ' + a.lh + ' v ' + b.lh);
  // without weights (older callers), the plain average: same expected goals either way
  const plain = x => x.map(g => ({ gf: g.gf, ga: g.ga }));
  near(VC.model(plain(recentWin), plain(away)).lh, VC.model(plain(oldWin), plain(away)).lh, 1e-9, 'unweighted');
});

test('spec 001 US1: with 14 games a side in the last year confidence is High; a game over a year old is dropped', () => {
  const home = views(many(14, true, 10).concat([[400, true, 5, 0]]));
  const away = views(many(14, false, 10));
  const v = MS.modelViews(home, away, KICKOFF);
  assert.equal(v.homeVenue.length, 14, 'the 400-day-old game is left out');
  assert.equal(v.anyVenue, false);
  const ev = { homeName: 'Home', awayName: 'Away', bookmakers: [{ key: 'skybet', markets: [{ key: 'h2h', prices: [
    { name: 'Home', price: 2.0 }, { name: 'Draw', price: 3.5 }, { name: 'Away', price: 4.0 }] }] }] };
  assert.equal(VC.analyse(ev, v.homeVenue, v.awayVenue, 5).level.name, 'High');
  const lots = MS.modelViews(views(many(25, true, 7)), views(many(22, false, 7)), KICKOFF);
  assert.equal(VC.analyse(ev, lots.homeVenue, lots.awayVenue, 5).level.name, 'Very High', '20+ each: Very High');
});

test('spec 001 US1: confidence follows the side with fewer games (6 v 25: Low)', () => {
  const v = MS.modelViews(views(many(6, true, 10)), views(many(25, false, 7)), KICKOFF);
  const ev = { homeName: 'Home', awayName: 'Away', bookmakers: [] };
  assert.equal(VC.analyse(ev, v.homeVenue, v.awayVenue, 5).level.name, 'Low');
});

test('spec 001 US3: too few venue games: every game at any venue, with home advantage added back', () => {
  const home = views([[5, true, 2, 1], [12, false, 1, 1], [19, false, 0, 2], [26, true, 3, 0], [33, false, 1, 0], [40, true, 1, 1]]);
  const away = views(many(8, false, 7).concat(many(8, true, 8)));
  const v = MS.modelViews(home, away, KICKOFF);
  assert.equal(v.anyVenue, true, 'the home side has only 3 home games');
  assert.equal(v.homeVenue.length, 6, 'all 6 of its games');
  assert.equal(v.awayVenue.length, 16, 'and all 16 of the away side\'s');
  assert.equal(v.homeVenue.anyVenue, true, 'the model adds home advantage back');
});

test('spec 001 FR-007: the Goals profile still shows the last 10 games, unweighted', () => {
  const v = MS.modelViews(views(many(15, true, 7)), views(many(15, false, 7)), KICKOFF);
  assert.equal(v.homeVenue.length, 15, 'the model uses all 15');
  assert.equal(v.homeShown.length, 10, 'the profile shows 10');
  assert.equal(v.awayShown.length, 10);
});

test('spec 001 FR-008: the model version is 2026-12-03', () => {
  assert.equal(VC.MODEL_VERSION, '2026-12-03');
});
