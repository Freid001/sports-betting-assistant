// The app's own folder browser (Storage's Browse…, in Settings and Setup): the folderPicker pop-up (parts.html).
// FolderPicker.pick(start) resolves to the .db file's full path picked, or null if cancelled.
// Needs football-data.js (Football.getJson / sendJson) and ui.js loaded first.
window.FolderPicker = (function () {
  var F = window.Football, el = UI.el;
  function $(id) { return document.getElementById(id); }
  /**
   * The app's own folder browser (Storage's Browse…): a pop-up like the others listing this computer's folders and
   * .db files (the app runs here, so it can). Resolves to the .db file's full path picked, or null if cancelled.
   */
  function pick(start) {
    var m = $('folderPicker');
    if (!m) return Promise.resolve(null);
    var modal = bootstrap.Modal.getOrCreateInstance(m);
    var cur = null, sep = '\\';
    var nameBox = $('folderPickerName');
    var startDir = start || '';
    var cut = Math.max(startDir.lastIndexOf('\\'), startDir.lastIndexOf('/'));
    if (/\.db$/i.test(startDir) && cut > 0) { nameBox.value = startDir.slice(cut + 1); startDir = startDir.slice(0, cut); }
    else nameBox.value = 'sports-betting-assistant.db';
    function open(dir, fallback) {
      F.getJson('/api/settings/storage/folders?dir=' + encodeURIComponent(dir || '')).then(draw).catch(function () {
        if (fallback !== undefined) open(fallback); else notify('Couldn\'t open that folder.', 'warning');
      });
    }
    function draw(f) {
      cur = f.dir; sep = f.dir.indexOf('/') >= 0 && f.dir.indexOf('\\') < 0 ? '/' : '\\';
      // quick places and drives
      var quick = $('folderPickerQuick'); quick.replaceChildren();
      [['Home', f.home], ['Documents', f.home + sep + 'Documents'], ['Desktop', f.home + sep + 'Desktop']]
        .concat((f.roots || []).map(function (r) { return [r, r]; })).forEach(function (q) {
          var b = el('button', 'btn btn-sm btn-outline-theme', q[0]); b.type = 'button';
          b.onclick = function () { open(q[1]); };
          quick.appendChild(b);
        });
      // where we are: each part clickable
      var crumbs = $('folderPickerPath'); crumbs.replaceChildren();
      var parts = f.dir.split(/[\\/]/).filter(Boolean), acc = f.dir.charAt(0) === '/' ? '' : '';
      parts.forEach(function (p, i) {
        acc = i === 0 ? (f.dir.charAt(0) === '/' ? '/' + p : p + sep) : acc + (acc.slice(-1) === sep ? '' : sep) + p;
        var go = acc, a = el('a', 'link-secondary', p); a.href = '#';
        a.onclick = function (e) { e.preventDefault(); open(go); };
        if (i) crumbs.appendChild(el('span', 'text-muted mx-1', '›'));
        crumbs.appendChild(a);
      });
      // its folders (in) and .db files (pick one: carries on with that data)
      var list = $('folderPickerList'); list.replaceChildren();
      if (f.parent) list.appendChild(item('📁 ..', function () { open(f.parent); }));
      f.folders.forEach(function (n) { list.appendChild(item('📁 ' + n, function () { open(f.dir + sep + n); })); });
      // an existing .db: picked straight away (it's used as it is: nothing new is made)
      f.files.forEach(function (n) { list.appendChild(item('🗄 ' + n + ' (use this file)', function () { useFile(n); }, 'text-success')); });
      if (!f.folders.length && !f.files.length) list.appendChild(el('div', 'text-muted px-2 py-1', 'No folders here.'));
    }
    function item(text, onClick, cls) {
      var b = el('button', 'list-group-item list-group-item-action py-1 ' + (cls || ''), text); b.type = 'button';
      b.onclick = onClick;
      return b;
    }
    $('folderPickerNew').onclick = function () {
      var n = $('folderPickerNewName').value.trim();
      if (!n) { notify('Type a name for the new folder.', 'warning'); return; }
      F.sendJson('/api/settings/storage/folders?dir=' + encodeURIComponent(cur) + '&name=' + encodeURIComponent(n))
        .then(function (r) { $('folderPickerNewName').value = ''; open(r.dir); })
        .catch(function (e) { notify(e.message, 'danger'); });
    };
    // where to start: the folder given (or the nearest one there is), else home
    var parentOfStart = startDir.replace(/[\\/][^\\/]*$/, '');
    open(startDir, parentOfStart && parentOfStart !== startDir ? parentOfStart : '');
    var useFile = function () {};
    return new Promise(function (resolve) {
      var done = false;
      useFile = function (n) {
        done = true; modal.hide();
        resolve(cur + (cur.slice(-1) === sep ? '' : sep) + n);
      };
      $('folderPickerOk').onclick = function () {
        var n = nameBox.value.trim() || 'sports-betting-assistant.db';
        if (!/\.(db|sqlite3?)$/i.test(n)) n += '.db';
        done = true; modal.hide();
        resolve(cur + (cur.slice(-1) === sep ? '' : sep) + n);
      };
      m.addEventListener('hidden.bs.modal', function once() {
        m.removeEventListener('hidden.bs.modal', once);
        if (!done) resolve(null);
      });
      modal.show();
    });
  }
  return { pick: pick };
})();
