// The app's own parts of the Setup and Settings pages (the template's core/settings.html, core/setup.html, with the
// pieces in templates/betting/settings.html): the Try them row, the APIs card's Odds Data and Live Data tabs, what follows
// from the declared settings (Stake Bar, Animations, Sounds, Live Data's: the template draws and saves them), and each
// API's usage box (its ⓘ). The template's settings.js does the theme, keys, storage, Clear Data, Delete and Reset; this
// uses its window.Settings (onLoad, lockSetting, showInfo, keys, keyValid) and its kit (UI).
// Needs football-data.js, favourites.js and goal-alert.js loaded first (and the template's scripts).
(function () {
  var F = window.Football, el = F.el;
  function $(id) { return document.getElementById(id); }
  if ($('navStake')) $('navStake').appendChild(F.stakeInput(function () {}));   // the Stake bar in the top banner, as on every page

  var S = window.Settings;   // the template's (settings.js)

  /**
   * The APIs card (Settings only), the template's Card Inputs: API Keys (the template's key rows go in #keys; their ⓘ is on the usage
   * boxes: data-info="app"), Odds Data (#refreshBox) and Live Data (its rows: Data Refresh, Bet Windows, Live Odds, Live
   * Commentary), one tab each; its footer (#liveUsage) is the usage of both APIs.
   */
  (function apisCard() {
    var spot = $('apisCard');
    if (!spot) return;
    // each a declared setting (the template draws its control in setting-{key}); the notes are this script's
    var spotFor = function (key) { var d = el('div'); d.id = 'setting-' + key; return d; };
    var note = function (id, text) { var n = el('div', 'text-muted small mt-1', text || ''); n.id = id; return n; };
    var liveData = [
      ['Data Refresh', [spotFor('live-refresh'), note('liveRefreshNote')]],
      ['Bet Windows', [spotFor('bet-windows'), note('betWindowsNote', 'The points in a followed game where the in-play odds are fetched.')]],
      ['Live Odds', [spotFor('live-odds'), note('liveOddsNote', 'Refreshes the bookmaker\'s in-play odds during each bet window.')]],
      ['Live Commentary', [spotFor('live-commentary'), note('liveCommentaryNote')]]];
    var usageFoot = el('div');
    usageFoot.id = 'liveUsage';
    // the template's Card Inputs: the keys (the template's rows), Odds Data (its tables), Live Data (rows)
    var card = Cards.inputs({ title: 'APIs', footer: usageFoot, tabs: [
      ['API Keys', { id: 'keys', body: UI.loading() }], ['Odds Data', { id: 'refreshBox', body: UI.loading() }],
      ['Live Data', { id: 'liveData', rows: liveData }]] });
    card.querySelector('#keys').setAttribute('data-info', 'app');
    spot.replaceWith(card);
  })();
  var keyValid = S.keyValid;   // false once a key is known not to work (the usage check failing)

  /**
   * Each API's allowance as it last reported it, for the API usage footer: The Odds API's credits this month (from
   * its free sports list) and GOAL API's calls today (the app's last count: no call). Read again every minute.
   */
  var actual = { odds: null, goal: null };
  /** What Steward has noticed about each API (its /api/steward/allowances: no call), shown under its usage bar. */
  var warnings = {};
  /** Each API's allowance as Steward reports it (/api/steward/allowances): the template's usage box draws its bar, line and warnings. */
  var allowances = {};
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
      actual.odds = !q.ok || isNaN(left) || isNaN(used) ? null : { used: used, limit: Math.round(left + used), remaining: left,
        text: Math.round(used).toLocaleString('en-GB') + ' of ' + Math.round(left + used).toLocaleString('en-GB') +
          ' credits used · ' + Math.round(left).toLocaleString('en-GB') + ' remaining · resets on the 1st' };
      limits.odds = actual.odds ? actual.odds.limit : null;
      liveUsage();
    }).catch(function () { actual.odds = null; liveUsage(); });
    F.getJson('/api/steward/allowances').then(function (a) {
      warnings = {};
      allowances = {};
      (a || []).forEach(function (n) {
        warnings[n.resource] = (n.warnings || []).map(function (x) { return x.text; });
        allowances[n.resource] = n;
      });
      liveUsage();
    }).catch(function () { /* none shown */ });
    F.getJson('/api/football/live').then(function (st) {
      var u = st.usage || {}, limit = parseFloat(u.limit), left = parseFloat(u.remaining);
      var reset = u.reset ? new Date(parseFloat(u.reset) * 1000) : null;
      // how many more whole matches fit today: Steward's (learnt from the live refreshes, its reserve kept) if known
      var more = st.matchCost && st.matchCost.more >= 0 && st.matchCost.each > 0 ? st.matchCost.more : null;
      matchEach = st.matchCost && st.matchCost.each > 0 ? st.matchCost.each : null;   // Steward's learnt whole match
      actual.goal = isNaN(limit) || isNaN(left) ? null : { used: limit - left, limit: limit, remaining: left, more: more,
        text: Math.round(limit - left).toLocaleString('en-GB') + ' of ' + limit.toLocaleString('en-GB') +
          ' calls used · ' + Math.round(left).toLocaleString('en-GB') + ' remaining' +
          (reset && !isNaN(reset) ? ' · resets ' + reset.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' }) : '') };
      limits.goal = actual.goal ? actual.goal.limit : null;
      liveUsage();
    }).catch(function () { actual.goal = null; liveUsage(); });
  }
  // every 15 seconds while the page is shown (GOAL API's goes up as Live Stats and refreshes use it), and at once on
  // coming back to the tab
  setInterval(function () { if (!document.hidden) usage(); }, 15000);
  document.addEventListener('visibilitychange', function () { if (!document.hidden) usage(); });


  // the template's settings loaded (and again after a key's saved): the app's rows, and both APIs' usage
  S.onLoad(function (s) {
    var v = {};
    (s.appSettings || []).forEach(function (a) { v[a.key] = a.value; });
    window.ODDS_ON = s.odds !== false;   // the Bookmaker's Off
    if ('live-refresh' in v) liveData(v);
    if (typeof liveUsage === 'function') liveUsage();   // each usage box's ⓘ (the keys are known now)
    usage(true);   // (both, also The Odds API straight after a key is saved)
  });
  document.addEventListener('settings:cleared', function () { usage(); });
  // a declared setting changed (the template saved it): what follows from it, straight away
  document.addEventListener('settings:changed', function (e) {
    var k = e.detail.key, on = e.detail.value;
    if (k === 'stake-bar') { window.STAKE_BAR = on; $('navStake').classList.toggle('d-none', !on); }
    if (k === 'match-animations') GoalAlert.setAnimations(on);
    if (k === 'match-sounds') (window.MATCH_ALERTS = window.MATCH_ALERTS || {}).sounds = on;
    if (/^(live-refresh|live-commentary|live-odds|bet-windows)$/.test(k)) { var c = {}; c[k] = on; liveData(c); }
  });   // Clear Data: the usage boxes (no matches now)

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
                 F.getJson('/api/odds/cache/tournaments/all').then(function (t) { return t.items; }).catch(function () { return []; })]).then(function (r) {
      var book = r[0], offered = r[1] || {}, opts = r[2], matches = r[3], favs = r[4], compList = Array.isArray(r[6]) ? r[6] : [];   // (an older server: no list)
      matchesRefresh();   // Refresh Matches' calls follow the competitions on
      if (compList.length) competitions = compList.filter(function (c) { return c.on; }).length;   // Before kick-off: 2 credits each
      window.ODDS_ON = (r[5] || {}).odds !== false;   // the Bookmaker's Off
      var soon = matches.filter(function (m) {
        var t = new Date(m.kickoffAt).getTime();
        return t > Date.now() && t < Date.now() + 30 * 86400000;
      });
      var favMatches = soon.filter(function (m) { return Favourites.find(favs, m.homeName) || Favourites.find(favs, m.awayName); });
      var comps = soon.reduce(function (set, m) { if (set.indexOf(m.compKey) < 0) set.push(m.compKey); return set; }, []).length;
      if (!offered[book]) book = Object.keys(offered)[0] || book;
      var box = $('refreshBox');

      /** A row of theme-coloured toggle buttons (the UI kit's). */
      var toggle = UI.toggle;
      /** Cost row: credits per match for the ticked extra markets, and the most one Refresh Odds can cost now. */
      /**
       * Cost: the credits Live Odds spends on a followed game: each bet window fetches Home / Draw / Away if
       * ticked plus every ticked extra market the bookmaker has (1 credit each), at each bet window picked in General.
       */
      function cost() {
        if (!costCell) return;
        var has = offered[book] || [];
        // Extra Markets Off: the bet windows fetch the match result only (as the server does)
        var ticked = opts.scope === 'off' ? [] : rows.filter(function (x) { return x.box.checked && has.indexOf(x.key) >= 0; });
        // in-play, Alternate Goals also asks for the main goal line (bookmakers often drop the other lines): 1 more
        var mainLine = ticked.some(function (x) { return x.key === 'alternate_totals'; }) ? 1 : 0;
        var perWindow = (result.box.checked ? 1 : 0) + ticked.length + mainLine;
        var pl = function (x) { return UI.plural(x, 'credit'); };
        var windows = (window.BET_WINDOWS || ['HT', '60', '80']).length;   // (the app's default)
        // the in-play cost (per bet window, per match) is in the Live Data card's footer; here only Refresh Odds
        costCell.replaceChildren();
        // always, at the top: what Refresh Odds (Football page) costs per match before kick-off: 1 per ticked extra
        // market (Home / Draw / Away is 2 per competition, for all its matches in one go)
        var extras = opts.scope === 'off' ? 0 : rows.filter(function (x) { return x.box.checked && has.indexOf(x.key) >= 0; }).length;
        var pre = el('table', 'table table-sm table-borderless mb-1 w-auto'), pb = el('tbody');
        function preRow(label, sum, credits) {
          var tr = el('tr'), left = el('td', 'ps-0', label);
          if (sum) left.appendChild(el('div', 'text-muted small', sum));
          tr.append(left, el('td', 'text-end fw-semibold text-nowrap ps-4 align-top', pl(credits)));
          pb.appendChild(tr);
        }
        preRow('Refresh Odds, per match', 'Extra markets' + (result.box.checked ? ' (Match Result is 2 per competition)' : '') +
          (opts.scope === 'favs' ? ' · Favourite Teams only' : ''), extras);
        pre.appendChild(pb);
        costCell.prepend(pre);
        preMatchCredits = extras;   // Refresh Odds before kick-off: in the Live Data footer
        preMatchScope = opts.scope;
        preMatchFavGames = favMatches.length;   // favourite teams' upcoming matches: each gets the extra markets
        preMatchBasic = result.box.checked;   // the match result (and main goals line): 2 credits per competition
        // the same total next to Live Odds (Live Data card), while it's on
        oddsPerWindow = perWindow;
        oddsSplit = [result.box.checked ? 1 : 0, ticked.length, mainLine];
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
        opts.markets = rows.filter(function (x) { return x.box.checked; }).map(function (x) { return x.key; });
        opts.matchResult = result.box.checked;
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
        result.box.disabled = true;   // always on
        result.label.classList.toggle('opacity-50', !oddsOn());
        var live = window.LIVE_ODDS !== false;
        result.note.textContent = matchMarketsNote();   // 2 per competition: "· 10 credits" for 5
        var has = offered[book] || [], name = F.bookmakerName(book);
        rows.forEach(function (x) {
          var ok = has.indexOf(x.key) >= 0;
          x.box.disabled = !oddsOn() || opts.scope === 'off' || !ok;
          x.label.classList.toggle('opacity-50', !oddsOn() || opts.scope === 'off' || !ok);
          // just the rate: 1 credit a match (the Live Data card has the totals)
          x.note.textContent = ok ? '· 1 credit' : '· not at ' + name;
        });
      }

      // the template's pieces: Rows (as Card Inputs' own), the toggles, Chips and Tick Tiles
      // Competitions: which of the configured ones to include (Refresh Matches, Refresh Odds and the Football page
      // go by these); pick any. Saved on the server, so not remembered in the browser too.
      var compGroup = compList.length ? UI.multiToggle('comp', compList.map(function (c) {
        return [c.key, F.title(c.name), c.teams ? c.teams + ' teams' : null];   // "Premier League 20 teams"
      }), compList.filter(function (c) { return c.on; }).map(function (c) { return c.key; }), function (on) {
        var off = compList.filter(function (k) { return on.indexOf(k.key) < 0; }).map(function (k) { return k.key; });
        F.sendJson('/api/settings/competitions?off=' + encodeURIComponent(off.join(','))).then(loadRefresh)
          .catch(function (e) { notify(e.message, 'danger'); });
      }, { remember: false }) : el('span', 'text-muted small', 'Restart the app to pick competitions.');
      compGroup.id = 'competitions';

      // Off: no odds are fetched at all (no Odds API credits); the bookmaker picked before is kept for when it's back
      var bookToggle = UI.toggle('bookmaker',
        Object.keys(offered).map(function (k) { return [k, F.bookmakerName(k)]; }).concat([['off', 'Off']]),
        oddsOn() ? book : 'off',
        function (v) {
          var wasOn = oddsOn();
          window.ODDS_ON = v !== 'off';
          if (v !== 'off') { book = v; F.setBookmaker(v); }
          if (wasOn !== oddsOn()) {
            F.sendJson('/api/settings/odds?on=' + oddsOn()).catch(function (e) { notify(e.message, 'danger'); });
          }
          update(); liveLocks();
        });
      var bookNote = el('div', 'text-muted small mt-1');

      // Extra Markets: which matches get them
      if (opts.scope === 'all') opts.scope = 'favs';   // (from before: every match) now On
      var extraToggle = UI.toggle('extraScope', [['favs', 'On'], ['off', 'Off']],
        opts.scope, function (v) { opts.scope = v; update(); save(); dimFavs(); });

      // Favourite Teams (decided by Extra Markets; dimmed while it's Off): a chip each (× removes it), and the link to
      // the same Favourites pop-up as the Football page, with how many upcoming matches they play
      var chips = el('div', 'd-flex flex-wrap align-items-center gap-1');
      favs.forEach(function (t) {
        chips.appendChild(UI.chip(t.shortName || t.name, function () {
          var keep = favs.filter(function (f) { return f !== t; });
          F.sendJson('/api/football/favourites', { teams: keep }, 'PUT').then(loadRefresh)
            .catch(function (e) { notify('Couldn\'t save favourites: ' + e.message, 'danger'); });
        }, F.logo(t.crest ? [t] : [], t.name, 14)));
      });
      if (!favs.length) chips.appendChild(el('span', 'text-muted small', 'No favourites yet.'));
      var addFav = UI.link(favs.length ? 'Edit favourites' : '+ Add favourites', '#',
        { onClick: function () { Favourites.openModal(function () { loadRefresh(); }); } });
      addFav.id = 'editFavourites';
      var favNote = el('div', 'text-muted small mt-1', favMatches.length + ' upcoming match' +
        (favMatches.length === 1 ? '' : 'es') + ' in the next 30 days · ');
      favNote.appendChild(addFav);

      // Markets: tick tiles, two to a row. First the match result: always ticked (greyed), fetched for every match
      // whatever Extra Markets says (Bookmaker Off is the way to fetch nothing); then each extra market
      var all = [];
      Object.keys(offered).forEach(function (k) { offered[k].forEach(function (m) { if (all.indexOf(m) < 0) all.push(m); }); });
      var keys = F.sortMarkets(all);
      var markets = UI.tiles('market', [['matchResult', 'Match Result', null, 'Who wins, and the main over/under 2.5 goals line, for every match']]
        .concat(keys.map(function (key) { return [key, F.EXTRA_MARKET_NAMES[key] || key, null, F.EXTRA_MARKET_INFO[key]]; })),
        ['matchResult'].concat(opts.markets || []), function () { save(); }, { columns: 2, disabled: ['matchResult'] });
      var result = markets.item('matchResult');
      result.label.style.cursor = 'default';
      result.note.textContent = matchMarketsNote();
      var rows = keys.map(function (key) { var x = markets.item(key); x.key = key; return x; });

      var table = UI.rows([
        ['Competitions', [compGroup, el('div', 'text-muted small mt-1', 'The competitions Refresh Matches and Refresh Odds fetch.')]],
        ['Bookmaker', [bookToggle, bookNote]],
        ['Extra Markets', [extraToggle, el('div', 'text-muted small mt-1', 'Fetches the markets below for your favourite teams, and at each bet window in games you follow live.')]],
        ['Favourite Teams', [chips, favNote]],
        ['Markets', markets]]);
      var favRow = chips.parentNode.parentNode;   // (its row: Rows puts the chips in its cell)
      function dimFavs() { favRow.style.opacity = opts.scope === 'off' ? '.5' : ''; }
      dimFavs();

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
    competitions = ((t && t.items) || []).length; if (typeof liveUsage === 'function') liveUsage();
  }).catch(function () {});
  /**
   * The Live Data card's footer: what one followed live game costs with these settings.
   * Odds API: credits per bet window × bet windows. GOAL API: calls per data refresh (score and stats, plus the
   * commentary) and about how many a match (as the notes above work them out), plus 1 per event.
   */
  /**
   * Steward's lines for each row (costs-from-steward): Refresh Matches' four parts from fresh (/stats/estimate's freshParts: what each costs, not what's due now),
   * Refresh Odds' match result and extra markets, a bet window (from this page's ticks), each priced by Steward
   * (/api/steward/actions/{action}/confirmation: no API calls). Asked again (once) after a change; the box is drawn again when they're in.
   */
  var matchEach = null;     // Steward's learnt cost of a whole followed match (the live state's matchCost)
  var lines = { matches: null, odds: null, oddsCost: null }, askTimer = null;
  function matchesRefresh() { askSteward(); }
  function askSteward() {
    clearTimeout(askTimer);
    askTimer = setTimeout(function () {
      var line = function (action, units) { return F.offerFor(action, units).then(function (o) {
        var all = (o.choices || []).filter(function (c) { return c.kind === 'ALL'; })[0];
        return { text: F.costLine(o), cost: all ? all.cost : units };
      }); };
      F.getJson('/api/football/stats/estimate').then(function (est) {
        var u = {};
        // from fresh (what each refresh costs), not what's due now: a teams list already saved is still 6 calls here;
        // only Refresh Matches' own pop-up says 0 for it
        (est.freshParts || est.parts || []).forEach(function (p) { u[p.action] = p.units; });
        return Promise.all(['teams', 'squads', 'fixtures', 'results'].map(function (a) { return line(a, u[a]); }));
      }).then(function (r) { lines.matches = r.map(function (x) { return x.text; }); draw(); }).catch(function () { /* '–' */ });
      F.getJson('/api/football/live').then(function (st) {   // the settings just changed: Steward's match at them
        var each = st.matchCost && st.matchCost.each > 0 ? st.matchCost.each : null;
        if (each !== matchEach) { matchEach = each; draw(); }
      }).catch(function () { /* as it was */ });
      var extra = preMatchScope === 'off' ? 0 : (preMatchCredits || 0) * preMatchFavGames;
      Promise.all([line('odds', competitions ? 2 * competitions : 0), line('extra markets', extra),
                   line('bet window', oddsPerWindow || 0), line('extra markets', preMatchCredits || 0)])
        .then(function (r) {
          lines.odds = [r[0].text, r[1].text, r[2].text];
          lines.oddsCost = { window: r[2].cost, extraPerMatch: r[3].cost };
          draw();
        }).catch(function () { /* '–' */ });
    }, 0);
  }

  /** The Match Result tile: 2 credits per competition switched on, e.g. "· 10 credits" for 5. */
  function matchMarketsNote() {
    return competitions ? '· ' + 2 * competitions + ' credits' : '· 2 credits per competition';
  }

  function liveUsage() { draw(); askSteward(); }
  function draw() {
    var box = $('liveUsage');
    if (!box) return;
    var m = liveRefreshNow, windows = m ? (window.BET_WINDOWS || []).length : 0;
    var c = lines.oddsCost || { window: 0, extraPerMatch: 0 };
    var odds = m && window.LIVE_ODDS !== false && oddsOn() && oddsPerWindow != null ? c.window : 0;
    var pre = oddsOn() ? c.extraPerMatch : 0, oddsTotal = pre + odds * windows;
    var perMatch = m && matchEach ? matchEach : 0;   // Steward's learnt whole match (its fallback until it has learnt)
    // one API: the kit's usage box (UI.usage): its name (its ⓘ: what it's for, plans, getting a key) and Low / Medium /
    // High Usage, what each thing costs (one line each, none bold), and at the bottom how much of the plan is used and
    // how many more followed matches that leaves
    function api(name, level, rows, now, more, barId) {
      var key = S.keys[barId];
      // the bar, its line and Steward's warnings: the template's box draws them from Steward's allowance (now); the
      // page's own numbers only until Steward has answered
      var steward = allowances[barId] && allowances[barId].limit > 0 ? allowances[barId] : null;
      return { api: name, info: key ? function () { S.showInfo(key); } : null, level: level,
        costs: rows.filter(Boolean).map(function (r) { return r[2] ? [r[0], false, r[2]] : [r[0]]; }),
        now: steward || null, used: now ? now.used : null, limit: now ? now.limit : 0, text: now ? now.text : null,
        right: more || null, notes: steward ? null : warnings[barId] || null };
    }
    var pl = UI.plural;
    // ["11 more matches today", "About 20 followed matches a day at these settings"]
    var many = function (perMatchCost, allowance, per, now, perLeft) {
      if (!perMatchCost || !allowance || !now) return null;
      var n = Math.floor(allowance / perMatchCost), more = now.more != null ? now.more : Math.floor(now.remaining / perMatchCost);
      return [more + ' more match' + (more === 1 ? '' : 'es') + ' ' + perLeft,
              'About ' + n + ' followed match' + (n === 1 ? '' : 'es') + ' ' + per + ' at these settings'];
    };
    var part = function (i) { return lines.matches ? lines.matches[i] : '–'; };
    var oddsPart = function (i) { return lines.odds ? lines.odds[i] : '–'; };
    box.replaceChildren(Footers.usage([   // the Usage footer template
      // each row: the cost first, then what it's for ("12 credits per match result refresh"); the last one has the
      // per match total in brackets (the box's Low / Medium / High Usage badge goes by it)
      api('The Odds API Usage', levelOf('odds-api', oddsTotal, 60, 25), !oddsOn()
        ? [['No odds fetched (Bookmaker: Off)', true]] : [
        // Refresh Odds: the match result (2 credits per competition, shared by all its matches) and the extra markets
        // for favourite teams' upcoming matches (1 per ticked market per match: 0 until any are saved)
        // each names its action: a link to its calls (UI.breakdown, call-breakdown)
        [oddsPart(0) + ' per match result refresh', false, { action: 'odds', title: 'Match Result Refresh' }],
        [oddsPart(1) + ' per extra markets refresh', false, { action: 'extra markets', title: 'Extra Markets Refresh' }],
        [oddsPart(2) + ' per bet window' + (oddsTotal ? ' (' + oddsTotal + ' per match)' : ''), true, { action: 'bet window', title: 'Bet Window' }]],
        actual.odds, many(oddsTotal, (limits || {}).odds, 'a month', actual.odds, 'this month'), 'odds-api'),
      api('GOAL API Usage', levelOf('goal-api', perMatch, 10, 5), [
        // Refresh Matches (the Football page): its four parts, as in its pop-up
        // "326 calls per squads refresh (max)"
        // each names its action: the template makes it a link to that part's calls (UI.breakdown, call-breakdown)
        [part(0) + ' per teams refresh', false, { action: 'teams', title: 'Teams Refresh' }],
        [part(1) + ' per squads refresh', false, { action: 'squads', title: 'Squads Refresh' }],
        [part(2) + ' per fixtures refresh', false, { action: 'fixtures', title: 'Fixtures Refresh' }],
        [part(3) + ' per results refresh', false, { action: 'results', title: 'Results Refresh' }],
        // a followed match: Steward's learnt cost of a whole one at these settings
        [m ? (perMatch ? '~' + pl(perMatch, 'call') + ' per followed match' : '– per followed match') : 'No live data (Data Refresh off)', true]],
        // under each usage bar: how many more followed matches what's left covers (and how many the whole allowance)
        actual.goal, many(perMatch, (limits || {}).goal, 'a day', actual.goal, 'today'), 'goal-api')]));
  }

  /**
   * Low / Medium / High: Steward's usage level for a followed match costing {@code each} (/api/steward/allowances/{resource}/level, no
   * calls), against the app's bands in followed matches per period (60 and 25 a month for odds, 10 and 5 a day for
   * stats). Asked once per cost; the box is drawn again when it's in (null until then: no badge).
   */
  var levels = {};
  function levelOf(resource, each, low, medium) {
    var key = resource + '|' + (each || 0);
    if (!(key in levels)) {
      levels[key] = null;
      F.getJson('/api/steward/allowances/' + encodeURIComponent(resource) + '/level?each=' + (each || 0) + '&low=' + low
        + '&medium=' + medium).then(function (l) { levels[key] = l; draw(); }).catch(function () { /* no badge */ });
    }
    return levels[key];
  }
  var limits = { goal: null, odds: null };   // each API's allowance (filled in by usage())
  /**
   * Live Data (declared settings, drawn by the template): what follows from them. Data refresh off: no live commentary,
   * live odds or bet windows (shown Off / none and locked; what was picked comes back when it's on again); the bookmaker
   * or live odds off: no bet windows. Each note says what it does and its cost. v: the values that changed.
   */
  var commentaryOn = true;
  function liveData(v) {
    if ('live-refresh' in v) liveRefreshNow = Number(v['live-refresh']);
    if ('live-commentary' in v) commentaryOn = v['live-commentary'];
    if ('live-odds' in v) window.LIVE_ODDS = v['live-odds'];
    if ('bet-windows' in v) window.BET_WINDOWS = v['bet-windows'].slice();
    liveLocks();
  }
  function liveLocks() {
    var m = liveRefreshNow, windowsOn = !!m && window.LIVE_ODDS !== false && oddsOn();
    S.lockSetting('live-commentary', !m, false);
    S.lockSetting('live-odds', !m || !oddsOn(), false);
    S.lockSetting('bet-windows', !windowsOn, []);
    if ($('liveRefreshNote')) $('liveRefreshNote').textContent = !m
      ? 'No live scores, stats, commentary or bet windows · 0 calls'   // what it does · its GOAL API calls
      : 'Refreshes the live score and stats every ' + (m === 1 ? 'minute' : m + ' minutes') + ' · 2 calls per refresh';
    if ($('liveCommentaryNote')) $('liveCommentaryNote').textContent = !commentaryOn ? 'No running commentary · 0 calls'
      : !m ? 'No running commentary while data refresh is off · 0 calls'
      : 'Reads the running commentary at each data refresh · 1 call per refresh';
    if ($('betWindowsNote')) $('betWindowsNote').textContent = windowsOn ? 'The points in a followed game where the in-play odds are fetched.'
      : 'No bet windows while ' + (!m ? 'data refresh is' : !oddsOn() ? 'the bookmaker is' : 'live odds are') + ' off.';
    if (window.redrawLiveOddsCost) window.redrawLiveOddsCost();
    liveUsage();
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
      // again: restart it, don't stack
      $('alertTests').appendChild(UI.button(t[0], { kind: 'outline', size: 'sm', onClick: function () { GoalAlert.stop(); t[1](); } }));
    });
  })();
})();
