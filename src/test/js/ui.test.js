// The UI kit (static/js/ui.js): the building blocks the pages share, tested by what they make.
const test = require('node:test');
const assert = require('node:assert');
const { load } = require('./load-scripts');

function kit() { return load(['ui.js']).UI; }

test('UI.plural: "1 call", "3 calls", "0 credits"', () => {
  const UI = kit();
  assert.strictEqual(UI.plural(1, 'call'), '1 call');
  assert.strictEqual(UI.plural(3, 'call'), '3 calls');
  assert.strictEqual(UI.plural(0, 'credit'), '0 credits');
});

test('UI.block: a coloured block with a bold title, bullets ([text, true] bold) and the button inside', () => {
  const w = load(['ui.js']);
  const btn = w.document.createElement('button');
  const b = w.UI.block('danger', 'Delete your local storage', ['Deletes everything', ['This can\'t be undone!', true]], btn);
  assert.match(b.className, /alert alert-danger/);
  assert.strictEqual(b.children[0].textContent, 'Delete your local storage');
  assert.match(b.children[0].className, /fw-semibold/);
  const lis = b.querySelectorAll('li');
  assert.strictEqual(lis.length, 2);
  assert.ok(!/fw-semibold/.test(lis[0].className || ''));
  assert.match(lis[1].className, /fw-semibold/);
  assert.strictEqual(b.children[b.children.length - 1], btn);
  assert.ok(btn.classList.contains('mt-2'));
});

test('UI.block: a plain text note, no title, no button', () => {
  const b = kit().block('info', null, 'Just a note');
  assert.match(b.className, /alert-info/);
  assert.strictEqual(b.children.length, 1);
  assert.strictEqual(b.textContent, 'Just a note');
});

test('UI.box: a bordered box, its name then muted bullets, a link as the last one', () => {
  const w = load(['ui.js']);
  const a = w.document.createElement('a'); a.textContent = 'More';
  const d = w.UI.box('Plans', ['Free', 'Paid'], a);
  assert.match(d.className, /border rounded/);
  assert.strictEqual(d.children[0].textContent, 'Plans');
  const lis = d.querySelectorAll('li');
  assert.strictEqual(lis.length, 3);
  assert.strictEqual(lis[2].children[0], a);
});

test('UI.toggle: theme-coloured buttons, the current one picked, onPick(value) on change', () => {
  const w = load(['ui.js']);
  const picked = [];
  const g = w.UI.toggle('live', [['off', 'Off'], ['on', 'On']], 'on', v => picked.push(v));
  const inputs = g.querySelectorAll('input');
  assert.strictEqual(inputs.length, 2);
  assert.strictEqual(inputs[0].checked, false);
  assert.strictEqual(inputs[1].checked, true);
  assert.match(g.querySelectorAll('label')[0].className, /btn-outline-theme/);
  inputs[0].dispatchEvent(new w.Event('change'));
  assert.deepStrictEqual(picked, ['off']);
});

test('UI.choice: a bordered radio choice; with existing data, a green badge', () => {
  const UI = kit();
  const c = UI.choice('storagePlace', 'docs', 'Documents', 'C:\\Users\\me\\Documents', true, 'Existing data found: it will be used');
  const r = c.querySelector('input');
  assert.strictEqual(r.value, 'docs');
  assert.strictEqual(r.checked, true);
  const badge = c.querySelector('.badge');
  assert.ok(badge);
  assert.match(badge.className, /text-bg-success/);
  assert.strictEqual(badge.textContent, 'Existing data found: it will be used');
  assert.strictEqual(UI.choice('p', 'x', 'X', 'n', false, null).querySelector('.badge'), null);
});

test('UI kit: loaded on every page (in the page head, before the page scripts) and used by Settings', () => {
  const fs = require('fs'), path = require('path');
  const res = path.join(__dirname, '..', '..', 'main', 'resources');
  const head = fs.readFileSync(path.join(res, 'templates', 'fragments.html'), 'utf8');
  assert.match(head, /<script src="\/js\/ui\.js"><\/script>/);
  const js = fs.readFileSync(path.join(res, 'static', 'js', 'settings-page.js'), 'utf8');
  ['UI.block(', 'UI.box(', 'UI.choice(', 'UI.toggle', 'UI.plural'].forEach(u => assert.ok(js.indexOf(u) >= 0, u));
});

test('Folder picker: lists folders and .db files; clicking a .db resolves to its full path at once', async () => {
  const { settle } = require('./load-scripts');
  const html = ['folderPicker', 'folderPickerQuick', 'folderPickerPath', 'folderPickerList', 'folderPickerNew', 'folderPickerOk']
    .map(id => '<div id="' + id + '"></div>').join('') + '<input id="folderPickerName"><input id="folderPickerNewName">';
  const w = load(['football-data.js', 'ui.js', 'folder-picker.js'], { html, routes: {
    '/api/settings/storage/folders*': { dir: 'C:\\Users\\me\\Documents', home: 'C:\\Users\\me', roots: ['C:\\'], parent: 'C:\\Users\\me',
      folders: ['Bets'], files: ['old.db'] } } });
  const picked = w.FolderPicker.pick('C:\\Users\\me\\Documents');
  await settle();
  const items = w.document.getElementById('folderPickerList').querySelectorAll('button');
  assert.deepStrictEqual(items.map(b => b.textContent), ['📁 ..', '📁 Bets', '🗄 old.db (use this file)']);
  items[2].onclick();
  assert.strictEqual(await picked, 'C:\\Users\\me\\Documents\\old.db');
});
