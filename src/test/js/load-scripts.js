const fs = require('fs');
// The template's test loader (its src/test/js/load-scripts.js and fake-dom.js: a small fake browser), for the app's
// page scripts (src/main/resources/static/js): the template's kit (app.js, ui.js, cards.js) is loaded first, as on
// every page. Run with Node alone:  node --test "src/test/js/*.test.js"
// The template is the folder beside this project (Projects/java-local-app-template), or TEMPLATE_DIR (or KIT_JS: its
// static/core/js folder).
const path = require('path');

const TEMPLATE = process.env.TEMPLATE_DIR || (process.env.KIT_JS
  ? path.join(process.env.KIT_JS, '..', '..', '..', '..', '..', '..')
  : path.join(__dirname, '..', '..', '..', '..', 'java-local-app-template'));
const base = require(path.join(TEMPLATE, 'src', 'test', 'js', 'load-scripts.js'));
const JS = path.join(__dirname, '..', '..', 'main', 'resources', 'static', 'js');

/** A page script by its name ("match-page.js"): its path under static/js, in whichever folder it's in (match/...). */
function inFolder(name) {
  if (name.includes('/')) return name;
  for (const dir of fs.readdirSync(JS)) {
    if (fs.existsSync(path.join(JS, dir, name))) return dir + '/' + name;
  }
  return name;
}

/** options: as the template's ({ routes, storage, html, before }); kit: false for none of the template's scripts. */
function load(files, options) {
  options = Object.assign({}, options);
  options.kit = options.kit === false ? null : ['app.js', 'ui.js', 'cards.js'];
  options.dir = JS;
  return base.load(files.map(inFolder), options);
}

module.exports = Object.assign({}, base, { load });
