// The app's own parts of the Setup and Settings pages (the template's core/settings.html, core/setup.html, with the
// pieces in templates/betting/settings.html): the Stake Bar, Animations, Sounds and Try them rows, the APIs card's Odds
// Data and Live Data tabs, and each API's usage box (its ⓘ). The template's settings.js does the theme, keys, storage,
// Clear Data, Delete and Reset; this uses its window.Settings (onLoad, onOff, infoButton, usageBar, keys, keyValid).
// Needs football-data.js, favourites.js and goal-alert.js loaded first (and the template's scripts).
(function () {
  var F = window.Football, el = F.el;
  function $(id) { return document.getElementById(id); }
  if ($('navStake')) $('navStake').appendChild(F.stakeInput(function () {}));   // the Stake bar in the top banner, as on every page

  var S = window.Settings;   // the template's (settings.js)
  var keyValid = S.keyValid;   // false once a key is known not to work (the usage check failing)
  function infoButton(k) { return S.infoButton(k); }

  /**
   * Each API's allowance as it last reported it, for the API usage footer: The Odds API's credits this month (from
   * its free sports list) and GOAL API's calls today (the app's last count: no call). Read again every minute.
   */
  var actual = { odds: null, goal: null };
  /** The usage bar at the bottom of each API's usage box (General tab: The Odds API Usage, GOAL API Usage). */
  function drawBar(name, now, more) {
    var box = $('usage-' + name);
    if (box) S.usageBar(box, now ? now.used : null, now ? now.limit : 0, now ? now.text : null, more || null);
  }
  /**
   * Reads both APIs' usage without reloading the page: GOAL API's from the app (no call) every time; The Odds API's
   * through its free /sports call, at most once a minute (or when forced: page load, a key saved).
   */
  var oddsCheckedAt = 0;
  function usage(force) {
    if (!$('liveUsage')) return;   // (Setup has no usage boxes: no calls)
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


  // the template's settings loaded (and again after a key's saved): the app's rows, and both APIs' usage
  S.onLoad(function (s) {
    if ($('stakeBar')) stakeBar(s.stakeBar !== false);
    S.onOff('animations', s.animations !== false, function (on) {
      return F.sendJson('/api/settings/animations?on=' + on).then(function () { GoalAlert.setAnimations(on); });
    });
    S.onOff('sounds', s.sounds !== false, function (on) {
      return F.sendJson('/api/settings/sounds?on=' + on).then(function () { window.MATCH_ALERTS.sounds = on; });
    });
    if (typeof liveUsage === 'function') liveUsage();   // each usage box's ⓘ (the keys are known now)
    usage(true);   // (both, also The Odds API straight after a key is saved)
  });
  document.addEventListener('settings:cleared', function () { usage(); });   // Clear Data: the usage boxes (no matches now)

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

      /** A row of theme-coloured toggle buttons (the UI kit's). */
      var toggle = UI.toggle;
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
        var pl = function (x) { return UI.plural(x, 'credit'); };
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
    var pl = function (n) { return UI.plural(n, 'call'); };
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
      if (S.keys[barId]) title.appendChild(infoButton(S.keys[barId]));   // ⓘ: what it's for, plans, getting a key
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
    var pl = UI.plural;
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
  var onOff = S.onOff;   // On | Off buttons in the group with this id (the template's)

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
})();
