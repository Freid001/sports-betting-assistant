// The Football page (templates/betting/football.html): the match list by day, filters, Refresh Odds / Refresh Matches,
// LIVE / FT badges from the followed games (followed and loaded on match pages). Built from the template's kit (UI):
// the page's title and buttons, the filters, a card per day with its table, the pop-ups. Needs football-data.js,
// live.js, favourites.js and guide.js loaded first.
(function () {
  var F = window.Football;
  var $ = function (id) { return document.getElementById(id); };
  var matches = [];
  var lastOddsAt = null; // most recent odds refresh, for the Refresh Odds pop-up
  var lastStats = null;  // latest Refresh Matches status
  var teamsByComp = {};
  var favs = [];           // favourite teams (saved on the server)
  var liveState = null;    // Live Stats (GOAL API): ticked games, scores and minutes as of the last refresh

  var el = F.el, ago = F.ago, title = F.title;   // shared helpers from football-data.js
  try { localStorage.removeItem('football-shortlist'); } catch (e) { /* old star shortlist, replaced by Favourites */ }

  // ---- the page's title and buttons, then the filters ----
  var refreshOddsBtn = UI.button('Refresh Odds', { size: 'sm', onClick: function () { openRefreshOdds(); } });
  refreshOddsBtn.id = 'refresh';
  var refreshStatsBtn = UI.button('Refresh Matches', { size: 'sm', onClick: function () { openRefreshMatches(); } });
  refreshStatsBtn.id = 'refreshStats';
  var favBtn = UI.button('Favourites', { kind: 'outline', size: 'sm', onClick: function () {
    Favourites.openModal(function (f) { favs = f; render(); });
  } });
  favBtn.id = 'favBtn';
  var guideBtn = UI.button('Guide', { kind: 'outline', size: 'sm', onClick: function () { Guide.open(); } });
  guideBtn.id = 'guideBtn';
  $('head').replaceWith(UI.page('Football Matches', []));   // the buttons sit on the filters' line, on the right

  var compSelect = UI.select([['', 'All competitions']], '', function () { render(); });
  compSelect.id = 'filterComp';
  // ★ Favourites only, and which matches to list (Pre-Match / Live / Post-Match): remembered in this browser
  var favToggle = UI.multiToggle('footballFavs', [['fav', '★ Favourites']], [], function () { render(); });
  // Watching: its own button beside ★ Favourites: only the games followed live (at the stages picked)
  var watchToggle = UI.multiToggle('footballWatching', [['watch', 'Watching']], [], function () { render(); });
  var phaseToggle = UI.multiToggle('footballPhases', [['pre', 'Pre-Match'], ['live', 'Live'], ['post', 'Post-Match']],
    oldPhases() || ['pre', 'live'], function () { render(); });
  var pageButtons = UI.inline([guideBtn, favBtn, refreshStatsBtn, refreshOddsBtn]);
  pageButtons.classList.add('ms-auto');   // right, on the same line as the competitions drop-down
  $('filters').appendChild(UI.inline([compSelect, favToggle, watchToggle, phaseToggle, pageButtons]));

  /** The ticks kept before the toggle (listPhases: {filterPre, filterLive, filterPost}), moved across once. */
  function oldPhases() {
    try {
      var old = JSON.parse(localStorage.getItem('listPhases') || 'null');
      localStorage.removeItem('listPhases');
      if (!old) return null;
      return [['filterPre', 'pre'], ['filterLive', 'live'], ['filterPost', 'post']]
        .filter(function (p) { return old[p[0]]; }).map(function (p) { return p[1]; });
    } catch (e) { return null; }
  }

  function load() {
    // only what's saved: opening the page calls no API (Refresh Matches and Refresh Odds do, when pressed)
    return F.loadAll().then(function (data) {
      var ts = data.tournaments;
      var cached = ts.filter(function (t) { return t.cached; });
      matches = data.matches;
      lastOddsAt = cached.reduce(function (last, t) { return !last || t.fetchedAt > last ? t.fetchedAt : last; }, null);
      var keep = compSelect.value;
      compSelect.replaceChildren();
      [['', 'All competitions']].concat(ts.map(function (t) { return [title(t.name), title(t.name)]; })).forEach(function (o) {
        var opt = el('option', null, o[1]); opt.value = o[0]; compSelect.appendChild(opt);
      });
      compSelect.value = keep;
      render();
      // Badges (one saved GOAL API list per competition), then redraw with logos.
      Promise.all(cached.map(function (t) {
        return F.loadTeams(t.name).then(function (teams) { teamsByComp[t.name] = teams; });
      })).then(render);
    }).catch(function (e) { notify('Couldn\'t load matches: ' + e.message, 'danger'); });
  }

  /** The odds of the bookmaker picked in Refresh Odds (null if none saved for this match). */
  function skybet(ev) { return F.pickBook(ev); }
  function market(bk, key) { return bk && bk.markets.find(function (m) { return m.key === key; }); }

  /** Each match's table: the same column widths in every day's card, so the columns line up from one day to the next. */
  var COLUMNS = [
    { key: 'fav', label: '', width: '1.5rem', sort: false, render: function (fav) {
      var star = el('span', fav ? 'text-body' : 'text-muted', fav ? '★' : '☆');
      star.title = fav ? 'Favourite team playing' : 'No favourite team playing (set them in Favourites)';
      return star;
    } },
    { key: 'time', label: 'Time', width: '3.5rem', sort: false, cellClass: 'text-nowrap' },
    // the competition (cut short with … if it's too long; the full name on hover)
    { key: 'comp', label: 'Competition', width: '10rem', sort: false, cellClass: 'text-muted text-truncate',
      cellTitle: function (v) { return v; } },
    { key: 'match', label: 'Match', sort: false, cellClass: 'fw-semibold', render: function (v, r) { return r.matchCell; } },
    { key: 'home', label: 'Home', width: '5.5rem', align: 'center', sort: false, render: function (v) { return v; } },
    { key: 'draw', label: 'Draw', width: '5.5rem', align: 'center', sort: false, render: function (v) { return v; } },
    { key: 'away', label: 'Away', width: '5.5rem', align: 'center', sort: false, render: function (v) { return v; } },
    { key: 'status', label: 'Status', width: '6.5rem', align: 'center', sort: false, cellClass: 'text-nowrap',
      render: function (v) { return v; } }
  ];

  function render() {
    var list = $('list');
    list.replaceChildren();
    var comp = compSelect.value, onlyFavs = favToggle.picked().length > 0, phases = phaseToggle.picked();
    var onlyWatching = watchToggle.picked().length > 0;
    var picked = function (m) { return (!onlyFavs || isFav(m)) && (!onlyWatching || !!watchState(m)); };
    var shown = matches.filter(function (m) {
      return (!comp || m.comp === comp) && picked(m) && phases.indexOf(phaseOf(m)) >= 0;
    });
    if (!shown.length) {
      if (!matches.length) {
        list.appendChild(UI.card({ title: 'Matches', body: UI.empty('No Upcoming Matches', 'Refresh Matches fetches the upcoming matches.',
          UI.button('Refresh Matches', { size: 'sm', onClick: function () { openRefreshMatches(); } })) }));
      } else if (onlyWatching && !matches.some(function (m) { return watchState(m); })) {
        list.appendChild(UI.card({ title: 'Matches', body: UI.empty('Not Watching Any Games',
          'Open a match and press ▶ on its Live card to follow it live: it shows here as Watching, then Watched once it\'s over (with Post-Match on).') }));
      } else if (onlyFavs && !favs.length) {
        list.appendChild(UI.card({ title: 'Matches', body: UI.empty('No Favourites Yet', 'Pick your teams in Favourites.',
          UI.button('Favourites', { kind: 'outline', size: 'sm', onClick: function () { favBtn.click(); } })) }));
      } else {
        list.appendChild(UI.card({ title: 'Matches', body: UI.empty('No Matches', 'No matches match these filters.') }));
      }
      return;
    }
    // One card per day: the date as its title, that day's matches in its table
    var days = [];
    shown.forEach(function (m) {
      var d = new Date(m.kickoffAt).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' });
      if (!days.length || days[days.length - 1].day !== d) days.push({ day: d, rows: [] });
      days[days.length - 1].rows.push(row(m));
    });
    days.forEach(function (d) {
      var card = Cards.table({ title: d.day, search: false, columns: COLUMNS, rows: d.rows, className: 'small match-list',
        onRow: function (r) { location.href = r.href; } });   // click anywhere on the row to open the match page
      card.table.classList.add('table-responsive');
      list.appendChild(card);
    });
  }

  /** 'watching' (followed live: ticked, or waiting for match day), 'watched' (followed, now finished) or null. */
  function watchState(m) {
    var fx = Live.findFor(liveState, m);
    var over = !!(m.result || F.clockStatus(m.kickoffAt) === 'FT' || (fx && Live.finished(fx)));
    if (!over && (Live.isTracked(liveState, fx) || Live.followingFor(liveState, m))) return 'watching';
    if (over && fx && (Live.isTracked(liveState, fx) || fx.saved === true || fx.saved === 'true')) return 'watched';
    return null;
  }

  /** A match as its table row: star, time, competition, the teams, Home / Draw / Away odds, its status. */
  function row(m) {
    var start = new Date(m.kickoffAt);
    var bk = skybet(m), h2h = market(bk, 'h2h');
    function price(name) { var o = h2h && h2h.prices.find(function (x) { return x.name === name; }); return o ? o.price : null; }
    var ph = price(m.homeName), pd = price('Draw'), pa = price(m.awayName);
    // Status: Pre-Match until kick-off, then LIVE 10' 1–0 / HT 1–0 / FT 2–1 (score and minute as of GOAL API's last
    // refresh), or, without GOAL API's data for it, the clock's 10' / HT / FT
    var status = el('span');
    var listedFx = Live.findFor(liveState, m), lb = Live.badge(listedFx);
    var clock = F.clockStatus(m.kickoffAt);
    var ftScore = function (score, why) {
      var ft = el('span', 'd-inline-flex align-items-center gap-1');
      ft.append(F.statusBadge('FT'), el('span', 'fw-semibold live-score', score));
      if (why) ft.title = why;
      status.appendChild(ft);
    };
    if (lb) { lb.classList.remove('ms-1'); status.appendChild(lb); }
    else if (m.result) ftScore(m.result);   // finished, its score from the saved results
    else if (clock === 'FT' && listedFx && Live.score(listedFx)) {
      // GOAL API stuck "live" after the game ended: its last score (like the match page)
      ftScore(Live.score(listedFx), 'GOAL API hasn\'t marked this game finished: the last score it gave');
    }
    // over by the clock, but no score anywhere (not followed, Refresh Matches not run since): say why, not a bare FT
    else if (clock === 'FT') ftScore('–', 'Score not saved yet: run Refresh Matches.');
    else status.appendChild(F.statusBadge(clock || 'Pre-Match'));   // same colours as live ones; not started yet: Pre-Match
    // Watching: a game followed live while it's being played (not before kick-off, not after): after the teams
    var watchTag = null;
    if (watchState(m) === 'watching' && new Date(m.kickoffAt) <= new Date()) {
      var tag = el('span', 'badge rounded-pill fw-normal ms-2 watch-badge following-live', 'Watching');
      tag.title = 'Following live: refreshed during the game (■ on its match page to stop)';
      watchTag = tag;   // after the teams (the Status column has no room beside the score)
    }
    // finished: no Home / Draw / Away prices (the markets are closed)
    var over = !!m.result || clock === 'FT' || (listedFx && Live.finished(listedFx));
    var teams = teamsByComp[m.compKey] || [];
    var line = el('span', 'd-inline-flex align-items-center gap-1');
    line.appendChild(F.logo(teams, m.homeName, 20, m.homeTeamId));
    line.appendChild(el('span', null, m.homeName));
    line.appendChild(el('span', 'text-muted fw-normal mx-1', 'v'));
    line.appendChild(F.logo(teams, m.awayName, 20, m.awayTeamId));
    line.appendChild(el('span', null, m.awayName));
    if (watchTag) line.appendChild(watchTag);
    var chances = (ph && pd && pa) ? F.fairChances([ph, pd, pa]).chances : [null, null, null];
    var odds = [ph, pd, pa].map(function (p, i) { return over ? '' : F.oddsBadge(p, chances[i]); });
    return { fav: isFav(m), time: start.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' }), comp: m.comp || '',
      match: m.homeName + ' v ' + m.awayName, matchCell: line, home: odds[0], draw: odds[1], away: odds[2], status: status,
      href: '/football/match/' + encodeURIComponent(m.id) };
  }

  // the Bookmaker set to Off in Settings: no odds are fetched, so Refresh Odds can't be pressed
  F.getJson('/api/settings').then(function (s) {
    if (s.odds !== false) return;
    refreshOddsBtn.disabled = true;
    refreshOddsBtn.title = 'Odds are off in Settings (Bookmaker: Off): no odds are fetched';
  }).catch(function () {});

  /**
   * Refresh Odds (costs-from-steward): what Settings says to fetch (allMarketsOption counts the credits: 2 a
   * competition for the match result, 1 a market a favourite's match for extra markets) priced by Steward as one plan
   * (/api/allowances/offer) and shown with the kit's UI.offer: each box with Steward's line, All / What Fits / Not Now.
   * Nothing to fetch: it says so, and nothing opens.
   */
  function openRefreshOdds() {
    var o = { parts: [{ title: 'Match Result', text: 'Checking…' }, { title: 'Extra Markets', text: 'Checking…' }] };
    var all = allMarketsOption(o);
    return Promise.all([all.ready, all.cost]).then(function (r) {
      var units = all.units();
      if (!r[0]) { notify('Nothing to fetch: Match Result and Extra Markets are off in Settings.', 'info'); return null; }
      var plan = [{ action: 'odds', units: units.odds }, { action: 'extra markets', units: units.extra }];
      return Promise.all([F.sendJson('/api/allowances/offer', plan),
        offerFor('odds', units.odds).then(costLine, function () { return ''; }),
        offerFor('extra markets', units.extra).then(costLine, function () { return ''; })])
        .then(function (q) {
          var boxes = UI.boxes(o.parts.map(function (p, i) { return UI.box(p.title, [p.text], null, q[i + 1]); }));
          return UI.offer({ title: 'Refresh Odds', offer: q[0], ok: 'Refresh', always: true, size: 'lg', extra: boxes,
            note: UI.link('Change these in Settings', '/settings') });
        });
    }).then(function (choice) {
      if (!choice) return;
      var state = Object.assign({}, all.picked()), picked = {};
      (choice.parts || []).forEach(function (p) { picked[p.action] = p.units; });
      state.matchResult = state.matchResult && (picked.odds || 0) > 0;
      // What Fits cut the extra markets down: as many matches as the credits cover (each takes one per market)
      var extra = picked['extra markets'] || 0;
      state.maxMatches = state.markets.length ? Math.floor(extra / state.markets.length) : 0;
      if (!state.maxMatches) state.markets = [];
      refreshOdds(state);
    }, function (e) { notify('Couldn\'t work out what Refresh Odds costs: ' + e.message, 'danger'); });
  }

  var EXTRA_MARKET_NAMES = F.EXTRA_MARKET_NAMES;   // shared with Settings

  /**
   * The Refresh Odds pop-up: what Settings says to fetch (bookmaker, match result, which extra markets for which
   * matches) and the most it can cost, with a link to change it in Settings. Extra markets cost up to 1 credit per
   * market per match (nothing where the bookmaker doesn't offer it); markets the bookmaker doesn't offer are skipped.
   */
  function allMarketsOption(o) {
    var parts = o.parts;
    // GOAL API's games coming up: the most Refresh Odds can cost (a game The Odds API doesn't list costs nothing)
    var soon = matches.filter(function (m) {
      var t = new Date(m.kickoffAt).getTime();
      return t > Date.now() && t < Date.now() + 30 * 86400000;
    });
    var scopes = { off: [], favs: soon.filter(isFav) };
    scopes.all = scopes.favs;   // Extra Markets On: favourite teams' matches only ("all", from before, too)
    // Match result: one request per competition with fixtures, 2 credits each (h2h + totals)
    var comps = soon.reduce(function (set, m) { if (set.indexOf(m.compKey) < 0) set.push(m.compKey); return set; }, []).length;
    var resultCredits = 2 * comps, book = F.bookmaker(), state = null, units = { odds: 0, extra: 0 };
    var costDone, cost = new Promise(function (res) { costDone = res; });   // the most it can cost, for the usage bar
    var readyDone, ready = new Promise(function (res) { readyDone = res; });   // Refresh: once there's something to fetch

    Promise.all([F.getJson('/api/odds/cache/extra-markets'), F.refreshOptions()]).then(function (r) {
      var offered = r[0] || {}, opts = r[1];
      if (!offered[book]) book = Object.keys(offered)[0] || book;
      var name = F.bookmakerName(book), has = offered[book] || [];
      var chosen = opts.scope === 'off' ? [] : (scopes[opts.scope] || []);
      var markets = opts.scope === 'off' ? [] : F.sortMarkets((opts.markets || []).filter(function (m) { return has.indexOf(m) >= 0; }));
      var n = chosen.length, extraCredits = markets.length * n;
      var sum = (opts.matchResult ? resultCredits : 0) + extraCredits;
      // Match Result: 1 request per competition with games, 2 credits (home/draw/away + the main goals line)
      parts[0].text = opts.matchResult
        ? 'Home / Draw / Away and the main goals line from ' + name + ', for every match.' : 'Off in Settings.';
      units = { odds: opts.matchResult ? resultCredits : 0, extra: extraCredits };
      // Extra Markets: 1 credit per market per match, for the matches Settings picks (nothing where not offered)
      var which = '★ favourites\' matches';
      parts[1].text = opts.scope === 'off' ? 'Off in Settings.'
        : !markets.length ? 'None ticked in Settings.'
        : markets.map(function (m) { return EXTRA_MARKET_NAMES[m] || m; }).join(', ') + ' from ' + name + ', for ' + which + ' in the next 30 days.';
      if (o.redraw) o.redraw();
      costDone(sum);
      // favourites only: their matches' Odds API ids are worked out when it runs, after the match results have
      // matched The Odds API's events to the games
      state = { bookmaker: book, matchResult: !!opts.matchResult, markets: n ? markets : [], favsOnly: true };   // extra markets: favourite teams' matches only
      readyDone(sum > 0);
    }).catch(function (e) {
      costDone(null);
      readyDone(false);
      parts[0].text = 'Couldn\'t load the Refresh Odds settings: ' + e.message;
      parts[1].text = '';
      if (o.redraw) o.redraw();
    });

    return { cost: cost, ready: ready, picked: function () { return state; }, units: function () { return units; } };
  }

  /** Refresh Odds: the match result for every match (if ticked), then the ticked extra markets for each match. */
  function refreshOdds(extra) {
    var markets = extra.markets, book = extra.bookmaker, name = F.bookmakerName(book);
    F.setBookmaker(book);   // the pages now show this bookmaker's odds
    var first = !extra.matchResult ? Promise.resolve() : (function () {
      progress('odds', 'Refreshing ' + name + ' match result odds from The Odds API…');
      return F.sendJson('/api/football/refresh?bookmakers=' + encodeURIComponent(book)).then(function (res) {
        var credits = res.items.reduce(function (t, x) { return t + (x.credits || 0); }, 0);
        notify(name + ' match result odds refreshed. Used ' + credits + ' credit(s).', 'success');
      });
    })();
    return UI.busy(refreshOddsBtn, first.then(function () { return load(); }).then(function () {   // the list again: the odds events matched to games
      if (!markets.length) return;
      var favIds = null;
      if (extra.favsOnly) {
        favIds = matches.filter(function (m) {
          var t = new Date(m.kickoffAt).getTime();
          return isFav(m) && m.oddsId && t > Date.now() && t < Date.now() + 30 * 86400000;
        }).map(function (m) { return m.oddsId; });   // The Odds API's ids
        if (!favIds.length) { notify('No favourite team\'s match is listed by The Odds API yet: no extra markets fetched.', 'info'); return; }
        if (extra.maxMatches >= 0 && extra.maxMatches < favIds.length) favIds = favIds.slice(0, extra.maxMatches);   // What Fits
      }
      progress('odds', 'Fetching ' + markets.length + ' extra market(s), one request per match. This can take a minute…');
      return F.sendJson('/api/football/refresh-markets?bookmaker=' + encodeURIComponent(book) +
        '&markets=' + encodeURIComponent(markets.join(',')) +
        (favIds ? '&ids=' + encodeURIComponent(favIds.join(',')) : '')).then(function (res) {
        var list = res.items;
        notify(allMarketsSummary(list, name), list.some(function (x) { return x.stopped || x.errors; }) ? 'warning' : 'success');
        return load();
      });
    }).catch(function (e) { notify('Refresh Odds failed: ' + e.message, 'danger'); })
      .then(function () { progress('odds', null); }));
  }

  /** e.g. "Extra markets fetched for 38 matches: 76 credits. Sky Bet returned: Both Teams to Score (38), ..." */
  function allMarketsSummary(list, name) {
    var matchCount = 0, credits = 0, markets = {}, notes = [];
    list.forEach(function (x) {
      matchCount += x.matches; credits += x.credits;
      Object.keys(x.markets || {}).forEach(function (k) { markets[k] = (markets[k] || 0) + x.markets[k]; });
      if (x.stopped) notes.push(x.stopped);
      if (x.errors) notes.push(x.errors + ' match(es) failed (' + x.lastError + ').');
    });
    var got = Object.keys(markets).map(function (k) { return (EXTRA_MARKET_NAMES[k] || k) + ' (' + markets[k] + ')'; });
    return 'Extra markets fetched for ' + matchCount + ' matches: ' + credits + ' credits. ' +
      (got.length ? name + ' returned: ' + got.join(', ') + '.' : name + ' returned none of the extra markets.') +
      (notes.length ? ' ' + notes.join(' ') : '');
  }

  document.getElementById('navStake').appendChild(F.stakeInput(render));   // in the top banner

  // ---- Refresh Matches: runs in the background on the server, we poll its progress ----
  var statsTimer = null, statsRun = null;
  /** Refresh Matches is busy (its spinner, turned off) while a run goes on: running(true) / running(false). */
  function running(on) {
    if (on && !statsRun) {
      var finish, done = new Promise(function (r) { finish = r; });
      statsRun = finish;
      UI.busy(refreshStatsBtn, done);
    } else if (!on && statsRun) {
      statsRun();
      statsRun = null;
    }
  }
  function showStats(st) {
    if (st.running) {
      // the blue Steps pop-up (the kit's progress): its bar fills up as the calls are made, until the refresh has finished
      progress('stats', 'Refreshing matches from GOAL API: ' + st.done + ' of ~' + st.total + ' calls. ' +
        (st.step ? st.step + '. ' : '') + 'You can keep using the app.', st.total ? [st.done, st.total] : undefined);
      running(true);
      if (!statsTimer) statsTimer = setInterval(pollStats, 2000);
      return;
    }
    if (statsTimer) {
      clearInterval(statsTimer); statsTimer = null;
      notify(st.errors && st.errors.length ? 'Matches refreshed, but ' + st.errors.length + ' call(s) failed.' : 'Matches refreshed.',
             st.errors && st.errors.length ? 'warning' : 'success');
      load();  // Refresh Matches brings in the upcoming matches, so show them
    }
    progress('stats', null);
    running(false);
  }
  function pollStats() {
    F.getJson('/api/football/stats/refresh').then(showStats).catch(function () {});
  }
  // Refresh Matches: everything it fetches is needed for the predictions, and each part limits itself (results only
  // when a game has finished, squads every 3 days for teams playing soon), so there's nothing to untick
  /** Steward's cost line for one part, short: "75 calls", "up to 75 calls", "~72 calls" (its offer's All, else its why). */
  function costLine(o) {
    var all = (o.choices || []).filter(function (c) { return c.kind === 'ALL'; })[0];
    var t = all ? all.text : (o.why || '').split(' needed')[0];
    return String(t || '').split(' · ')[0].replace(/^about /, '~');
  }
  function offerFor(action, units) {
    return F.getJson('/api/allowances/offer?action=' + encodeURIComponent(action) + '&units=' + (units || 0));
  }

  /**
   * Refresh Matches (costs-from-steward): the app counts what's due (/stats/estimate: its parts and their calls) and
   * Steward prices it as one plan (/api/allowances/offer): the pop-up is the kit's UI.offer, always shown, with each
   * part's box and Steward's line for it, then Steward's choices (All; What Fits: as much as fits, squads with the
   * soonest games first; Not Now). History is its own tick (optional: Steward stops it at 20% of the day left).
   */
  function openRefreshMatches() {
    var BOXES = [['teams', 'Teams', 'Fetches the teams in each competition.'],
      ['squads', 'Squads', 'Fetches each upcoming team\'s player stats.'],
      ['fixtures', 'Fixtures', 'Fetches the fixtures in each competition for the next 30 days.'],
      ['results', 'Results', 'Fetches match results, league tables and top scorers.']];
    var history = { on: false }, units = {};
    return F.getJson('/api/football/stats/estimate').then(function (est) {
      (est.parts || []).forEach(function (p) { units[p.action] = p.units; });
      var todo = (est.historyLeagues || []).filter(function (l) { return !l.done; });
      return Promise.all([F.sendJson('/api/allowances/offer', est.parts || []),
        Promise.all(BOXES.map(function (b) { return offerFor(b[0], units[b[0]]).then(costLine, function () { return ''; }); })),
        todo.length ? offerFor('history', est.historyCalls) : Promise.resolve(null)])
        .then(function (r) {
          var extra = el('div');
          extra.appendChild(UI.boxes(BOXES.map(function (b, i) { return UI.box(b[1], [b[2]], null, r[1][i]); })));
          if (r[2]) extra.appendChild(historyTile(todo, r[2]));
          return UI.offer({ title: 'Refresh Matches', offer: r[0], ok: 'Refresh', always: true, size: 'lg', extra: extra });
        });
    }).then(function (choice) {
      if (!choice) return;
      var picked = {};
      (choice.parts || []).forEach(function (p) { picked[p.action] = p.units; });
      var q = [];
      if (!('results' in picked)) q.push('results=false');
      if (!('squads' in picked)) q.push('squads=false');
      else if (picked.squads < (units.squads || 0)) q.push('squadsLimit=' + picked.squads);   // What Fits: the soonest first
      if (history.on) q.push('history=true');
      running(true);
      return F.sendJson('/api/football/stats/refresh' + (q.length ? '?' + q.join('&') : '')).then(showStats)
        .catch(function (e) { running(false); notify('Refresh Matches failed: ' + e.message, 'danger'); });
    }, function (e) { notify('Couldn\'t work out what Refresh Matches costs: ' + e.message, 'danger'); });

    /**
     * History (spec 001): last season's results and any missing games, per league; its line is Steward's, and it's
     * greyed out when Steward says it doesn't fit (optional work: stops at 20% of the day left). Off unless ticked.
     */
    function historyTile(todo, o) {
      var pl = function (n, w) { return n + ' ' + w + (n === 1 ? '' : 's'); };
      var t = F.tickTile({ id: 'historyTick', title: 'History', note: costLine(o),
        text: 'Last season\'s results and any missing games, so the value check has a full year: ' +
              todo.map(function (l) { return l.name + ' (' + pl(l.calls, 'call') + ')'; }).join(', ') + '. Once a season.',
        onChange: function (on) { history.on = on; } });
      var fits = (o.choices || []).some(function (c) { return c.kind === 'ALL'; });
      if (!fits) F.tileOff(t, 'Not enough calls left today: ' + (o.why || 'it doesn\'t fit'));
      var box = el('div', 'mt-2');
      box.appendChild(t.tile);
      return box;
    }
  }
  // ---- Live Stats: pop-up listing the games followed live (from their match pages) and the APIs' usage; list badges
  //      come from the saved copy (no API calls) ----
  /** pre (not kicked off), live (kicked off, not finished) or post (finished), for the list's tick boxes. */
  function phaseOf(m) {
    if (isOver(m)) return 'post';
    return new Date(m.kickoffAt) <= new Date() ? 'live' : 'pre';
  }
  /** Finished: full time from Live Stats, or (without live data) about 2 hours after kick-off by the clock. */
  function isOver(m) {
    var fx = Live.findFor(liveState, m);
    if (fx && Live.isLive(fx)) return false;   // still being played (e.g. a long stoppage)
    if (fx && Live.finished(fx)) return true;
    return F.clockStatus(m.kickoffAt) === 'FT';
  }
  var liveTimer = null;
  function loadLive() {
    return Live.getState().then(function (s) {
      liveState = s;
      render();
      // While following games, re-read the saved scores every minute (the server refreshes them every few minutes)
      if (Live.monitoring(s) && !liveTimer) liveTimer = setInterval(loadLive, 60000);
      if (!Live.monitoring(s) && liveTimer) { clearInterval(liveTimer); liveTimer = null; }
    }).catch(function () { /* app not restarted yet, or no key: list works without it */ });
  }
  // ---- Favourites ----
  function isFav(m) { return Favourites.playing(favs, m); }
  function loadFavs() {
    return Favourites.load().then(function (f) { favs = f; render(); }).catch(function () { /* restart needed */ });
  }

  pollStats();
  load().then(loadLive).then(loadFavs).then(priceRefreshButtons);

  /**
   * Show API Costs: Refresh Matches' and Refresh Odds' badges are Steward's price for each as a whole (the plan their
   * pop-ups offer), given to the template's badges as is (data-cost-text). Off: nothing asked.
   */
  function priceRefreshButtons() {
    if (window.SHOW_API_COSTS !== true) return;
    F.getJson('/api/football/stats/estimate').then(function (est) { return F.sendJson('/api/allowances/offer', est.parts || []); })
      .then(function (o) { refreshStatsBtn.setAttribute('data-cost-text', costLine(o)); }).catch(function () { /* no badge */ });
    var odds = allMarketsOption({ parts: [{}, {}] });
    odds.ready.then(function (any) {
      if (!any) return null;
      var u = odds.units();
      return F.sendJson('/api/allowances/offer', [{ action: 'odds', units: u.odds }, { action: 'extra markets', units: u.extra }]);
    }).then(function (o) { if (o) refreshOddsBtn.setAttribute('data-cost-text', costLine(o)); }).catch(function () { /* no badge */ });
  }
})();
