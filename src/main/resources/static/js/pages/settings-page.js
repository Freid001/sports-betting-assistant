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
  /** What Steward has noticed about each API (its /api/allowances: no call), shown under its usage bar. */
  var warnings = {};
  /** Each API's allowance as Steward reports it (/api/allowances): the template's usage box draws its bar, line and warnings. */
  var allowances = {};
  /**
   * Reads both APIs' usage without reloading the page: GOAL API's from the app (no call) every time; The Odds API's
   * through its free /sports call, at most once a minute (or when forced: page load, a key saved).
   */
  var oddsCheckedAt = 0;
  function usage(force) {
    if (!$('liveUsage')) return;   // (Setup has no usage boxes: no calls)
    levels = {};   // Steward's levels say what's left now: ask again with the balances
    var oddsDue = force === true || Date.now() - oddsCheckedAt >= 60000;
    if (oddsDue) oddsCheckedAt = Date.now();
    if (oddsDue) F.getJson('/api/odds/cache/quota').then(function (q) {
      var left = parseFloat(q.remaining), used = parseFloat(q.used);
      keyValid['odds-api'] = !!q.ok;
      actual.odds = !q.ok || isNaN(left) || isNaN(used) ? null : { used: used, limit: Math.round(left + used), remaining: left,
        text: Math.round(used).toLocaleString('en-GB') + ' of ' + Math.round(left + used).toLocaleString('en-GB') +
          ' credits used · ' + Math.round(left).toLocaleString('en-GB') + ' remaining · resets on the 1st' };
      liveUsage();
    }).catch(function () { actual.odds = null; liveUsage(); });
    F.getJson('/api/allowances').then(function (a) {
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
      matchEach = st.matchCost && st.matchCost.each > 0 ? st.matchCost.each : null;   // Steward's learnt whole match
      matchRefresh = st.matchCost && st.matchCost.refresh > 0 ? st.matchCost.refresh : null;   // and one data refresh of it
      actual.goal = isNaN(limit) || isNaN(left) ? null : { used: limit - left, limit: limit, remaining: left,
        text: Math.round(limit - left).toLocaleString('en-GB') + ' of ' + limit.toLocaleString('en-GB') +
          ' calls used · ' + Math.round(left).toLocaleString('en-GB') + ' remaining' +
          (reset && !isNaN(reset) ? ' · resets ' + reset.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' }) : '') };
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
    var hadKey = window.ODDS_KEY;
    window.ODDS_KEY = s.oddsKey !== false;   // no Odds API key: odds off (odds-key-optional)
    if (hadKey !== undefined && hadKey !== window.ODDS_KEY) loadRefresh();   // a key just saved or removed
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
      window.ODDS_ON = (r[5] || {}).odds !== false;   // the Bookmaker's Off
      window.ODDS_KEY = (r[5] || {}).oddsKey !== false;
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
       * ticked plus every ticked extra market the bookmaker has (each at Steward's price), at each bet window picked in General.
       */
      function cost() {
        liveOddsNote();
      }
      var costCell = null;

      function save() {
        cost();
        opts.markets = rows.filter(function (x) { return x.box.checked; }).map(function (x) { return x.key; });
        opts.matchResult = result.box.checked;
        cost();
        F.saveRefreshOptions(opts).then(liveUsage)   // saved: Steward's lists and prices follow it
          .catch(function (e) { notify('Couldn\'t save: ' + e.message, 'danger'); });
      }
      // each tick's cost: a press of Refresh Odds, and (Live Odds on) each bet window of a followed game
      function update() {
        cost();
        bookNote.textContent = !oddsKey() ? NO_KEY + '. Odds already saved still show.'
          : oddsOn() ? 'Which bookmaker\'s odds the app uses, including live odds.'
          : 'No odds are fetched and no Odds API credits spent. Odds already saved still show.';
        bookToggle.querySelectorAll('input').forEach(function (i) { i.disabled = !oddsKey(); });
        // the bookmaker off: nothing below can be picked
        document.querySelectorAll('input[name="extraScope"]').forEach(function (i) { i.disabled = !oddsOn(); });
        result.box.disabled = true;   // always on
        result.label.classList.toggle('opacity-50', !oddsOn());
        var live = window.LIVE_ODDS !== false;
        matchResultNote(result.note);
        var has = offered[book] || [], name = F.bookmakerName(book);
        rows.forEach(function (x) {
          var ok = has.indexOf(x.key) >= 0;
          x.box.disabled = !oddsOn() || opts.scope === 'off' || !ok;
          x.label.classList.toggle('opacity-50', !oddsOn() || opts.scope === 'off' || !ok);
          // just the rate, Steward's price of this market for a match (the Live Data card has the totals)
          if (!ok) x.note.textContent = '· not at ' + name;
          else priced('extra-markets', 'markets=' + encodeURIComponent(x.key), function (t) { x.note.textContent = '· ' + t; });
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
      matchResultNote(result.note);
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
  /** Odds on: an Odds API key is saved and the Bookmaker isn't set to Off (window.ODDS_KEY, window.ODDS_ON, from Settings). */
  function oddsOn() { return window.ODDS_ON !== false && oddsKey(); }
  /** An Odds API key is saved (optional: without one odds are off). */
  function oddsKey() { return window.ODDS_KEY !== false; }
  var NO_KEY = 'Add a key for The Odds API in Settings to get odds';
  /** Why odds are off, for "No … while …": no key, or the bookmaker. */
  function oddsOffWhy() { return !oddsKey() ? 'there\'s no Odds API key' : 'the bookmaker is off'; }

  /**
   * Steward's price of an action for these values (/api/allowances/actions/{action}/price: no API calls), such as
   * "1 credit" for extra-markets with markets=btts: the page knows no prices. Asked once per query.
   */
  var prices = {};
  function priced(action, query, fill) {
    var url = '/api/allowances/actions/' + encodeURIComponent(action) + '/price' + (query ? '?' + query : '');
    if (!(url in prices)) prices[url] = F.getJson(url).catch(function () { return null; });
    prices[url].then(function (p) { fill(p ? p.text : '–'); });
  }

  /** The Match Result tile: what one competition's call costs in Steward's match result list ("· 2 credits per competition"). */
  var matchResultTile = null;
  function matchResultNote(note) {
    matchResultTile = note;
    var each = (lines.oddsCost || {}).competition;
    note.textContent = each ? '· ' + each + ' per competition' : '· – per competition';
  }

  /** Nothing spent, in the API's unit from Steward's allowance ("0 credits"; its fallback until Steward has answered). */
  function nothing(resource, fallback) { return '0 ' + ((allowances[resource] || {}).unit || fallback); }
  /** A number of Steward's units in words: 1 credit, 3 credits (the unit is Steward's, from its answer). */
  function units(n, unit) {
    return n + ' ' + (n === 1 ? String(unit || '').replace(/s$/, '') : unit);
  }

  /** The Live Odds note: what it does, and Steward's price of a bet window as the saved choices make it. */
  function liveOddsNote() {
    var note = $('liveOddsNote');
    if (!note) return;
    note.textContent = !oddsOn() ? 'No in-play odds while ' + oddsOffWhy() + ' · ' + nothing('odds-api', 'credits')   // what it does · its cost
      : !liveRefreshNow ? 'No in-play odds while data refresh is off · ' + nothing('odds-api', 'credits')
      : window.LIVE_ODDS === false ? 'No in-play odds · ' + nothing('odds-api', 'credits')
      : 'Refreshes the bookmaker\'s in-play odds at each bet window · ' + ((lines.oddsCost || {}).windowText || '–') + ' per bet window';
  }

  /**
   * The Live Data card's footer: what one followed live game costs with these settings.
   * Odds API: Steward's bet windows list (a call per window picked). GOAL API: calls per data refresh (score and stats, plus the
   * commentary) and about how many a match (as the notes above work them out), plus 1 per event.
   */
  /**
   * Steward's lines for each row (costs-from-steward): Refresh Matches' four parts from fresh (Steward's calls lists, calls=all: what each costs, not what's due now),
   * Refresh Odds' match result and extra markets, a bet window (from this page's ticks), each priced by Steward
   * (/api/allowances/actions/{action}/confirmation: no API calls). Asked again (once) after a change; the box is drawn again when they're in.
   */
  var matchEach = null;     // Steward's learnt cost of a whole followed match (the live state's matchCost)
  var matchRefresh = null;  // and of one data refresh of it
  var lines = { matches: null, odds: null, oddsCost: null }, askTimer = null;
  function matchesRefresh() { askSteward(); }
  function askSteward() {
    clearTimeout(askTimer);
    askTimer = setTimeout(function () {
      var line = function (action) { return F.offerCalls(action, 'all').then(function (o) {
        var all = (o.choices || []).filter(function (c) { return c.kind === 'ALL'; })[0];
        return { text: F.costLine(o), cost: all ? all.cost : 0 };
      }); };
      // from fresh (calls=all: what each refresh costs), not what's due now: a teams list already saved still costs
      // its call here; only Refresh Matches' own pop-up says 0 for it. Steward counts and prices its own lists.
      Promise.all(['teams', 'squads', 'fixtures', 'results'].map(function (a) { return line(a); }))
        .then(function (r) { lines.matches = r.map(function (x) { return x.text; }); draw(); }).catch(function () { /* '–' */ });
      F.getJson('/api/football/live').then(function (st) {   // the settings just changed: Steward's match at them
        var each = st.matchCost && st.matchCost.each > 0 ? st.matchCost.each : null;
        var refresh = st.matchCost && st.matchCost.refresh > 0 ? st.matchCost.refresh : null;
        if (each !== matchEach || refresh !== matchRefresh) { matchEach = each; matchRefresh = refresh; draw(); }
      }).catch(function () { /* as it was */ });
      // The Odds API's rows: Steward's calls lists of what Refresh Odds and a bet window fetch, each call at its cost
      Promise.all(['odds', 'extra-markets', 'bet-window'].map(function (a) {
        return F.getJson('/api/allowances/actions/' + a + '/calls');
      })).then(function (r) {
        var first = function (a) { return (a.calls || []).filter(function (c) { return c.due; })[0]; };
        var match = first(r[1]), win = first(r[2]), competition = first(r[0]);   // one of each, at its cost
        var windowText = units(win ? win.cost : 0, r[2].unit);
        lines.odds = [F.numberFirst(r[0].cost), F.numberFirst(r[1].cost), windowText];   // "45 credits (max)", number first
        lines.oddsCost = { windowText: windowText, match: r[2].amount || 0, extraPerMatch: match ? match.cost : 0,
          competition: competition ? units(competition.cost, r[0].unit) : null };
        draw();
        liveOddsNote();
        if (matchResultTile) matchResultNote(matchResultTile);
      }).catch(function () { /* '–' */ });
    }, 0);
  }

  function liveUsage() { draw(); askSteward(); }
  function draw() {
    var box = $('liveUsage');
    if (!box) return;
    var m = liveRefreshNow;
    var c = lines.oddsCost || { window: 0, extraPerMatch: 0 };
    // a match: one favourite's extra markets and its bet windows, both Steward's (the list has a call per window picked)
    var pre = oddsOn() ? c.extraPerMatch || 0 : 0, oddsTotal = pre + (oddsOn() ? c.match || 0 : 0);
    var perMatch = m && matchEach ? matchEach : 0;   // Steward's learnt whole match (its fallback until it has learnt)
    // one API: the kit's usage box (UI.usage): its name (its ⓘ: what it's for, plans, getting a key) and Low / Medium /
    // High Usage, what each thing costs (one line each, none bold), and at the bottom how much of the plan is used and
    // how many more followed matches that leaves
    function api(name, level, rows, now, more, barId) {
      var key = S.keys[barId];
      // the bar, its line and Steward's warnings: the template's box draws them from Steward's allowance (now); the
      // page's own numbers only until Steward has answered
      var steward = allowances[barId] && allowances[barId].limit > 0 ? allowances[barId] : null;
      return { resource: barId, api: name, info: key ? function () { S.showInfo(key); } : null, level: level,
        costs: rows.filter(Boolean).map(function (r) { return r[2] ? [r[0], false, r[2]] : [r[0]]; }),
        now: steward || null, used: now ? now.used : null, limit: now ? now.limit : 0, text: now ? now.text : null,
        right: more || null, notes: steward ? null : warnings[barId] || null };
    }
    // the boxes in the same order as the API keys (the template lists required keys first)
    function inKeyOrder(boxes) {
      var order = Object.keys(S.keys || {});
      var at = function (b) { var i = order.indexOf(b.resource); return i < 0 ? order.length : i; };
      return boxes.slice().sort(function (a, b) { return at(a) - at(b); });
    }
    var pl = UI.plural;
    // ["11 more matches today", "About 20 followed matches a day at these settings"]
    // both Steward's (its usage level for a followed match): how many more fit in what's left now (its reserve kept)
    // and how many a whole period covers; the page divides nothing
    var many = function (level, per, perLeft) {
      if (!level || !(level.each > 0)) return null;
      var n = level.howMany, more = level.left;
      return [more + ' more match' + (more === 1 ? '' : 'es') + ' ' + perLeft,
              'About ' + n + ' followed match' + (n === 1 ? '' : 'es') + ' ' + per + ' at these settings'];
    };
    var oddsLevel = levelOf('odds-api', oddsTotal, 60, 25), goalLevel = levelOf('goal-api', perMatch, 10, 5);
    var part = function (i) { return lines.matches ? lines.matches[i] : '–'; };
    var oddsPart = function (i) { return lines.odds ? lines.odds[i] : '–'; };
    box.replaceChildren(Footers.usage(inKeyOrder([   // the Usage footer template, in the API keys' order (required first)
      // each row: the cost first, then what it's for ("12 credits per match result refresh"); the last one has the
      // per match total in brackets (the box's Low / Medium / High Usage badge goes by it)
      api('The Odds API Usage', oddsLevel, !oddsKey()
        ? [['No key saved: odds are off.', true]] : !oddsOn()
        ? [['No odds fetched (Bookmaker: Off)', true]] : [
        // Refresh Odds: the match result (per competition, shared by all its matches) and the extra markets for
        // favourite teams' upcoming matches (per ticked market per match: none until any are saved); Steward's prices
        // each names its action: a link to its calls (UI.breakdown, call-breakdown)
        [oddsPart(0) + ' per match result refresh', false, { action: 'odds', title: 'Match Result Refresh' }],
        [oddsPart(1) + ' per extra markets refresh', false, { action: 'extra-markets', title: 'Extra Markets Refresh' }],
        [oddsPart(2) + ' per bet window' + (oddsTotal ? ' (' + oddsTotal + ' per match)' : ''), true, { action: 'bet-window', title: 'Bet Window' }]],
        actual.odds, many(oddsLevel, 'a month', 'this month'), 'odds-api'),
      api('GOAL API Usage', goalLevel, [
        // Refresh Matches (the Football page): its four parts, as in its pop-up
        // "326 calls per squads refresh (max)"
        // each names its action: the template makes it a link to that part's calls (UI.breakdown, call-breakdown)
        [part(0) + ' per teams refresh', false, { action: 'teams', title: 'Teams Refresh' }],
        [part(1) + ' per squads refresh', false, { action: 'squads', title: 'Squads Refresh' }],
        [part(2) + ' per fixtures refresh', false, { action: 'fixtures', title: 'Fixtures Refresh' }],
        [part(3) + ' per results refresh', false, { action: 'results', title: 'Results Refresh' }],
        // a followed match: Steward's learnt cost of a whole one at these settings
        // a followed match, like the odds' bet window: one data refresh, then the whole match in brackets (Steward's)
        // (it names live-refresh: a link to the calls one refresh makes, call-breakdown)
        [m ? (perMatch ? (matchRefresh ? pl(matchRefresh, 'call') : '–') + ' per data refresh (' + perMatch + ' per match)'
          : '– per data refresh') : 'No live data (Data Refresh off)', true, m ? { action: 'live-refresh', title: 'Data Refresh' } : null]],
        // under each usage bar: how many more followed matches what's left covers (and how many the whole allowance)
        actual.goal, many(goalLevel, 'a day', 'today'), 'goal-api')])));
  }

  /**
   * Low / Medium / High: Steward's usage level for a followed match costing {@code each} (/api/allowances/{resource}/level, no
   * calls), against the app's bands in followed matches per period (60 and 25 a month for odds, 10 and 5 a day for
   * stats). Asked once per cost; the box is drawn again when it's in (null until then: no badge).
   */
  var levels = {};
  function levelOf(resource, each, low, medium) {
    var key = resource + '|' + (each || 0);
    if (!(key in levels)) {
      levels[key] = null;
      F.getJson('/api/allowances/' + encodeURIComponent(resource) + '/level?each=' + (each || 0) + '&low=' + low
        + '&medium=' + medium).then(function (l) { levels[key] = l; draw(); }).catch(function () { /* no badge */ });
    }
    return levels[key];
  }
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
    // what it does · its GOAL API calls: Steward's price of a live refresh without and with the commentary
    if ($('liveRefreshNote')) {
      if (!m) $('liveRefreshNote').textContent = 'No live scores, stats, commentary or bet windows · ' + nothing('goal-api', 'calls');
      // with Live Commentary on, a refresh reads it too: the note says so, at Steward's price with it (as the usage row)
      else priced('live-refresh', 'commentary=' + !!commentaryOn, function (t) {
        $('liveRefreshNote').textContent = 'Refreshes the live score' + (commentaryOn ? ', stats and commentary' : ' and stats')
          + ' every ' + (m === 1 ? 'minute' : m + ' minutes') + ' · ' + t + ' per refresh';
      });
    }
    if ($('liveCommentaryNote')) {
      if (!commentaryOn) $('liveCommentaryNote').textContent = 'No running commentary · ' + nothing('goal-api', 'calls');
      else if (!m) $('liveCommentaryNote').textContent = 'No running commentary while data refresh is off · ' + nothing('goal-api', 'calls');
      else priced('live-refresh', 'commentary=true', function (t) {
        $('liveCommentaryNote').textContent = 'Reads the running commentary at each data refresh · ' + t + ' per refresh with it';
      });
    }
    if ($('betWindowsNote')) $('betWindowsNote').textContent = windowsOn ? 'The points in a followed game where the in-play odds are fetched.'
      : 'No bet windows while ' + (!m ? 'data refresh is off' : !oddsOn() ? oddsOffWhy() : 'live odds are off') + '.';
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
