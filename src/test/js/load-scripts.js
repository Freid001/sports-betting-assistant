// Loads the page scripts (src/main/resources/static/js) into a sandbox with a small fake browser,
// so they can be tested with Node alone:  node --test "src/test/js/*.test.js"
const fs = require('fs');
const path = require('path');
const vm = require('vm');
const { createDocument, Node, Event } = require('./fake-dom');

const JS = path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js');
// The template's kit (ui.js: UI, cards.js: Cards and Footers), loaded on every page before the app's scripts: from
// KIT_JS, else the template's folder beside this project (Projects/java-local-app-template).
const KIT = process.env.KIT_JS || path.join(__dirname, '..', '..', '..', '..', 'java-local-app-template', 'src', 'main',
  'resources', 'static', 'core', 'js');
const KIT_FILES = ['ui.js', 'cards.js'];

/** A fake fetch: routes['POST /api/x'] or routes['/api/x'] = body | (url, opts) => body | { status, body }. */
function fakeFetch(routes, calls) {
  return (url, opts) => {
    const method = (opts && opts.method) || 'GET';
    calls.push({ url, method, body: opts && opts.body });
    let r = routes[method + ' ' + url] !== undefined ? routes[method + ' ' + url] : routes[url];
    if (r === undefined) {
      const prefix = Object.keys(routes).find(k => k.endsWith('*') && url.startsWith(k.slice(0, -1)));
      r = prefix ? routes[prefix] : undefined;
    }
    if (typeof r === 'function') r = r(url, opts);
    if (r instanceof Error) return Promise.reject(r);
    if (r === undefined) r = { status: 404, body: { error: 'Not Found', path: url } };   // like Spring's 404 for a route the app doesn't have
    const res = r && r.status !== undefined && r.body !== undefined ? r : { status: 200, body: r };
    return Promise.resolve({
      ok: res.status >= 200 && res.status < 300, status: res.status,
      json: () => Promise.resolve(JSON.parse(JSON.stringify(res.body))),
      text: () => Promise.resolve(JSON.stringify(res.body))
    });
  };
}

/** options: { routes, storage, html, before(window) } (html: the page's elements, e.g. football.html's ids). */
function load(files, options) {
  options = options || {};
  const store = Object.assign({}, options.storage || {});
  const document = createDocument();
  const notes = [];
  const calls = [];
  const modals = [];
  const intervals = [];
  const progressedDone = {};   // progress(key, text, done): how far it's got (the Steps pop-up's bar), per key
  const progressed = {};   // progress(key, text): the latest text per key (null once done)   // setInterval callbacks, run by hand with tick(): nothing repeats on its own
  const sandbox = {
    console, Math, Date, JSON, Promise, Number, String, Array, Object, isNaN, parseInt, parseFloat, Node, Event,
    setTimeout, clearTimeout, setInterval: (fn) => intervals.push(fn), clearInterval: (id) => { intervals[id - 1] = null; },
    document,
    localStorage: { getItem: k => (k in store ? store[k] : null), setItem: (k, v) => { store[k] = String(v); }, removeItem: k => { delete store[k]; } },
    notify: (message, type) => notes.push({ message, type }),
    // (the template's app.js page-wide helpers: notify and the blue progress pop-up)
    progress: (key, text, done) => { progressed[key] = text; progressedDone[key] = done; },
    showError: (message) => notes.push({ message, type: 'danger' }),
    bootstrap: {
      // (hide: as Bootstrap does once it's gone, 'hidden.bs.modal', so the kit's pop-ups remove themselves)
      Modal: { getOrCreateInstance: el => { let m = modals.find(x => x.el === el); if (m) return m;
        m = { el, shown: false, show() { this.shown = true; }, hide() { if (!this.shown) return; this.shown = false; el.dispatchEvent(new Event('hidden.bs.modal')); } };
        modals.push(m); return m; } },
      Tooltip: { getInstance: () => null, getOrCreateInstance: () => ({ show() {} }) }
    },
    fetch: fakeFetch(options.routes || {}, calls),
    location: { href: '', pathname: '/' },
    scrollTo: () => {}
  };
  sandbox.window = sandbox;
  // the window's own events (resize, scroll): kept, not fired
  const winListeners = {};
  sandbox.addEventListener = (type, fn) => { (winListeners[type] = winListeners[type] || []).push(fn); };
  sandbox.removeEventListener = (type, fn) => { winListeners[type] = (winListeners[type] || []).filter(f => f !== fn); };
  vm.createContext(sandbox);
  if (options.html) document.body.innerHTML = options.html;   // the page's elements, before its scripts run
  if (options.kit !== false) {
    for (const f of KIT_FILES) vm.runInContext(fs.readFileSync(path.join(KIT, f), 'utf8'), sandbox, { filename: path.join(KIT, f) });
  }
  if (options.before) options.before(sandbox);   // e.g. a stand-in for the template's page script (window.Settings)
  for (const f of [].concat(files)) {
    vm.runInContext(fs.readFileSync(path.join(JS, f), 'utf8'), sandbox, { filename: path.join(JS, f) });
  }
  /** The pop-up showing now (the kit's, made on the spot), or null. */
  sandbox.popUp = () => { const open = modals.filter(m => m.shown); return open.length ? open[open.length - 1].el : null; };
  sandbox.notes = notes;
  sandbox.calls = calls;
  sandbox.modals = modals;
  sandbox.progressed = progressed;
  sandbox.progressedDone = progressedDone;
  sandbox.tick = () => intervals.forEach(fn => fn && fn());   // one round of every interval still set
  sandbox.store = store;
  sandbox.routes = options.routes || {};
  return sandbox;
}

/** Lets pending promises (fake fetches) finish. */
function settle() { return new Promise(r => setTimeout(r, 0)).then(() => new Promise(r => setTimeout(r, 0))).then(() => new Promise(r => setTimeout(r, 5))); }

/** Copies a value made inside the sandbox into a plain one, so deepEqual can compare it. */
function plain(v) { return JSON.parse(JSON.stringify(v)); }

module.exports = { load, settle, plain };
