// The match page (templates/betting/football-match.html): the header, Prediction, Bets (Recommended / Markets), the
// live timeline and bet windows, Team Profile, Players (line-ups and top 5s) and the player pop-up. Needs football-data.js,
// value-check.js, match-stats.js, live.js, in-play.js and goal-alert.js loaded first, then its parts, each a card or
// two: match-players.js (Players, the player pop-up, Discipline), match-bets.js (Bets), match-prediction.js
// (Prediction), match-explain.js ("How we worked this out"), match-media.js (Highlights, TV & Radio). This file: the
// page's state, the header, the live cards and the start; all of them share window.MatchPage (M).
(function () {
  var M = window.MatchPage = window.MatchPage || {};   // shared with the page's other scripts (match-bets.js...)
  // (theirs, called as they're defined)
  function after() { return M.after.apply(this, arguments); }
  function bbcButton() { return M.bbcButton.apply(this, arguments); }
  function bestBets() { return M.bestBets.apply(this, arguments); }
  function discipline() { return M.discipline.apply(this, arguments); }
  function draw() { return M.draw.apply(this, arguments); }
  function label() { return M.label.apply(this, arguments); }
  function lineups() { return M.lineups.apply(this, arguments); }
  function playerFor() { return M.playerFor.apply(this, arguments); }
  function prediction() { return M.prediction.apply(this, arguments); }
  function predictionNote() { return M.predictionNote.apply(this, arguments); }
  function showHighlights() { return M.showHighlights.apply(this, arguments); }
  function showPlayer() { return M.showPlayer.apply(this, arguments); }
  function table() { return M.table.apply(this, arguments); }
  function topScorers() { return M.topScorers.apply(this, arguments); }
  var F = window.Football, el = F.el;
  var $ = function (id) { return document.getElementById(id); };
  var matchId = $('page').getAttribute('data-match-id');
  var ev = null, views = null, teamIds = [null, null];   // the match, and the home/away results the goals model uses (from the stats script)
  var noStats = false;           // a team has no saved results: no chances to work out
  var liveView = null, lastBest = null, teamsCache = null;   // teamsCache: badges for the GOAL! banner
    // the point in the match picked in Live Match Stats
  var shortNames = [];   // the teams' short names, as Form and Goals Profile show them (e.g. "Tottenham")
  /** A team as the other cards name it ("Tottenham Hotspur FC" -> "Tottenham"); other teams' first word. */
  function shortTeam(name) {
    var n = F.norm(name);
    var hit = shortNames.find(function (s) { var k = F.norm(s); return k && (n === k || n.indexOf(k) === 0); });
    return hit || String(name).split(' ')[0];
  }
  var liveOdds = {};   // in-play prices saved for this match, by point in the match: {"HT": {fetchedAt, credits, markets}}
  /** The point in the match a timeline view stands for (10, 25, HT, 60, 80, FT), and the prices saved for it. */
  function pointOf(snap) { return snap.point || snap.period; }
  function oddsAt(snap) {
    var saved = liveOdds[pointOf(snap)] || null, now = liveOdds.LIVE;   // LIVE: fetched by hand (Test: Fetch Live Odds)
    if (snap.live && now && (!saved || now.fetchedAt > saved.fetchedAt)) return now;
    return saved;
  }
  // Live Stats found the game: its score under the competition, and FT / HT / 61' instead of "Started"
  // The Checklist, Live Match Stats and Player cards: hidden before kick-off and on Pre-Match (nothing to show)
  // Pre-Match shows the pre-match cards (form, goals profile, head to head, top scorers); a point in the match
  // (10', HT, LIVE...) shows that point's live cards (checklist, live stats, player shots) instead.
  // The Players card stays at a live point, on its Line-ups: only its top 10s are pre-match, so just their tabs go
  // (hiding the card itself, as Team Profile is, would hide the line-ups with them)
  window.onLiveCards = function (show) {
    ['liveStats', 'commentary'].forEach(function (id) { $(id).closest('.card').classList.toggle('d-none', !show); });   // (the checklist isn't shown)
    ['form', 'stats', 'discipline', 'h2h'].forEach(function (id) { $(id).closest('.card').classList.toggle('d-none', show); });
    ['topScorers', 'topFoulers', 'topDefenders'].forEach(function (id) { tabFor(id).classList.toggle('d-none', show); });
    if (show) showTab('lineups');
  };
  /** A card's tab button for one of its panes (Bootstrap's data-bs-target). */
  function tabFor(id) { return document.querySelector('[data-bs-target="#' + id + '"]'); }
  /** Brings a card's tab to the front (Bootstrap's own switch, so its "shown" events still fire). */
  function showTab(id) {
    var tab = tabFor(id);
    if (tab && window.bootstrap && bootstrap.Tab) bootstrap.Tab.getOrCreateInstance(tab).show();
  }
  // Each poll's live score: a goal since the last poll gets the GOAL! banner and sound (goal-alert.js)
  window.onLiveFixture = function (fx) {
    var moved = window.GoalAlert && ev ? GoalAlert.checkStatus(fx.status) : null;
    if (!fx.status) return;
    showScore(fx.score, fx.status);
    if (moved && moved !== 'ft') GoalAlert.phaseBanner(moved, fx.score);   // KICK-OFF, HALF TIME, SECOND HALF
    cardCheck(fx.cards);   // a penalty or a card, then the goal it led to
    goalCheck(fx.score);
    if (moved === 'ft') GoalAlert.phaseBanner('ft', fx.score);   // after a last-minute goal
  };
  // a game stopped being followed during play: its last refreshed score, said as such (no goal alerts from it)
  window.onLiveLastScore = function (score, label, stuck) {
    showScore(score, label);
    $('score').title = stuck ? 'GOAL API hasn\'t marked this game finished: the last score it gave' : '';
  };
  function cardCheck(cards) {
    if (!ev || !window.GoalAlert) return;
    GoalAlert.checkCards(cards).forEach(function (c) {
      var team = c.side === 'home' ? ev.homeName : ev.awayName;
      GoalAlert.card(c.kind, team, teamsCache ? F.logo(teamsCache, team, 48) : null);
    });
  }
  function goalCheck(score) {
    if (!ev || !window.GoalAlert) return;
    GoalAlert.check(score).forEach(function (side) {
      var team = side === 'home' ? ev.homeName : ev.awayName;
      GoalAlert.celebrate(team, teamsCache ? F.logo(teamsCache, team, 48) : null, $('score'));
    });
  }
  // A point picked on the Live Match Stats timeline: the header shows the score and time at that point (HT 1–0),
  // and Recommended Bets switch to it (Pre-Match: the pre-match bets, no score)
  window.onLiveView = function (snap) {
    liveView = snap.period === 'PRE' ? null : snap;
    // full time: the markets are closed, so no Bets card (Pre-Match and the bet windows still have it)
    $('bestBets').closest('.card').classList.toggle('d-none', snap.period === 'FT');
    M.placeHighlights();   // FT: Highlights in Bets' place; any other point: hidden
    // the header always shows the game as it is now (score, 46', HT, FT): picking a bet window doesn't change it
    if (snap.period === 'PRE' && ev && new Date(ev.kickoffAt) > new Date()) showScore('', countdown(ev.kickoffAt));   // not started
    draw();   // Markets and Recommended Bets switch to this point
    if (window.Commentary) Commentary.redraw();   // the commentary up to this point
  };
  function showScore(score, status) {
    if (!ev) return;
    $('score').textContent = score || '';
    $('score').classList.toggle('d-none', !score);
    // FT / HT / 61' as the coloured status label (same as the Football list); anything else as text
    var label = F.statusBadge(status);
    $('kickoff').replaceChildren(document.createTextNode(F.day(ev.kickoffAt) + ', ' + F.time(ev.kickoffAt) + ' · '),
      label || document.createTextNode(status));
  }

  // The stats script hands its results to ValueCheck.render; here they feed the Markets card instead.
  // (drawn just after, so the Goals Profile table it adds a row to is there)
  ValueCheck.render = function (box, e, homeVenue, awayVenue) { views = { home: homeVenue, away: awayVenue }; setTimeout(draw, 0); };
  window.onTopScorers = function () {
    draw(); topScorers(); discipline();
    M.redrawLineups();   // the squads are in: the line-ups' players become links to their pop-ups
    if (window.Commentary) Commentary.redraw();   // the squads are in: the commentary's players become links
  };   // goalscorer checks need the scorer tables
  // the stats couldn't load (e.g. Refresh Matches not run yet): Top Scorers says why, Recommended Bets says No Bet
  window.onNoStats = function (text) {
    noStats = true;
    $('topScorers').replaceChildren(UI.empty(text));
    draw();
  };

  function countdown(iso) {
    var mins = Math.round((new Date(iso) - Date.now()) / 60000);
    if (mins < 0) return F.clockStatus(iso);   // from the clock (no live stats): 10', HT, FT
    if (mins < 60) return 'Kicks off in ' + mins + ' min';
    if (mins < 48 * 60) return 'Kicks off in ' + Math.round(mins / 60) + ' h';
    return 'Kicks off in ' + Math.round(mins / 1440) + ' days';
  }

  var confidenceName = null;   // the match's confidence (Low, Medium...), shown on hover over every verdict
  function periodName(p) { return p === 'PRE' ? 'Pre-Match' : /^\d+$/.test(p) ? p + '\'' : p; }

  /**
   * A bet window's Recommended Bets as first worked out, from the prediction log: shown as they were, never
   * redone (a later model or a code change doesn't rewrite what a snapshot said). {"30": [rows], ...}
   */
  var frozenBets = {}, frozenPred = {}, frozenAsked = false;
  var liveMatch = null;
  /**
   * The Prediction card follows the point picked on the timeline:
   *  - Pre-Match: the pre-match prediction (as it stood at kick-off), no tabs.
   *  - a bet window (30', HT, 60', 80') or LIVE: what had been predicted going into it, the pre-match lines with the
   *    earlier windows' lines swapped in (marked with where each is from), and how each did.
   *  - FT: the lines as they finished (every window's), no tabs.
   * Settled lines: green ✓ (came true) or red ✗.
   */
  /**
   * The Prediction card's footer: "Updated 2 minutes ago", when what it's worked out from last changed: the live stats
   * (at a point in the game), else the last Refresh Matches (form, squads, results). Counts up like the Live card's.
   */
  var predFrom = null, predTimer = null, matchesRefreshedAt = null;
  F.getJson('/api/football/stats/refresh').then(function (r) {
    matchesRefreshedAt = r && r.finishedAt || null;
    if (!predFrom && $('predictionNote')) predictionNote(liveView ? (liveView.live ? 'LIVE' : liveView.period) : 'PRE');
  }).catch(function () { /* no note */ });

  /**
   * TEMPORARY: the Test: Fetch Live Odds button. Asks the bookmaker for exactly what's ticked in Settings (as a bet
   * window would) right now, and shows them on the LIVE view: Markets and Recommended Bets use them (not saved on the
   * server, so the bet windows are untouched; gone on reload).
   */
  // no Odds API key (it's optional), or the Bookmaker set to Off in Settings: no odds are fetched
  F.getJson('/api/settings').then(function (st) {
    if (st.oddsKey !== false && st.odds !== false) return;
    $('testLiveOdds').disabled = true;
    $('testLiveOdds').title = st.oddsKey === false ? 'Add a key for The Odds API in Settings to get odds'
      : 'Odds are off in Settings (Bookmaker: Off)';
  }).catch(function () {});
  $('testLiveOdds').addEventListener('click', function () {
    var btn = this;
    if (!ev) return;
    btn.disabled = true;
    F.getJson('/api/settings').then(function (s) {
      var o = s.refresh || {}, markets = (o.matchResult === false ? [] : ['h2h']).concat(o.markets || []);
      if (markets.indexOf('alternate_totals') >= 0) markets.push('totals');   // as a bet window: the main goal line too
      if (!markets.length) throw new Error('Nothing ticked under Odds in Settings.');
      if (!ev.oddsId) throw new Error('The Odds API doesn\'t list this match (yet), so it has no odds.');
      return F.sendJson('/api/odds/cache/' + ev.sportKey + '/events/' + encodeURIComponent(ev.oddsId) + '/live-test?bookmaker=' +
        F.bookmaker() + '&markets=' + encodeURIComponent(markets.join(','))).then(function (r) { return { asked: markets, r: r }; });
    }).then(function (x) {
      var got = (x.r.markets || []).map(function (m) { return m.key; });
      var missing = x.asked.filter(function (k) { return got.indexOf(k) < 0; });
      liveOdds.LIVE = x.r;
      draw();
      notify('Live odds fetched · ' + x.r.credits + ' credit' + (x.r.credits === 1 ? '' : 's') + ' · shown on LIVE' +
        (missing.length ? ' · not returned: ' + missing.map(function (k) { return F.EXTRA_MARKET_NAMES[k] || k; }).join(', ') : ''),
        missing.length ? 'warning' : 'success');
    }).catch(function (e) { notify('Live odds test: ' + e.message, 'danger'); })
      .then(function () { btn.disabled = false; });
  });
  var liveSnaps = [];   // the followed game's saved timeline points (from Live Match Stats)
  document.getElementById('navStake').appendChild(F.stakeInput(function () { draw(); }));

  var liveTimer = null;

  /**
   * Refresh bars: a thin bar under a live card's heading that fills up until that card's next refresh. Live Match
   * Stats and the Timeline follow the stats (Data Refresh); the Commentary card its own refresh (every minute).
   * When the stats bar is full the server is due to refresh, so the page looks for the new data every 5 seconds
   * instead of waiting for the next 30-second re-read.
   */
  var bars = {}, barTick = null, waitingSince = 0;
  function cardBar(id) {   // the bar under the heading of the card holding #id (one per tab: data-for)
    var card = $(id).closest('.card'), b = card.querySelector('.card-refresh-bar[data-for="' + id + '"]');
    if (!b) {   // the kit's refresh bar (as a card's nextRefresh), one per tab
      b = el('div', 'ui-card-bar ui-card-bar-next card-refresh-bar');
      b.setAttribute('data-for', id);
      b.appendChild(el('div', 'ui-card-bar-fill'));
      card.querySelector('.card-header').appendChild(b);   // (over the header's bottom edge, as the template's)
    }
    return b;
  }
  /** In a card with tabs, only the tab shown has its bar (and its footer note); a card without tabs: always. */
  function tabShown(id) {
    var tab = document.querySelector('[data-bs-target="#' + id + '"]');
    return !tab || tab.classList.contains('active');
  }
  function setBar(key, ids, at, everyMs, on) {
    bars[key] = { ids: ids, els: ids.map(cardBar), at: at, every: everyMs, on: on };
    showBars();
    if (!barTick) barTick = setInterval(tickBars, 500);
  }
  function showBars() {
    Object.keys(bars).forEach(function (k) {
      var x = bars[k];
      x.els.forEach(function (b, i) { b.classList.toggle('d-none', !x.on || !tabShown(x.ids[i])); });
    });
  }
  // Live Match's tabs: the bar and the footer note follow the tab shown
  document.querySelectorAll('#liveCard [data-bs-toggle="tab"]').forEach(function (tab) {
    tab.addEventListener('shown.bs.tab', function () {
      var target = tab.getAttribute('data-bs-target'), talk = target === '#commentary';
      $('liveNote').classList.toggle('d-none', target !== '#liveStats');   // (the BBC tab: no note)
      $('commentaryNote').classList.toggle('d-none', !talk);
      showBars();
    });
  });
  function tickBars() {
    // the Stats tab's "Updated x ago" stays current between re-reads
    var note = $('liveNote'), at = note && note.getAttribute('data-updated');
    if (at) note.textContent = Live.updatedText(at);
    Object.keys(bars).forEach(function (k) {
      var x = bars[k];
      if (!x.on) return;
      var left = Math.max(0, x.at + x.every - Date.now());
      x.els.forEach(function (b) {
        b.firstChild.style.width = (100 * (1 - left / x.every)) + '%';
        b.title = left > 0 ? 'Next refresh in ' + Math.ceil(left / 1000) + 's' : 'Refreshing…';
      });
      if (k !== 'stats') return;
      if (left > 0) { waitingSince = 0; return; }
      if (!waitingSince) waitingSince = Date.now();
      if (Date.now() - waitingSince >= 5000) { waitingSince = Date.now(); showLive(); }
    });
  }
  function showRefreshBar(state, on) {
    var off = !on || !state.lastRefresh || state.refreshMinutes === 0;   // 0: Data Refresh is Off
    setBar('stats', ['liveStats'], off ? 0 : new Date(state.lastRefresh).getTime(), (state.refreshMinutes || 1) * 60000, !off);
  }
  /** The saved in-play odds (no API call): redraws Recommended Bets and Markets when a new point's odds have arrived. */
  var oddsRetry = null;
  /**
   * wanted: the points the timeline has (snapshots saved). A window's odds are fetched just after its snapshot, so
   * while one is missing, look again every 4 seconds (up to a minute) rather than waiting for the next 30-second read.
   */
  function rereadLiveOdds(wanted, tries) {
    // no Odds API id when the page opened: the first bet window looks the game up and links it (free), so read the
    // games list again (no API call) for its id; still none: not a match The Odds API lists, no in-play odds
    if (!ev.oddsId) {
      if (!(wanted || []).length || !ev.sportKey) return;
      F.getJson('/api/football/games/' + ev.sportKey).then(function (c) {
        var now = (c.events || []).find(function (m) { return m.id === ev.id; });
        clearTimeout(oddsRetry);
        if (now && now.oddsId) { ev.oddsId = now.oddsId; rereadLiveOdds(wanted, tries); }
        else if ((tries || 0) < 15) oddsRetry = setTimeout(function () { rereadLiveOdds(wanted, (tries || 0) + 1); }, 4000);
      }).catch(function () { /* the next snapshot reads again */ });
      return;
    }
    F.getJson('/api/odds/cache/events/' + encodeURIComponent(ev.oddsId) + '/live?bookmaker=' + F.bookmaker()).then(function (o) {
      var points = o.points || {};
      var missing = (wanted || []).some(function (k) { return !points[k]; });
      clearTimeout(oddsRetry);
      if (missing && (tries || 0) < 15) oddsRetry = setTimeout(function () { rereadLiveOdds(wanted, (tries || 0) + 1); }, 4000);
      var mine = (liveOdds || {}).LIVE;   // the hand-fetched odds stay (they aren't saved on the server)
      if (Object.keys(points).join() !== Object.keys(liveOdds || {}).filter(function (k) { return k !== 'LIVE'; }).join()) {
        liveOdds = points; if (mine) liveOdds.LIVE = mine; draw();
      }
      // a bet window's odds just came in: a chime and a note (not for the ones there when the page opened)
      if (window.GoalAlert) GoalAlert.checkPoints(Object.keys(points)).forEach(function (k) {
        var name = /^\d+$/.test(k) ? k + '\'' : k;
        GoalAlert.windowOpen('🔔 ' + name + ' bet window: new odds are in, Recommended Bets updated');
      });
    }).catch(function () { /* keep what we have */ });
  }
  /** Half time in the game being watched (the server reads no stats or commentary then, only the score). */
  function halfTime() {
    var f = liveMatch && liveMatch.fixture;
    return !!f && /HALF.?TIME/i.test(String(f.status) + ' ' + String(f.period)) || !!f && /^(HT|Half Time)$/i.test(String(f.minute).trim());
  }
  /** The Commentary card: GOAL API's running commentary (read by the server every minute), one line a moment. */
  var commentaryOpts = {};   // the Commentary card's (crests, faces, player links): the player pop-up draws his lines with them
  var commentarySeenAt = null;   // the server's last commentary read, as last seen here
  function startCommentary() {
    var names = [ev.homeName, ev.awayName], ids = [ev.homeTeamId, ev.awayTeamId];
    var squadOf = function (side) { var ts = window.TopScorers || {}; return ((ts[side] || {}).squad) || []; };
    commentaryOpts = {
        events: function () { return (liveMatch && liveMatch.events) || []; },   // the goals (who scored), cards and subs
        score: function () {   // the score now: commentary goals it never counted show as disallowed
          var f = liveMatch && liveMatch.fixture;
          return f ? { home: parseInt(f.homeScore, 10), away: parseInt(f.awayScore, 10) } : null;
        },
        // a point picked on the timeline (HT, 60'...): the commentary up to then; LIVE and FT: all of it
        upTo: function () { return liveView && !liveView.live ? Commentary.cutoff(String(liveView.period)) : null; },
        paused: halfTime,
        onRead: function (c, live) {   // its refresh bar: until the server's next read of the commentary (none at half time)
          // the server read the commentary and the stats together: a new read here re-reads the stats and timeline too,
          // at once, so the tabs move together (not up to 30 seconds apart)
          if (c.updatedAt && commentarySeenAt && c.updatedAt !== commentarySeenAt) showLive();
          commentarySeenAt = c.updatedAt || commentarySeenAt;
          setBar('commentary', ['commentary'], c.updatedAt ? new Date(c.updatedAt).getTime() : 0, (c.everySeconds || 60) * 1000, live && !!c.updatedAt && !c.off && !halfTime());
        },
        team: function (side) { var i = side === 'home' ? 0 : 1; return shortNames[i] || shortTeam(names[i]); },
        logo: function (side) { var i = side === 'home' ? 0 : 1; return teamsCache ? F.logo(teamsCache, names[i], 18, ids[i]) : null; },
        player: function (side, name) {   // his profile pop-up, when we have his season stats
          var found = playerFor(name);
          return found ? function () { showPlayer(found.p, found.team); } : null;
        },
        photo: function (side, name) {   // from the squad (Refresh Matches), GOAL API's image server only
          var p = squadOf(side).find(function (x) { return F.samePlayer(x.name, name); });
          var url = p && p.stats && p.stats.image;
          return /^https:\/\/media\.goal-api\.com\//.test(url || '') ? url : null;
        }
      };
    Commentary.start($('commentary'), $('commentaryNote'),
      function () { return liveMatch && liveMatch.fixture ? liveMatch.fixture.id : null; },
      function () { return !!(liveMatch && liveMatch.fixture && Live.isLive(liveMatch.fixture)); },
      commentaryOpts);
  }
  // Post-Match Analysis just loaded the game: read it again (saved, no calls) for the commentary, timeline and
  // which predictions came true, as a reload would
  if (Live.onReplayed) Live.onReplayed(function () { showLive(); });
  window.onLiveFollowChanged = function () { showLive(); };   // ▶ / ■ pressed: the card and refresh bar at once
  function showLive() {
    Live.setTimelineHost($('timeline'));
    Live.setHosts({ checklist: $('checklist'), players: $('players') });   // their own cards   // the match points sit under the score, as the page's navigation
    Live.getState().then(function (state) {
      // the score in the header from the same live data as the Football list (a game not followed too): live, or
      // finished before Refresh Matches has saved its result, so the list and this page always agree
      var listed = Live.findFor(state, ev);
      if (listed && !Live.isTracked(state, listed) && (Live.isLive(listed) || Live.finished(listed)) && Live.score(listed)) {
        showScore(Live.score(listed), Live.status(listed));
      } else if (listed && !Live.isTracked(state, listed) && Live.score(listed) && !ev.result
                 && (Live.stuck(listed) || Date.now() - new Date(ev.kickoffAt).getTime() > 3 * 3600000)) {
        // GOAL API's data stuck "live" hours after the game ended (it never marked it finished): its last score, as
        // full time, saying so on hover; not saved as the result until GOAL API confirms it
        showScore(Live.score(listed), 'FT');
        $('score').title = 'GOAL API hasn\'t marked this game finished: the last score it gave';
      }
      return Live.renderCard($('liveStats'), $('liveNote'), state, ev).then(function (m) {
        // Re-read often (no API calls: the server refreshes followed games at the Data Refresh rate) while a followed
        // game isn't finished, or a game waiting to be listed kicks off within 3 hours
        var soon = new Date(ev.kickoffAt) - Date.now() < 3 * 3600000;
        var on = m ? m.fixture && !Live.finished(m.fixture) : !!Live.followingFor(state, ev) && soon;
        // every 30 seconds (half the fastest Data Refresh), so the page is never far behind the server's last refresh
        if (on && !liveTimer) liveTimer = setInterval(showLive, Math.min(30000, (state.refreshMinutes || 1) * 30000));
        if (!on && liveTimer) { clearInterval(liveTimer); liveTimer = null; }
        // the in-play odds saved at each point (60', 80'...) without reloading; a window's odds a few seconds after it
        var saved = ((m && m.snapshots) || []).map(function (x) { return String(x.period); })
          .filter(function (k) { return ['30', 'HT', '60', '80'].indexOf(k) >= 0; });
        if (on) rereadLiveOdds(saved.slice(-1));
        liveMatch = m || null;   // the score, events and stats: which predictions came true
        liveSnaps = ((m && m.snapshots) || []).map(function (x) {   // for the prediction log's bet windows
          return { period: String(x.period), rows: x.rows, xg: x.xg, homeScore: x.homeScore, awayScore: x.awayScore };
        });
        // the refresh bar only while it's being refreshed: followed (not after ■) and live
        showRefreshBar(state, on && m && m.tracked !== false && m.fixture && Live.isLive(m.fixture));
        if (m && m.fixture && window.Commentary) startCommentary();
        if (m && m.fixture) bbcButton(m.fixture);
        if (m && m.fixture && Live.finished(m.fixture)) showHighlights(m.fixture.id);
      });
    }).catch(function (e) {
      ['liveStats', 'checklist', 'players'].forEach(function (id) { $(id).textContent = 'Live Stats unavailable: ' + e.message; });
    });
  }

  F.loadAll().then(function (data) {
    ev = data.matches.find(function (m) { return m.id === matchId; });
    if (!ev) { $('notFound').classList.remove('d-none'); $('header').classList.add('d-none'); return; }
    document.title = ev.homeName + ' v ' + ev.awayName + ' · Sports Betting Assistant';
    $('meta').textContent = ev.comp;
    $('teams').textContent = ev.homeName + ' v ' + ev.awayName;
    // FT / HT / minute as the coloured label; a finished game's score from the saved results (a followed game's live score replaces it)
    if (ev.result) showScore(ev.result, 'FT'); else showScore('', countdown(ev.kickoffAt));
    if (window.GoalAlert && new Date(ev.kickoffAt) > new Date()) GoalAlert.checkStatus(null);   // open before kick-off: KICK-OFF will show
    F.loadTeams(ev.compKey).then(function (teams) {
      teamsCache = teams;
      $('homeLogo').replaceChildren(F.logo(teams, ev.homeName, 56, ev.homeTeamId));
      $('awayLogo').replaceChildren(F.logo(teams, ev.awayName, 56, ev.awayTeamId));
      var ht = F.findTeam(teams, ev.homeName, ev.homeTeamId), at = F.findTeam(teams, ev.awayName, ev.awayTeamId);
      teamIds = [ht && ht.id, at && at.id];   // for the prediction log
      noStats = !ht || !at || ht.id == null || at.id == null;
      MatchStats.render($('stats'), ev, ht, at);
      if (noStats) {
        ['topScorers', 'topFoulers', 'topDefenders', 'discipline'].forEach(function (id) { $(id).replaceChildren(UI.empty('No Data', 'This game\'s teams aren\'t in the saved tables yet: run Refresh Matches on the Football page.')); });
        draw();
      }
      // the live cards name the teams like Form and Goals Profile do (e.g. "Tottenham")
      shortNames = [ht && (ht.shortName || ht.name), at && (at.shortName || at.name)].filter(Boolean);
      Live.setTeamNames([ht && (ht.shortName || ht.name), at && (at.shortName || at.name)]);
      topScorers();
      lineups();   // (what's saved: no API call)
      showLive();
    });
    draw();
    showLive();
    // in-play prices fetched earlier (no API call)
    if (ev.oddsId) F.getJson('/api/odds/cache/events/' + encodeURIComponent(ev.oddsId) + '/live?bookmaker=' + F.bookmaker())
      .then(function (o) { liveOdds = o.points || {}; draw(); }).catch(function () {});
  }).catch(function (e) { $('meta').textContent = 'Could not load: ' + e.message; });

  // the page's state and functions its other scripts use
  Object.defineProperty(M, 'commentaryOpts', { get: function () { return commentaryOpts; }, set: function (x) { commentaryOpts = x; } });
  Object.defineProperty(M, 'confidenceName', { get: function () { return confidenceName; }, set: function (x) { confidenceName = x; } });
  Object.defineProperty(M, 'ev', { get: function () { return ev; }, set: function (x) { ev = x; } });
  Object.defineProperty(M, 'frozenAsked', { get: function () { return frozenAsked; }, set: function (x) { frozenAsked = x; } });
  Object.defineProperty(M, 'frozenBets', { get: function () { return frozenBets; }, set: function (x) { frozenBets = x; } });
  Object.defineProperty(M, 'frozenPred', { get: function () { return frozenPred; }, set: function (x) { frozenPred = x; } });
  Object.defineProperty(M, 'lastBest', { get: function () { return lastBest; }, set: function (x) { lastBest = x; } });
  Object.defineProperty(M, 'liveMatch', { get: function () { return liveMatch; }, set: function (x) { liveMatch = x; } });
  Object.defineProperty(M, 'liveSnaps', { get: function () { return liveSnaps; }, set: function (x) { liveSnaps = x; } });
  Object.defineProperty(M, 'liveView', { get: function () { return liveView; }, set: function (x) { liveView = x; } });
  Object.defineProperty(M, 'matchesRefreshedAt', { get: function () { return matchesRefreshedAt; }, set: function (x) { matchesRefreshedAt = x; } });
  Object.defineProperty(M, 'noStats', { get: function () { return noStats; }, set: function (x) { noStats = x; } });
  Object.defineProperty(M, 'predFrom', { get: function () { return predFrom; }, set: function (x) { predFrom = x; } });
  Object.defineProperty(M, 'predTimer', { get: function () { return predTimer; }, set: function (x) { predTimer = x; } });
  Object.defineProperty(M, 'teamIds', { get: function () { return teamIds; }, set: function (x) { teamIds = x; } });
  Object.defineProperty(M, 'views', { get: function () { return views; }, set: function (x) { views = x; } });
  Object.assign(M, { oddsAt: oddsAt, periodName: periodName, pointOf: pointOf, shortTeam: shortTeam });
})();
