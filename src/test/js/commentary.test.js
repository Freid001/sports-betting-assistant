const test = require('node:test');
const assert = require('node:assert');
const { load, settle } = require('./load-scripts');

const LINES = [
  { clock: '01:34', minute: "2'", sec: 94, side: 'away', player: 'N Jackson', kind: 'danger', text: 'dangerous attack' },
  { clock: '02:16', minute: "3'", sec: 136, side: 'home', player: null, kind: 'possession', text: 'in possession' },
  { clock: '45:00', minute: "46'", sec: 2700, side: null, player: null, kind: 'other', text: 'half time' }
];
const OPTS = { team: s => (s === 'home' ? 'Ipswich' : 'Aston Villa'), photo: () => null };

test('Commentary: one thin line a moment, newest first: minute, team, what happened and who', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, LINES, OPTS);
  const rows = box.querySelectorAll('.cm-line');
  assert.equal(rows.length, 3);
  assert.match(rows[0].textContent, /46'.*Half time/);
  assert.match(rows[1].textContent, /3'.*Ipswich in possession/);
  assert.match(rows[2].textContent, /2'.*NJ.*Aston Villa dangerous attack · N Jackson/);   // initials without a photo
  assert.ok(rows[2].classList.contains('cm-danger'));
  assert.equal(box.querySelectorAll('.cm-new').length, 0, 'the first lot doesn\'t slide in');
});

test('Commentary: only lines not seen before slide in, and the newest is marked while it\'s live', () => {
  const w = load(['football-data.js', 'commentary.js']);
  const box = w.document.createElement('div');
  w.Commentary.render(box, LINES.slice(0, 2), OPTS);
  const more = LINES.slice(0, 2).concat([{ clock: '03:10', minute: "4'", sec: 190, side: 'home', player: 'L Davis', kind: 'attack', text: 'attack' }]);
  assert.equal(w.Commentary.render(box, more, Object.assign({ live: true }, OPTS)), 1);
  const fresh = box.querySelectorAll('.cm-new');
  assert.equal(fresh.length, 1);
  assert.match(fresh[0].textContent, /Ipswich attack · L Davis/);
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
