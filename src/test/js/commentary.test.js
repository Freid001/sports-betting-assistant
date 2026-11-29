const test = require('node:test');
const assert = require('node:assert');
const { load, settle } = require('./load-scripts');

const LINES = [
  { clock: '01:34', minute: "2'", sec: 100094, side: 'away', player: 'N Jackson', kind: 'danger', text: 'dangerous attack' },
  { clock: '02:16', minute: "3'", sec: 100136, side: 'home', player: null, kind: 'possession', text: 'in possession' },
  { clock: '45:00', minute: "45'", sec: 199999, side: null, player: null, kind: 'other', text: 'half time' }
];
const OPTS = { team: s => (s === 'home' ? 'Ipswich' : 'Aston Villa'), photo: () => null };

test('Commentary: one thin line a moment, newest first: minute, team, what happened and who', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, LINES, OPTS);
  const rows = box.querySelectorAll('.cm-line');
  assert.equal(rows.length, 3);
  assert.match(rows[0].textContent, /45'.*Half time/);
  assert.match(rows[1].textContent, /3'.*Ipswich in possession/);
  assert.match(rows[2].textContent, /2'.*NJ.*Aston Villa dangerous attack · N Jackson/);   // initials without a photo
  assert.ok(rows[2].classList.contains('cm-danger'));
  assert.equal(box.querySelectorAll('.cm-new').length, 0, 'the first lot doesn\'t slide in');
});

test('Commentary: only lines not seen before slide in, and the newest is marked while it\'s live', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, LINES.slice(0, 2), OPTS);
  const more = LINES.slice(0, 2).concat([{ clock: '03:10', minute: "4'", sec: 100190, side: 'home', player: 'L Davis', kind: 'attack', text: 'attack' }]);
  assert.equal(w.Commentary.render(box, more, Object.assign({ live: true }, OPTS)), 1);
  const fresh = box.querySelectorAll('.cm-new');
  assert.equal(fresh.length, 1);
  assert.match(fresh[0].textContent, /Ipswich attack · L Davis.*NEW/);
  assert.equal(box.querySelectorAll('.cm-pill').length, 1, 'only the new line has the NEW pill');
  assert.ok(box.querySelectorAll('.cm-line')[0].classList.contains('cm-latest'));
  assert.equal(w.Commentary.render(box, more, Object.assign({ live: true }, OPTS)), 0, 'nothing new: not redrawn');
});

test('Commentary: the card reads the server\'s copy (no GOAL API call) and says when it\'s waiting', async () => {
  const w = load(['football-data.js', 'commentary.js'], { routes: {
    '/api/football/live/match/g1/commentary': { lines: [], updatedAt: null, everySeconds: 20 } } });
  const box = w.document.createElement('div'), foot = w.document.createElement('span');
  w.Commentary.start(box, foot, () => 'g1', () => true, OPTS);
  await settle();
  assert.match(box.textContent, /Waiting for GOAL API's commentary \(read every 20 seconds\)/);
});

test('Commentary: the game\'s own goals (who scored), cards and subs go in at their minute; the bare "goal" line makes way', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const lines = [
    { clock: '15:40', minute: "16'", sec: 100940, side: 'away', player: null, kind: 'goal', text: 'goal' },
    { clock: '15:10', minute: "16'", sec: 100910, side: 'away', player: 'J McGinn', kind: 'attack', text: 'attack' },
    { clock: '17:05', minute: "18'", sec: 101025, side: 'home', player: null, kind: 'possession', text: 'in possession' },
    { clock: '00:50', minute: "1'", sec: 100050, side: 'away', player: null, kind: 'yellow', text: 'yellow card' }];
  const events = [
    { kind: 'goal', side: 'away', player: 'Alysson', score: '0–1', minute: "16'", elapsed: 16, half: 1, order: 101600, source: 'api' },
    { kind: 'yellow', side: 'away', player: 'B. Kamara', minute: "1'", elapsed: 1, half: 1, order: 100100, source: 'api' },
    { kind: 'sub', side: 'home', player: 'G. Hirst', info: 'for Emersonn', minute: "60'", elapsed: 60, half: 2, order: 206000, source: 'api' },
    { kind: 'corner', side: 'away', minute: "14'", elapsed: 14, order: 101400, source: 'seen' }];
  const box = w.document.createElement('div');
  w.Commentary.render(box, lines, Object.assign({ events: () => events }, OPTS));
  const rows = box.querySelectorAll('.cm-line').map(r => r.textContent);
  assert.equal(rows.length, 5);
  assert.match(rows[0], /60'.*Ipswich substitution · G\. Hirst for Emersonn/);
  assert.match(rows[1], /18'.*Ipswich in possession/);
  assert.match(rows[2], /16'.*Aston Villa goal · Alysson 0–1/);
  assert.match(rows[3], /16'.*Aston Villa attack · J McGinn/);   // the goal came after the attack in that minute
  assert.match(rows[4], /1'.*Aston Villa yellow card · B\. Kamara/);
  assert.ok(!rows.some(r => /corner/i.test(r)), 'the counts spotted from the stats stay out');
});

test('Commentary: half time comes after the first half\'s stoppage time, and the second half after it', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, [
    { minute: "45'", sec: 199999, side: null, kind: 'other', text: 'Half time' },
    { minute: "45+1'", sec: 102730, side: 'home', kind: 'possession', text: 'in possession' },
    { minute: "46'", sec: 202710, side: 'away', kind: 'attack', text: 'attack' }],
    Object.assign({ events: () => [{ kind: 'goal', side: 'away', player: 'Watkins', score: '1–3', minute: "45+2'", elapsed: 45, half: 1, order: 104504, source: 'api' }] }, OPTS));
  const rows = box.querySelectorAll('.cm-line').map(r => r.textContent);
  assert.match(rows[0], /46'.*Aston Villa attack/);
  assert.match(rows[1], /Half time/);
  assert.match(rows[2], /45\+2'.*goal · Watkins/);
  assert.match(rows[3], /45\+1'.*Ipswich in possession/);
});

test('Commentary: the footer says how long ago it was updated', () => {
  const w = load(['football-data.js', 'commentary.js']);
  assert.equal(w.Commentary.ago(2000), 'just now');
  assert.equal(w.Commentary.ago(42000), '42 seconds ago');
  assert.equal(w.Commentary.ago(65000), '1 minute ago');
  assert.equal(w.Commentary.ago(5 * 60000 + 10000), '5 minutes ago');
});

test('Commentary: at half time the footer says it\'s paused (the server doesn\'t read it then)', async () => {
  const w = load(['football-data.js', 'commentary.js'], { routes: {
    '/api/football/live/match/g1/commentary': { lines: [], updatedAt: new Date(Date.now() - 6 * 60000).toISOString(), everySeconds: 60 } } });
  const box = w.document.createElement('div'), foot = w.document.createElement('span');
  w.Commentary.start(box, foot, () => 'g1', () => true, Object.assign({ paused: () => true }, OPTS));
  await settle();
  assert.equal(foot.textContent, 'Paused for half time');
  assert.match(foot.title, /^Last read /);
});

test('Commentary: the app\'s own Second half line, so a quiet feed after half time doesn\'t look stuck', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, [{ minute: "45'", sec: 199999, side: null, kind: 'other', text: 'Half time' }],
    Object.assign({ events: () => [{ kind: 'second', source: 'seen', order: 200000 }, { kind: 'kickoff', source: 'seen', order: 0 }] }, OPTS));
  const rows = box.querySelectorAll('.cm-line').map(r => r.textContent);
  assert.equal(rows.length, 3);
  assert.match(rows[0], /^46'Second half$/);
  assert.match(rows[1], /Half time$/);
  assert.match(rows[2], /^0'Kick-off$/);
});

test('Commentary: a goal GOAL API\'s feeds never named still shows, as (unknown)', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, [], Object.assign({ events: () => [
    { kind: 'goal', side: 'home', player: null, score: '2–2', minute: "70'", elapsed: 70, half: 2, order: 207000, source: 'seen' },
    { kind: 'yellow', side: 'away', player: null, minute: "60'", elapsed: 60, half: 2, order: 206000, source: 'seen' },
    { kind: 'yellow', side: 'away', player: 'J McGinn', minute: "61'", elapsed: 61, half: 2, order: 206100, source: 'api' }] }, OPTS));
  const rows = box.querySelectorAll('.cm-line').map(r => r.textContent);
  assert.equal(rows.length, 2, 'the card seen in the stats and named by GOAL API shows once');
  assert.match(rows[0], /70'.*Ipswich goal · \(unknown\) 2–2/);
  assert.match(rows[1], /61'.*Aston Villa yellow card · J McGinn/);
});

test('Commentary: off in Settings, the footer says so and the card still shows goals, cards and subs', async () => {
  const w = load(['football-data.js', 'commentary.js'], { routes: {
    '/api/football/live/match/g1/commentary': { lines: [], updatedAt: null, everySeconds: 0, off: true } } });
  const box = w.document.createElement('div'), foot = w.document.createElement('span');
  w.Commentary.start(box, foot, () => 'g1', () => true, Object.assign({ events: () => [
    { kind: 'goal', side: 'home', player: 'L. Davis', score: '2–2', minute: "56'", elapsed: 56, half: 2, order: 205600, source: 'api' }] }, OPTS));
  await settle();
  assert.equal(foot.textContent, 'Commentary off (Settings) · goals, cards and subs only');
  assert.match(box.textContent, /Ipswich goal · L\. Davis 2–2/);
});

test('a point picked on the timeline: the commentary up to then (HT includes first-half stoppage time)', () => {
  const w = load(['commentary.js']);
  const C = w.Commentary;
  assert.equal(C.cutoff('HT'), 199999);
  assert.equal(C.cutoff('30'), 101800);
  assert.equal(C.cutoff('60'), 203600);
  assert.equal(C.cutoff('FT'), null, 'full time: all of it');
  assert.equal(C.cutoff('LIVE'), null);
  const box = w.document.createElement('div');
  const lines = [
    { minute: "20'", sec: 101140, side: null, kind: 'other', text: 'Corner' },
    { minute: "45+2'", sec: 102760, side: null, kind: 'other', text: 'Free kick' },
    { minute: "45'", sec: 199999, side: null, kind: 'other', text: 'Half time' },
    { minute: "70'", sec: 204150, side: null, kind: 'other', text: 'Offside' },
    { minute: 'FT', sec: 299999, side: null, kind: 'other', text: 'Full time' }];
  let point = 'HT';
  C.render(box, lines, { upTo: () => C.cutoff(point) });
  const shown = () => box.querySelectorAll('.cm-what').map(x => x.textContent);
  assert.deepEqual(shown(), ['Half time', 'Free kick', 'Corner']);
  point = 'FT';
  C.redraw();
  assert.deepEqual(shown(), ['Full time', 'Offside', 'Half time', 'Free kick', 'Corner']);
  assert.equal(box.querySelectorAll('.cm-pill').length, 0, 'going back and forth marks nothing as new');
});

test('the app\'s own Full time mark is at the stoppage time played (90+N\'), not FT', () => {
  const w = load(['commentary.js']);
  const out = w.Commentary.merge([{ minute: "90+4'", sec: 205400, half: 2, side: 'home', kind: 'attack', text: 'attack' }],
    [{ kind: 'ft' }]);
  const ft = out.find(l => l.text === 'Full time');
  assert.equal(ft.minute, "90+4'");
  const none = w.Commentary.merge([{ minute: "88'", sec: 205200, half: 2, side: 'home', kind: 'attack', text: 'attack' }], [{ kind: 'ft' }]);
  assert.equal(none.find(l => l.text === 'Full time').minute, "90'");
});

test('Commentary: a player we have season stats for is clickable (name and face) and opens his profile', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  const opened = [];
  const opts = Object.assign({}, OPTS, {
    // the match page: his profile pop-up when his stats are saved, null when not
    player: (side, name) => (name === 'N Jackson' ? () => opened.push(side + ':' + name) : null)
  });
  w.Commentary.render(box, LINES.concat([{ clock: '03:10', minute: "4'", sec: 100190, side: 'home', player: 'L Davis', kind: 'attack', text: 'attack' }]), opts);
  const links = box.querySelectorAll('a[data-player]');
  assert.deepEqual(links.map(a => a.textContent), ['N Jackson'], 'only the player with stats is a link');
  assert.equal(links[0].title, 'Season stats');
  links[0].click();
  box.querySelector('.cm-face[data-player]').click();
  assert.deepEqual(opened, ['away:N Jackson', 'away:N Jackson'], 'the name and the face both open it');
  assert.ok(!box.querySelectorAll('.cm-line').some(r => /L Davis/.test(r.textContent) && r.querySelector('[data-player]')),
    'no stats: plain text');
  assert.match(box.textContent, /Aston Villa dangerous attack · N Jackson/, 'reads the same as before');
});

test('Commentary: a substitution or card GOAL API doesn\'t name says (unknown); other lines don\'t', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, [
    { clock: '62:16', minute: "63'", sec: 203736, side: 'home', player: null, kind: 'sub', text: 'substitution' },
    { clock: '50:00', minute: "51'", sec: 203000, side: 'away', player: null, kind: 'yellow', text: 'yellow card' },
    { clock: '02:16', minute: "3'", sec: 100136, side: 'home', player: null, kind: 'possession', text: 'in possession' }], OPTS);
  const rows = box.querySelectorAll('.cm-line').map(r => r.textContent);
  assert.match(rows[0], /63'.*Ipswich substitution · \(unknown\)/);
  assert.match(rows[1], /51'.*Aston Villa yellow card · \(unknown\)/);
  assert.doesNotMatch(rows[2], /unknown/, 'possession names no one anyway');
});

test('Commentary: redrawn when the squads come in, so the players become links (same lines, nothing new)', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  let squads = false;
  w.Commentary.render(box, LINES, Object.assign({}, OPTS, { player: () => (squads ? () => {} : null) }));
  assert.equal(box.querySelectorAll('a[data-player]').length, 0, 'no squads yet: plain names');
  squads = true;
  w.Commentary.redraw();
  assert.equal(box.querySelectorAll('a[data-player]').length, 1);
  assert.equal(box.querySelectorAll('.cm-new').length, 0, 'nothing slides in');
});

test('Commentary: shots in GOAL API\'s own words: shot on goal, shot off goal', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, [
    { minute: "10'", sec: 100600, side: 'home', player: 'L Davis', kind: 'shot', text: 'shot on goal' },
    { minute: "12'", sec: 100720, side: 'away', player: 'N Jackson', kind: 'miss', text: 'shot off goal' }], OPTS);
  const rows = box.querySelectorAll('.cm-line').map(r => r.textContent);
  assert.match(rows[0], /Aston Villa shot off goal · N Jackson/);
  assert.match(rows[1], /Ipswich shot on goal · L Davis/);
});

test('Commentary: a goal the score never counted (VAR, offside) shows as Goal disallowed, once it has settled', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const at = (min, o) => Object.assign({ minute: min + "'", sec: 100000 + min * 60, player: null, text: '' }, o);
  const lines = [at(10, { side: 'home', kind: 'goal', text: 'goal' }), at(12, { side: 'away', kind: 'attack', text: 'attack' }),
                 at(30, { side: 'away', kind: 'attack', text: 'attack' })];
  const draw = (score, more) => {
    const box = w.document.createElement('div');
    w.Commentary.render(box, lines.concat(more || []), Object.assign({}, OPTS, { score: () => score }));
    return box.querySelectorAll('.cm-line').map(r => r.textContent);
  };
  // 0-0 twenty minutes on: Ipswich's 10' goal didn't count
  assert.ok(draw({ home: 0, away: 0 }).some(r => /10'.*Ipswich goal disallowed$/.test(r)), 'no "(unknown)" either');
  // 1-0: it counted (GOAL API just hasn't named the scorer)
  assert.ok(draw({ home: 1, away: 0 }).some(r => /10'.*Ipswich goal · \(unknown\)/.test(r)));
  // just in: the score may not have caught up yet, so not judged
  const fresh = [at(31, { side: 'home', kind: 'goal', text: 'goal' })];
  assert.ok(draw({ home: 0, away: 0 }, fresh).some(r => /31'.*Ipswich goal · \(unknown\)/.test(r)));
  // the score not known: left alone
  assert.ok(draw(null).some(r => /10'.*Ipswich goal · \(unknown\)/.test(r)));
});

test('Commentary: Half time is at the half\'s last stoppage-time minute, the feeds\' cards and goals included', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  // the commentary's last first-half line is 45+3'; GOAL API's cards feed has a booking at 45+4'
  w.Commentary.render(box, [
    { minute: "45+3'", sec: 102700, half: 1, side: 'home', player: 'L Davis', kind: 'attack', text: 'attack' },
    { minute: "45+3'", sec: 102858, half: 1, side: 'away', player: 'J Gvardiol', kind: 'other', text: 'shot off gsoal' },
    { minute: "45+3'", sec: 199999, half: 1, side: null, player: null, kind: 'other', text: 'Half time' }],   // GOAL API's own line
    Object.assign({}, OPTS, { events: () => [{ kind: 'yellow', side: 'away', player: 'N Jackson', minute: "45+4'", order: 104508, half: 1, source: 'api' }] }));
  const rows = box.querySelectorAll('.cm-line').map(r => r.textContent);
  assert.match(rows[0], /^45\+4'.*Half time/, 'Half time last, at 45+4\'');
  assert.match(rows[1], /^45\+4'.*yellow card · N Jackson/);
  assert.ok(rows.some(r => /Aston Villa shot off goal · J Gvardiol/.test(r)), 'GOAL API\'s typo "gsoal": still a shot off goal');
});
