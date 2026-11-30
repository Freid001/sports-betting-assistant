// The Settings page (templates/settings.html): storage, API keys, odds, general, animations.
// Needs football-data.js, favourites.js and goal-alert.js loaded first.
(function () {
  var F = window.Football, el = F.el;
  function $(id) { return document.getElementById(id); }
  $('navStake').appendChild(F.stakeInput(function () {}));   // the Stake bar in the top banner, as on every page

  // Bootstrap Icons "eye" and "eye-slash", drawn inline (colour follows the button's text)
  var EYE = ['M16 8s-3-5.5-8-5.5S0 8 0 8s3 5.5 8 5.5S16 8 16 8M1.173 8a13 13 0 0 1 1.66-2.043C4.12 4.668 5.88 3.5 8 3.5s3.879 1.168 5.168 2.457A13 13 0 0 1 14.828 8q-.086.13-.195.288c-.335.48-.83 1.12-1.465 1.755C11.879 11.332 10.119 12.5 8 12.5s-3.879-1.168-5.168-2.457A13 13 0 0 1 1.172 8z',
             'M8 5.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5M4.5 8a3.5 3.5 0 1 1 7 0 3.5 3.5 0 0 1-7 0'];
  var EYE_SLASH = ['M13.359 11.238C15.06 9.72 16 8 16 8s-3-5.5-8-5.5a7 7 0 0 0-2.79.588l.77.771A6 6 0 0 1 8 3.5c2.12 0 3.879 1.168 5.168 2.457A13 13 0 0 1 14.828 8q-.086.13-.195.288c-.335.48-.83 1.12-1.465 1.755q-.247.248-.517.486z',
                   'M11.297 9.176a3.5 3.5 0 0 0-4.474-4.474l.823.823a2.5 2.5 0 0 1 2.829 2.829zm-2.943 1.299.822.822a3.5 3.5 0 0 1-4.474-4.474l.823.823a2.5 2.5 0 0 0 2.829 2.829',
                   'M3.35 5.47q-.27.24-.518.487A13 13 0 0 0 1.172 8l.195.288c.335.48.83 1.12 1.465 1.755C4.121 11.332 5.881 12.5 8 12.5c.716 0 1.39-.133 2.02-.36l.77.772A7 7 0 0 1 8 13.5C3 13.5 0 8 0 8s.939-1.721 2.641-3.238l.708.709zm10.296 8.884-12-12 .708-.708 12 12z'];
  function icon(paths) {
    var NS = 'http://www.w3.org/2000/svg', svg = document.createElementNS(NS, 'svg');
    svg.setAttribute('width', '16'); svg.setAttribute('height', '16'); svg.setAttribute('viewBox', '0 0 16 16');
    svg.setAttribute('fill', 'currentColor'); svg.setAttribute('aria-hidden', 'true');
    paths.forEach(function (d) { var p = document.createElementNS(NS, 'path'); p.setAttribute('d', d); svg.appendChild(p); });
    return svg;
  }

  /** The ⓘ pop-up for each API: what it's used for, and its plans (with a link to the plans page). */
  var INFO = {
    'odds-api': { uses: ['Bookmaker odds for every match', 'Recommended Bets', 'In-play odds during followed games'],
                  plans: ['Free: 500 credits a month', 'Paid: from $30 a month (20,000 credits) up to $249 (15 million)'],
                  plansUrl: 'https://the-odds-api.com/#get-access' },
    'goal-api': { uses: ['Results, form and league tables', 'Top scorers and head to head', 'Team badges',
                         'Live scores and match stats'],
                  plans: ['Free: 1,000 calls a day', 'Paid plans available'],
                  plansUrl: 'https://goal-api.com/pricing' }
  };
  var INFO_ICON = ['M8 15A7 7 0 1 1 8 1a7 7 0 0 1 0 14m0 1A8 8 0 1 0 8 0a8 8 0 0 0 0 16',
                   'm8.93 6.588-2.29.287-.082.38.45.083c.294.07.352.176.288.469l-.738 3.468c-.194.897.105 1.319.808 1.319.545 0 1.178-.252 1.465-.598l.088-.416c-.2.176-.492.246-.686.246-.275 0-.375-.193-.304-.533zM9 4.5a1 1 0 1 1-2 0 1 1 0 0 1 2 0'];
  // false once a key is known not to work (Save tries it; or the usage check failing); a saved key counts as valid until then
  var keyValid = {};
  /** The ⓘ pop-up's key state: [alert class, text] (a saved key is valid until it's known not to work). */
  function keyState(set, valid) {
    return !set ? ['alert-info', 'No API Key Saved']
      : valid === false ? ['alert-danger', '✗ Your API Key Is Invalid'] : ['alert-success', '✓ Your API Key Is Valid'];
  }
  function showInfo(k) {
    var info = INFO[k.name] || { uses: [], plans: [] };
    var have = k.set && keyValid[k.name] !== false;   // a working key saved: manage it rather than request one
    var state = keyState(k.set, keyValid[k.name]);
    $('apiInfoTitle').textContent = k.label;
    var body = $('apiInfoBody');
    body.replaceChildren();
    // a box each (Used for, Plans), side by side like the Refresh Matches / Refresh Odds pop-ups' boxes
    var grid = el('div', 'row g-2');
    function box(title, items, link) {
      var col = el('div', 'col-md-6');
      var d = el('div', 'border rounded px-2 py-1 h-100 small api-info-box');
      d.appendChild(el('div', 'fw-semibold text-body', title));
      var ul = el('ul', 'mb-1 ps-3 text-muted');
      items.forEach(function (t) { ul.appendChild(el('li', null, t)); });
      if (link) { var li = el('li'); li.appendChild(link); ul.appendChild(li); }
      d.appendChild(ul);
      col.appendChild(d);
      grid.appendChild(col);
    }
    // the key's state, one line: green ✓ valid, red ✗ invalid, blue: none saved yet
    var how = el('div', 'alert ' + state[0] + ' px-3 py-2 mb-3 fw-semibold api-key-state', state[1]);
    body.appendChild(how);
    var more = el('a', 'text-muted', 'See the plans');
    more.href = info.plansUrl; more.target = '_blank'; more.rel = 'noopener noreferrer';
    box('Used for', info.uses);
    box('Plans', info.plans, more);
    body.appendChild(grid);
    $('apiInfoGet').href = k.getKey;
    $('apiInfoGet').textContent = have ? 'Manage API Key' : 'Request API Key';
    bootstrap.Modal.getOrCreateInstance($('apiInfo')).show();
  }

  /** ⓘ: what the API's for, its plans, Request API Key (on its usage box's title). */
  function infoButton(k) {
    var info = el('button', 'btn btn-link p-0 ms-1 align-baseline text-muted');
    info.type = 'button'; info.title = 'What it\'s used for, plans and how to get a key';
    info.setAttribute('aria-label', info.title);
    info.appendChild(icon(INFO_ICON));
    info.onclick = function () { showInfo(k); };
    return info;
  }
  var keyInfo = {};   // each API's key details by name ('odds-api', 'goal-api'), for its ⓘ

  /** Which button a key row shows: true Save (no key saved, or the box isn't the saved key), false Remove. */
  function keyButton(set, saved, typed) {
    return !set || typed.trim() !== saved;
  }
  function keyRow(k) {
    var tr = el('tr');
    keyInfo[k.name] = k;
    if (typeof liveUsage === 'function') liveUsage();   // its usage box gets its ⓘ
    // the API's name (level with the key box); its ⓘ is on its usage box
    var name = el('td', 'text-nowrap fw-semibold pt-2', k.label);
    if (window.SETUP) name.appendChild(infoButton(k));   // (Setup has no usage boxes: its ⓘ goes by the name)
    tr.appendChild(name);

    // the key, masked like a password; Show reveals it
    var input = el('input', 'form-control form-control-sm font-monospace');
    input.type = 'password'; input.autocomplete = 'off'; input.spellcheck = false;
    input.value = k.key || '';
    input.placeholder = 'Paste your key';
    var show = el('button', 'btn btn-sm btn-outline-theme d-inline-flex align-items-center');
    show.type = 'button';
    function eye(open) {   // eye: show the key; crossed-out eye: hide it again
      show.replaceChildren(icon(open ? EYE : EYE_SLASH));
      show.title = open ? 'Show the key' : 'Hide the key';
      show.setAttribute('aria-label', show.title);
    }
    eye(true);
    show.onclick = function () {
      var hidden = input.type === 'password';
      input.type = hidden ? 'text' : 'password';
      eye(!hidden);
    };
    var group = el('div', 'input-group input-group-sm');
    group.appendChild(input); group.appendChild(show);
    var tdIn = el('td', 'w-100'); tdIn.appendChild(group);
    tr.appendChild(tdIn);

    var save = el('button', 'btn btn-sm btn-theme', 'Save');
    save.title = 'Checks the key works, then saves it (' + (k.name === 'goal-api' ? '1 GOAL API call' : 'free: no credits used') +
      '); a key that doesn\'t work isn\'t saved';
    var remove = el('button', 'btn btn-sm btn-outline-theme', 'Remove');
    remove.title = 'Removes this key';
    var tdB = el('td', 'text-nowrap'); [save, remove].forEach(function (b) { tdB.appendChild(b); b.classList.add('ms-1'); });
    tr.appendChild(tdB);
    // one button at a time: the saved key unchanged → Remove; none saved, or the box changed → Save
    function buttons() {
      var showSave = keyButton(k.set, k.key || '', input.value);
      save.classList.toggle('d-none', !showSave);
      remove.classList.toggle('d-none', showSave);
    }
    input.addEventListener('input', buttons);
    buttons();

    function send(value) {
      return F.sendJson('/api/settings/keys/' + k.name, { key: value }).then(function (r) {
        // the last key a new user needed: reload so the menu (Bets, Football...) appears
        if (r.ready && !wasReady && !window.SETUP) { location.reload(); return r; }   // (Setup: its Finish button)
        return load().then(function () { return r; });
      });
    }
    save.onclick = function () {
      var v = input.value.trim();
      if (!v) { notify('Paste a key first.', 'warning'); return; }
      // the server tries the key first and only keeps one that works
      save.disabled = true;
      send(v).then(function () {
        keyValid[k.name] = true;
        notify(k.label + ' key is valid.', 'success');
      }).catch(function (e) { notify(k.label + ': ' + e.message, 'danger'); })
        .then(function () { save.disabled = false; });
    };
    input.addEventListener('keydown', function (e) { if (e.key === 'Enter') save.onclick(); });
    remove.onclick = function () {
      // ask first: without the key, the app can't fetch from that API (and Bets / Football are hidden)
      $('removeKeyTitle').textContent = 'Remove ' + k.label + ' key?';
      var body = $('removeKeyBody');
      body.replaceChildren(
        el('p', 'mb-2', 'The app won\'t be able to use ' + k.label + ' until you add a key again.'),
        el('p', 'mb-0 text-muted', 'Bets, Football and Horse Racing are hidden until both keys are saved. ' +
          'Your saved odds and stats are kept.'));
      var modal = bootstrap.Modal.getOrCreateInstance($('removeKey'));
      $('removeKeyOk').onclick = function () {
        modal.hide();
        send('').then(function () { notify(k.label + ' key removed.', 'success'); })
          .catch(function (e) { notify(e.message, 'danger'); });
      };
      modal.show();
    };
    return tr;
  }

  /** Theme: one button group like Stake Bar and Live Refresh, each with a little square of its colour. */
  function themes(list, current) {
    var group = $('themes');
    group.replaceChildren();
    list.forEach(function (t) {
      var input = el('input', 'btn-check');
      input.type = 'radio'; input.name = 'theme'; input.id = 'theme-' + t.key; input.checked = t.key === current;
      input.addEventListener('change', function () {
        F.sendJson('/api/settings/theme?key=' + encodeURIComponent(t.key)).then(function () {
          // the new colours straight away (every page uses them from now on)
          var root = document.documentElement.style;
          root.setProperty('--theme', t.color); root.setProperty('--theme-hover', t.hover); root.setProperty('--theme-rgb', t.rgb);
          root.setProperty('--theme-text', t.text); root.setProperty('--theme-text-rgb', t.textRgb); root.setProperty('--theme-ink', t.ink);
          root.setProperty('--theme-accent', (window.THEME_ACCENTS || {})[t.key] || '#ffffff');
        }).catch(function (e) { notify(e.message, 'danger'); });
      });
      var label = el('label', 'btn btn-outline-theme text-nowrap d-inline-flex align-items-center gap-1');
      label.htmlFor = input.id;
      var sw = el('span');
      sw.style.cssText = 'display:inline-block;width:.75rem;height:.75rem;border-radius:.2rem;border:1px solid rgba(255,255,255,.6);' +
        'box-shadow:0 0 0 1px rgba(0,0,0,.2);background:' + t.color;
      label.append(sw, document.createTextNode(t.name));
      group.append(input, label);
    });
  }

  /**
   * Usage bars under the keys, from what each API reported on its last answer (no calls for GOAL API; The Odds
   * API's figures come from its free sports list). Theme colour, orange past 75% used, red past 90%.
   */
  /**
   * The usage bar's colour by how much is used, at GitHub's budget alert points (75%, 90%): green (plenty left),
   * yellow (75% or more), red (90% or more, and a full red bar once it's all used).
   */
  function barColour(pct) {
    return pct >= 90 ? 'bg-danger' : pct >= 75 ? 'bg-warning' : 'bg-success';
  }
  function bar(box, used, limit, text, right) {
    box.replaceChildren();
    if (!(limit > 0) || used === null || isNaN(used)) {
      box.appendChild(el('div', 'small text-muted', text || 'Usage shows after the first call.'));
      return;
    }
    var pct = Math.max(0, Math.min(100, 100 * used / limit));
    var outer = el('div', 'progress');
    outer.style.height = '.4rem';
    outer.setAttribute('role', 'progressbar');
    outer.setAttribute('aria-valuenow', String(Math.round(pct)));
    var inner = el('div', 'progress-bar ' + barColour(pct));
    inner.style.width = pct + '%';
    outer.appendChild(inner);
    // under it: the usage on the left; on the right (if given) how many more matches it covers
    var under = el('div', 'small text-muted mt-1 d-flex justify-content-between gap-3');
    under.appendChild(el('span', '', text));
    if (right) {
      var r = el('span', 'fw-semibold text-body text-nowrap', right[0]);
      r.title = right[1];
      under.appendChild(r);
    }
    box.append(outer, under);
  }
  /**
   * Each API's allowance as it last reported it, for the API usage footer: The Odds API's credits this month (from
   * its free sports list) and GOAL API's calls today (the app's last count: no call). Read again every minute.
   */
  var actual = { odds: null, goal: null };
  /** The usage bar at the bottom of each API's usage box (General tab: The Odds API Usage, GOAL API Usage). */
  function drawBar(name, now, more) {
    var box = $('usage-' + name);
    if (box) bar(box, now ? now.used : null, now ? now.limit : 0, now ? now.text : null, more || null);
  }
  /**
   * Reads both APIs' usage without reloading the page: GOAL API's from the app (no call) every time; The Odds API's
   * through its free /sports call, at most once a minute (or when forced: page load, a key saved).
   */
  var oddsCheckedAt = 0;
  function usage(force) {
    var oddsDue = force === true || Date.now() - oddsCheckedAt >= 60000;
    if (oddsDue) oddsCheckedAt = Date.now();
    if (oddsDue) F.getJson('/api/odds/cache/quota').then(function (q) {
      var left = parseFloat(q.remaining), used = parseFloat(q.used);
      keyValid['odds-api'] = !!q.ok;
      actual.odds = !q.ok || isNaN(left) || isNaN(used) ? null : { used: used, limit: Math.round(left + used), left: left,
        text: Math.round(used).toLocaleString('en-GB') + ' of ' + Math.round(left + used).toLocaleString('en-GB') +
          ' credits used · ' + Math.round(left).toLocaleString('en-GB') + ' left · resets on the 1st' };
      limits.odds = actual.odds ? actual.odds.limit : null;
      drawBar('odds-api', actual.odds);
      liveUsage();
    }).catch(function () { actual.odds = null; drawBar('odds-api', null); liveUsage(); });
    F.getJson('/api/football/live').then(function (st) {
      var u = st.usage || {}, limit = parseFloat(u.limit), left = parseFloat(u.remaining);
      var reset = u.reset ? new Date(parseFloat(u.reset) * 1000) : null;
      actual.goal = isNaN(limit) || isNaN(left) ? null : { used: limit - left, limit: limit, left: left,
        text: Math.round(limit - left).toLocaleString('en-GB') + ' of ' + limit.toLocaleString('en-GB') +
          ' calls used · ' + Math.round(left).toLocaleString('en-GB') + ' left' +
          (reset && !isNaN(reset) ? ' · resets ' + reset.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' }) : '') };
      limits.goal = actual.goal ? actual.goal.limit : null;
      drawBar('goal-api', actual.goal);
      liveUsage();
    }).catch(function () { actual.goal = null; drawBar('goal-api', null); liveUsage(); });
  }
  // every 15 seconds while the page is shown (GOAL API's goes up as Live Stats and refreshes use it), and at once on
  // coming back to the tab
  setInterval(function () { if (!document.hidden) usage(); }, 15000);
  document.addEventListener('visibilitychange', function () { if (!document.hidden) usage(); });


  var wasReady = true;   // both keys saved when the page loaded
  function load() {
    return F.getJson('/api/settings').then(function (s) {
      wasReady = s.ready !== false;
      if ($('welcome')) $('welcome').classList.toggle('d-none', wasReady);   // (Settings only: Setup has its steps)
      if ($('stepKeys')) $('stepKeys').classList.toggle('text-decoration-line-through', s.keysSet === true);
      if (window.setupState) window.setupState({ ready: s.ready === true });
      var t = el('table', 'table table-sm align-top mb-0'), tb = el('tbody');
      s.keys.forEach(function (k) { tb.appendChild(keyRow(k)); });
      t.appendChild(tb);
      $('keys').replaceChildren(t);
      usage(true);   // (both, also The Odds API straight after a key is saved)
      themes(s.themes, s.theme);
      stakeBar(s.stakeBar !== false);
      onOff('animations', s.animations !== false, function (on) {
        return F.sendJson('/api/settings/animations?on=' + on).then(function () { GoalAlert.setAnimations(on); });
      });
      onOff('sounds', s.sounds !== false, function (on) {
        return F.sendJson('/api/settings/sounds?on=' + on).then(function () { window.MATCH_ALERTS.sounds = on; });
      });
    }).catch(function (e) { $('keys').replaceChildren(el('span', 'text-danger', 'Couldn\'t load settings: ' + e.message)); });
  }
  /**
   * Refresh Odds: the bookmaker (the whole app shows its odds), the match result for every match, and which extra
   * markets for which matches. Saved as soon as anything changes; the Football page's Refresh Odds uses them.
   */
  function loadRefresh() {
    if (!$('refreshBox')) return;   // (the Setup page has no Odds Data)
    Promise.all([F.syncBookmaker().then(function () { return F.bookmaker(); }),
                 F.getJson('/api/odds/cache/extra-markets'), F.refreshOptions(),
                 // saved fixtures and favourites, for the Cost row (no API calls)
                 F.loadAll().then(function (d) { return d.matches; }).catch(function () { return []; }),
                 Favourites.load().catch(function () { return []; }),
                 F.getJson('/api/settings').catch(function () { return {}; }),
                 F.getJson('/api/odds/cache/tournaments/all').catch(function () { return []; })]).then(function (r) {
      var book = r[0], offered = r[1] || {}, opts = r[2], matches = r[3], favs = r[4], compList = Array.isArray(r[6]) ? r[6] : [];   // (an older server: no list)
      matchesRefresh();   // Refresh Matches' calls follow the competitions on
      if (compList.length) competitions = compList.filter(function (c) { return c.on; }).length;   // Before kick-off: 2 credits each
      window.ODDS_ON = (r[5] || {}).odds !== false;   // the Bookmaker's Off
      var soon = matches.filter(function (m) {
        var t = new Date(m.commence_time).getTime();
        return t > Date.now() && t < Date.now() + 30 * 86400000;
      });
      var favMatches = soon.filter(function (m) { return Favourites.find(favs, m.home_team) || Favourites.find(favs, m.away_team); });
      var comps = soon.reduce(function (set, m) { if (set.indexOf(m.compKey) < 0) set.push(m.compKey); return set; }, []).length;
      if (!offered[book]) book = Object.keys(offered)[0] || book;
      var box = $('refreshBox');

      /** A row of theme-coloured toggle buttons. */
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
      /** A tick box as a small bordered tile: name, a line on what it is, and a note (cost, or not offered). */
      function tick(id, text, about, checked) {
        var tile = el('label', 'd-flex gap-2 border rounded px-2 py-1 h-100');
        tile.htmlFor = id;
        tile.style.cursor = 'pointer';
        var cb = el('input', 'form-check-input mt-1 flex-shrink-0');
        cb.type = 'checkbox'; cb.id = id; cb.checked = checked;
        var words = el('div');
        var name = el('div', 'fw-semibold', text);
        var note = el('span', 'text-muted small fw-normal ms-1');
        name.appendChild(note);
        words.append(name, el('div', 'text-muted small', about || ''));
        tile.append(cb, words);
        return { row: tile, cb: cb, note: note };
      }
      /** One setting: its name on the left (like the API Keys card), its controls on the right. */
      function row(tbody, name) {
        var tr = el('tr');
        tr.appendChild(el('td', 'text-nowrap fw-semibold pt-2', name));
        var td = el('td', 'w-100 pt-2');
        tr.appendChild(td);
        tbody.appendChild(tr);
        return td;
      }
      /** Cost row: credits per match for the ticked extra markets, and the most one Refresh Odds can cost now. */
      /**
       * Cost: the credits Live Odds spends on a followed game: each bet window fetches Home / Draw / Away if
       * ticked plus every ticked extra market the bookmaker has (1 credit each), at each bet window picked in General.
       */
      function cost() {
        if (!costCell) return;
        var has = offered[book] || [];
        // Extra Markets Off: the bet windows fetch the match result only (as the server does)
        var ticked = opts.scope === 'off' ? [] : rows.filter(function (x) { return x.cb.checked && has.indexOf(x.key) >= 0; });
        // in-play, Alternate Goals also asks for the main goal line (bookmakers often drop the other lines): 1 more
        var mainLine = ticked.some(function (x) { return x.key === 'alternate_totals'; }) ? 1 : 0;
        var perWindow = (result.cb.checked ? 1 : 0) + ticked.length + mainLine;
        var pl = function (x) { return x + ' credit' + (x === 1 ? '' : 's'); };
        var windows = (window.BET_WINDOWS || ['HT', '60', '80']).length;   // (the app's default)
        // the in-play cost (per bet window, per match) is in the Live Data card's footer; here only Refresh Odds
        costCell.replaceChildren();
        // always, at the top: what Refresh Odds (Football page) costs per match before kick-off: 1 per ticked extra
        // market (Home / Draw / Away is 2 per competition, for all its matches in one go)
        var extras = opts.scope === 'off' ? 0 : rows.filter(function (x) { return x.cb.checked && has.indexOf(x.key) >= 0; }).length;
        var pre = el('table', 'table table-sm table-borderless mb-1 w-auto'), pb = el('tbody');
        function preRow(label, sum, credits) {
          var tr = el('tr'), left = el('td', 'ps-0', label);
          if (sum) left.appendChild(el('div', 'text-muted small', sum));
          tr.append(left, el('td', 'text-end fw-semibold text-nowrap ps-4 align-top', pl(credits)));
          pb.appendChild(tr);
        }
        preRow('Refresh Odds, per match', 'Extra markets' + (result.cb.checked ? ' (Match Result is 2 per competition)' : '') +
          (opts.scope === 'favs' ? ' · Favourite Teams only' : ''), extras);
        pre.appendChild(pb);
        costCell.prepend(pre);
        preMatchCredits = extras;   // Refresh Odds before kick-off: in the Live Data footer
        preMatchScope = opts.scope;
        preMatchFavGames = favMatches.length;   // favourite teams' upcoming matches: each gets the extra markets
        preMatchBasic = result.cb.checked;   // the match result (and main goals line): 2 credits per competition
        // the same total next to Live Odds (Live Data card), while it's on
        oddsPerWindow = perWindow;
        oddsSplit = [result.cb.checked ? 1 : 0, ticked.length, mainLine];
        liveUsage();
        $('liveOddsNote').textContent = !oddsOn()
          ? 'No in-play odds while the bookmaker is off · 0 credits'   // like the other notes: what it does · its cost
          : !liveRefreshNow
          ? 'No in-play odds while data refresh is off · 0 credits'
          : window.LIVE_ODDS === false
          ? 'No in-play odds · 0 credits'
          : 'Refreshes the bookmaker\'s in-play odds at each bet window · ' + perWindow + ' credit' +
            (perWindow === 1 ? '' : 's') + ' per bet window';
      }
      var costCell = null;

      function save() {
        cost();
        opts.markets = rows.filter(function (x) { return x.cb.checked; }).map(function (x) { return x.key; });
        opts.matchResult = result.cb.checked;
        cost();
        F.saveRefreshOptions(opts).catch(function (e) { notify('Couldn\'t save: ' + e.message, 'danger'); });
      }
      // each tick's cost: a press of Refresh Odds, and (Live Odds on) each bet window of a followed game
      function update() {
        cost();
        bookNote.textContent = oddsOn() ? 'Which bookmaker\'s odds the app uses, including live odds.'
          : 'No odds are fetched and no Odds API credits spent. Odds already saved still show.';
        // the bookmaker off: nothing below can be picked
        document.querySelectorAll('input[name="extraScope"]').forEach(function (i) { i.disabled = !oddsOn(); });
        result.cb.disabled = true;   // always on
        result.row.classList.toggle('opacity-50', !oddsOn());
        var live = window.LIVE_ODDS !== false;
        result.note.textContent = matchMarketsNote();   // 2 per competition: "· 10 credits" for 5
        var has = offered[book] || [], name = F.bookmakerName(book);
        rows.forEach(function (x) {
          var ok = has.indexOf(x.key) >= 0;
          x.cb.disabled = !oddsOn() || opts.scope === 'off' || !ok;
          x.row.classList.toggle('opacity-50', !oddsOn() || opts.scope === 'off' || !ok);
          // just the rate: 1 credit a match (the Live Data card has the totals)
          x.note.textContent = ok ? '· 1 credit' : '· not at ' + name;
        });
      }

      var table = el('table', 'table table-sm align-top mb-0'), tb = el('tbody');
      table.appendChild(tb);

      // Competitions: which of the configured ones to include (Refresh Matches, Refresh Odds and the Football page
      // go by these); pick any
      var compCell = row(tb, 'Competitions');
      var compGroup = el('div', 'd-flex flex-wrap gap-1');
      compGroup.id = 'competitions';
      compList.forEach(function (c) {
        var input = el('input', 'btn-check');
        input.type = 'checkbox'; input.id = 'comp-' + c.key; input.checked = c.on;
        input.addEventListener('change', function () {
          var off = compList.filter(function (k) { return !$('comp-' + k.key).checked; }).map(function (k) { return k.key; });
          F.sendJson('/api/settings/competitions?off=' + encodeURIComponent(off.join(','))).then(loadRefresh)
            .catch(function (e) { notify(e.message, 'danger'); });
        });
        var label = el('label', 'btn btn-sm btn-outline-theme', F.title(c.name));
        // and how many teams it has: "Premier League 20 teams"
        if (c.teams) label.appendChild(el('span', 'small opacity-75 ms-1', c.teams + ' teams'));
        label.htmlFor = input.id;
        compGroup.append(input, label);
      });
      if (!compList.length) compGroup.appendChild(el('span', 'text-muted small', 'Restart the app to pick competitions.'));
      compCell.appendChild(compGroup);
      compCell.appendChild(el('div', 'text-muted small mt-1', 'The competitions Refresh Matches and Refresh Odds fetch.'));

      var bookCell = row(tb, 'Bookmaker');
      // Off: no odds are fetched at all (no Odds API credits); the bookmaker picked before is kept for when it's back
      bookCell.appendChild(toggle('bookmaker',
        Object.keys(offered).map(function (k) { return [k, F.bookmakerName(k)]; }).concat([['off', 'Off']]),
        oddsOn() ? book : 'off',
        function (v) {
          var wasOn = oddsOn();
          window.ODDS_ON = v !== 'off';
          if (v !== 'off') { book = v; F.setBookmaker(v); }
          if (wasOn !== oddsOn()) {
            F.sendJson('/api/settings/odds?on=' + oddsOn()).catch(function (e) { notify(e.message, 'danger'); });
          }
          update(); oddsButtons(); windowButtons(); liveUsage();
        }));
      var bookNote = el('div', 'text-muted small mt-1');
      bookCell.appendChild(bookNote);

      // Extra Markets: which matches get them (its own row), then every tick box together
      var extraCell = row(tb, 'Extra Markets');
      if (opts.scope === 'all') opts.scope = 'favs';   // (from before: every match) now On
      extraCell.appendChild(toggle('extraScope', [['favs', 'On'], ['off', 'Off']],
        opts.scope, function (v) { opts.scope = v; update(); save(); dimFavs(); }));
      extraCell.appendChild(el('div', 'text-muted small mt-1', 'Fetches the markets below for your favourite teams, and at each bet window in games you follow live.'));

      // Favourite Teams (under Extra Markets, which they decide; dimmed while it's Off): a chip each (× removes it), + Add / Edit opens the
      // same Favourites pop-up as the Football page, and how many upcoming matches they play
      var favCell = row(tb, 'Favourite Teams');
      var chips = el('div', 'd-flex flex-wrap align-items-center gap-1');
      favs.forEach(function (t) {
        var chip = el('span', 'badge rounded-pill text-bg-light border d-inline-flex align-items-center gap-1 fw-normal fav-chip');
        chip.appendChild(F.logo(t.crest ? [t] : [], t.name, 14));
        chip.appendChild(el('span', null, t.shortName || t.name));
        var x = el('button', 'btn-close ms-1');
        x.type = 'button'; x.style.fontSize = '.5rem'; x.setAttribute('aria-label', 'Remove ' + t.name);
        x.onclick = function () {
          var keep = favs.filter(function (f) { return f !== t; });
          F.sendJson('/api/football/favourites', { teams: keep }, 'PUT').then(loadRefresh)
            .catch(function (e) { notify('Couldn\'t save favourites: ' + e.message, 'danger'); });
        };
        chip.appendChild(x);
        chips.appendChild(chip);
      });
      if (!favs.length) chips.appendChild(el('span', 'text-muted small', 'No favourites yet.'));
      // the button on the note's line, under the chips (not at the end of the chips, where it wraps about)
      var addFav = el('button', 'btn btn-link btn-sm p-0 align-baseline link-secondary small', favs.length ? 'Edit favourites' : '+ Add favourites');
      addFav.type = 'button'; addFav.id = 'editFavourites';
      addFav.onclick = function () { Favourites.openModal($('favModal'), function () { loadRefresh(); }); };
      favCell.appendChild(chips);
      var favNote = el('div', 'text-muted small mt-1', favMatches.length + ' upcoming match' +
        (favMatches.length === 1 ? '' : 'es') + ' in the next 30 days · ');
      favNote.appendChild(addFav);
      favCell.appendChild(favNote);

      function dimFavs() { favCell.parentNode.style.opacity = opts.scope === 'off' ? '.5' : ''; }
      dimFavs();


      var marketsCell = row(tb, 'Markets');
      var grid = el('div', 'row row-cols-1 row-cols-md-2 g-2');
      marketsCell.appendChild(grid);
      // first, the match result: fetched for every match, whatever Extra Markets says
      // always ticked (greyed): the match odds everything else builds on; Bookmaker Off is the way to fetch nothing
      var result = tick('matchResult', 'Match Result',
        'Who wins, and the main over/under 2.5 goals line, for every match', true);
      result.note.textContent = matchMarketsNote();
      result.cb.disabled = true;
      result.row.style.cursor = 'default';
      var col1 = el('div', 'col'); col1.appendChild(result.row); grid.appendChild(col1);
      var all = [];
      Object.keys(offered).forEach(function (k) { offered[k].forEach(function (m) { if (all.indexOf(m) < 0) all.push(m); }); });
      var rows = F.sortMarkets(all).map(function (key) {
        var x = tick('market-' + key, F.EXTRA_MARKET_NAMES[key] || key, F.EXTRA_MARKET_INFO[key], (opts.markets || []).indexOf(key) >= 0);
        x.key = key;
        x.cb.addEventListener('change', save);
        var col = el('div', 'col'); col.appendChild(x.row); grid.appendChild(col);
        return x;
      });

      costCell = el('div');   // not shown: the costs are in the Live Data card's footer (Predicted API usage)
      box.replaceChildren(table);
      window.redrawLiveOddsCost = update;   // Live Odds's On / Off redraws it (only once the tick boxes are here)
      update();
    }).catch(function (e) { $('refreshBox').replaceChildren(el('span', 'text-muted', 'Couldn\'t load: ' + e.message)); });
  }
  loadRefresh();

  var liveRefreshNow = 5;   // the Data Refresh picked (Live Commentary follows it)
  var oddsPerWindow = null; // Odds API credits per bet window, from the Odds card's ticked markets
  /** Odds on: the Bookmaker isn't set to Off (window.ODDS_ON, from Settings). */
  function oddsOn() { return window.ODDS_ON !== false; }
  var oddsSplit = [0, 0, 0]; // of them: [match result (Home / Draw / Away), extra markets, the main goal line]
  var preMatchScope = 'all'; // Refresh Odds' extra markets for: all matches, favourite teams only ('favs') or none ('off')
  var preMatchCredits = 0;  // Refresh Odds before kick-off, per match: 1 per ticked extra market (match result: per competition)
  var preMatchBasic = true;  // Match Result ticked: Refresh Odds' 2 credits per competition (shared by all its matches)
  var preMatchFavGames = 0;  // favourite teams' upcoming matches (Refresh Odds fetches their extra markets)
  var competitions = null;   // how many competitions Refresh Odds covers (null until known)
  F.getJson('/api/odds/cache/tournaments').then(function (t) {
    competitions = (t || []).length; if (typeof liveUsage === 'function') liveUsage();
  }).catch(function () {});
  /**
   * The Live Data card's footer: what one followed live game costs with these settings.
   * Odds API: credits per bet window × bet windows. GOAL API: calls per data refresh (score and stats, plus the
   * commentary) and about how many a match (as the notes above work them out), plus 1 per event.
   */
  /**
   * Refresh Matches' GOAL API calls, as the Football page's pop-up works them out (teams, squads, fixtures, results):
   * "Up to " where it's the most it can be. Null until known (or an older server).
   */
  var matchesCalls = null;
  function matchesRefresh() {
    F.getJson('/api/football/stats/estimate').then(function (est) {
      matchesCalls = matchesRefreshText(est);
      liveUsage();
    }).catch(function () {});
  }
  /**
   * Refresh Matches' four parts, as in its pop-up, each what it costs when it runs: [teams, squads, fixtures,
   * results]. Teams and fixtures: 1 call per competition (teams once a season, fixtures when over 6 hours old);
   * squads: the ones due now, or 1 call per team when none are; results: "up to" before a season's first download.
   */
  function matchesRefreshText(est) {
    if (!est || est.statsCalls === undefined) return null;
    var pl = function (n) { return n + ' call' + (n === 1 ? '' : 's'); };
    var squads = (est.squads || 0) + (est.players || 0), results = est.statsCalls;
    // [count, " (max)" where it's the most it can be]: the row reads number first, the note after its name
    return [[pl(est.competitions), ''],
            squads ? [pl(squads), est.squadsMax ? ' (max)' : ''] : ['1 call per team', ''],
            [pl(est.competitions), ''],
            [pl(results), est.resultsMax && results ? ' (max)' : '']];
  }

  /** The Match Result tile: 2 credits per competition switched on, e.g. "· 10 credits" for 5. */
  function matchMarketsNote() {
    return competitions ? '· ' + 2 * competitions + ' credits' : '· 2 credits per competition';
  }

  function liveUsage() {
    var box = $('liveUsage');
    if (!box) return;
    var m = liveRefreshNow, windows = m ? (window.BET_WINDOWS || []).length : 0;
    var odds = m && window.LIVE_ODDS !== false && oddsOn() && oddsPerWindow != null ? oddsPerWindow : 0;
    var pre = oddsOn() ? preMatchCredits || 0 : 0, oddsTotal = pre + odds * windows;
    var talk = m && commentaryOn;
    var perRefresh = m ? 2 + (talk ? 1 : 0) : 0;
    var perMatch = !m ? 0 : Math.round((110 / m + 95 / m + 2 + 17 + 1 + (talk ? 95 / m + 1 : 0)) / 10) * 10;
    // one API: its name and Low / Medium / High, then a small table: what each thing costs, per match, and how many
    // matches the allowance covers (and how many more what's left of it covers)
    function api(name, level, rows, matches, barId) {
      var col = el('div', 'col-md-6');
      var d = el('div', 'border rounded px-2 py-1 h-100 d-flex flex-column');   // a box, like the Extra Markets tiles
      col.appendChild(d);
      var head = el('div', 'd-flex align-items-baseline gap-2 mb-1');
      var title = el('span', 'fw-semibold me-auto text-body', name);
      if (keyInfo[barId]) title.appendChild(infoButton(keyInfo[barId]));   // ⓘ: what it's for, plans, getting a key
      head.appendChild(title);
      // on the title's right: Low / Medium / High Usage (its tooltip: how many followed matches the allowance covers)
      if (level) {
        var b = el('span', 'badge flex-shrink-0 ' + level[1], level[0]);
        b.title = level[2];
        head.appendChild(b);
      }
      d.appendChild(head);
      var t = el('table', 'table table-sm table-borderless mb-0 small'), tb = el('tbody');
      rows.forEach(function (r) {
        if (!r) return;
        var tr = el('tr');   // [text]: all rows alike (none bold)
        tr.appendChild(el('td', 'ps-0 py-0 w-100', r[0]));
        tb.appendChild(tr);
      });
      t.appendChild(tb);
      d.appendChild(t);
      // at the bottom: how much of the plan is used, and how many more matches that leaves (drawBar fills it in)
      var used = el('div', 'mt-auto pt-2 api-bar'); used.id = 'usage-' + barId;
      d.appendChild(used);
      return col;
    }
    var pl = function (n, word) { return n + ' ' + word + (n === 1 ? '' : 's'); };
    // ["11 more matches today", "About 20 followed matches a day at these settings"]
    var many = function (perMatchCost, allowance, per, now, perLeft) {
      if (!perMatchCost || !allowance || !now) return null;
      var n = Math.floor(allowance / perMatchCost), more = Math.floor(now.left / perMatchCost);
      return [more + ' more match' + (more === 1 ? '' : 'es') + ' ' + perLeft,
              'About ' + n + ' followed match' + (n === 1 ? '' : 'es') + ' ' + per + ' at these settings'];
    };
    var part = function (i) { return matchesCalls ? matchesCalls[i][0] : '–'; };
    var note = function (i) { return matchesCalls ? matchesCalls[i][1] : ''; };
    var grid = el('div', 'row g-3');
    grid.append(
      // each row: the cost first, then what it's for ("12 credits per match result refresh"); the bold one has the
      // per match total in brackets and the Low / Medium / High Usage badge
      api('The Odds API Usage', usageLevel(oddsTotal, (limits || {}).odds, 60, 25, 'a month', 'credits'), !oddsOn()
        ? [['No odds fetched (Bookmaker: Off)', true]] : [
        // Refresh Odds: the match result (2 credits per competition, shared by all its matches) and the extra markets
        // for favourite teams' upcoming matches (1 per ticked market per match: 0 until any are saved)
        [(competitions ? pl(2 * competitions, 'credit') : '2 credits per competition,') + ' per match result refresh'],
        [pl(preMatchScope === 'off' ? 0 : pre * preMatchFavGames, 'credit') + ' per extra markets refresh'],
        [pl(odds, 'credit') + ' per bet window' + (oddsTotal ? ' (' + oddsTotal + ' per match)' : ''), true]],
        oddsOn() ? matchesPer(oddsTotal, (limits || {}).odds, 'a month') : null, 'odds-api'),
      api('GOAL API Usage', usageLevel(perMatch, (limits || {}).goal, 10, 5, 'a day', 'calls'), [
        // Refresh Matches (the Football page): its four parts, as in its pop-up
        // "326 calls per squads refresh (max)"
        [part(0) + ' per teams refresh' + note(0)],
        [part(1) + ' per squads refresh' + note(1)],
        [part(2) + ' per fixtures refresh' + note(2)],
        [part(3) + ' per results refresh' + note(3)],
        // the live refresh's calls, 1 more for each goal, card or sub, and a followed match's total in brackets
        [pl(perRefresh, 'call') + ' per data refresh' + (m ? ' + 1 per event (about ' + perMatch + ' per match)' : ''), true]],
        matchesPer(perMatch, (limits || {}).goal, 'a day'), 'goal-api'));
    // under each key's usage bar: how many more followed matches what's left covers (and how many the whole allowance)
    box.replaceChildren(grid);   // (first: the bars go in its boxes)
    drawBar('odds-api', actual.odds, many(oddsTotal, (limits || {}).odds, 'a month', actual.odds, 'this month'));
    drawBar('goal-api', actual.goal, many(perMatch, (limits || {}).goal, 'a day', actual.goal, 'today'));   // (what a followed match is predicted to use; the same on every tab)
  }

  /**
   * Low / Medium / High: how many followed matches the allowance covers at these settings (green: low or more;
   * yellow: between; red: fewer than mid). [label, colour, tooltip], or null if the allowance isn't known.
   */
  /** "About 21 matches a month": how many followed matches the allowance covers (null if not known or nothing's used). */
  function matchesPer(perMatch, allowance, per) {
    if (!perMatch || !allowance) return null;
    var n = Math.floor(allowance / perMatch);
    return 'About ' + n + ' match' + (n === 1 ? '' : 'es') + ' ' + per;
  }
  /** " (about 3 matches a day)": how many followed matches the allowance covers ("" if it isn't known or nothing's used). */
  function howMany(perMatch, allowance, per) {
    if (!perMatch || !allowance) return '';
    var n = Math.floor(allowance / perMatch);
    return ' (about ' + n + ' match' + (n === 1 ? '' : 'es') + ' ' + per + ')';
  }
  function usageLevel(perMatch, allowance, low, mid, per, unit) {
    // nothing while following games (the refresh buttons still use some): Low Usage
    if (!perMatch) return ['Low Usage', 'text-bg-success', 'Nothing used while following games (the refreshes above still use some)'];
    if (!allowance) return null;
    var matches = Math.floor(allowance / perMatch);
    var tip = 'About ' + matches + ' followed match' + (matches === 1 ? '' : 'es') + ' ' + per + ' on your ' +
      allowance.toLocaleString() + ' ' + unit;
    return matches >= low ? ['Low Usage', 'text-bg-success', tip] : matches >= mid ? ['Medium Usage', 'text-bg-warning', tip]
      : ['High Usage', 'text-bg-danger', tip];
  }
  var limits = { goal: null, odds: null };   // each API's allowance (filled in by usage())
  /** Data Refresh: how often followed games are refreshed while on (or Off); ~2 GOAL calls each time for one game. */
  function liveRefresh(current) {
    var group = $('liveRefresh');
    group.replaceChildren();
    [1, 2, 5, 10, 0].forEach(function (m) {
      var input = el('input', 'btn-check');
      input.type = 'radio'; input.name = 'liveRefresh'; input.id = 'live-' + m; input.checked = m === current;
      input.addEventListener('change', function () {
        F.sendJson('/api/settings/live-refresh?minutes=' + m).then(function () { note(m); })
          .catch(function (e) { notify(e.message, 'danger'); });
      });
      var label = el('label', 'btn btn-outline-theme', m ? m + '\'' : 'Off');
      label.htmlFor = input.id;
      group.append(input, label);
    });
    function note(m) {
      liveRefreshNow = m;
      commentaryNote();   // its cost follows this rate
      oddsButtons();      // no data refresh: no bet windows, so no in-play odds either
      windowButtons();
      if (window.redrawLiveOddsCost) window.redrawLiveOddsCost();
      // a match: about 95 minutes of play and 15 of half time. Each refresh: the score and the stats (2 calls); at
      // half time only the score. Goals, cards and subs: 1 call when one needs its name (about 17 a match).
      var perMatch = Math.round((110 / (m || 1) + 95 / (m || 1) + 2 + 17 + 1) / 10) * 10;
      $('liveRefreshNote').textContent = !m
        ? 'No live scores, stats, commentary or bet windows · 0 calls'   // what it does · its GOAL API calls
        : 'Refreshes the live score and stats every ' + (m === 1 ? 'minute' : m + ' minutes') + ' · 2 calls per refresh';
    }
    note(current);
  }
  /** Live Commentary: On | Off. On: read at every Data Refresh (1 GOAL API call each time). */
  var commentaryOn = true;
  function liveCommentary(current) {
    commentaryOn = current;
    var group = $('liveCommentary');
    group.replaceChildren();
    [[true, 'On'], [false, 'Off']].forEach(function (o) {
      var input = el('input', 'btn-check');
      input.type = 'radio'; input.name = 'liveCommentary'; input.id = 'live-commentary-' + (o[0] ? 'on' : 'off'); input.checked = o[0] === current;
      input.addEventListener('change', function () {
        F.sendJson('/api/settings/live-commentary?on=' + o[0]).then(function () { commentaryOn = o[0]; commentaryNote(); })
          .catch(function (e) { notify(e.message, 'danger'); });
      });
      var label = el('label', 'btn btn-outline-theme', o[1]);
      label.htmlFor = input.id;
      group.append(input, label);
    });
    commentaryNote();
  }
  /** What Live Commentary costs at the Data Refresh rate picked. */
  function commentaryNote() {
    var box = $('liveCommentaryNote'), m = liveRefreshNow;
    if (!box) return;
    // data refresh off: no live data at all, so the toggle shows Off and can't be changed (what was picked is kept,
    // and comes back when data refresh is switched on again)
    ['on', 'off'].forEach(function (k) {
      var input = document.getElementById('live-commentary-' + k);
      if (!input) return;
      input.disabled = !m;
      input.checked = !m ? k === 'off' : (k === 'on') === commentaryOn;
    });
    liveUsage();
    box.textContent = !commentaryOn ? 'No running commentary · 0 calls'   // what it does · its GOAL API calls
      : !m ? 'No running commentary while data refresh is off · 0 calls'
      : 'Reads the running commentary at each data refresh · 1 call per refresh';
  }
  /**
   * Data refresh off: there are no bet windows, so the Live Odds toggle shows Off and can't be changed (what was
   * picked is kept, and comes back when data refresh is switched on again).
   */
  function oddsButtons() {
    ['on', 'off'].forEach(function (k) {
      var input = document.getElementById('live-odds-' + k);
      if (!input) return;
      var locked = !liveRefreshNow || !oddsOn();   // no data refresh, or the bookmaker is Off
      input.disabled = locked;
      input.checked = locked ? k === 'off' : (k === 'on') === (window.LIVE_ODDS !== false);
    });
  }
  /** Live Odds: On (at each bet window) | Off buttons, like Stake Bar. */
  function liveOdds(current) {
    window.LIVE_ODDS = current;
    if (window.redrawLiveOddsCost) window.redrawLiveOddsCost();
    var group = $('liveOdds');
    group.replaceChildren();
    [[true, 'On'], [false, 'Off']].forEach(function (o) {
      var input = el('input', 'btn-check');
      input.type = 'radio'; input.name = 'liveOdds'; input.id = 'live-odds-' + (o[0] ? 'on' : 'off'); input.checked = o[0] === current;
      input.addEventListener('change', function () {
        window.LIVE_ODDS = o[0];
        if (window.redrawLiveOddsCost) window.redrawLiveOddsCost();
        windowButtons();
        F.sendJson('/api/settings/live-odds?on=' + o[0]).catch(function (e) { notify(e.message, 'danger'); });
      });
      var label = el('label', 'btn btn-outline-theme', o[1]);
      label.htmlFor = input.id;
      group.append(input, label);
    });
    oddsButtons();
    windowButtons();
  }
  /** Bet Windows: 30' HT 60' 80', each on or off (any number); the Odds card's Cost counts the ones picked. */
  var ALL_WINDOWS = ['30', 'HT', '60', '80'];
  /**
   * The bet windows only decide when the in-play odds are fetched, so with data refresh or live odds off they show
   * none picked and can't be changed (what was picked is kept, and comes back when both are on again).
   */
  function windowButtons() {
    var on = !!liveRefreshNow && window.LIVE_ODDS !== false && oddsOn();
    ALL_WINDOWS.forEach(function (w) {
      var input = document.getElementById('window-' + w);
      if (!input) return;
      input.disabled = !on;
      input.checked = on && (window.BET_WINDOWS || []).indexOf(w) >= 0;
    });
    var note = $('betWindowsNote');
    if (note) note.textContent = on ? 'The points in a followed game where the in-play odds are fetched.'
      : 'No bet windows while ' + (!liveRefreshNow ? 'data refresh is' : !oddsOn() ? 'the bookmaker is' : 'live odds are') + ' off.';
  }
  function betWindows(current) {
    window.BET_WINDOWS = current.slice();
    if (window.redrawLiveOddsCost) window.redrawLiveOddsCost();
    var group = $('betWindows');
    group.replaceChildren();
    ALL_WINDOWS.forEach(function (w) {
      var input = el('input', 'btn-check');
      input.type = 'checkbox'; input.id = 'window-' + w; input.checked = current.indexOf(w) >= 0;
      input.addEventListener('change', function () {
        var picked = ALL_WINDOWS.filter(function (k) { return $('window-' + k).checked; });
        window.BET_WINDOWS = picked;
        if (window.redrawLiveOddsCost) window.redrawLiveOddsCost();
        F.sendJson('/api/settings/bet-windows?windows=' + encodeURIComponent(picked.join(',')))
          .catch(function (e) { notify(e.message, 'danger'); });
      });
      var label = el('label', 'btn btn-outline-theme', w === 'HT' ? 'HT' : w + '\'');
      label.htmlFor = input.id;
      group.append(input, label);
    });
    windowButtons();
  }
  if ($('liveRefresh')) F.getJson('/api/settings').then(function (s) {   // (the Setup page has no Live Data)
    liveRefresh(s.liveRefresh != null ? s.liveRefresh : 5);
    liveCommentary(s.liveCommentary !== false);
    window.ODDS_ON = s.odds !== false;   // the Bookmaker's Off
    liveOdds(s.liveOdds !== false);
    betWindows(s.betWindows || ALL_WINDOWS);
  }).catch(function () { liveRefresh(5); liveCommentary(true); liveOdds(true); betWindows(ALL_WINDOWS); });

  /** Stake Bar: On | Off buttons like Live Refresh; shown or hidden straight away, and on every page from now on. */
  function stakeBar(current) {
    var group = $('stakeBar');
    group.replaceChildren();
    [[true, 'On'], [false, 'Off']].forEach(function (o) {
      var input = el('input', 'btn-check');
      input.type = 'radio'; input.name = 'stakeBar'; input.id = 'stake-' + o[1].toLowerCase(); input.checked = o[0] === current;
      input.addEventListener('change', function () {
        var on = o[0];
        F.sendJson('/api/settings/stake-bar?on=' + on).then(function () {
          window.STAKE_BAR = on;
          $('navStake').classList.toggle('d-none', !on);
        }).catch(function (e) { notify(e.message, 'danger'); });
      });
      var label = el('label', 'btn btn-outline-theme', o[1]);
      label.htmlFor = input.id;
      group.append(input, label);
    });
  }
  /** On | Off buttons (like Stake Bar) in the group with this id; save(on) saves the choice. */
  function onOff(id, current, save) {
    var group = $(id);
    group.replaceChildren();
    [[true, 'On'], [false, 'Off']].forEach(function (o) {
      var input = el('input', 'btn-check');
      input.type = 'radio'; input.name = id; input.id = id + '-' + o[1].toLowerCase(); input.checked = o[0] === current;
      input.addEventListener('change', function () { save(o[0]).catch(function (e) { notify(e.message, 'danger'); }); });
      var label = el('label', 'btn btn-outline-theme', o[1]);
      label.htmlFor = input.id;
      group.append(input, label);
    });
  }

  /** Try them: one button per alert, played here as it would be on a match page. */
  (function alertTests() {
    if (!$('alertTests')) return;
    var team = 'Home Team', score = '1–0';
    [['⚽ Goal', function () { GoalAlert.celebrate(team, null, null); }],
     ['🟨 Yellow Card', function () { GoalAlert.card('yellow', team, null); }],
     ['🟥 Red Card', function () { GoalAlert.card('red', team, null); }],
     ['🎯 Penalty', function () { GoalAlert.card('penalty', team, null); }],
     ['Kick-Off', function () { GoalAlert.phaseBanner('kickoff', ''); }],
     ['Half Time', function () { GoalAlert.phaseBanner('ht', score); }],
     ['Second Half', function () { GoalAlert.phaseBanner('second', score); }],
     ['Full Time', function () { GoalAlert.phaseBanner('ft', '2–1'); }],
     ['🔔 Bet Window', function () { GoalAlert.windowOpen('🔔 60\' bet window: new odds are in, Recommended Bets updated'); }]
    ].forEach(function (t) {
      var b = el('button', 'btn btn-sm btn-outline-theme', t[0]);
      b.type = 'button';
      b.addEventListener('click', function () { GoalAlert.stop(); t[1](); });   // again: restart it, don't stack
      $('alertTests').appendChild(b);
    });
  })();
  /**
   * Storage: the database file in use (everything the app saves, these settings too), and a box to use another one
   * from the next start: a new file gets a copy of your data, an existing one is used as it is.
   */
  /**
   * The app's own folder browser (Storage's Browse…): a pop-up like the others listing this computer's folders and
   * .db files (the app runs here, so it can). Resolves to the .db file's full path picked, or null if cancelled.
   */
  function pickLocation(start) {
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
  function storage() {
    F.getJson('/api/settings/storage').then(drawStorage)
      .catch(function (e) { $('storage').replaceChildren(el('span', 'text-danger', 'Couldn\'t read the storage: ' + e.message)); });
  }
  /**
   * One row like an API key's: the .db file's path in the box, Save (keep everything in the path typed) and Delete
   * (asks first: everything goes). Under it the file's size and when it last saved. A new install gets the suggested
   * Documents path and a note saying this comes first.
   */
  function drawStorage(st) {
    var box = $('storage');
    box.replaceChildren();
    if ($('stepStorage')) $('stepStorage').classList.toggle('text-decoration-line-through', !!st.chosen);
    if (window.setupState) window.setupState({ chosen: !!st.chosen });
    if (!st.chosen) {
      var ask = el('div', 'alert alert-info px-3 py-2 mb-2');
      ask.appendChild(el('div', 'fw-semibold mb-1', 'Where should the app keep your data?'));
      ask.appendChild(el('div', null, 'This app saves everything into a .db file on your computer. Choose a location below for a new ' +
        '.db file, or select an existing .db file.'));
      box.appendChild(ask);
    } else if (window.SETUP) {
      // Setup, saved: still a word on where it is (Settings doesn't need it once set up)
      var kept = el('div', 'alert alert-info px-3 py-2 mb-2');
      kept.appendChild(el('div', 'fw-semibold mb-1', 'Where your data is kept'));
      kept.appendChild(el('div', null, 'Everything the app saves goes into the .db file below. You can move it later in Settings.'));
      box.appendChild(kept);
    }
    var choices = null;   // Setup, nothing saved yet: the quick places, then Somewhere else… (the Database box)
    if (window.SETUP && !st.chosen) {
      choices = el('div', 'mb-2 storage-choices');
      box.appendChild(choices);
      F.getJson('/api/settings/storage/places').then(function (r) {
        (r.places || []).forEach(function (p, i) {
          choices.appendChild(placeChoice(p.file, p.name + (i === 0 ? ' (recommended)' : p.name === 'OneDrive' ? ' (synced)' : ''),
            p.file, i === 0, p.exists));
        });
        choices.appendChild(placeChoice('other', 'Somewhere else…', 'Pick a folder, or an existing .db file', false));
        otherShown();
      });
    }
    function placeChoice(value, title, note, checked, hasData) {
      var lab = el('label', 'd-flex gap-2 border rounded px-2 py-1 mb-1');
      lab.style.cursor = 'pointer';
      var r = el('input', 'form-check-input mt-1 flex-shrink-0');
      r.type = 'radio'; r.name = 'storagePlace'; r.value = value; r.checked = checked;
      r.addEventListener('change', otherShown);
      var words = el('div');
      var head = el('div', 'fw-semibold', title);
      // a database already there: said plainly (a green badge), as it's used as it is
      if (hasData) head.appendChild(el('span', 'badge text-bg-success ms-2 fw-normal', 'Existing data found: it will be used'));
      words.append(head, el('div', 'text-muted small font-monospace text-break', note));
      lab.append(r, words);
      return lab;
    }
    // the Database box (and Browse…) only with Somewhere else… picked
    function otherShown() {
      var p = document.querySelector('input[name="storagePlace"]:checked');
      if (dbRow) dbRow.classList.toggle('d-none', !(p && p.value === 'other'));
    }
    var dbRow = null;
    var t = el('table', 'table table-sm align-top mb-0'), tb = el('tbody'), tr = el('tr');
    // first, Registry: whether the database's location is remembered on this computer (its tooltip: where)
    // ("System Registry"), its key (Windows) or file (Mac, Linux) under it like the database's details
    var reg = el('tr');
    reg.appendChild(el('td', 'text-nowrap fw-semibold pt-2', st.registry || 'Registry'));
    var regTd = el('td', 'w-100 pt-2');   // the same width as the Database box (its Save button's column left empty)
    // like the Database row: the key in a box that can't be edited (fixed); nothing registered: "Not registered", red
    var keyBox = el('input', 'form-control form-control-sm font-monospace storage-state' + (st.chosen ? '' : ' is-invalid'));
    keyBox.type = 'text'; keyBox.disabled = true;
    keyBox.value = st.chosen && st.registryKey ? st.registryKey : '';
    keyBox.placeholder = 'Not registered';
    keyBox.title = st.registryKey || '';
    regTd.appendChild(keyBox);
    reg.appendChild(regTd);
    reg.appendChild(el('td'));
    if (st.chosen || !window.SETUP) tb.appendChild(reg);   // (Setup: only once saved, not an empty red box at first)
    tr.appendChild(el('td', 'text-nowrap fw-semibold pt-2', 'Database'));
    if (choices) { dbRow = tr; tr.classList.add('d-none'); }   // (Setup: shown with Somewhere else…)
    var input = el('input', 'form-control form-control-sm font-monospace');
    input.type = 'text'; input.spellcheck = false; input.autocomplete = 'off';
    input.placeholder = 'Full path of the .db file';
    // nothing saved yet: empty (pick one with Browse…, which starts at the suggested Documents folder)
    input.value = st.chosen ? (st.next || st.file) : '';
    if (!st.chosen) input.placeholder = 'Press Browse… to pick where to keep your data';
    var tdIn = el('td', 'w-100');
    // Browse…: the computer's own Save dialog (the app runs here, so it can open one); the path picked goes in the box
    var browse = el('button', 'btn btn-sm btn-outline-theme', 'Browse…');
    browse.type = 'button';
    browse.title = 'Pick a folder (or an existing .db file)';
    browse.onclick = function () {
      pickLocation(input.value.trim() || st.suggested).then(function (p) {   // the app's own folder browser
        if (p) { input.value = p; input.dispatchEvent(new Event('input')); }
      });
    };
    // Browse… is part of the box (like a key's Show button)
    var pathGroup = el('div', 'input-group input-group-sm');
    pathGroup.append(input, browse);
    tdIn.appendChild(pathGroup);
    var mb = st.size >= 0 ? (st.size / 1048576).toFixed(1) + ' MB' : '';
    var when = st.modified ? new Date(st.modified).toLocaleString('en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' }) : '';
    // (Setup, nothing saved yet: no note, its blue block says what to do)
    if (!(window.SETUP && !st.file)) tdIn.appendChild(el('div', 'text-muted small mt-1', !st.file ? 'Not saved to a file yet: the app keeps everything ' +
      'in memory until you press Save.' : (st.chosen ? '' : 'Now at ' + st.file + ' · ') +
      [mb, when ? 'last saved ' + when : ''].filter(Boolean).join(' · ')));
    if (st.next) {
      var warn = el('div', 'alert alert-warning px-3 py-2 mt-2 mb-0');
      warn.appendChild(document.createTextNode('Restart the app to load this database. Until then it keeps saving to '));
      warn.appendChild(el('code', 'text-break', st.file));
      warn.appendChild(document.createTextNode('.'));
      tdIn.appendChild(warn);
    }
    tr.appendChild(tdIn);
    var save = el('button', 'btn btn-sm btn-theme', 'Save');
    save.type = 'button';
    save.title = 'Keep everything in this file: a new file gets a copy of your data (the old one is kept), an existing one is used as it is';
    // Clear Data: empties the data but keeps the keys, settings and favourites (asks first)
    var clear = el('button', 'btn btn-sm btn-info-emphasis', 'Clear Data');   // filled with its (info) block's text colour
    clear.type = 'button';
    clear.title = 'Empties matches, odds, stats and live data but keeps your keys, settings and favourites (asks first)';
    clear.disabled = !st.chosen;
    var del = el('button', 'btn btn-sm btn-danger-emphasis', 'Delete Local Storage');   // its (danger) block's text colour
    del.type = 'button';
    del.title = 'Deletes all your data (asks first)';
    del.disabled = !st.chosen;
    // Setup: no Save (its Next saves); Settings: Save
    var tdB = el('td', 'text-nowrap');
    if (!window.SETUP) { save.classList.add('ms-1'); tdB.appendChild(save); }
    tr.appendChild(tdB);
    // Setup's Next: saves the path typed (or picked), then goes on; already saved and unchanged: just goes on
    window.setupSaveStorage = function () {
      var picked = document.querySelector('input[name="storagePlace"]:checked');   // Setup's choices (nothing saved yet)
      var v = picked && picked.value !== 'other' ? picked.value : input.value.trim();
      if (!v) { notify('Type or browse to where the database file should go first.', 'warning'); return Promise.reject(); }
      if (st.chosen && v === (st.next || st.file)) return Promise.resolve();
      return choose(v);
    };
    tb.appendChild(tr);
    // Clear Data and Delete: a row each, what it does and then the button
    // Clear Data and Delete Local Storage: in the card's footer, side by side (a block each, its button inside)
    var footer = $('storageActions'), footRow = null;
    if (footer) {
      footRow = el('div', 'row g-2');
      footer.replaceChildren(footRow);
    }
    function actionRow(button, note, cls, title) {
      var r = el('tr');
      var td = el('td', 'pt-2 px-0');   // the whole width (no empty name column on its left)
      td.setAttribute('colspan', '3');
      // what it does (a class for it: e.g. a red block), then the button
      // a block (normal size); a list of points shows as bullets
      var box = el('div', cls ? cls + ' mb-2' : 'small mb-1 text-muted');
      if (title) box.appendChild(el('div', 'fw-semibold mb-1', title));   // the block's title, like the pop-ups'
      if (Array.isArray(note)) {
        var ul = el('ul', 'mb-0 ps-3');
        // a point is its text, or [text, true] for a bold one
        note.forEach(function (t) { ul.appendChild(Array.isArray(t) ? el('li', 'fw-semibold', t[0]) : el('li', null, t)); });
        box.appendChild(ul);
      } else {
        box.appendChild(document.createTextNode(note));
      }
      // the button inside the block, under its points
      button.classList.add('mt-2');
      box.appendChild(button);
      if (footRow) {   // (Settings: the footer)
        box.classList.remove('mb-2');
        box.classList.add('mb-0', 'h-100');
        var col = el('div', 'col-md-6');
        col.appendChild(box);
        footRow.appendChild(col);
        return;
      }
      td.appendChild(box);
      r.appendChild(td);
      tb.appendChild(r);
    }
    if (!window.SETUP) actionRow(clear, ['Clears matches, odds and stats', 'Keeps your API keys, settings and favourites'
      ], 'alert alert-info px-3 py-2', 'Clear your data');   // (Setup: nothing to clear or delete yet)
    if (!window.SETUP) actionRow(del, ['Deletes everything, including your API keys', ['This can\'t be undone!', true]], 'alert alert-danger px-3 py-2',
      'Delete your local storage');   // in a red block
    t.appendChild(tb);
    box.appendChild(t);

    function choose(path) {
      save.disabled = true;
      return F.sendJson('/api/settings/storage', { path: path }).then(function (r) {
        notify(r.copied ? 'Your data is now kept in ' + r.file + ' (the old file is still there).'
          : r.opened ? 'Carrying on with the data in ' + r.file + '.'
          : r.existing ? 'Restart the app to load the database at ' + r.file + '.'
          : 'Your data is kept in ' + r.file + '.', 'success');
        if (r.ready && !wasReady && !window.SETUP) { location.reload(); return; }   // the last setup step: the menu appears
        drawStorage(r);
        if (r.opened) load();   // an existing database: its keys (and settings) are there now
      }).catch(function (e) { notify(e.message, 'danger'); save.disabled = false; throw e; });
    }
    save.onclick = function () {
      var v = input.value.trim();
      if (!v) { notify('Type the full path of the .db file first.', 'warning'); return; }
      if (st.chosen && v === (st.next || st.file)) { notify('That\'s the file in use already.', 'info'); return; }
      choose(v).catch(function () {});
    };
    clear.onclick = function () {
      var modal = bootstrap.Modal.getOrCreateInstance($('clearData'));
      $('clearDataOk').onclick = function () {
        $('clearDataOk').disabled = true;
        F.sendJson('/api/settings/storage/clear').then(function (r) {
          modal.hide();
          notify('Data cleared. Your keys, settings and favourites are kept. Next: Refresh Matches on the Football page.', 'success');
          drawStorage(r);
          usage();   // the usage boxes (no matches saved now)
        }).catch(function (e) { notify(e.message, 'danger'); })
          .then(function () { $('clearDataOk').disabled = false; });
      };
      modal.show();
    };
    del.onclick = function () {
      var modal = bootstrap.Modal.getOrCreateInstance($('deleteData'));
      if ($('deleteDataFile')) $('deleteDataFile').textContent = st.file;   // (the pop-up just repeats the page's block now)
      var confirm = $('deleteDataConfirm'), ok = $('deleteDataOk');
      confirm.value = '';
      ok.disabled = true;
      confirm.oninput = function () { ok.disabled = confirm.value.trim() !== 'DELETE'; };
      ok.onclick = function () {
        if (confirm.value.trim() !== 'DELETE') return;
        ok.disabled = true;
        F.sendJson('/api/settings/storage/delete').then(function () {
          modal.hide();
          try { localStorage.clear(); } catch (e) {}   // this browser's remembered bits too (tabs, filters): a blank restart
          location.reload();   // keys, settings and the location are gone: back to setup
        }).catch(function (e) { notify(e.message, 'danger'); ok.disabled = false; });
      };
      modal.show();
      setTimeout(function () { confirm.focus(); }, 300);
    };
  }
  storage();
  load();
  // Storage's footer (Clear Data, Delete Local Storage) is for Local: hidden on the Cloud tab
  document.querySelectorAll('[data-bs-target="#storage"], [data-bs-target="#storageCloud"]').forEach(function (t) {
    t.addEventListener('shown.bs.tab', function () {
      if ($('storageActions')) $('storageActions').classList.toggle('d-none', t.getAttribute('data-bs-target') === '#storageCloud');
    });
  });

  // General's Reset Settings: asks first, then every setting back to the defaults (keys, favourites and data kept);
  // the page loads again with them
  (function () {
    var btn = $('resetSettings');
    if (!btn) return;
    btn.onclick = function () {
      var modal = bootstrap.Modal.getOrCreateInstance($('resetSettingsModal'));
      $('resetSettingsOk').onclick = function () {
        $('resetSettingsOk').disabled = true;
        F.sendJson('/api/settings/reset').then(function () { location.reload(); })
          .catch(function (e) { $('resetSettingsOk').disabled = false; notify('Couldn\'t reset: ' + e.message, 'danger'); });
      };
      modal.show();
    };
  })();
})();
