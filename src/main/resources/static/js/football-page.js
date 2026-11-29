// The Football page (templates/football.html): the match list by day, filters, Refresh Odds / Refresh Matches,
// LIVE / FT badges from the followed games (followed and loaded on match pages). Needs football-data.js, live.js and
// favourites.js loaded first.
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

  function load() {
    // only what's saved: opening the page calls no API (Refresh Matches and Refresh Odds do, when pressed)
    return F.loadAll().then(function (data) {
      var ts = data.tournaments;
      var cached = ts.filter(function (t) { return t.cached; });
      matches = data.matches;
      lastOddsAt = cached.reduce(function (last, t) { return !last || t.fetchedAt > last ? t.fetchedAt : last; }, null);
      var sel = $('filterComp'), keep = sel.value;
      sel.innerHTML = '<option value="">All competitions</option>';
      ts.forEach(function (t) { var o = el('option', null, title(t.name)); o.value = title(t.name); sel.appendChild(o); });
      sel.value = keep;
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

  function render() {
    var list = $('list');
    list.innerHTML = '';
    var comp = $('filterComp').value, onlyFavs = $('filterFav').checked;
    var phases = { pre: $('filterPre').checked, live: $('filterLive').checked, post: $('filterPost').checked };
    var shown = matches.filter(function (m) {
      return (!comp || m.comp === comp) && (!onlyFavs || isFav(m)) && phases[phaseOf(m)];
    });
    if (!shown.length) {
      if (matches.length) list.appendChild(el('div', 'alert alert-light border', onlyFavs && !favs.length ? 'No favourites yet: click Favourites to pick your teams.' : 'No matches match these filters.'));
      else {
        var none = el('div', 'alert alert-light border');
        none.appendChild(el('div', 'fw-semibold', 'No upcoming matches'));
        var hint = el('div', 'small text-muted', 'Click ');
        var go = el('a', 'text-muted', 'refresh matches');
        go.href = '#';
        go.addEventListener('click', function (e) { e.preventDefault(); $('refreshStats').click(); });
        hint.appendChild(go);
        hint.appendChild(document.createTextNode(' to fetch upcoming matches.'));
        none.appendChild(hint);
        list.appendChild(none);
      }
      return;
    }
    var day = null, tbody = null;
    shown.forEach(function (m) {
      var start = new Date(m.commence_time);
      var d = start.toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' });
      if (d !== day) {
        day = d;
        // One card per day: dark header with the date, matches inside (same look as the match-page widgets)
        var card = el('div', 'card shadow-sm mb-3');
        card.appendChild(el('div', 'card-header py-2 fw-semibold', d));
        var wrap = el('div', 'table-responsive');
        // Same column widths in every day's card, so the columns line up from one day to the next
        var table = el('table', 'table table-sm table-hover align-middle mb-0 small match-list');
        var cols = el('colgroup');
        ['1.5rem', '3.5rem', '10rem', 'auto', '5.5rem', '5.5rem', '5.5rem', '6.5rem'].forEach(function (w) {
          var c = el('col'); if (w !== 'auto') c.style.width = w; cols.appendChild(c);
        });
        table.appendChild(cols);
        var head = el('tr', 'text-muted');
        ['', 'Time', 'Competition', 'Match', 'Home', 'Draw', 'Away', 'Status'].forEach(function (h, i) {
          head.appendChild(el('th', i >= 4 ? 'text-center' : null, h));
        });
        var thead = el('thead'); thead.appendChild(head); table.appendChild(thead);
        tbody = el('tbody'); table.appendChild(tbody);
        wrap.appendChild(table); card.appendChild(wrap); list.appendChild(card);
      }
      var bk = skybet(m), h2h = market(bk, 'h2h'), tot = market(bk, 'totals');
      function price(name) { var o = h2h && h2h.outcomes.find(function (x) { return x.name === name; }); return o ? o.price : null; }
      var ph = price(m.home_team), pd = price('Draw'), pa = price(m.away_team);
      var tr = el('tr');
      // ★ when a favourite team is playing (set in the Favourites pop-up, not here)
      var fav = isFav(m);
      var td0 = el('td', fav ? 'text-dark' : 'text-muted', fav ? '★' : '☆');
      td0.title = fav ? 'Favourite team playing' : 'No favourite team playing (set them in Favourites)';
      tr.appendChild(td0);
      tr.appendChild(el('td', 'text-nowrap', start.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })));
      // Status: Pre-Match until kick-off, then LIVE 10' 1–0 / HT 1–0 / FT 2–1 (score and minute as of GOAL API's last
      // refresh), or, without GOAL API's data for it, the clock's 10' / HT / FT
      var statusCell = el('td', 'text-nowrap text-center');   // the last column, after the odds
      var lb = Live.badge(Live.findFor(liveState, m));
      var clock = F.clockStatus(m.commence_time);
      if (lb) { lb.classList.remove('ms-1'); statusCell.appendChild(lb); }
      else if (m.result) {   // finished, its score from the saved results (Refresh Matches)
        var ft = el('span', 'd-inline-flex align-items-center gap-1');
        ft.append(F.statusBadge('FT'), el('span', 'fw-semibold live-score', m.result));
        statusCell.appendChild(ft);
      }
      else statusCell.appendChild(F.statusBadge(clock || 'Pre-Match'));   // same colours as live ones; not started yet: Pre-Match
      // the competition in its own column (cut short with … if it's too long; the full name on hover)
      var compCell = el('td', 'text-muted text-truncate', m.comp || '');
      compCell.title = m.comp || '';
      tr.appendChild(compCell);
      var teams = teamsByComp[m.compKey] || [];
      var matchCell = el('td', 'fw-semibold');
      var line = el('span', 'd-inline-flex align-items-center gap-1');
      line.appendChild(F.logo(teams, m.home_team, 20, m.home_team_id));
      line.appendChild(el('span', null, m.home_team));
      line.appendChild(el('span', 'text-muted fw-normal mx-1', 'v'));
      line.appendChild(F.logo(teams, m.away_team, 20, m.away_team_id));
      line.appendChild(el('span', null, m.away_team));
      matchCell.appendChild(line);
      tr.appendChild(matchCell);
      var chances = (ph && pd && pa) ? F.fairChances([ph, pd, pa]).chances : [null, null, null];
      [ph, pd, pa].forEach(function (p, i) {
        var td = el('td', 'text-center'); td.appendChild(F.oddsBadge(p, chances[i])); tr.appendChild(td);
      });
      tr.appendChild(statusCell);
      // Value check: best-value outcome + confidence, worked out from saved results (same as the match page)
      // Click anywhere on the row to open the match page
      var href = '/football/match/' + encodeURIComponent(m.id);
      tr.style.cursor = 'pointer';
      tr.addEventListener('click', function (e) {
        if (e.target.closest('a,button')) return;
        location.href = href;
      });
      tbody.appendChild(tr);
    });
  }

  // Pre-Match / Live / Post-Match ticks are remembered in this browser
  var PHASE_BOXES = ['filterPre', 'filterLive', 'filterPost'];
  try {
    var savedPhases = JSON.parse(localStorage.getItem('listPhases') || 'null');
    if (savedPhases) PHASE_BOXES.forEach(function (id) { if (id in savedPhases) $(id).checked = !!savedPhases[id]; });
  } catch (e) { /* defaults: Pre-Match and Live */ }
  ['filterComp', 'filterFav'].concat(PHASE_BOXES).forEach(function (id) {
    $(id).addEventListener('change', function () {
      try {
        var keep = {};
        PHASE_BOXES.forEach(function (b) { keep[b] = $(b).checked; });
        localStorage.setItem('listPhases', JSON.stringify(keep));
      } catch (e) { /* not remembered */ }
      render();
    });
  });

  /** Spinner on a button while it works: busy(btn, true) / busy(btn, false). */
  function busy(btn, on) {
    var sp = btn.querySelector('.spinner-border');
    if (on && !sp) {
      sp = el('span', 'spinner-border spinner-border-sm me-1');
      sp.style.width = sp.style.height = '.7rem';
      sp.setAttribute('aria-hidden', 'true');
      btn.prepend(sp);
    } else if (!on && sp) {
      sp.remove();
    }
    btn.disabled = on;
    btn.setAttribute('aria-busy', on ? 'true' : 'false');
  }

  function showError(msg) { notify(msg, 'danger'); }

  /** Shows the confirmation pop-up; calls onYes only if Refresh is clicked. */
  /**
   * lead: one sentence; points: short facts shown as a list;
   * status: function returning a Promise of lines for the grey box at the top (when it was last refreshed, credits...).
   */
  function confirmRefresh(title, lead, points, onYes, status, foot) {
    $('confirmTitle').textContent = title;
    var sb = $('confirmStatus');
    sb.className = 'alert alert-info px-3 py-2 mb-3 small';
    sb.replaceChildren(el('span', 'text-muted', 'Checking…'));
    status().then(function (info) {
      if (info.usage) { sb.className = 'border rounded px-3 py-2 mb-3'; F.usageBox(sb, info.usage); }   // the Settings look
      else F.infoBox(sb, info);
    }).catch(function () { sb.replaceChildren(el('span', 'text-muted', 'Couldn\'t check the current status.')); });
    var body = $('confirmBody');
    body.replaceChildren();
    if (lead) body.appendChild(el('div', 'section-label mb-1', lead));   // optional heading
    if (points.length) {
      // a box each, like the API boxes in Settings: { title, text, cost }
      var grid = el('div', 'row g-2');
      points.forEach(function (p) {
        var col = el('div', points.length === 3 ? 'col-md-4' : 'col-md-6');   // 3 in a row, else rows of two
        if (p.key) {   // a part that can be left out: a tick tile, like Settings' Extra Markets (its cost by its name)
          var t = F.tickTile({ id: 'rp-' + p.key, title: p.title, note: p.cost, text: p.text, always: p.always,
            checked: p.checked, onChange: p.onChange });
          t.cb.setAttribute('data-part', p.key);
          p.costEl = t.note; p.textEl = t.text;
          col.appendChild(t.tile);
          grid.appendChild(col);
          return;
        }
        var d = el('div', 'border rounded px-2 py-1 h-100 small d-flex flex-column');
        d.appendChild(el('div', 'fw-semibold text-body', p.title));
        p.textEl = el('div', 'text-muted mb-1', p.text || '');   // (Refresh Odds fills these in once Settings load)
        d.appendChild(p.textEl);
        p.costEl = el('div', 'fw-semibold text-body mt-auto pt-2', p.cost || '');   // filled in later if worked out
        d.appendChild(p.costEl);   // costs line up at the bottom
        col.appendChild(d);
        grid.appendChild(col);
      });
      body.appendChild(grid);
    }
    var fn = $('confirmFoot');   // the small grey note (or link) by the buttons
    if (fn) { if (foot && foot.nodeType) fn.replaceChildren(foot); else fn.textContent = foot || ''; }
    var modal = bootstrap.Modal.getOrCreateInstance($('confirmModal'));
    $('confirmOk').disabled = false;   // Refresh Odds disables it while nothing is ticked
    $('confirmOk').onclick = function () { modal.hide(); onYes(); };
    modal.show();
  }

  // the Bookmaker set to Off in Settings: no odds are fetched, so Refresh Odds can't be pressed
  F.getJson('/api/settings').then(function (s) {
    if (s.odds !== false) return;
    $('refresh').disabled = true;
    $('refresh').title = 'Odds are off in Settings (Bookmaker: Off): no odds are fetched';
  }).catch(function () {});

  $('refresh').addEventListener('click', function () {
    var btn = this;
    var parts = [{ title: 'Match Result', text: 'Checking…' }, { title: 'Extra Markets', text: 'Checking…' }];
    var all = allMarketsOption(parts);
    var settingsLink = el('a', 'text-muted', 'Change these in Settings');
    settingsLink.href = '/settings';
    confirmRefresh('Refresh Odds',
      null, parts,
      function () { if (all.picked()) refreshOdds(btn, all.picked()); },
      function () {
        return Promise.all([F.getJson('/api/odds/cache/quota').catch(function () { return {}; }), all.cost])
          .then(function (r) {
            var q = r[0], cost = r[1];
            var left = parseFloat(q.remaining), used = parseFloat(q.used);
            var known = !isNaN(left) && !isNaN(used);
            var limit = known ? Math.round(left + used) : 500;
            return { usage: {
              api: 'The Odds API', plan: !known ? null : limit > 500 ? 'Paid' : 'Free',
              used: known ? used : null, limit: limit, unit: 'credits', period: 'this month', reset: 'on the 1st',
              cost: cost, costText: cost === null ? null : cost ? 'Estimated cost: up to ' + cost + ' credits' : 'Nothing to fetch',
              last: lastOddsAt ? ago(lastOddsAt) : null
            } };
          });
      }, settingsLink);
    $('confirmOk').disabled = !all.picked();   // until the settings have loaded
  });

  var EXTRA_MARKET_NAMES = F.EXTRA_MARKET_NAMES;   // shared with Settings

  /**
   * The Refresh Odds pop-up: what Settings says to fetch (bookmaker, match result, which extra markets for which
   * matches) and the most it can cost, with a link to change it in Settings. Extra markets cost up to 1 credit per
   * market per match (nothing where the bookmaker doesn't offer it); markets the bookmaker doesn't offer are skipped.
   */
  function allMarketsOption(parts) {
    // GOAL API's games coming up: the most Refresh Odds can cost (a game The Odds API doesn't list costs nothing)
    var soon = matches.filter(function (m) {
      var t = new Date(m.commence_time).getTime();
      return t > Date.now() && t < Date.now() + 30 * 86400000;
    });
    var scopes = { off: [], favs: soon.filter(isFav), all: soon };
    // Match result: one request per competition with fixtures, 2 credits each (h2h + totals)
    var comps = soon.reduce(function (set, m) { if (set.indexOf(m.compKey) < 0) set.push(m.compKey); return set; }, []).length;
    var resultCredits = 2 * comps, book = F.bookmaker(), state = null;
    var costDone, cost = new Promise(function (res) { costDone = res; });   // the most it can cost, for the usage bar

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
      parts[0].textEl.textContent = opts.matchResult
        ? 'Home / Draw / Away and the main goals line from ' + name + ', for every match.' : 'Off in Settings.';
      parts[0].costEl.textContent = opts.matchResult ? '2 × ' + pl(comps, 'competition') + ' = ' + pl(resultCredits, 'credit') : '0 credits';
      // Extra Markets: 1 credit per market per match, for the matches Settings picks (nothing where not offered)
      var which = opts.scope === 'favs' ? '★ favourites\' matches' : 'every match';
      parts[1].textEl.textContent = opts.scope === 'off' ? 'Off in Settings.'
        : !markets.length ? 'None ticked in Settings.'
        : markets.map(function (m) { return EXTRA_MARKET_NAMES[m] || m; }).join(', ') + ' from ' + name + ', for ' + which + ' in the next 30 days.';
      parts[1].costEl.textContent = !extraCredits ? '0 credits'
        : pl(markets.length, 'market') + ' × ' + pl(n, 'match').replace('matchs', 'matches') + ' = up to ' + pl(extraCredits, 'credit');
      costDone(sum);
      // favourites only: their matches' Odds API ids are worked out when it runs, after the match results have
      // matched The Odds API's events to the games
      state = { bookmaker: book, matchResult: !!opts.matchResult, markets: n ? markets : [], favsOnly: opts.scope === 'favs' };
      $('confirmOk').disabled = !sum;
    }).catch(function (e) {
      costDone(null);
      parts[0].textEl.textContent = 'Couldn\'t load the Refresh Odds settings: ' + e.message;
      parts[1].textEl.textContent = '';
    });

    return { cost: cost, picked: function () { return state; } };
  }

  /** Refresh Odds: the match result for every match (if ticked), then the ticked extra markets for each match. */
  function refreshOdds(btn, extra) {
    var markets = extra.markets, book = extra.bookmaker, name = F.bookmakerName(book);
    busy(btn, true);
    F.setBookmaker(book);   // the pages now show this bookmaker's odds
    var first = !extra.matchResult ? Promise.resolve() : (function () {
      progress('odds', 'Refreshing ' + name + ' match result odds from The Odds API…');
      return F.sendJson('/api/football/refresh?bookmakers=' + encodeURIComponent(book)).then(function (res) {
        var credits = res.reduce(function (t, x) { return t + (x.credits || 0); }, 0);
        notify(name + ' match result odds refreshed. Used ' + credits + ' credit(s).', 'success');
      });
    })();
    first.then(function () { return load(); }).then(function () {   // the list again: the odds events matched to games
      if (!markets.length) return;
      var favIds = null;
      if (extra.favsOnly) {
        favIds = matches.filter(function (m) {
          var t = new Date(m.commence_time).getTime();
          return isFav(m) && m.oddsId && t > Date.now() && t < Date.now() + 30 * 86400000;
        }).map(function (m) { return m.oddsId; });   // The Odds API's ids
        if (!favIds.length) { notify('No favourite team\'s match is listed by The Odds API yet: no extra markets fetched.', 'info'); return; }
      }
      progress('odds', 'Fetching ' + markets.length + ' extra market(s), one request per match. This can take a minute…');
      return F.sendJson('/api/football/refresh-markets?bookmaker=' + encodeURIComponent(book) +
        '&markets=' + encodeURIComponent(markets.join(',')) +
        (favIds ? '&ids=' + encodeURIComponent(favIds.join(',')) : '')).then(function (list) {
        notify(allMarketsSummary(list, name), list.some(function (x) { return x.stopped || x.errors; }) ? 'warning' : 'success');
        return load();
      });
    }).catch(function (e) { showError('Refresh Odds failed: ' + e.message); })
      .then(function () { progress('odds', null); busy(btn, false); });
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
  var statsTimer = null;
  function showStats(st) {
    if (st.running) {
      var pct = st.total ? Math.round(100 * st.done / st.total) : 0;
      // Blue pop-up that stays (no ×, no time-out) until the refresh has finished
      progress('stats', 'Refreshing matches from GOAL API: ' + st.done + ' of ~' + st.total + ' calls (' + pct + '%). ' +
        (st.step ? st.step + '. ' : '') + 'You can keep using the app.');
      busy($('refreshStats'), true);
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
    busy($('refreshStats'), false);
  }
  function pollStats() {
    F.getJson('/api/football/stats/refresh').then(showStats).catch(function () {});
  }
  /** Refresh Matches' optional part (squads), as ticked last time (on by default); matches and results always run. */
  function refreshChoice() {
    try {
      var c = JSON.parse(localStorage.getItem('refreshMatchesParts') || 'null');
      if (c) return { squads: c.squads !== false };
    } catch (e) { /* defaults */ }
    return { squads: true };
  }
  $('refreshStats').addEventListener('click', function () {
    var choice = refreshChoice(), usage = null, calls = null;   // calls: each part's, once worked out
    var maxed = {};   // the parts whose number is the most they can cost (not known until they run)
    var costText = function (cost) {   // "Maximum cost" when a ticked part's number is a maximum
      var maximum = maxed.results || (choice.squads && maxed.squads);   // (results: always fetched)
      return (maximum ? 'Maximum cost: ' : 'Estimated cost: ') + cost + (cost === 1 ? ' call' : ' calls');
    };
    var redraw = function () {   // the bar's estimate: the ticked parts added up
      if (!usage || !calls) return;
      var cost = calls.matches + calls.results + (choice.squads ? calls.squads : 0);
      F.usageBox($('confirmStatus'), Object.assign({}, usage, { cost: cost, costText: costText(cost) }));
    };
    var tick = function (key) { return function (on) { choice[key] = on; redraw(); }; };
    var parts = [{ key: 'matches', always: true, title: 'Upcoming Matches', text: 'Fetch the fixtures for the next 30 days, for all your competitions.', cost: '2 calls per competition' },
       { key: 'results', always: true, title: 'Results',
         text: 'Fetch FT game scores, the league table and top scorers.', cost: '3 calls per competition' },
       { key: 'squads', checked: choice.squads, onChange: tick('squads'), title: 'Squads',
         text: 'Fetch each team\'s players and their season stats.', cost: '1 call per team' }];
    confirmRefresh('Refresh Matches',
      null,
      parts,
      function () {
        try { localStorage.setItem('refreshMatchesParts', JSON.stringify(choice)); } catch (e) { /* not remembered */ }
        var btn = $('refreshStats');
        busy(btn, true);
        F.sendJson('/api/football/stats/refresh?results=true&squads=' + choice.squads + '&players=' + choice.squads)
          .then(showStats)
          .catch(function (e) { busy(btn, false); showError('Refresh Matches failed: ' + e.message); });
      }, function () {
        return Promise.all([F.getJson('/api/football/stats/refresh').catch(function () { return {}; }),
                            F.getJson('/api/football/live').catch(function () { return {}; }),
                            F.getJson('/api/football/stats/estimate').catch(function () { return null; })])
          .then(function (r) {
            var st = r[0], u = r[1].usage || {}, est = r[2];
            var pl = function (n, w) { return n + ' ' + w + (n === 1 ? '' : 's'); };
            if (est) {
              // each part's cost worked out from what's saved
              // squads include the top scorers missing from them (looked up one by one)
              calls = { matches: 2 * est.competitions, results: est.statsCalls, squads: est.squads + est.players };
              parts[0].costEl.textContent = pl(calls.matches, 'call');
              parts[0].textEl.textContent = 'Fetch the fixtures for the next 30 days, for all ' + est.competitions + ' competitions.';
              // a number that's the most it can be (not known until it runs) says "Up to", and the bar "Maximum cost"
              var resultsMax = est.resultsMax !== undefined ? est.resultsMax : !est.gamesKnown;
              var squadsMax = est.squadsMax !== undefined ? est.squadsMax : !est.gamesKnown;
              parts[1].costEl.textContent = (resultsMax && calls.results ? 'Up to ' : '') + pl(calls.results, 'call');
              parts[2].costEl.textContent = (squadsMax && calls.squads ? 'Up to ' : '') + pl(calls.squads, 'call');
              maxed = { results: resultsMax && calls.results > 0, squads: squadsMax && calls.squads > 0 };
            }
            var limit = parseFloat(u.limit), left = parseFloat(u.remaining);
            var reset = u.reset ? new Date(parseFloat(u.reset) * 1000) : null;
            usage = {
              api: 'GOAL API', plan: isNaN(limit) ? null : limit > 1000 ? 'Paid' : 'Free',
              used: isNaN(limit) || isNaN(left) ? null : limit - left, limit: isNaN(limit) ? 1000 : limit,
              unit: 'calls', period: 'today',
              reset: reset && !isNaN(reset) ? reset.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' }) : null,
              last: st.running ? 'running now' : st.finishedAt ? F.ago(st.finishedAt) : null
            };
            if (calls) {
              var cost = calls.matches + calls.results + (choice.squads ? calls.squads : 0);
              return { usage: Object.assign({ cost: cost, costText: costText(cost) }, usage) };
            }
            var last = st.total > 0 ? st.total : 0;   // an app not restarted (no estimate): the last run's count
            return { usage: Object.assign({ cost: last || 60, costText: !last ? 'Estimated cost: 30–60 calls' : 'Estimated cost: ' + last + ' calls' }, usage) };
          });
      });
  });
  // ---- Live Stats: pop-up listing the games followed live (from their match pages) and the APIs' usage; list badges
  //      come from the saved copy (no API calls) ----
  /** pre (not kicked off), live (kicked off, not finished) or post (finished), for the list's tick boxes. */
  function phaseOf(m) {
    if (isOver(m)) return 'post';
    return new Date(m.commence_time) <= new Date() ? 'live' : 'pre';
  }
  /** Finished: full time from Live Stats, or (without live data) about 2 hours after kick-off by the clock. */
  function isOver(m) {
    var fx = Live.findFor(liveState, m);
    if (fx && Live.isLive(fx)) return false;   // still being played (e.g. a long stoppage)
    if (fx && Live.finished(fx)) return true;
    return F.clockStatus(m.commence_time) === 'FT';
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
  $('favBtn').addEventListener('click', function () {
    Favourites.openModal($('favModal'), function (f) { favs = f; render(); });
  });

  pollStats();
  load().then(loadLive).then(loadFavs);
})();
