// The app's UI kit: the few building blocks its pages are made of, so each looks the same wherever it's used.
//   UI.plural(3, 'call')                  "3 calls" ("1 call")
//   UI.block('info', title, points, btn)  a coloured block: bold title, short bullets ([text, true]: bold), a button inside
//   UI.box(title, items, link)            a bordered box: bold name, muted bullets (and a link as the last one)
//   UI.toggle(name, options, current, onPick)   a row of theme-coloured buttons, one picked ([[value, label], ...])
//   UI.choice(name, value, title, note, checked, badge)   a bordered radio choice: title (+ a green badge), muted note
// Loaded on every page (fragments.html's page head), before the page's own scripts.
window.UI = (function () {
  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }

  function plural(n, word) { return n + ' ' + word + (n === 1 ? '' : 's'); }

  /** A coloured block (kind: 'info' or 'danger'), as in Setup and Settings' Clear / Delete / Reset. */
  function block(kind, title, points, button) {
    var box = el('div', 'alert alert-' + kind + ' px-3 py-2 mb-2');
    if (title) box.appendChild(el('div', 'fw-semibold mb-1', title));
    if (Array.isArray(points)) {
      var ul = el('ul', 'mb-0 ps-3');
      points.forEach(function (t) { ul.appendChild(Array.isArray(t) ? el('li', 'fw-semibold', t[0]) : el('li', null, t)); });
      box.appendChild(ul);
    } else if (points) {
      box.appendChild(el('div', null, points));
    }
    if (button) {
      button.classList.add('mt-2');   // inside the block, under its points
      box.appendChild(button);
    }
    return box;
  }

  /** A bordered box (the pop-ups' boxes, side by side): its name, then muted bullets. */
  function box(title, items, link) {
    var d = el('div', 'border rounded px-2 py-1 h-100 small');
    d.appendChild(el('div', 'fw-semibold text-body', title));
    var ul = el('ul', 'mb-1 ps-3 text-muted');
    (items || []).forEach(function (t) { ul.appendChild(el('li', null, t)); });
    if (link) { var li = el('li'); li.appendChild(link); ul.appendChild(li); }
    d.appendChild(ul);
    return d;
  }

  /** A row of theme-coloured toggle buttons; onPick(value) when one's picked. */
  function toggle(name, options, current, onPick) {
    var group = el('div', 'btn-group btn-group-sm');
    group.setAttribute('role', 'group');
    options.forEach(function (o) {
      var input = el('input', 'btn-check');
      input.type = 'radio'; input.name = name; input.id = name + '-' + o[0]; input.checked = o[0] === current;
      input.addEventListener('change', function () { onPick(o[0]); });
      var label = el('label', 'btn btn-outline-theme', o[1]);
      label.htmlFor = input.id;
      group.append(input, label);
    });
    return group;
  }

  /** A bordered radio choice (Setup's Storage places): title (and a green badge), a muted note under it. */
  function choice(name, value, title, note, checked, badge, onChange) {
    var lab = el('label', 'd-flex gap-2 border rounded px-2 py-1 mb-1');
    lab.style.cursor = 'pointer';
    var r = el('input', 'form-check-input mt-1 flex-shrink-0');
    r.type = 'radio'; r.name = name; r.value = value; r.checked = !!checked;
    if (onChange) r.addEventListener('change', onChange);
    var head = el('div', 'fw-semibold', title);
    if (badge) head.appendChild(el('span', 'badge text-bg-success ms-2 fw-normal', badge));
    var words = el('div');
    words.append(head, el('div', 'text-muted small font-monospace text-break', note));
    lab.append(r, words);
    return lab;
  }

  return { el: el, plural: plural, block: block, box: box, toggle: toggle, choice: choice };
})();
