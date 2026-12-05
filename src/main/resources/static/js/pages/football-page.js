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
  refreshOddsBtn.setAttribute('data-spends', 'odds-api');   // Show API Costs (api-costs.js)
  var refreshStatsBtn = UI.button('Refresh Matches', { size: 'sm', onClick: function () { openRefreshMatches(); } });
  refreshStatsBtn.id = 'refreshStats';
  refreshStatsBtn.setAttribute('data-spends', 'goal-api');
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

  /**
   * The Refresh pop-up (the kit's UI.confirm): the API's usage box on top (status: a promise of its usage, as
   * F.usage takes it), a box per part ({title, cost, text}: its name, its cost beside it, what it fetches; drawn again
   * by redraw() once a part's cost or text is known), a note by the buttons, Cancel and Refresh. ready: a promise:
   * Refresh is off until it says yes. Resolves true once Refresh is pressed.
   */
  function confirmRefresh(o) {
    var top = el('div', 'mb-2');
    top.appendChild(UI.loading('Checking…'));
    o.status().then(function (u) { top.replaceChildren(F.usage(u)); })
      .catch(function () { top.replaceChildren(el('div', 'text-muted', 'Couldn\'t check the current status.')); });
    var boxes = el('div');
    o.redraw = function () {
      boxes.replaceChildren(UI.boxes(o.parts.map(function (p) { return UI.box(p.title, p.text ? [p.text] : [], null, p.cost); })));
    };
    o.redraw();
    var extra = boxes;
    if (o.after) { extra = el('div'); extra.append(boxes, o.after); }   // e.g. Refresh Matches' History tick box
    return UI.confirm({ title: o.title, size: 'lg', top: top, extra: extra, note: o.note, ok: 'Refresh', ready: o.ready });
  }

  // the Bookmaker set to Off in Settings: no odds are fetched, so Refresh Odds can't be pressed
  F.getJson('/api/settings').then(function (s) {
    if (s.odds !== false) return;
    refreshOddsBtn.disabled = true;
    refreshOddsBtn.title = 'Odds are off in Settings (Bookmaker: Off): no odds are fetched';
  }).catch(function () {});

  /** Refresh Odds: what Settings says to fetch and the most it can cost; Refresh fetches it. */
  function openRefreshOdds() {
    var o = { title: 'Refresh Odds', parts: [{ title: 'Match Result', text: 'Checking…' }, { title: 'Extra Markets', text: 'Checking…' }],
      note: UI.link('Change these in Settings', '/settings') };
    var all = allMarketsOption(o);
    o.ready = all.ready;
    o.status = function () {
      return Promise.all([F.getJson('/api/odds/cache/quota').catch(function () { return {}; }), all.cost])
        .then(function (r) {
          var q = r[0], cost = r[1];
          var left = parseFloat(q.remaining), used = parseFloat(q.used);
          var known = !isNaN(left) && !isNaN(used);
          var limit = known ? Math.round(left + used) : 500;
          return {
            api: 'The Odds API', plan: !known ? null : limit > 500 ? 'Paid' : 'Free',
            used: known ? used : null, limit: limit, unit: 'credits', period: 'this month', reset: 'on the 1st',
            cost: cost, costText: cost === null ? null : cost ? 'Estimated cost: up to ' + cost + ' credits' : 'Nothing to fetch',
            last: lastOddsAt ? ago(lastOddsAt) : null
          };
        });
    };
    return confirmRefresh(o).then(function (yes) { if (yes && all.picked()) refreshOdds(all.picked()); });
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
    var resultCredits = 2 * comps, book = F.bookmaker(), state = null;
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
      var pl = function (k, w) { return k + ' ' + w + (k === 1 ? '' : 's'); };
      // Match Result: 1 request per competition with games, 2 credits (home/draw/away + the main goals line)
      parts[0].text = opts.matchResult
        ? 'Home / Draw / Away and the main goals line from ' + name + ', for every match.' : 'Off in Settings.';
      parts[0].cost = opts.matchResult ? '2 × ' + pl(comps, 'competition') + ' = ' + pl(resultCredits, 'credit') : '0 credits';
      // Extra Markets: 1 credit per market per match, for the matches Settings picks (nothing where not offered)
      var which = '★ favourites\' matches';
      parts[1].text = opts.scope === 'off' ? 'Off in Settings.'
        : !markets.length ? 'None ticked in Settings.'
        : markets.map(function (m) { return EXTRA_MARKET_NAMES[m] || m; }).join(', ') + ' from ' + name + ', for ' + which + ' in the next 30 days.';
      parts[1].cost = !extraCredits ? '0 credits'
        : pl(markets.length, 'market') + ' × ' + pl(n, 'match').replace('matchs', 'matches') + ' = up to ' + pl(extraCredits, 'credit');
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

    return { cost: cost, ready: ready, picked: function () { return state; } };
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
  function openRefreshMatches() {
    var parts = [{ title: 'Teams', text: 'Fetches the teams in each competition.', cost: '1 call per competition' },
       { title: 'Squads', text: 'Fetches each upcoming team\'s player stats.', cost: '1 call per team' },
       { title: 'Fixtures', text: 'Fetches the fixtures in each competition for the next 30 days.', cost: '1 call per competition' },
       { title: 'Results', text: 'Fetches match results, league tables and top scorers.', cost: '3 calls per competition' }];
    var o = { title: 'Refresh Matches', parts: parts, after: el('div', 'mt-2') };
    var history = { on: false };   // History (spec 001): off unless ticked here, each time
    o.status = function () {
      return Promise.all([F.getJson('/api/football/stats/refresh').catch(function () { return {}; }),
                          F.getJson('/api/football/live').catch(function () { return {}; }),
                          F.getJson('/api/football/stats/estimate').catch(function () { return null; })])
        .then(function (r) {
          var st = r[0], u = r[1].usage || {}, est = r[2];
          var pl = function (n, w) { return n + ' ' + w + (n === 1 ? '' : 's'); };
          var limit = parseFloat(u.limit), left = parseFloat(u.remaining);
          var reset = u.reset ? new Date(parseFloat(u.reset) * 1000) : null;
          var usage = {
            api: 'GOAL API', plan: isNaN(limit) ? null : limit > 1000 ? 'Paid' : 'Free',
            used: isNaN(limit) || isNaN(left) ? null : limit - left, limit: isNaN(limit) ? 1000 : limit,
            unit: 'calls', period: 'today',
            reset: reset && !isNaN(reset) ? reset.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' }) : null,
            last: st.running ? 'running now' : st.finishedAt ? F.ago(st.finishedAt) : null
          };
          if (!est) {   // an app not restarted (no estimate): the last run's count
            var last = st.total > 0 ? st.total : 0;
            return Object.assign({ cost: last || 60, costText: !last ? 'Estimated cost: 30–60 calls' : 'Estimated cost: ' + last + ' calls' }, usage);
          }
          // each part's cost worked out from what's saved; "Up to" where it's the most it can be (not known until
          // it runs: results before a season's first download, squads with their top scorers that may be missing)
          var resultsMax = est.resultsMax !== undefined ? est.resultsMax : !est.gamesKnown;
          var squadsMax = est.squadsMax !== undefined ? est.squadsMax : !est.gamesKnown;
          // the teams once a season, the fixtures when more than 6 hours old (an older app: both, every competition)
          var teams = est.teamsCalls !== undefined ? est.teamsCalls : est.competitions;
          var fixtures = est.fixturesCalls !== undefined ? est.fixturesCalls : est.competitions;
          var results = est.statsCalls, squads = est.squads + est.players;
          parts[0].cost = pl(teams, 'call');
          parts[1].cost = (squadsMax && squads ? 'Up to ' : '') + pl(squads, 'call');
          parts[2].cost = pl(fixtures, 'call');
          parts[3].cost = (resultsMax && results ? 'Up to ' : '') + pl(results, 'call');
          o.redraw();
          historyTile(est, left, pl);
          var cost = teams + fixtures + results + squads, maximum = (resultsMax && results > 0) || (squadsMax && squads > 0);
          return Object.assign({ cost: cost, costText: (maximum ? 'Maximum cost: ' : 'Estimated cost: ') + pl(cost, 'call') }, usage);
        });
    };
    /**
     * History (spec 001): last season's results and any missing games, per league, with its calls, for leagues not
     * fetched yet; greyed out when the calls left (less those kept for live games) don't cover it. Nothing is spent
     * unless it's ticked.
     */
    function historyTile(est, left, pl) {
      var todo = (est.historyLeagues || []).filter(function (l) { return !l.done; });
      if (!todo.length) { o.after.replaceChildren(); return; }
      var calls = est.historyCalls || 0, reserve = est.reserveCalls || 50;
      var t = F.tickTile({ id: 'historyTick', title: 'History', note: 'About ' + pl(calls, 'call'),
        text: 'Last season\'s results and any missing games, so the value check has a full year: ' +
              todo.map(function (l) { return l.name + ' (' + pl(l.calls, 'call') + ')'; }).join(', ') + '. Once a season.',
        onChange: function (on) { history.on = on; } });
      if (!isNaN(left) && left - calls < reserve) {
        F.tileOff(t, 'Not enough calls left today: ' + left + ' left, ' + reserve + ' kept for live games');
      }
      o.after.replaceChildren(t.tile);
    }
    return confirmRefresh(o).then(function (yes) {
      if (!yes) return;
      running(true);
      F.sendJson('/api/football/stats/refresh' + (history.on ? '?history=true' : '')).then(showStats)
        .catch(function (e) { running(false); notify('Refresh Matches failed: ' + e.message, 'danger'); });
    });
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
  load().then(loadLive).then(loadFavs);
})();
