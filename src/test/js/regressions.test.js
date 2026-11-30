// Regression guards: things that were fixed, broke again, or were changed on purpose and must stay that way.
// Each test names what it protects. Page layout comes from the templates themselves (read as text), behaviour from
// the scripts in the fake DOM.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('fs');
const path = require('path');
const { load } = require('./load-scripts');

const TEMPLATES = path.join(__dirname, '..', '..', 'main', 'resources', 'templates');
const template = name => fs.readFileSync(path.join(TEMPLATES, name), 'utf8');
const OPTS = { team: s => (s === 'home' ? 'Arsenal' : 'Man City'), photo: () => null };

// ---------------------------------------------------------------- the match page's layout (football-match.html)

test('match page: the Live card\'s tabs are Stats, Timeline and TV & Radio (not Commentary)', () => {
  const html = template('football-match.html');
  const card = html.slice(html.indexOf('id="liveCard"'), html.indexOf('</ul>', html.indexOf('id="liveCard"')));
  const tabs = [...card.matchAll(/data-bs-toggle="tab"[^>]*>([^<]+)</g)].map(m => m[1].trim());
  assert.deepEqual(tabs, ['Stats', 'Timeline', 'TV &amp; Radio']);
});

test('match page: the live card is called just "Live"', () => {
  const html = template('football-match.html');
  const card = html.slice(html.indexOf('id="liveCard"'), html.indexOf('</span>', html.indexOf('id="liveCard"')));
  assert.match(card, />Live$/);
});

test('match page: the Prediction card has no Rest of game tab', () => {
  assert.doesNotMatch(template('football-match.html'), /Rest of game/);
});

test('match page: the Prediction and Bets card footers have the "Updated" note and the source', () => {
  const html = template('football-match.html');
  assert.match(html, /id="predictionNote"/);
  assert.match(html, /id="marketsNote"/);
  assert.match(html, /the-odds-api\.com/);
});

test('match page: the player pop-up header is one line (name, then team) with the Match | Season tabs in it', () => {
  const html = template('football-match.html');
  const head = html.slice(html.indexOf('id="playerModal"'), html.indexOf('modal-body', html.indexOf('id="playerModal"')));
  assert.match(head, /d-flex align-items-baseline[^"]*">\s*<h2[^>]*id="playerModalTitle"[^>]*><\/h2>\s*<span[^>]*id="playerModalSub"/,
    'name and team side by side');
  assert.match(head, /id="playerModalTabs"/, 'the tabs sit in the red header');
});

// ---------------------------------------------------------------- the Football page's layout (football.html)

test('Football page: Refresh Matches comes before Refresh Odds, and there is no Watch Live button', () => {
  const html = template('football.html');
  assert.ok(html.indexOf('Refresh Matches') >= 0 && html.indexOf('Refresh Matches') < html.indexOf('Refresh Odds'));
  assert.doesNotMatch(html, /Watch Live/);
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
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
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
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /toggle\('extraScope', \[\['favs', 'On'\], \['off', 'Off'\]\]/);
  assert.doesNotMatch(js, /All Matches/);
});

test('Settings: the bet windows\' cost counts the extra markets only with Extra Markets On (Off: the match result only)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /var ticked = opts\.scope === 'off' \? \[\] : rows\.filter/);
});

test('Settings: Home / Draw / Away is always ticked and greyed (no "0 credits" for it in Before kick-off)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /Match result off: no odds for the game/);
  assert.doesNotMatch(js, /!preMatchBasic \? '0 credits'/);
  assert.match(js, /'Who wins, and the main over\/under 2\.5 goals line, for every match', true\);\s*result\.note\.textContent = matchMarketsNote\(\);\s*result\.cb\.disabled = true;/);
  assert.doesNotMatch(js, /result\.cb\.disabled = !oddsOn\(\)/);
});

test('Settings: a Favourite Teams row under Extra Markets, dimmed while it is Off (chips with ×, Edit opens the Favourites pop-up)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.ok(js.indexOf("row(tb, 'Favourite Teams')") >= 0 && js.indexOf("row(tb, 'Favourite Teams')") > js.indexOf("row(tb, 'Extra Markets')"));
  assert.match(js, /opts\.scope === 'off' \? '\.5' : ''/);
  assert.match(js, /Favourites\.openModal\(\$\('favModal'\)/);
  assert.match(html, /id="favModal"/);
});

test('Settings: Edit favourites sits on the note line under the chips, not at the end of the chips', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /favNote\.appendChild\(addFav\)/);
  assert.match(js, /btn btn-link btn-sm p-0 align-baseline link-secondary/);   // grey, like the note, not blue
  assert.doesNotMatch(js, /chips\.appendChild\(addFav\)/);
});

test('Settings: a Competitions row (pick any) first, above Bookmaker, saved as the ones off', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  const at = function (n) { return js.indexOf("row(tb, '" + n + "')"); };
  assert.ok(at('Competitions') < at('Bookmaker') && at('Bookmaker') < at('Extra Markets') && at('Extra Markets') < at('Favourite Teams'));
  assert.match(js, /\/api\/settings\/competitions\?off=/);
  assert.match(js, /\/api\/odds\/cache\/tournaments\/all/);
});

test('Settings: Competitions copes with no list from the server (not "comps.forEach is not a function")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  // (its own name: "comps" is already the count of competitions with games coming up, further down)
  assert.match(js, /compList = Array\.isArray\(r\[6\]\) \? r\[6\] : \[\]/);
  assert.doesNotMatch(js, /comps\.forEach/);
});

test('Settings: each extra market tile just says "· 1 credit"', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /x\.note\.textContent = ok \? '· 1 credit' : '· not at ' \+ name;/);
});

test('Settings: the Home / Draw / Away tile is called Match Result (and the bet windows say "1 match result")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /tick\('matchResult', 'Match Result',/);
});

test('Settings: the Match Result tile says the total for the competitions on ("· 10 credits" for 5)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  const src = js.slice(js.indexOf('function matchMarketsNote'), js.indexOf('function liveUsage'));
  const note = function (competitions) { return new Function('competitions', src + '; return matchMarketsNote();')(competitions); };
  assert.strictEqual(note(5), '· 10 credits');
  assert.strictEqual(note(null), '· 2 credits per competition');
});

test('Settings: the Data Refresh and Commentary notes keep a short call count, like the Markets tiles ("· 0 calls")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /GOAL API calls? per refresh/);
  assert.match(js, /'No running commentary · 0 calls'/);
  assert.match(js, /'Reads the running commentary at each data refresh · 1 call per refresh'/);
  assert.match(js, /' · 2 calls per refresh'/);
  assert.match(js, /'No live scores, stats, commentary or bet windows · 0 calls'/);
});

test('Settings: no "Pick any." in the notes', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /Pick any\./);
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.doesNotMatch(html, /Pick any\./);
});

test('Settings: GOAL API has Refresh Matches\' four parts as rows (teams, squads, fixtures, results), like its pop-up', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  ['per teams refresh', 'per squads refresh', 'per fixtures refresh', 'per results refresh'].forEach(function (r) {
    assert.ok(js.indexOf("' " + r + "'") >= 0, r);
  });
  assert.doesNotMatch(js, /'Per matches refresh'/);
  const src = js.slice(js.indexOf('function matchesRefreshText'), js.indexOf('/** The Match Result tile'));
  const text = new Function('var window = {};' + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'ui.js'), 'utf8') + 'var UI = window.UI;' + src + '; return matchesRefreshText;')();
  assert.deepStrictEqual(text({ competitions: 6, squads: 10, players: 2, statsCalls: 3 }),
    [['6 calls', ''], ['12 calls', ''], ['6 calls', ''], ['3 calls', '']]);
  // the most it can be: the number first, "(max)" after (not "up to ...")
  assert.deepStrictEqual(text({ competitions: 6, squads: 206, players: 120, statsCalls: 42, squadsMax: true, resultsMax: true }),
    [['6 calls', ''], ['326 calls', ' (max)'], ['6 calls', ''], ['42 calls', ' (max)']]);
  assert.deepStrictEqual(text({ competitions: 6, squads: 0, players: 0, statsCalls: 3 })[1], ['1 call per team', '']);
  assert.doesNotMatch(js.slice(js.indexOf('function matchesRefreshText'), js.indexOf('/** The Match Result tile')), /'up to '/);
  assert.strictEqual(text(null), null);
});

test('Settings: each API box\'s title has the Low / Medium / High Usage badge on its right (no "About 21 matches a month")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /api-matches/);
  assert.doesNotMatch(js, /if \(r\[1\] && level\)/);
  assert.match(js, /var b = el\('span', 'badge flex-shrink-0 ' \+ level\[1\], level\[0\]\);\s*b\.title = level\[2\];\s*head\.appendChild\(b\);/);
});

test('Settings: the API boxes\' badge says Low / Medium / High Usage (not just "High")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /\['Low Usage', 'text-bg-success'/);
  assert.match(js, /\['Medium Usage', 'text-bg-warning'/);
  assert.match(js, /\['High Usage', 'text-bg-danger'/);
  // nothing used following games (e.g. Data Refresh off): just Low Usage (the refreshes still use some)
  assert.match(js, /if \(!perMatch\) return \['Low Usage', 'text-bg-success'/);
  assert.doesNotMatch(js, /No Live Usage/);
  assert.doesNotMatch(js, /'No Usage'/);
});

test('Settings: no separate Per match rows: the match total is in brackets on Per bet window / Per data refresh', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /\['Per match', 'about '/);
  assert.doesNotMatch(js, /\['Per match', pl\(oddsTotal/);
  assert.match(js, /' \(' \+ oddsTotal \+ ' per match\)'/);
});

test('Settings: each competition button says how many teams it has ("Premier League 20 teams")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /if \(c\.teams\) label\.appendChild\(el\('span', 'small opacity-75 ms-1', c\.teams \+ ' teams'\)\)/);
});

test('Settings: the API usage rows read cost first ("12 credits per match result refresh"); boxes titled "... Usage"', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /\+ ' per match result refresh'\]/);
  assert.match(js, /\[pl\(preMatchScope === 'off' \? 0 : pre \* preMatchFavGames, 'credit'\) \+ ' per extra markets refresh'\]/);
  assert.match(js, /\[pl\(odds, 'credit'\) \+ ' per bet window' \+ \(oddsTotal \? ' \(' \+ oddsTotal \+ ' per match\)' : ''\), true\]/);
  assert.match(js, /\[pl\(perRefresh, 'call'\) \+ ' per data refresh' \+ \(m \? ' \+ 1 per event \(about ' \+ perMatch \+ ' per match\)' : ''\), true\]/);
  assert.doesNotMatch(js, /\['Per /);
  assert.match(js, /api\('The Odds API Usage'/);
  assert.match(js, /api\('GOAL API Usage'/);
});

test('Settings: the Live Odds note is short like the others ("· 5 credits per bet window"; off: "· 0 credits")', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.doesNotMatch(js, /Odds API credits? per refresh/);
  assert.match(js, /' credit' \+\s*\(perWindow === 1 \? '' : 's'\) \+ ' per bet window'/);
});

test('Settings: each API\'s usage bar is at the bottom of its usage box (not under its key)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /var used = el\('div', 'mt-auto pt-2 api-bar'\); used\.id = 'usage-' \+ barId;/);
  assert.doesNotMatch(js, /used\.id = 'usage-' \+ k\.name/);
  // the boxes are on the page before their bars are drawn
  assert.ok(js.indexOf('box.replaceChildren(grid);') < js.indexOf("drawBar('odds-api', actual.odds, many("));
});

test('Settings: each API\'s ⓘ (what it\'s for, plans, getting a key) is on its usage box\'s title, not the key row', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /if \(keyInfo\[barId\]\) title\.appendChild\(infoButton\(keyInfo\[barId\]\)\)/);
  const row = js.slice(js.indexOf('function keyRow'), js.indexOf('function keyRow') + 600);
  assert.doesNotMatch(row, /name\.appendChild\(info\)/);
});

test('Settings: the usage bar is green, yellow at 75%+, red at 90%+ (all used: a full red bar)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  const src = js.slice(js.indexOf('function barColour'), js.indexOf('function bar('));
  const barColour = new Function(src + '; return barColour;')();
  assert.strictEqual(barColour(30), 'bg-success');
  assert.strictEqual(barColour(64), 'bg-success');
  assert.strictEqual(barColour(75), 'bg-warning');
  assert.strictEqual(barColour(95), 'bg-danger');
  assert.strictEqual(barColour(100), 'bg-danger');
});

test('Settings: Visual is now General, with a Reset Settings button (asks first, POST /api/settings/reset)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /<div class="card-header py-2 fw-semibold">General<\/div>/);
  // at the bottom of the card, like Storage's Clear Data: what it does (bullets, in a blue block), then the button
  assert.match(html, /<li>Keeps your API keys, favourites and data<\/li><\/ul>\s*<button type="button" class="btn btn-sm btn-info-emphasis mt-2" id="resetSettings"/);
  assert.match(html, />Reset Default Settings<\/button>/);
  assert.doesNotMatch(html, />Visual</);
  assert.match(html, /id="resetSettings"/);
  assert.match(html, /id="resetSettingsModal"/);
  assert.match(js, /F\.sendJson\('\/api\/settings\/reset'\)/);
});

test('Settings: the cards go General, then Storage, then APIs', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  const g = html.indexOf('<div class="card-header py-2 fw-semibold">General</div>');
  const st = html.indexOf('<span class="fw-semibold me-auto">Storage</span>');
  const api = html.indexOf('<span class="fw-semibold me-auto">APIs</span>');
  assert.ok(g > 0 && g < st && st < api);
});

test('Settings: the API ⓘ pop-up shows the key\'s state in one line: green valid, red invalid, blue none saved', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  const src = js.slice(js.indexOf('function keyState'), js.indexOf('function showInfo'));
  const keyState = new Function(src + '; return keyState;')();
  assert.deepStrictEqual(keyState(true, undefined), ['alert-success', '✓ Your API Key Is Valid']);
  assert.deepStrictEqual(keyState(true, false), ['alert-danger', '✗ Your API Key Is Invalid']);
  assert.deepStrictEqual(keyState(false, undefined), ['alert-info', 'No API Key Saved']);
  assert.doesNotMatch(js, /Your key is saved/);
  assert.doesNotMatch(js, /How to get your key/);
});

test('Settings: the API ⓘ pop-up\'s Used for and Plans are boxes side by side, like the refresh pop-ups', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /col\.appendChild\(UI\.box\(title, items, link\)\)/);   // the UI kit's box
  assert.match(js, /box\('Used for', info\.uses\);\s*box\('Plans', info\.plans, more\);/);
});

test('Settings: no API usage row is bold (the per match rows look like the rest)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /tr\.appendChild\(el\('td', 'ps-0 py-0 w-100', r\[0\]\)\);/);
  assert.doesNotMatch(js, /r\[1\] \? ' fw-semibold text-body'/);
});

test('Settings: Clear Data, Delete Local Storage and Reset Default Settings notes: short bullets in blue / red blocks', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /el\('button', 'btn btn-sm btn-danger-emphasis', 'Delete Local Storage'\)/);
  assert.match(js, /actionRow\(clear, \['Clears matches, odds and stats', 'Keeps your API keys, settings and favourites'\s*\], 'alert alert-info px-3 py-2', 'Clear your data'\)/);
  // Clear Data makes no backup copy now
  assert.doesNotMatch(js, /backup/i);
  assert.match(js, /actionRow\(del, \['Deletes everything, including your API keys', \['This can\\'t be undone!', true\]\], 'alert alert-danger px-3 py-2',\s*'Delete your local storage'\)/);
  assert.match(js, /UI\.block\(cls\.indexOf\('danger'\) >= 0 \? 'danger' : 'info', title, note, button\)/);   // the UI kit's block (bold bullets: ui.test.js)
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /<li>Puts every setting back to the defaults<\/li>/);
  // each block has a title
  assert.match(html, /<div class="fw-semibold mb-1">Reset your settings<\/div>/);
});

test('Settings: Storage\'s second tab is Cloud Backup', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /aria-controls="storageCloud" aria-selected="false">Cloud Backup<\/button>/);
});

test('Settings: the Clear Data, Delete and Reset pop-ups: the page\'s block on top, then boxes (Clears / Keeps ...)', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  const modal = function (id) { const i = html.indexOf('id="' + id + '"'); return html.slice(i, html.indexOf('modal-footer', i)); };
  const order = function (m, a, b) { assert.ok(m.indexOf(a) >= 0 && m.indexOf(a) < m.indexOf(b), a + ' before ' + b); };
  order(modal('clearData'), '>Clears matches, odds and stats</li>', '<div class="fw-semibold text-body">Clears</div>');
  order(modal('clearData'), '>Clears</div>', '>Keeps</div>');
  order(modal('resetSettingsModal'), '>Puts every setting back to the defaults</li>', '<div class="fw-semibold text-body">Resets</div>');
  order(modal('resetSettingsModal'), '>Resets</div>', '>Keeps</div>');
  order(modal('deleteData'), '>Deletes everything, including your API keys</li>', '<div class="fw-semibold text-body">Deletes</div>');
  // the blocks in the pop-ups have no title (the pop-up's own title says it)
  ['Clear your data', 'Reset your settings', 'Delete your local storage'].forEach(function (t) {
    ['clearData', 'resetSettingsModal', 'deleteData'].forEach(function (id) { assert.ok(modal(id).indexOf('>' + t + '</div>') < 0, id + ': ' + t); });
  });
  order(modal('deleteData'), '>Deletes</div>', 'id="deleteDataConfirm"');
  assert.match(modal('deleteData'), /<li class="fw-semibold">This can't be undone!<\/li>/);
  assert.doesNotMatch(modal('deleteData'), /Its file is emptied/);
  // Cloud Backup: just "Coming later"
  const i = html.indexOf('id="storageCloud"');
  assert.match(html.slice(i, i + 120), /<span class="text-muted">Coming later<\/span>/);
  assert.doesNotMatch(html, /Synced folder/);
});

test('Settings: under Theme, the theme\'s three colours as tiles (Main, Dark, Light), following the theme picked', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  const p = html.slice(html.indexOf('id="themePalette"'), html.indexOf('id="themePalette"') + 1500);
  assert.match(p, /style="background:var\(--theme\)"><\/div><div class="px-2 py-1"><div class="fw-semibold text-body">Main/);
  assert.match(p, /style="background:var\(--theme-hover\)"><\/div><div class="px-2 py-1"><div class="fw-semibold text-body">Hover/);
  assert.match(p, /color-mix\(in srgb, var\(--theme\) 55%, #fff\)"><\/div><div class="px-2 py-1"><div class="fw-semibold text-body">Light/);
  assert.doesNotMatch(html, /The colour of the top bar, card headers and buttons\./);
  const frag = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'fragments.html'), 'utf8') +
    fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'css', 'app.css'), 'utf8');   // (the styles)
  assert.match(frag, /\.theme-swatch-bar \{/);
});

test('Settings: the Delete, Clear and Reset pop-ups are titled like their buttons', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  ['Delete Local Storage', 'Clear Data', 'Reset Default Settings'].forEach(function (t) {
    assert.ok(html.indexOf('<h2 class="modal-title h5">' + t + '</h2>') >= 0, t);
  });
});

test('Settings: the pop-ups\' buttons say the same as the page\'s (Delete Local Storage, Clear Data, Reset Default Settings)', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /id="deleteDataOk" disabled>Delete Local Storage<\/button>/);
  assert.match(html, /id="clearDataOk">Clear Data<\/button>/);
  assert.match(html, /id="resetSettingsOk">Reset Default Settings<\/button>/);
});

test('Settings: the Hover theme tile says Buttons on hover (lighter on most themes, darker on Sunflower / Tangerine: not "Dark")', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /<div class="fw-semibold text-body">Hover<\/div><div class="text-muted">Buttons on hover<\/div>/);
});

test('Settings: the theme tiles are kept narrow (not the full width)', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /id="themePalette" style="max-width:30rem"/);
});

test('Refresh options: only the server\'s; the old browser copy is never sent back (Reset Default Settings stays Extra Markets Off)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'football-data.js'), 'utf8');
  const src = js.slice(js.indexOf('function refreshOptions'), js.indexOf('function saveRefreshOptions'));
  assert.doesNotMatch(src, /sendJson/);
  assert.match(src, /localStorage\.removeItem\(k\)/);
});

test('Settings: Delete Local Storage also clears this browser\'s remembered bits (a blank restart)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  const i = js.indexOf("F.sendJson('/api/settings/storage/delete')");
  assert.match(js.slice(i, i + 400), /localStorage\.clear\(\)/);
});

test('Settings: Storage\'s first row is System Registry: its key in a fixed box (none: "Not registered", red)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /el\('td', 'text-nowrap fw-semibold pt-2', st\.registry \|\| 'Registry'\)/);
  assert.match(js, /keyBox\.type = 'text'; keyBox\.disabled = true;/);
  assert.match(js, /keyBox\.placeholder = 'Not registered';/);
  assert.match(js, /\(st\.chosen \? '' : ' is-invalid'\)/);
  assert.doesNotMatch(js, /function storageState/);   // no tick any more
  assert.ok(js.indexOf("st.registry || 'Registry'") < js.indexOf("'Database'"));
});

test('Settings: the Clear Data, Delete Local Storage and Reset Default Settings buttons sit inside their blocks', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /UI\.block\(.*, title, note, button\)/);   // the button goes inside (ui.test.js)
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, />Reset Default Settings<\/button><\/div>\s*<\/div>/);
});

test('Settings: each block\'s button takes its colour (info: Clear Data, Reset Default Settings; danger: Delete Local Storage)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /el\('button', 'btn btn-sm btn-info-emphasis', 'Clear Data'\)/);
  assert.match(js, /el\('button', 'btn btn-sm btn-danger-emphasis', 'Delete Local Storage'\)/);
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /class="btn btn-sm btn-info-emphasis mt-2" id="resetSettings"/);
});

test('Settings: the block buttons are filled with their block\'s text colour (Bootstrap\'s info / danger text emphasis)', () => {
  const frag = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'fragments.html'), 'utf8') +
    fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'css', 'app.css'), 'utf8');   // (the styles)
  assert.match(frag, /\.btn-info-emphasis \{[^}]*--bs-btn-bg:var\(--bs-info-text-emphasis\)/);
  assert.match(frag, /\.btn-danger-emphasis \{[^}]*--bs-btn-bg:var\(--bs-danger-text-emphasis\)/);
});

test('Settings: the Clear / Delete / Reset blocks use the whole width (no empty column on their left)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /var td = el\('td', 'pt-2 px-0'\);[^\n]*\n\s*td\.setAttribute\('colspan', '3'\);/);
  assert.doesNotMatch(js, /r\.appendChild\(el\('td'\)\);   \/\/ \(no name/);
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /<div class="card-footer bg-transparent small">\s*<div class="alert alert-info px-3 py-2 mb-0">/);   // now in General's footer
});

test('Settings: the block buttons turn a little lighter on hover (not near-black)', () => {
  const frag = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'fragments.html'), 'utf8') +
    fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'css', 'app.css'), 'utf8');   // (the styles)
  assert.match(frag, /--bs-btn-hover-bg:color-mix\(in srgb, var\(--bs-info-text-emphasis\) 80%, #fff\)/);
  assert.match(frag, /--bs-btn-hover-bg:color-mix\(in srgb, var\(--bs-danger-text-emphasis\) 80%, #fff\)/);
  assert.doesNotMatch(frag, /#03343e|#3a0e12/);
});

test('Settings: the System Registry box is as wide as the Database box (the Save column left empty)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /var regTd = el\('td', 'w-100 pt-2'\);/);
  assert.match(js, /reg\.appendChild\(regTd\);\s*reg\.appendChild\(el\('td'\)\);/);
});

test('Settings: an API key row shows Save or Remove, not both (saved and unchanged: Remove; else Save)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  const src = js.slice(js.indexOf('function keyButton'), js.indexOf('function keyRow'));
  const keyButton = new Function(src + '; return keyButton;')();
  assert.strictEqual(keyButton(false, '', ''), true);             // nothing saved: Save
  assert.strictEqual(keyButton(true, 'abc', 'abc'), false);       // saved, unchanged: Remove
  assert.strictEqual(keyButton(true, 'abc', 'abcd'), true);       // changed: Save
  assert.match(js, /remove\.classList\.toggle\('d-none', showSave\)/);
});

test('Setup: three steps (General, Storage, API Keys) with Next / Back / Finish, using the Settings page\'s controls', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'setup.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /<h1 class="h3 mb-3">Setup<\/h1>/);
  assert.match(html, /<div class="container pb-5">/);   // as wide as Settings (no narrower max-width)
  // each card's header: its name, and "Step n of 3" on the right (no numbered pills)
  const at = function (t, n) { return html.indexOf('<span class="fw-semibold me-auto">' + t + '</span><span class="small text-muted">Step ' + n + ' of 3</span>'); };
  assert.ok(at('General', 1) > 0 && at('General', 1) < at('Storage', 2) && at('Storage', 2) < at('API Keys', 3));
  assert.doesNotMatch(html, /setup-pill/);
  ['id="themes"', 'id="stakeBar"', 'id="animations"', 'id="sounds"', 'id="storage"', 'id="keys"', 'id="setupStorageNext"', 'id="setupFinish"', 'id="apiInfo"']
    .forEach(function (id) { assert.ok(html.indexOf(id) >= 0, id); });
  assert.match(html, /window\.SETUP = true/);
  assert.match(html, /\/js\/settings-page\.js[\s\S]*\/js\/setup-page\.js/);
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  // Settings-only parts are skipped on Setup (no Odds / Live Data, no Clear / Delete, no reload: Finish instead)
  assert.match(js, /if \(!\$\('refreshBox'\)\) return;/);
  assert.match(js, /if \(\$\('liveRefresh'\)\) F\.getJson/);
  assert.match(js, /if \(!window\.SETUP\) actionRow\(clear/);
  assert.match(js, /r\.ready && !wasReady && !window\.SETUP/);
  assert.match(js, /if \(window\.SETUP\) name\.appendChild\(infoButton\(k\)\)/);
  const nav = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'fragments.html'), 'utf8');
  assert.match(nav, /\$\{ready != false\} \? 'Settings' : 'Setup'/);
});

test('Setup page script: Next (Storage) once a location is saved, Finish once both keys are, then Football', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'setup-page.js'), 'utf8');
  // Storage's Next saves the location first (no Save button on Setup)
  assert.match(js, /if \(step === 2 && window\.setupSaveStorage\)/);
  assert.match(js, /\$\('setupFinish'\)\.disabled = !state\.ready;/);
  assert.match(js, /location\.href = '\/football'/);
});

test('Setup: the guidance on each step is in a blue info block', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'setup.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  // the first step: a welcome (what the app is, the three steps, a link to the README)
  assert.match(html, /<div class="fw-semibold mb-1">Welcome!<\/div>/);
  // one paragraph (what it is, it runs locally, change later in Settings), then Read more on GitHub on its own line
  assert.match(html, /<div class="mb-3">Sports Betting Assistant uses team stats to make predictions and spot bookmaker odds\s+that look like good value\. It runs locally on your computer, so there are a few things to set up\s+before you can get started\. These can be changed later in Settings\.<\/div>/);
  assert.match(html, /class="alert-link">Read more on GitHub<\/a><\/div>/);
  assert.doesNotMatch(html, /never places bets/);
  assert.doesNotMatch(html, /<span class="fw-semibold">Storage<\/span>: where your data is kept/);   // no list of the steps
  assert.match(html, /href="https:\/\/github\.com\/Freid001\/sports-betting-assistant#readme"/);
  // step 3: a title and a few words, like the other steps' blocks
  assert.match(html, /<div class="fw-semibold mb-1">Which API keys does the app need\?<\/div>/);
  // the two APIs link to their websites; free & paid plans
  assert.match(html, /<a href="https:\/\/the-odds-api\.com"[^>]*>The Odds API<\/a>/);
  assert.match(html, /<a href="https:\/\/goal-api\.com"[^>]*>GOAL API<\/a>/);
  assert.match(html, /Both have free &amp; paid plans\./);
  assert.doesNotMatch(html, /<p class="text-muted mb-2">/);
});

test('Storage: Setup offers Documents (recommended), OneDrive and Somewhere else…; Browse… is the app\'s own folder browser', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /F\.getJson\('\/api\/settings\/storage\/places'\)/);
  assert.match(js, /placeChoice\('other', 'Somewhere else…'/);
  assert.match(js, /\(i === 0 \? ' \(recommended\)'/);
  assert.match(js, /var v = picked && picked\.value !== 'other' \? picked\.value : input\.value\.trim\(\);/);
  // Browse…: the in-app browser (no Windows pop-up)
  assert.match(js, /pickLocation\(input\.value\.trim\(\) \|\| st\.suggested\)/);
  assert.match(js, /var pickLocation = window\.FolderPicker\.pick;/);
  assert.match(fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'folder-picker.js'), 'utf8'), /\/api\/settings\/storage\/folders\?dir=/);
  assert.doesNotMatch(js, /storage\/browse/);
  ['settings.html', 'setup.html'].forEach(function (t) {
    const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', t), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
    ['id="folderPicker"', 'id="folderPickerQuick"', 'id="folderPickerPath"', 'id="folderPickerList"', 'id="folderPickerName"', 'id="folderPickerOk"']
      .forEach(function (id) { assert.ok(html.indexOf(id) >= 0, t + ' ' + id); });
  });
  // Settings and Setup: nothing typed in the box until saved
  assert.match(js, /input\.value = st\.chosen \? \(st\.next \|\| st\.file\) : '';/);
  assert.match(js, /if \(!window\.SETUP\) \{ save\.classList\.add\('ms-1'\); tdB\.appendChild\(save\); \}/);
});

test('Storage: the guidance says it saves into a .db file; choose a location below, or an existing .db file', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /'This app saves everything into a \.db file on your computer\. Choose a location below for a new ' \+\s*'\.db file, or select an existing \.db file\.'/);
});

test('Storage: an existing .db picked on a new install is used straight away (its keys load; no restart)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /r\.opened \? 'Carrying on with the data in '/);
  assert.match(js, /if \(r\.opened\) load\(\);/);
});

test('Choose a Folder: clicking an existing .db file uses it straight away (nothing new is made)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'folder-picker.js'), 'utf8');
  assert.match(js, /item\('🗄 ' \+ n \+ ' \(use this file\)', function \(\) \{ useFile\(n\); \}/);
  assert.match(js, /useFile = function \(n\) \{\s*done = true; modal\.hide\(\);/);
});

test('Storage choices: a place with a database already there gets a green Existing data found badge', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /hasData \? 'Existing data found: it will be used' : null/);   // UI.choice's green badge (ui.test.js)
  assert.doesNotMatch(js, /has data: carries on with it/);
});

test('Storage: once saved, a blue block still says where the data is kept and how to move it', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  assert.match(js, /el\('div', 'fw-semibold mb-1', 'Where your data is kept'\)/);
  assert.match(js, /'Everything the app saves goes into the \.db file below\. You can move it later in Settings\.'/);
  // only on Setup: Settings doesn't need it once set up
  assert.match(js, /\} else if \(window\.SETUP\) \{\s*\/\/ Setup, saved/);
  assert.doesNotMatch(js, /To move it, Browse…/);
});

test('Setup: the API Keys block puts what to do (Click ⓘ ...) on its own line', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'setup.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /Both have free &amp; paid plans\.<\/div>\s*<div>Click <span class="fw-semibold">ⓘ<\/span> to see how to get a key\.<\/div>/);
});

test('Setup: a space above Click ⓘ in the API Keys block', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'setup.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /<div class="mb-3">The app uses/);
  assert.match(html, /<div class="mb-3">Sports Betting Assistant uses team stats/);   // and above Read more on GitHub
});

test('Settings: the Reset / Clear / Delete blocks sit in their cards\' footers (Storage\'s side by side, hidden on Cloud Backup)', () => {
  const js = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js', 'settings-page.js'), 'utf8');
  const html = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'settings.html'), 'utf8') + fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'parts.html'), 'utf8');
  assert.match(html, /<div class="card-footer bg-transparent small" id="storageActions"><\/div>/);
  assert.match(js, /var footer = \$\('storageActions'\), footRow = null;/);
  assert.match(js, /var col = el\('div', 'col-md-6'\);/);
  assert.match(js, /classList\.toggle\('d-none', t\.getAttribute\('data-bs-target'\) === '#storageCloud'\)/);
  assert.match(html, /<!-- the card's action in its footer: Reset Default Settings -->\s*<div class="card-footer bg-transparent small">/);
});

test('Styles: the app\'s CSS lives in static/css/app.css, linked from the page head', () => {
  const frag = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'templates', 'fragments.html'), 'utf8');
  assert.match(frag, /<link rel="stylesheet" href="\/css\/app\.css">/);
  const css = fs.readFileSync(path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'css', 'app.css'), 'utf8');
  assert.match(css, /\.card-header \{ background:var\(--theme\)/);
  assert.match(css, /\.btn-theme \{/);
});

test('Templates: Settings and Setup share their General rows and pop-ups from parts.html (one copy)', () => {
  const dir = path.join(__dirname, '..', '..', 'main', 'resources', 'templates');
  ['settings.html', 'setup.html'].forEach(function (t) {
    const html = fs.readFileSync(path.join(dir, t), 'utf8');
    ['generalRows', 'removeKeyModal', 'apiInfoModal', 'folderPickerModal'].forEach(function (f) {
      assert.ok(html.indexOf('~{parts :: ' + f + '}') >= 0, t + ' uses ' + f);
    });
    assert.ok(html.indexOf('id="themes"') < 0, t + ': no copy of its own');
  });
  const parts = fs.readFileSync(path.join(dir, 'parts.html'), 'utf8');
  ['th:fragment="generalRows"', 'th:fragment="removeKeyModal"', 'th:fragment="apiInfoModal"', 'th:fragment="folderPickerModal"']
    .forEach(function (f) { assert.ok(parts.indexOf(f) >= 0, f); });
});
