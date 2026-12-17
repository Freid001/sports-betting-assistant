// Regression guards: things that were fixed, broke again, or were changed on purpose and must stay that way.
// Each test names what it protects. Page layout comes from the templates themselves (read as text), behaviour from
// the scripts in the fake DOM.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const { load } = require('./load-scripts');

const TEMPLATES = path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'betting');
const template = name => fs.readFileSync(path.join(TEMPLATES, name), 'utf8');
const OPTS = { team: s => (s === 'home' ? 'Arsenal' : 'Man City'), photo: () => null };

// ---------------------------------------------------------------- the match page's layout (football-match.html)

// (its cards, built by match-cards.js from the template's kit: match-page.test.js)
test('match page: no pop-ups in the page itself: the player and Show all pop-ups are the kit\'s, made when opened', () => {
  const html = template('football-match.html');
  assert.doesNotMatch(html, /id="playerModal"|id="marketModal"|class="modal/);
});

// ---------------------------------------------------------------- the Football page's layout (football.html)

test('Football page: Refresh Matches comes before Refresh Odds, and there is no Watch Live button', async () => {
  const w = load(['football-data.js', 'live-reading.js', 'live-post-match.js', 'live-events.js', 'live.js', 'favourites.js', 'guide.js', 'football-page.js'], {
    html: '<div id="head"></div><div id="filters"></div><div id="list"></div><span id="navStake"></span>' });
  const labels = w.document.getElementById('guideBtn').parentNode.querySelectorAll('button').map(b => b.textContent);
  assert.deepEqual(labels, ['Guide', 'Favourites', 'Refresh Matches', 'Refresh Odds']);
  assert.doesNotMatch(template('football.html'), /Watch Live/);
});

// ---------------------------------------------------------------- the Timeline (commentary.js)

const at = (min, o) => Object.assign({ minute: min + "'", sec: 100000 + min * 60, player: null, text: '' }, o);
function rows(lines, opts) {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, lines, Object.assign({}, OPTS, opts || {}));
  return box.querySelectorAll('.cm-line').map(r => r.textContent);
}

test('Timeline: newest first, with Half time above every first-half line and below every second-half line', () => {
  const r = rows([
    at(44, { side: 'home', kind: 'attack', text: 'attack' }),
    { minute: "45+2'", sec: 102700, half: 1, side: 'away', kind: 'attack', text: 'attack' },
    { minute: "45+2'", sec: 199999, half: 1, side: null, kind: 'other', text: 'Half time' },
    { minute: "47'", sec: 202800, half: 2, side: 'home', kind: 'attack', text: 'attack' }]);
  assert.match(r[0], /^47'/);
  assert.match(r[1], /^45\+2'.*Half time/);
  assert.match(r[2], /^45\+2'.*Man City attack/);
});

test('Timeline: Full time is at the last stoppage minute, the feeds\' goals included (90+6\' after a 90+5\' line)', () => {
  const r = rows([
    { minute: "90+5'", sec: 205700, half: 2, side: 'home', kind: 'attack', text: 'attack' },
    { minute: "90+5'", sec: 299999, half: 2, side: null, kind: 'other', text: 'Full time' }],
  { events: () => [{ kind: 'goal', side: 'away', player: 'E. Haaland', minute: "90+6'", order: 209012, half: 2, source: 'api', score: '1 - 2' }] });
  assert.match(r[0], /^90\+6'.*Full time/, 'Full time last, at 90+6\'');
  assert.match(r[1], /^90\+6'.*Man City goal · E\. Haaland/);
});

test('Timeline: a disallowed goal is only the commentary\'s, never a goal the goals feed named', () => {
  const r = rows([at(10, { side: 'home', kind: 'goal', text: 'goal' }), at(40, { side: 'away', kind: 'attack', text: 'attack' })],
    { score: () => ({ home: 1, away: 0 }),
      events: () => [{ kind: 'goal', side: 'home', player: 'K. Havertz', minute: "20'", order: 102000, half: 1, source: 'api', score: '1 - 0' }] });
  assert.ok(r.some(x => /10'.*Arsenal goal disallowed/.test(x)), 'the 10\' one didn\'t count: the score is the named 20\' goal');
  assert.ok(r.some(x => /20'.*Arsenal goal · K\. Havertz/.test(x)), 'the named goal stays a goal');
});

test('Timeline: shots read "shot on goal" / "shot off goal", GOAL API\'s misspellings included', () => {
  const r = rows([at(5, { side: 'home', kind: 'shot', text: 'shot on goal' }), at(6, { side: 'away', kind: 'miss', text: 'shot off goal' }),
    at(7, { side: 'away', kind: 'other', text: 'shot off gsoal' })]);
  assert.match(r[2], /Arsenal shot on goal/);
  assert.match(r[1], /Man City shot off goal/);
  assert.match(r[0], /Man City shot off goal/);
  assert.ok(r.every(x => !/target/.test(x)), 'not "on target" / "off target"');
});

test('Timeline: new lines stay lit as long as the "+N new" badge (4s, then a fade), redraws or not', () => {
  const w = load(['football-data.js', 'commentary.js']);
  w.Commentary.render(w.document.createElement('div'), [at(1, { side: 'home', kind: 'attack', text: 'attack' })], OPTS);
  const css = w.document.getElementById('commentaryCss').textContent;
  assert.match(css, /\.cm-new\{animation:cm-in \.5s ease-out both,cm-glow 5s/);
  assert.match(css, /@keyframes cm-glow\{0%,80%\{/, 'lit for 80% of 5s: 4 seconds');
});

test('Timeline: a line drawn without the team (a player\'s own moments) starts with a capital: "Shot on goal"', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const row = w.Commentary.row(at(73, { side: 'home', kind: 'shot', player: 'J Diamond', text: 'shot on goal' }),
    { team: () => '', photo: () => null });
  assert.match(row.textContent, /^73'.*Shot on goal · J Diamond$/);
});

test('Timeline: goals, cards and subs with no name just say what happened: never "(unknown)"', () => {
  const r = rows([at(5, { side: 'home', kind: 'sub', text: 'substitution' }), at(6, { side: 'away', kind: 'red', text: 'red card' }),
    at(7, { side: 'home', kind: 'corner', text: 'corner' })]);
  assert.match(r[2], /Arsenal substitution$/);
  assert.match(r[1], /Man City red card$/);
  assert.ok(r.every(x => !/unknown/.test(x)));
});

// ---------------------------------------------------------------- Settings page (settings-page.js)

test('Settings: API usage updates on its own (every 15s while shown, and on coming back to the tab), no reload needed', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.match(js, /setInterval\(function \(\) \{ if \(!document\.hidden\) usage\(\); \}, 15000\)/);
  assert.match(js, /addEventListener\('visibilitychange'/);
  assert.match(js, /Date\.now\(\) - oddsCheckedAt >= 60000/, 'The Odds API checked at most once a minute');
});

test('Timeline: a new line keeps its colour when the list is drawn again (more lines, a refresh), until 4s are up', async () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  const a = at(1, { side: 'home', kind: 'attack', text: 'attack' }), b = at(2, { side: 'away', kind: 'attack', text: 'attack' }),
    c = at(3, { side: 'home', kind: 'corner', text: 'corner' });
  w.Commentary.render(box, [a], OPTS);
  w.Commentary.render(box, [a, b], OPTS);   // b comes in: lit
  const lit = () => box.querySelectorAll('.cm-line').filter(r => r.classList.contains('cm-new')).map(r => r.textContent.slice(0, 2));
  assert.deepEqual(lit(), ["2'"]);
  await new Promise(r => setTimeout(r, 50));
  w.Commentary.render(box, [a, b, c], OPTS);   // c comes in too: b is still lit, carrying on (a negative delay)
  assert.deepEqual(lit(), ["3'", "2'"]);
  const bRow = box.querySelectorAll('.cm-line').find(r => r.textContent.startsWith("2'"));
  assert.ok(parseInt(bRow.style.animationDelay, 10) <= -40, 'carries on from where it was: ' + bRow.style.animationDelay);
  w.Commentary.redraw();   // a redraw (e.g. the live stats refresh): still lit
  assert.deepEqual(lit(), ["3'", "2'"]);
});

test('Timeline: "+N new" on the tab adds up while it isn\'t open and stays until it\'s opened; those lines light up then', () => {
  const w = load(['football-data.js', 'commentary.js'], { html: '<div class="card"><div class="card-header">' +
    '<button class="nav-link active" data-bs-target="#liveStats">Stats</button><button class="nav-link" data-bs-target="#commentary">Timeline</button>' +
    '</div><div id="liveStats"></div><div id="commentary"></div></div>' });
  const box = w.document.getElementById('commentary'), tab = w.document.querySelector('[data-bs-target="#commentary"]');
  const a = at(1, { side: 'home', kind: 'attack', text: 'attack' }), b = at(2, { side: 'away', kind: 'attack', text: 'attack' }),
    c = at(3, { side: 'home', kind: 'corner', text: 'corner' }), d = at(4, { side: 'home', kind: 'corner', text: 'corner' });
  const badge = () => (tab.querySelector('.cm-count') || {}).textContent;
  w.Commentary.render(box, [a], OPTS);
  w.Commentary.render(box, [a, b], OPTS);
  assert.equal(badge(), '+1');
  w.Commentary.render(box, [a, b, c, d], OPTS);
  assert.equal(badge(), '+3', 'adds up while the Timeline tab isn\'t open');
  w.tick();   // time passing (timers): still there, not seen yet
  assert.equal(badge(), '+3');
  // opened: the 3 light up now
  w.document.querySelector('[data-bs-target="#liveStats"]').classList.remove('active');
  tab.classList.add('active');
  tab.dispatchEvent(new w.Event('shown.bs.tab'));
  const lit = box.querySelectorAll('.cm-line').filter(r => r.classList.contains('cm-new')).map(r => r.textContent.slice(0, 2));
  assert.deepEqual(lit, ["4'", "3'", "2'"]);
  // while it's open, new lines show the usual "+N new" (not added to the old count)
  w.Commentary.render(box, [a, b, c, d, at(5, { side: 'away', kind: 'attack', text: 'attack' })], OPTS);
  assert.equal(badge(), '+1');
});

test('Timeline: going back to the tab doesn\'t replay a line\'s colour once it\'s done', async () => {
  const w = load(['football-data.js', 'commentary.js'], { html: '<div class="card"><div class="card-header">' +
    '<button class="nav-link" data-bs-target="#liveStats">Stats</button><button class="nav-link active" data-bs-target="#commentary">Timeline</button>' +
    '</div><div id="liveStats"></div><div id="commentary"></div></div>' });
  const box = w.document.getElementById('commentary'), tab = w.document.querySelector('[data-bs-target="#commentary"]');
  const a = at(1, { side: 'home', kind: 'attack', text: 'attack' }), b = at(2, { side: 'away', kind: 'attack', text: 'attack' });
  w.Commentary.render(box, [a], OPTS);
  w.Commentary.render(box, [a, b], OPTS);   // b: new, lit (the tab is open)
  const lit = () => box.querySelectorAll('.cm-line').filter(r => r.classList.contains('cm-new')).length;
  assert.equal(lit(), 1);
  await new Promise(r => setTimeout(r, 5200));   // its 4 seconds and the fade are over
  assert.equal(lit(), 0, 'no longer "new"');
  tab.dispatchEvent(new w.Event('shown.bs.tab'));   // Stats, then back to Timeline
  assert.equal(lit(), 0, 'not replayed');
});

test('Timeline: the "+N" badge never fades to invisible while it\'s still there (it took up space)', () => {
  const w = load(['football-data.js', 'commentary.js']);
  w.Commentary.render(w.document.createElement('div'), [at(1, { side: 'home', kind: 'attack', text: 'attack' })], OPTS);
  const css = w.document.getElementById('commentaryCss').textContent;
  const rule = /\.cm-count\{[^}]*\}/.exec(css)[0];
  assert.doesNotMatch(rule, /cm-pill|forwards/, rule);
});

test('Timeline: a named goal VAR took back (the score dropped below the named goals) shows as disallowed, the latest one', () => {
  const r = rows([at(70, { side: 'away', kind: 'attack', text: 'attack' }), at(86, { side: 'away', kind: 'attack', text: 'attack' })],
    { score: () => ({ home: 1, away: 2 }),
      events: () => [
        { kind: 'goal', side: 'home', player: 'K. Havertz', minute: "40'", order: 104000, half: 1, source: 'api', score: '1 - 1' },
        { kind: 'goal', side: 'home', player: 'J. Timber', minute: "84'", order: 208400, half: 2, source: 'api', score: '2 - 2' }] });
  assert.ok(r.some(x => /84'.*Arsenal goal disallowed · J\. Timber/.test(x)), r.join(' | '));
  assert.ok(r.some(x => /40'.*Arsenal goal · K\. Havertz/.test(x)), 'the earlier one stands');
});

test('Timeline: while the tab is open, "+N" (just the number) goes after the same 4 seconds as the colour', async () => {
  const w = load(['football-data.js', 'commentary.js'], { html: '<div class="card"><div class="card-header">' +
    '<button class="nav-link active" data-bs-target="#commentary">Timeline</button></div><div id="commentary"></div></div>' });
  const box = w.document.getElementById('commentary'), tab = w.document.querySelector('[data-bs-target="#commentary"]');
  const a = at(1, { side: 'home', kind: 'attack', text: 'attack' }), b = at(2, { side: 'away', kind: 'attack', text: 'attack' });
  w.Commentary.render(box, [a], OPTS);
  w.Commentary.render(box, [a, b], OPTS);
  assert.equal(tab.querySelector('.cm-count').textContent, '+1', 'not "+1 new"');
  await new Promise(r => setTimeout(r, 4300));
  assert.equal(tab.querySelector('.cm-count'), null, 'gone, leaving no gap');
  assert.equal(box.querySelectorAll('.cm-pill').length, 0, 'the NEW pills too');
});

test('Timeline: a commentary goal isn\'t called disallowed in its first 3 minutes (the score may not have caught up)', () => {
  const lines = [at(80, { side: 'home', kind: 'goal', text: 'goal' }), at(82, { side: 'away', kind: 'attack', text: 'attack' })];
  assert.ok(rows(lines, { score: () => ({ home: 0, away: 0 }) }).some(x => /80'.*Arsenal goal$/.test(x)), '2 minutes on: not yet');
  lines.push(at(83, { side: 'away', kind: 'attack', text: 'attack' }));
  assert.ok(rows(lines, { score: () => ({ home: 0, away: 0 }) }).some(x => /80'.*goal disallowed/.test(x)), '3 minutes on: disallowed');
});

test('Settings: Extra Markets is On / Off (On: favourite teams\' matches and games watched live), not "All Matches"', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.match(js, /toggle\('extraScope', \[\['favs', 'On'\], \['off', 'Off'\]\]/);
  assert.doesNotMatch(js, /All Matches/);
});

test('Settings: Home / Draw / Away is always ticked and greyed (no "0 credits" for it in Before kick-off)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /Match result off: no odds for the game/);
  assert.doesNotMatch(js, /!preMatchBasic \? '0 credits'/);
  // the template's Tick Tiles: Match Result always picked and greyed (disabled)
  assert.match(js, /\['matchResult'\]\.concat\(opts\.markets \|\| \[\]\)/);
  assert.match(js, /disabled: \['matchResult'\]/);
  assert.match(js, /result\.box\.disabled = true;/);
  assert.doesNotMatch(js, /result\.box\.disabled = !oddsOn\(\)/);
});

test('Settings: a Favourite Teams row under Extra Markets, dimmed while it is Off (chips with ×, Edit opens the Favourites pop-up)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'betting', 'settings.html'), 'utf8');
  assert.ok(js.indexOf("['Favourite Teams', [chips, favNote]]") > js.indexOf("['Extra Markets', ["));   // (the template's Rows)
  assert.match(js, /UI\.chip\(t\.shortName \|\| t\.name, function/);   // the template's Chip, with its ×
  assert.match(js, /opts\.scope === 'off' \? '\.5' : ''/);
  assert.match(js, /Favourites\.openModal\(function/);   // the kit's pop-up, made when it's opened
  assert.doesNotMatch(html, /id="favModal"/);
});

test('Settings: Edit favourites sits on the note line under the chips, not at the end of the chips', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.match(js, /favNote\.appendChild\(addFav\)/);
  assert.match(js, /var addFav = UI\.link\(/);   // the template's Link: grey, like the note, not blue
  assert.doesNotMatch(js, /chips\.appendChild\(addFav\)/);
});

test('Settings: a Competitions row (pick any) first, above Bookmaker, saved as the ones off', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  const at = function (n) { return js.indexOf("['" + n + "', ["); };   // (the template's Rows, in order)
  assert.ok(at('Competitions') < at('Bookmaker') && at('Bookmaker') < at('Extra Markets') && at('Extra Markets') < at('Favourite Teams'));
  assert.match(js, /\/api\/settings\/competitions\?off=/);
  assert.match(js, /\/api\/odds\/cache\/tournaments\/all/);
});

test('Settings: Competitions copes with no list from the server (not "comps.forEach is not a function")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  // (its own name: "comps" is already the count of competitions with games coming up, further down)
  assert.match(js, /compList = Array\.isArray\(r\[6\]\) \? r\[6\] : \[\]/);
  assert.doesNotMatch(js, /comps\.forEach/);
});

test('Settings: the Home / Draw / Away tile is called Match Result (and the bet windows say "1 match result")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.match(js, /\[\['matchResult', 'Match Result', null,/);
});

test('Settings: the Data Refresh and Commentary notes keep a short call count, like the Markets tiles ("· 0 calls")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /GOAL API calls? per refresh/);
  assert.match(js, /'No running commentary · ' \+ nothing\('goal-api', 'calls'\)/, 'nothing, in Steward\'s unit');
  assert.match(js, /' per refresh with it'/);
  assert.match(js, /' per refresh';/);
  assert.match(js, /'No live scores, stats, commentary or bet windows · ' \+ nothing\('goal-api', 'calls'\)/);
});

test('Settings: no "Pick any." in the notes', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /Pick any\./);
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'betting', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'betting', 'page.html'), 'utf8');
  assert.doesNotMatch(html, /Pick any\./);
});

test('Settings: GOAL API has Refresh Matches\' four parts as rows (teams, squads, fixtures, results), like its pop-up', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  ['per teams refresh', 'per squads refresh', 'per fixtures refresh', 'per results refresh'].forEach(function (r) {
    assert.ok(js.indexOf("' " + r + "'") >= 0, r);
  });
  assert.doesNotMatch(js, /'Per matches refresh'/);
  assert.match(js, /F\.costLine\(o\)/, 'each row\'s cost is Steward\'s line (costs-from-steward)');
});

test('Cost lines read number first: Steward\'s "up to 326 calls" shows as "326 calls (max)" (never "up to ...")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'shared', 'steward-costs.js'), 'utf8');
  const src = js.slice(js.indexOf('function numberFirst'), js.indexOf('function offerFor'));
  const costLine = new Function(src + '; return costLine;')();
  const all = text => ({ choices: [{ kind: 'ALL', text }] });
  assert.strictEqual(costLine(all('6 calls · 533 remaining')), '6 calls');
  assert.strictEqual(costLine(all('up to 326 calls · 533 remaining')), '326 calls (max)', 'the most it can be: number first, (max) after');
  assert.strictEqual(costLine(all('about 72 calls · 533 remaining')), '~72 calls', 'learnt');
  assert.strictEqual(costLine({ why: '87 calls needed, 60 remaining', choices: [] }), '87 calls', 'doesn\'t fit: the amount needed');
});

test('Settings: each API box\'s title has its Low / Medium / High Usage badge on its right (no "About 21 matches a month")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /api-matches/);
  assert.match(js, /level: level,/, 'the kit\'s usage box puts the level badge on the title\'s right');   // (settings-page.test.js)
  // the level is Steward's (usage-from-steward): the template's box draws Low / Medium / High from its answer
  assert.match(js, /levelOf\('odds-api', oddsTotal, 60, 25\)/);
  assert.match(js, /levelOf\('goal-api', perMatch, 10, 5\)/);
  assert.doesNotMatch(js, /function usageLevel/);
  assert.doesNotMatch(js, /No Live Usage/);
  assert.doesNotMatch(js, /'No Usage'/);
});
test('Settings: no separate Per match rows: the match total is in brackets on Per bet window / Per data refresh', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /\['Per match', 'about '/);
  assert.doesNotMatch(js, /\['Per match', pl\(oddsTotal/);
  assert.match(js, /' \(' \+ oddsTotal \+ ' per match\)'/);
});

test('Settings: each competition button says how many teams it has ("Premier League 20 teams")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.match(js, /c\.teams \? c\.teams \+ ' teams' : null\]/);   // the toggle's note after each label
});

test('Settings: the API usage rows read cost first ("12 credits per match result refresh"); boxes titled "... Usage"', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  // (each row also names its action: a link to its calls, call-breakdown)
  assert.match(js, /\[oddsPart\(0\) \+ ' per match result refresh', false, \{ action: 'odds'/);
  assert.match(js, /\[oddsPart\(1\) \+ ' per extra markets refresh', false, \{ action: 'extra-markets'/);
  assert.match(js, /\[oddsPart\(2\) \+ ' per bet window' \+ \(oddsTotal \? ' \(' \+ oddsTotal \+ ' per match\)' : ''\), true, \{ action: 'bet-window'/);
  assert.match(js, /' per data refresh \(~' \+ perMatch \+ ' per match\)'/, 'a followed match like a bet window: a refresh, then the match in brackets');
  assert.doesNotMatch(js, /\['Per /);
  assert.match(js, /api\('The Odds API Usage'/);
  assert.match(js, /api\('GOAL API Usage'/);
});

test('Settings: the Live Odds note is short like the others ("· 5 credits per bet window"; off: "· 0 credits")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /Odds API credits? per refresh/);
  assert.match(js, /' per bet window';/);
});

test('Settings: the cards go General, then Storage, then APIs (the template\'s, with the app\'s APIs card for its keys)', () => {
  const ui = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'java', 'io', 'github', 'freid001', 'sportsbettingassistant', 'config', 'BettingUi.java'), 'utf8');
  assert.match(ui, /new UiSlot\("keysCard", "betting\/settings", "apisCard", 10\)/);
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'betting', 'settings.html'), 'utf8');
  assert.match(html, /<div id="apisCard"><\/div>/, 'the kit\'s card, built by settings-page.js (settings-page.test.js)');
});
test('Refresh options: only the server\'s; the old browser copy is never sent back (Reset Default Settings stays Extra Markets Off)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'shared', 'football-data.js'), 'utf8');
  const src = js.slice(js.indexOf('function refreshOptions'), js.indexOf('function saveRefreshOptions'));
  assert.doesNotMatch(src, /sendJson/);
  assert.match(src, /localStorage\.removeItem\(k\)/);
});

test('Setup: the API Keys block: a space above, what to do (Click ⓘ ...) on its own line; the welcome is the app\'s', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'betting', 'settings.html'), 'utf8');
  assert.match(html, /Both have free &amp; paid plans\.<\/div>\s*<div>Click <span class="fw-semibold">ⓘ<\/span> to see how to get a key\.<\/div>/);
  assert.match(html, /<div class="mb-3">The app uses/);
  const yaml = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'application.yaml'), 'utf8');
  assert.match(yaml, /Sports Betting Assistant uses team stats to make predictions/);   // Setup's welcome (local-app.description)
  assert.match(yaml, /about: https:\/\/github\.com\/Freid001\/sports-betting-assistant#readme/);   // its Read more
});

test('Styles: the app\'s own CSS lives in static/css/app.css, linked from the page head (on top of the template\'s)', () => {
  const page = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'betting', 'page.html'), 'utf8');
  assert.match(page, /<link rel="stylesheet" href="\/css\/app\.css">/);
  const css = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'css', 'app.css'), 'utf8');
  assert.match(css, /\.odds-very-good \{/);
  assert.doesNotMatch(css, /\.btn-theme \{/);   // the template's
});

test('Setup / Settings words (application.yaml local-app.text): each point quoted, so a comma doesn\'t split it in two', () => {
  const yaml = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'application.yaml'), 'utf8');
  assert.match(yaml, /clear: \["Clears matches, odds and stats", "Keeps your API keys, settings and favourites"\]/);
  assert.match(yaml, /delete: \["Deletes everything, including your API keys"\]/);
  assert.match(yaml, /reset: \["Puts every setting back to the defaults", "Keeps your API keys, favourites and data"\]/);
});

test('the app\'s scripts stay small enough to change safely: none over 900 lines; the match page loads its parts before itself', () => {
  const dir = path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js');
  const big = fs.readdirSync(dir, { recursive: true }).filter(f => f.endsWith('.js'))   // (in their folders: match/, live/...)
    .map(f => [f, fs.readFileSync(path.join(dir, f), 'utf8').split('\n').length]).filter(x => x[1] > 900);
  assert.deepStrictEqual(big, []);
  const page = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'betting', 'football-match.html'), 'utf8');
  const order = ['match-players', 'match-explain', 'match-media', 'match-bets', 'match-prediction', 'match-page'].map(n => page.indexOf('/js/match/' + n + '.js'));
  assert.ok(order.every((at, i) => at > 0 && (i === 0 || at > order[i - 1])), 'each part, then match-page.js');
});

test('the match page\'s parts: everything one asks of window.MatchPage (M.x) is given by one of them', () => {
  const dir = path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js');
  const files = fs.readdirSync(dir).filter(f => /^match-(page|players|explain|media|bets|prediction)\.js$/.test(f));
  const all = files.map(f => fs.readFileSync(path.join(dir, f), 'utf8')).join('\n');
  const given = new Set();
  for (const m of all.matchAll(/Object\.assign\(M, \{([^}]*)\}\)/g)) m[1].split(',').forEach(p => given.add(p.split(':')[0].trim()));
  for (const m of all.matchAll(/Object\.defineProperty\(M, '(\w+)'/g)) given.add(m[1]);
  const asked = new Set([...all.matchAll(/\bM\.(\w+)/g)].map(m => m[1]));
  assert.deepStrictEqual([...asked].filter(n => !given.has(n)).sort(), [], 'asked for but given by none');
});

// ---------------------------------------------------------------- the trace (the template's Tracing)

test('Trace: the app traces its external APIs (GOAL API, The Odds API, BBC) and names its background jobs', () => {
  const java = p => fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'java', 'io', 'github', 'freid001', 'sportsbettingassistant', p), 'utf8');
  // built from Spring's RestClient.Builder, which observes each call; named for the trace (not counted twice by an interceptor)
  assert.match(java('vendor/goalapi/GoalApiClient.java'), /observationConvention\(ApiCalls\.named\("GOAL API"\)\)/);
  assert.match(java('vendor/theoddsapi/OddsApiClient.java'), /observationConvention\(ApiCalls\.named\("The Odds API"\)\)/);
  assert.doesNotMatch(java('vendor/goalapi/GoalApiClient.java') + java('vendor/theoddsapi/OddsApiClient.java'), /ApiCalls\.recording/);
  assert.match(java('vendor/bbc/BbcScraper.java'), /ApiCalls\.record\("BBC", req\.uri\(\), res\.statusCode\(\)/);
  assert.match(java('service/LiveService.java'), /ApiCalls\.job\("Live refresh", refresher::refresh\)/);
  assert.match(java('service/StatsRefreshService.java'), /ApiCalls\.job\("Refresh Matches", \(\) -> run\(s, parts\)\)/);
});

// ---------------------------------------------------------------- page scripts stay small (code-health spec)

test('No page script is over 600 lines (split it into parts, as live.js and value-check.js were)', () => {
  const root = path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js');
  const walk = d => fs.readdirSync(d, { withFileTypes: true })
    .flatMap(e => e.isDirectory() ? walk(path.join(d, e.name)) : e.name.endsWith('.js') ? [path.join(d, e.name)] : []);
  const big = walk(root).map(f => [path.relative(root, f), fs.readFileSync(f, 'utf8').split('\n').length])
    .filter(([, n]) => n > 600).map(([f, n]) => f + ': ' + n + ' lines');
  assert.deepStrictEqual(big, []);
});

test('Settings: the page holds no prices: every cost is Steward\'s (settings-costs-from-steward)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /'· 1 credit'|2 \* competitions|perWindow|'2 credits per competition'|' · 2 calls per refresh'|1 call per refresh/);
  assert.doesNotMatch(js, /actions\/' \+ a \+ '\/confirmation|line\('(odds|extra-markets|bet-window)'/, 'no counts priced for the Odds API rows');
  assert.match(js, /\/price/);
  assert.doesNotMatch(js, /markets=h2h|odds \* windows|BET_WINDOWS \|\| \[\]\)\.length/, 'nor which markets a refresh asks, nor how many windows');
});


// js-tidy: Steward counts and prices the parts that have calls lists; the pages never hand it a count of their own
test('No page passes Steward a count for a part with a calls list (Refresh Matches, Refresh Odds)', () => {
  const read = f => fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'pages', f), 'utf8');
  for (const f of ['football-page.js', 'settings-page.js']) {
    const js = read(f);
    assert.doesNotMatch(js, /est\.parts|freshParts/, f + ': the estimate\'s per-part counts');
    assert.doesNotMatch(js, /offerFor\('(teams|fixtures|results|squads|odds|extra-markets)'|offerFor\(b\[0\]/, f + ': units for a listed part');
    assert.doesNotMatch(js, /action: '(teams|fixtures|results|squads|odds|extra-markets)', units:/, f + ': a plan part with units');
  }
});
