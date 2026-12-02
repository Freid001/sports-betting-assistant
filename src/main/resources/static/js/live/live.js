/**
 * Live Stats (GOAL API): LIVE badges on the Football list and the match page's Live Match card (follow a game,
 * Post-Match for a finished one).
 * The server refreshes ticked games every few minutes while they are being played; pages only read
 * the saved copy (/api/football/live), which costs no API calls.
 */
window.Live = (function () {
  var F = window.Football;
  var el = F.el;

  var timelineHost = null;   // where the timeline buttons go (the match page header); null: in the card
  var checklistHost = null, playersHost = null;
  var picked = null;
  var teamNames = null;   // short names the match page's other cards use (e.g. "Tottenham"), else the match's own
  /** The match page passes the short team names its Form and Goals Profile cards show, so every card names them alike. */
  function setTeamNames(names) { teamNames = names && names[0] && names[1] ? names : null; }
  function namesOf(ev) { return teamNames || [ev.home_team, ev.away_team]; }   // the timeline point picked by hand (kept when the page re-reads the stats every minute)   // their own cards on the match page; null: in the card
  /** The match page puts the Pre-Match / 10' / … / FT buttons in its header, as the page's navigation. */
  function setTimelineHost(node) { timelineHost = node; }
  /** The match page shows the Checklist and the players' shots in cards of their own. */
  function setHosts(h) { checklistHost = h.checklist || null; playersHost = h.players || null; }
  /** Tells the match page whether there's anything for its live cards (none before kick-off or on Pre-Match). */
  function cards(show) { if (window.onLiveCards) window.onLiveCards(show); }
  /** A short grey line in the Checklist and Player cards (Match Not Started, No Live Stats). */
  function hostsSay(text) {
    [checklistHost, playersHost].forEach(function (h) { if (h) h.replaceChildren(el('div', 'text-muted', text)); });
  }

  function yes(v) { return v === true || v === 'true'; }
  function finished(fx) { return /^(FINISH|FT|AET|AFTER_PEN)/i.test(String(fx.status || '')); }
  /**
   * GOAL API still says "live" at 90+ long after the game must have ended (it never marked it finished: Barnsley v
   * Wycombe, 1 Dec, "90+" at 22:12 after a 19:45 kick-off): in the second half (not extra time), 90 minutes or more,
   * and over 2¼ hours since kick-off. Taken as over: its last score as full time; the server stops refreshing it.
   */
  function stuck(fx) {
    if (!fx || !yes(fx.live) || finished(fx)) return false;
    var ko = new Date(fx.kickoff).getTime(), e = parseInt(fx.elapsed, 10);
    var period = String(fx.period || '');
    return /SECOND/i.test(period) && !/EXTRA|PENALT/i.test(period) && e >= 90 && !isNaN(ko) && Date.now() - ko > 2.25 * 3600000;
  }
  /**
   * Being played now, as of a recent refresh. A game GOAL API last saw at 68' isn't live any more once nothing has
   * refreshed it for 20 minutes or it kicked off over 3 hours ago (games nobody follows stop being refreshed).
   */
  function isLive(fx) {
    if (!yes(fx.live) || finished(fx) || stuck(fx)) return false;
    var now = Date.now(), ko = new Date(fx.kickoff).getTime(), seen = new Date(fx.updatedAt).getTime();
    if (!isNaN(ko) && now - ko > 3 * 3600000) return false;
    return isNaN(seen) || now - seen < 20 * 60000;
  }

  /** The live state (ticked games, scores, calls left: no API calls). Asked for twice within 2 seconds (cards drawn
   *  together as the page opens): the one answer. */
  var lastState = null, lastStateAt = 0;
  function getState() {
    if (lastState && Date.now() - lastStateAt < 2000) return lastState;
    lastStateAt = Date.now();
    lastState = F.getJson('/api/football/live').catch(function (e) { lastState = null; throw e; });
    return lastState;
  }

  // ---- a GOAL API game for an Odds API match: the server links both to one game (eventId on each listed game) ----
  function findFor(state, ev) {
    if (!state || !state.fixtures || !ev) return null;
    // ev.id: our game id (the Football page's list); an odds-only match: The Odds API's id
    return state.fixtures.find(function (fx) {
      return fx.gameId != null && String(fx.gameId) === String(ev.id) || fx.eventId != null && fx.eventId === (ev.oddsId || ev.id);
    }) || null;
  }
  function isTracked(state, fx) { return !!(fx && state && state.tracked.indexOf(fx.id) >= 0); }
  /** Monitoring is on while a ticked game hasn't finished. */
  function monitoring(state) {
    return !!state && state.tracked.some(function (id) {
      var fx = state.fixtures.find(function (f) { return f.id === id; });
      return fx && !finished(fx);
    });
  }

  // ---- labels ----
  /** Minute as of the last refresh: 10', 45+2', HT. */
  function minute(fx) {
    var e = parseInt(fx.elapsed, 10);
    if (!isNaN(e)) return e + (fx.extra && parseInt(fx.extra, 10) ? '+' + parseInt(fx.extra, 10) : '') + '\'';
    var m = String(fx.minute || '');
    if (/half/i.test(m) || /^HT$/i.test(m) || /HALF_TIME/i.test(String(fx.period))) return 'HT';
    return m;
  }
  /**
   * Yellow and red cards per side from the live stats rows: { yellow: [h, a], red: [h, a] } (missing: 0), plus
   * penalty: [h, a] when GOAL API sends a penalty count; null without rows.
   */
  function cardCounts(rows) {
    if (!rows || !rows.length) return null;
    var out = { yellow: [0, 0], red: [0, 0] };
    rows.forEach(function (r) {
      var k = r.label === 'Yellow cards' ? 'yellow' : r.label === 'Red cards' ? 'red' : r.label === 'Penalties' ? 'penalty' : null;
      if (k) out[k] = [parseInt(r.home, 10) || 0, parseInt(r.away, 10) || 0];
    });
    return out;
  }
  function score(fx) {
    if (fx.homeScore === null || fx.homeScore === undefined || fx.homeScore === '' || fx.homeScore === 'null') return '';
    return fx.homeScore + '–' + fx.awayScore;
  }
  /** Where the game is: the minute (61', HT) while it's played, FT once it's finished, null before kick-off. */
  function status(fx) {
    if (!fx) return null;
    if (isLive(fx)) return minute(fx);
    if (finished(fx)) return 'FT';
    return null;
  }
  /** LIVE 10' 1–0 / FT 2–1, or null if the game hasn't started. */
  function badge(fx) {
    if (!fx) return null;
    var wrap = el('span', 'd-inline-flex align-items-center gap-1 ms-1');
    if (isLive(fx)) {
      wrap.appendChild(F.statusBadge(minute(fx) === 'HT' ? 'HT' : 'LIVE ' + minute(fx)) || el('span', 'badge rounded-pill status-badge status-live', 'LIVE ' + minute(fx)));
    } else if (finished(fx)) {
      wrap.appendChild(F.statusBadge('FT'));
    } else if (offWord(fx)) {
      wrap.appendChild(el('span', 'badge rounded-pill status-badge text-bg-secondary', offWord(fx).toUpperCase()));
    } else {
      return null;
    }
    if (score(fx)) wrap.appendChild(el('span', 'fw-semibold live-score', score(fx)));
    return wrap;
  }

  /** "Updated 2 minutes ago": the same wording as the Commentary tab's footer (both use agoText). */
  function updatedText(iso) {
    return 'Updated ' + agoText(Date.now() - new Date(iso).getTime());
  }
  /** "just now", "40 seconds ago", "2 minutes ago", "1 hour ago". */
  function agoText(ms) {
    var secs = Math.max(0, Math.round(ms / 1000));
    if (secs < 5) return 'just now';
    if (secs < 60) return secs + ' seconds ago';
    var mins = Math.floor(secs / 60);
    if (mins < 60) return mins === 1 ? '1 minute ago' : mins + ' minutes ago';
    var hours = Math.floor(mins / 60);
    return hours === 1 ? '1 hour ago' : hours + ' hours ago';
  }

  // ---- checklist, phases and the in-play setup (Betting Framework §7) ----
  /** Checklist items we can read from the stats (the 5th, a good price for the time left, is checked in the bookmaker's app). */
  var CHECKS = [['xG (est.)', 'xG (est.)'], ['Dangerous attacks', 'Dangerous attacks'], ['Shots on target', 'Shots on target'], ['Corners', 'Corner pressure']];

  /**
   * Who leads each checklist item, each side's count, the leader (3+ items and more than the other side)
   * and the signal: 'none', 'bet' (3) or 'strong' (4).
   */
  function checklist(rows) {
    var by = {};
    (rows || []).forEach(function (r) { by[r.label] = r; });
    var out = { items: [], home: 0, away: 0 };
    CHECKS.forEach(function (c) {
      var r = by[c[0]];
      if (!r) return;
      var h = parseFloat(r.home), a = parseFloat(r.away);
      var lead = h > a ? 'home' : a > h ? 'away' : null;
      if (lead) out[lead]++;
      out.items.push({ label: c[1], home: r.home, away: r.away, lead: lead });
    });
    out.of = out.items.length;
    out.leader = out.home >= 3 && out.home > out.away ? 'home' : out.away >= 3 && out.away > out.home ? 'away' : null;
    out.signal = !out.leader ? 'none' : out[out.leader] >= 4 ? 'strong' : 'bet';
    return out;
  }

  /** Window key for a live game from its minute (null before kick-off). */
  function windowFor(fx) {
    if (!fx) return null;
    if (finished(fx)) return 'FT';
    if (minute(fx) === 'HT') return 'HT';
    var e = parseInt(fx.elapsed, 10);
    if (isNaN(e) || !isLive(fx)) return null;
    return e < 25 ? 'WATCH' : e < 35 ? '25' : e < 46 ? 'HT' : e < 60 ? '45' : e < 70 ? '60' : e < 80 ? '70' : '80';
  }
  /**
   * The last timeline point a live game has passed (10, 25, HT, 60, 80), or null before 10' or when it's not live.
   * In-play prices fetched now are saved under it, so that point shows them again later.
   */
  function pointFor(fx) {
    if (!fx || !isLive(fx)) return null;
    if (minute(fx) === 'HT') return 'HT';
    var e = parseInt(fx.elapsed, 10);
    if (isNaN(e) || e < 30) return null;   // the first window is 30'
    return e < 45 ? '30' : e < 60 ? 'HT' : e < 80 ? '60' : '80';
  }
  /** Is the checklist leader winning, drawing or losing? (null without a leader or a score) */
  function setup(check, homeScore, awayScore) {
    var h = parseInt(homeScore, 10), a = parseInt(awayScore, 10);
    if (!check.leader || isNaN(h) || isNaN(a)) return null;
    var lead = check.leader === 'home' ? h - a : a - h;
    return lead > 0 ? 'winning' : lead === 0 ? 'drawing' : 'losing';
  }
  function periodLabel(p) { return p === 'PRE' ? 'Pre-Match' : /^\d+$/.test(p) ? p + '\'' : p; }

  // ---- momentum: who's pushing (pressure from attacking actions) ----
  /** Weights per action: more dangerous actions count more. */
  var PRESSURE = { 'Dangerous attacks': 1, 'Shots': 3, 'Shots on target': 5, 'Corners': 2 };
  function num(v) { var n = parseFloat(v); return isNaN(n) ? 0 : n; }
  /** Each side's pressure score and the home share (null if there's nothing to go on). */
  /**
   * Pressure from attacking actions, and the home side's share of it. Each side starts with a few points
   * (MOMENTUM_START), so a handful of actions moves the bar rather than swinging it to 100%: 10-0 shows as 75%.
   */
  var MOMENTUM_START = 5;
  function momentum(rows) {
    var h = 0, a = 0;
    (rows || []).forEach(function (r) {
      var w = PRESSURE[r.label];
      if (w) { h += w * num(r.home); a += w * num(r.away); }
    });
    return h + a > 0 ? { home: h, away: a, homeShare: (h + MOMENTUM_START) / (h + a + 2 * MOMENTUM_START) } : null;
  }
  /** The stats between two points in the match: this snapshot minus the one before (counts only). */
  function since(rows, prevRows) {
    var prev = {};
    (prevRows || []).forEach(function (r) { prev[r.label] = r; });
    return (rows || []).filter(function (r) { return PRESSURE[r.label] && prev[r.label]; }).map(function (r) {
      return { label: r.label, home: String(Math.max(0, num(r.home) - num(prev[r.label].home))),
               away: String(Math.max(0, num(r.away) - num(prev[r.label].away))) };
    });
  }
  /** "Tottenham on top" (60%+), "edging it" (55-60%) or "Even". */
  function momentumLabel(m, names) {
    var hp = Math.round(m.homeShare * 100), top = hp >= 50 ? names[0] : names[1], p = Math.max(hp, 100 - hp);   // as shown
    return p >= 60 ? top + ' on top' : p >= 55 ? top + ' edging it' : 'Even';
  }

  // ---- Live Match Stats card (match page) ----
  /** A game picked with the play button that GOAL API doesn't list yet (it's looked up on match day). */
  function followingFor(state, ev) {
    if (!state || !state.following || !ev) return null;
    return state.following.find(function (w) {
      return w.gameId != null && String(w.gameId) === String(ev.id) || w.eventId != null && w.eventId === (ev.oddsId || ev.id);
    }) || null;
  }
  function tournamentOf(ev) { return String(ev.sport_key || '').replace(/^soccer_/, ''); }

  function renderCard(box, footLeft, state, ev) {
    var fx = findFor(state, ev);
    if (fx && (isTracked(state, fx) || yes(fx.saved))) {
      return F.getJson('/api/football/live/match/' + encodeURIComponent(fx.id)).then(function (m) {
        drawCard(box, footLeft, m, fx, ev, state);
        return m;
      });
    }
    if (followingFor(state, ev)) return waiting(box, footLeft, ev, state);
    return notFollowed(box, footLeft, ev, state);
  }

  /** Follow (on) or stop following this game live, then redraw the card. */
  function follow(box, footLeft, ev, on) {
    return F.sendJson('/api/football/live/follow?eventId=' + encodeURIComponent(ev.id) + '&on=' + on).then(function (state) {
      notify(on ? 'Following ' + ev.home_team + ' v ' + ev.away_team + ' live: its line-ups are saved at kick-off, its stats at 30\', HT, 60\', 80\' and FT.'
                : 'Stopped following ' + ev.home_team + ' v ' + ev.away_team + '.', 'success');
      lastState = Promise.resolve(state); lastStateAt = Date.now();   // the answer is the new state: no stale cached one
      // the page redraws what goes with it at once (its refresh bar stops on ■), not at its next 30-second read
      if (window.onLiveFollowChanged) { window.onLiveFollowChanged(state); return null; }
      return renderCard(box, footLeft, state, ev);
    }).catch(function (e) { notify('Couldn\'t ' + (on ? 'follow' : 'stop following') + ' the game: ' + e.message, 'danger'); });
  }
  /** ▶ follow live / ■ stop following: icon buttons for the timeline before kick-off. */
  function followButton(box, footLeft, ev, on) {
    var btn = el('button', 'btn btn-sm btn-outline-theme', on ? '▶' : '■');
    btn.type = 'button';
    btn.setAttribute('data-follow', on ? 'on' : 'off');
    btn.title = on ? 'Follow live: the stats are refreshed during the game and saved at 30\', HT, 60\', 80\' and FT'
                   : 'Stop following this game';
    btn.onclick = function () { btn.disabled = true; follow(box, footLeft, ev, on); };
    return btn;
  }
  function putTimeline(box, bar) { if (timelineHost) timelineHost.replaceChildren(bar); else box.appendChild(bar); }

  /** Followed before GOAL API lists it: Pre-Match, then the points to come (greyed out) and a stop button. */
  function waiting(box, footLeft, ev, state) {
    cards(false);
    box.replaceChildren(el('div', 'text-muted', 'Match Not Started'));
    hostsSay('Match Not Started');
    footLeft.textContent = '';
    var bar = timeline([], { status: 'SCHEDULED' }, function (snap) { if (window.onLiveView) window.onLiveView(snap); });
    bar.appendChild(followButton(box, footLeft, ev, false));
    putTimeline(box, bar);
    return Promise.resolve(null);
  }

  /**
   * Not followed: before kick-off or while it's being played, Pre-Match and a ▶ button to follow it live (a game in
   * progress is picked up straight away); a game already played offers to load its stats once (Post-Match, 1 to 5 GOAL
   * API calls).
   */
  function notFollowed(box, footLeft, ev, state) {
    var started = new Date(ev.commence_time).getTime() <= Date.now();
    var played = new Date(ev.commence_time).getTime() < Date.now() - 2 * 3600000;
    // played and not loaded: the pre-match cards stay (Pre-Match), with Post-Match beside it to load the game's stats
    cards(started && !(played && tournamentOf(ev) && timelineHost));
    box.replaceChildren(el('div', 'text-muted', started ? 'No Live Stats' : 'Match Not Started'));
    hostsSay(started ? 'No Live Stats' : 'Match Not Started');
    footLeft.textContent = '';
    var tournament = tournamentOf(ev);
    if (!played && tournament && timelineHost) {
      cards(false);   // only Pre-Match to pick (and ▶): the pre-match cards, even once it has kicked off
      var bar = el('div', 'd-flex justify-content-center flex-wrap gap-1 mb-2 live-timeline');
      var pre = el('button', 'btn btn-sm btn-outline-theme active', periodLabel('PRE'));
      pre.type = 'button';
      pre.setAttribute('data-period', 'PRE');
      bar.appendChild(pre);
      bar.appendChild(followButton(box, footLeft, ev, true));
      timelineHost.replaceChildren(bar);
      return Promise.resolve(null);
    }
    if (played && tournament) {
      // not loaded yet: it asks first (the Post-Match Analysis pop-up); once loaded the timeline is Pre-Match, HT, FT
      var btn = postMatchButton(box, footLeft, ev, 'Post-Match Analysis', timelineHost ? '' : ' d-block mx-auto mt-2');
      if (timelineHost) {
        var row = el('div', 'd-flex justify-content-center flex-wrap gap-1 mb-2 live-timeline');
        var preBtn = el('button', 'btn btn-sm btn-outline-theme active', periodLabel('PRE'));
        preBtn.type = 'button';
        preBtn.setAttribute('data-period', 'PRE');
        row.append(preBtn, btn);
        timelineHost.replaceChildren(row);
      } else {
        putTimeline(box, btn);   // where the timeline goes once it's loaded
      }
    } else if (timelineHost) {
      timelineHost.replaceChildren();
    }
    return Promise.resolve(null);
  }

  /**
   * A button that loads a finished game's stats (the Post-Match Analysis pop-up first: GOAL API usage and cost), then
   * redraws the card with them. label: Post-Match Analysis, or FT for a game stopped being followed before full time.
   */
  function postMatchButton(box, footLeft, ev, label, extraClass) {
    var btn = el('button', 'btn btn-sm btn-outline-theme' + (extraClass || ''), label);
    btn.type = 'button';
    btn.setAttribute('data-post-match', '');
    var load = function (choice) {
      btn.disabled = true;
      replay(ev, choice).then(function (m) {
        drawCard(box, footLeft, m, m.fixture, ev);
        replayed.forEach(function (fn) { fn(m); });   // the match page: its commentary, timeline and predictions
        notify('Loaded the stats for ' + ev.home_team + ' v ' + ev.away_team + '.', 'success');
      }).catch(function (e) {
        btn.disabled = false;
        notify('Couldn\'t load the game\'s stats: ' + e.message, 'danger');
      });
    };
    // first a pop-up with the GOAL API usage and what it'll cost (like the Football page's refreshes)
    btn.onclick = function () { confirmPostMatch(ev, function (choice) { load(choice); }); };
    return btn;
  }

  /**
   * Post-Match on a finished game's match page: its stats always (1 call: half time and full time come together),
   * and, ticked, its goals, cards and subs (3: who scored, who was booked) and its commentary (1). The ticks are
   * remembered in this browser.
   */
  var POST_MATCH_PARTS = [
    { key: 'stats', title: 'Stats', text: 'Half-time and full-time: shots, possession, corners and the rest (one call brings both).', calls: 1, always: true },
    { key: 'events', title: 'Goals, cards and subs', text: 'Who scored, who was booked and who came on.', calls: 3 },
    { key: 'commentary', title: 'Commentary', text: 'The running commentary, to read back through the game.', calls: 1 }];
  var POST_MATCH_CALLS = POST_MATCH_PARTS.reduce(function (t, p) { return t + p.calls; }, 0);   // everything ticked
  /** The parts ticked last time ({events, commentary}); both by default. */
  function postMatchChoice() {
    try {
      var c = JSON.parse(localStorage.getItem('postMatchParts') || 'null');
      if (c) return { events: c.events !== false, commentary: c.commentary !== false };
    } catch (e) { /* defaults */ }
    return { events: true, commentary: true };
  }
  /** Stats: 1 call, or 2 when Refresh Matches hasn't saved the result yet (its day's games are read to find it). */
  function statsCalls(ev) { return ev && ev.result ? 1 : 2; }
  function postMatchCost(choice, ev) {
    return POST_MATCH_PARTS.reduce(function (t, p) {
      return t + (p.always ? (p.key === 'stats' ? statsCalls(ev) : p.calls) : choice[p.key] ? p.calls : 0);
    }, 0);
  }

  /**
   * The Post-Match pop-up (the kit's UI.confirm): GOAL API's usage today on top, what it fetches (tick what's wanted)
   * and costs, Cancel and Load; Load runs onYes(choice).
   */
  function confirmPostMatch(ev, onYes) {
    var top = el('div', 'mb-2');
    top.setAttribute('data-pm-usage', '');
    top.appendChild(UI.loading('Checking…'));
    var parts = el('div', 'row g-2');
    parts.setAttribute('data-pm-parts', '');
    var choice = postMatchChoice(), usage = null, tiles = {}, off = {};   // off: turned off in Settings
    // each part as a tick tile, like Settings' Extra Markets: the whole tile ticks, its cost beside its name; Stats is
    // always fetched (ticked, can't be unticked)
    POST_MATCH_PARTS.forEach(function (p) {
      var calls = p.key === 'stats' ? statsCalls(ev) : p.calls;
      var t = F.tickTile({ id: 'pm-' + p.key, title: p.title, always: p.always, checked: !!choice[p.key],
        note: calls === 1 ? '1 call' : calls + ' calls',
        text: p.key === 'stats' && calls > 1
          ? p.text + ' Its result isn\'t saved yet (Refresh Matches since it finished), so 1 more call finds it.' : p.text,
        onChange: function (on) { choice[p.key] = on; drawUsage(); } });
      t.cb.setAttribute('data-pm-' + p.key, '');
      tiles[p.key] = t;
      var col = el('div', 'col-md-4');
      col.appendChild(t.tile);
      parts.appendChild(col);
    });
    var asked = function () {   // what Load asks for: the ticks, less anything off in Settings
      return { events: !!choice.events, commentary: !!choice.commentary && !off.commentary };
    };
    function drawUsage() {
      var cost = postMatchCost(asked(), ev);
      if (!usage) return;
      var u = usage, limit = parseFloat(u.limit), left = parseFloat(u.remaining);
      var reset = u.reset && !isNaN(u.reset) ? new Date(Number(u.reset) * 1000).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', timeZone: 'Europe/London' }) : null;
      top.replaceChildren(F.usage({ api: 'GOAL API', plan: isNaN(limit) ? null : limit > 1000 ? 'Paid' : 'Free',
        used: isNaN(limit) || isNaN(left) ? null : limit - left, limit: isNaN(limit) ? 1000 : limit, unit: 'calls', period: 'today',
        reset: reset, cost: cost, costText: 'Estimated cost: ' + cost + (cost === 1 ? ' call' : ' calls') }));
    }
    // Live Commentary off in Settings: its tile is greyed out and not fetched (the choice kept for when it's back on)
    F.getJson('/api/settings').then(function (s) {
      if (s.liveCommentary !== false || !tiles.commentary) return;
      F.tileOff(tiles.commentary, 'Off in Settings');
      off.commentary = true;
      drawUsage();
    }).catch(function () { /* as ticked */ });
    getState().then(function (state) { usage = state.usage || {}; drawUsage(); })
      .catch(function () { top.replaceChildren(el('div', 'text-muted', 'Couldn\'t check the GOAL API usage.')); });
    return UI.confirm({ title: 'Post-Match Analysis', size: 'lg', top: top, extra: parts, ok: 'Load' }).then(function (yes) {
      if (!yes) return;
      try { localStorage.setItem('postMatchParts', JSON.stringify(choice)); } catch (e) { /* not remembered */ }
      onYes(asked());
    });
  }

  /**
   * Asks before a GOAL API call the user asked for (Fetch Line-ups, Look for Highlights): the kit's UI.confirm with
   * GOAL API's usage today on top and what it costs, what it fetches in a block, Cancel and ok. Resolves true on ok.
   */
  function confirmCalls(o) {
    var top = el('div', 'mb-2');
    top.appendChild(UI.loading('Checking…'));
    getState().then(function (state) {
      var u = state.usage || {}, limit = parseFloat(u.limit), left = parseFloat(u.remaining);
      var reset = u.reset && !isNaN(u.reset) ? new Date(Number(u.reset) * 1000).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', timeZone: 'Europe/London' }) : null;
      top.replaceChildren(F.usage({ api: 'GOAL API', plan: isNaN(limit) ? null : limit > 1000 ? 'Paid' : 'Free',
        used: isNaN(limit) || isNaN(left) ? null : limit - left, limit: isNaN(limit) ? 1000 : limit, unit: 'calls', period: 'today',
        reset: reset, cost: o.calls, costText: 'Estimated cost: ' + o.calls + (o.calls === 1 ? ' call' : ' calls') }));
    }).catch(function () { top.replaceChildren(el('div', 'text-muted', 'Couldn\'t check the GOAL API usage.')); });
    return UI.confirm({ title: o.title, size: 'lg', top: top, block: o.points, ok: o.ok });
  }

  function replay(ev, choice) {
    choice = choice || { events: true, commentary: true };
    return F.sendJson('/api/football/live/replay?eventId=' + encodeURIComponent(ev.id) +
      '&events=' + !!choice.events + '&commentary=' + !!choice.commentary);
  }

  /**
   * A followed (ticked) or saved game. Timeline: Pre-Match, the saved points, LIVE (the latest stats, while it's being
   * played) and the points still to come greyed out. Opens on LIVE, else the latest saved point, else Pre-Match.
   */
  function drawCard(box, footLeft, m, fx, ev) {
    var f = m.fixture || fx, s = m.stats, snaps = m.snapshots || [];
    gameEvents = m.events || [];
    box.replaceChildren();
    box.classList.remove('text-muted');
    // the footer: when these stats were last refreshed ("Updated 2 minutes ago", kept current by the match page)
    footLeft.textContent = '';
    footLeft.removeAttribute('data-updated');
    if (s && s.updatedAt) {
      footLeft.setAttribute('data-updated', s.updatedAt);
      footLeft.textContent = updatedText(s.updatedAt);
    }
    // The score and minute go in the page header (under the competition)
    if (window.onLiveFixture) window.onLiveFixture({ status: status(f), score: score(f), cards: cardCounts(s && s.rows) });
    if (stuck(f) && score(f) && window.onLiveLastScore) window.onLiveLastScore(score(f), 'FT', true);   // never marked finished
    var view = el('div');
    var before = function (snap) { var i = snaps.indexOf(snap); return i > 0 ? snaps[i - 1] : null; };
    var e = parseInt(f.elapsed, 10);
    // LIVE as soon as it kicks off, even before GOAL API has any stats (the first few minutes)
    // stopped following (■) during the game: no LIVE (it isn't refreshed any more), ▶ to follow it again
    var stopped = m.tracked === false;
    // stopped during the game, which is still going (by the clock: its saved copy goes stale once not refreshed)
    var koAt = new Date(f.kickoff || ev.commence_time).getTime();
    var stoppedDuring = stopped && !finished(f) && !isOff(f) && koAt < Date.now() && koAt > Date.now() - 3 * 3600000 &&
      (isLive(f) || !!score(f));
    if (stoppedDuring && score(f) && window.onLiveLastScore) {
      // the score when it was last refreshed, said as such (not refreshed since ■): not a live score
      var at = /HALF_TIME/i.test(String(f.period)) || /half/i.test(String(f.minute)) ? 'HT' : minute(f);
      window.onLiveLastScore(score(f), 'score at ' + (at || F.time(f.updatedAt)) + ', when you stopped following');
    }
    var live = isLive(f) && !stopped ? { period: windowFor(f), point: pointFor(f), live: true,
      label: 'LIVE ' + minute(f), minute: isNaN(e) ? null : e, xg: s && s.xg, rows: (s && s.rows) || [], homeScore: f.homeScore, awayScore: f.awayScore } : null;
    var pick = function (snap) {
      drawView(view, snap, ev, snap.live || snap.period === 'FT' ? s : null, snap.live ? snaps[snaps.length - 1] || null : before(snap));
    };
    // Keep the point picked by hand across the minute-by-minute re-reads; otherwise LIVE, the latest point, Pre-Match
    var chosen = picked === 'LIVE' ? live : picked === 'PRE' ? { period: 'PRE' } :
      snaps.find(function (x) { return x.period === picked; }) || null;
    // Followed after kick-off (▶ pressed during the game): until the first refresh the saved game can still say "not
    // started", so the card shows LIVE as loading (not the pre-match cards) and the page's re-reads fill it in
    var ko = new Date(f.kickoff || ev.commence_time).getTime();
    if (!live && m.tracked && !status(f) && !isOff(f) && ko < Date.now() - 60000 && ko > Date.now() - 3 * 3600000) {
      live = { period: windowFor(f), point: pointFor(f), live: true, loading: true, label: 'LIVE', minute: null, rows: [],
        late: ko < Date.now() - 10 * 60000 };   // 10 minutes on and still not started: a late kick-off?
    }
    var first = chosen || live || snaps[snaps.length - 1] || { period: 'PRE' };
    var bar = timeline(snaps, f, pick, live, first.live ? 'LIVE' : first.period);
    // followed and not over: ■ to stop following, before kick-off or during the game (no more calls for it)
    if (m.tracked && !finished(f)) bar.appendChild(followButton(box, footLeft, ev, false));
    else if (stoppedDuring) bar.appendChild(followButton(box, footLeft, ev, true));
    // stopped following before full time, now finished: FT (greyed) loads its full-time stats (asks first, 1 call)
    else if (stopped && finished(f) && !snaps.some(function (x) { return x.period === 'FT'; }) && tournamentOf(ev)) {
      var ft = postMatchButton(box, footLeft, ev, periodLabel('FT'));
      ft.classList.add('opacity-50');
      ft.title = 'Not saved: you stopped following before full time. Load the full-time stats (GOAL API, asks first)';
      bar.appendChild(ft);
    }
    putTimeline(box, bar);
    // stopped part way (or called off): said above the stats, which stay as they were when it stopped
    var off = offWord(f);
    if (off) {
      var at = parseInt(f.elapsed, 10), sc = score(f);
      box.appendChild(el('div', 'alert alert-secondary py-2 small mb-2', off + (at > 0 ? ' at ' + at + '\'' : '') + (sc ? ' (' + sc + ')' : '') +
        (off === 'Suspended' || off === 'Interrupted' ? ': still checked at each Data Refresh in case it restarts.'
          : off === 'Abandoned' ? ': no more refreshes. How it\'s settled (replayed, result stands) is up to the competition.' : '.')));
    }
    box.appendChild(view);
    pick(first);
  }

  /** Minute each timeline point is reached at (HT just after 45'). */
  var POINT_MINUTE = { '10': 10, '25': 25, '30': 30, HT: 45.5, '60': 60, '80': 80, FT: Infinity };
  /** Is this point still to come (it can still be saved)? Before kick-off they all are. */
  function ahead(p, fx) {
    if (!fx || finished(fx) || isOff(fx)) return false;
    if (!isLive(fx)) return !status(fx) && !fx.homeScore;   // not started yet
    var now = minute(fx) === 'HT' ? 45.5 : parseInt(fx.elapsed, 10);
    return isNaN(now) || now < POINT_MINUTE[p];
  }
  function isOff(fx) { return /CANCEL|POSTPON|ABANDON|SUSPEND|INTERRUPT/i.test(String(fx.status || '')); }
  /** Abandoned / Suspended / Postponed / Cancelled / Interrupted, or null. */
  function offWord(fx) {
    var m = /CANCEL|POSTPON|ABANDON|SUSPEND|INTERRUPT/i.exec(String((fx && fx.status) || ''));
    return m ? { CANCEL: 'Cancelled', POSTPON: 'Postponed', ABANDON: 'Abandoned', SUSPEND: 'Suspended', INTERRUPT: 'Interrupted' }[m[0].toUpperCase()] : null;
  }
  /**
   * Buttons for the points in the match. Saved ones can be clicked; points still to come are greyed out until
   * they're saved; points that were missed (and can't be fetched afterwards) are hidden. live: the latest stats of a
   * game being played, as a LIVE button where the game is now. The active one: LIVE, else the latest saved point.
   */
  function timeline(snaps, fx, onPick, live, current) {
    var by = {};
    snaps.forEach(function (sn) { by[sn.period] = sn; });
    var bar = el('div', 'd-flex justify-content-center flex-wrap gap-1 mb-2 live-timeline');
    var buttons = [];
    by.PRE = { period: 'PRE' };   // before kick-off: always there (the pre-match Best Bets)
    function add(btn, snap) {
      btn.type = 'button';
      if (snap) {
        btn.onclick = function () {
          buttons.forEach(function (x) { x.classList.remove('active'); });
          btn.classList.add('active');
          picked = btn.getAttribute('data-period');
          onPick(snap);
        };
      }
      buttons.push(btn);
      bar.appendChild(btn);
    }
    // Only the points reached so far: each appears (30', HT, 60'...) as the game gets there, with LIVE after them
    ['PRE', '30', 'HT', '60', '80', 'FT'].forEach(function (p) {
      if (!by[p]) return;   // not reached yet, or missed (the API has no stats for past points in a game)
      var btn = el('button', 'btn btn-sm btn-outline-theme', periodLabel(p));
      btn.setAttribute('data-period', p);
      add(btn, by[p]);
    });
    if (live) addLive();
    function addLive() {
      var b = el('button', 'btn btn-sm btn-outline-theme', live.label);   // the theme colour, like the other points
      b.setAttribute('data-period', 'LIVE');
      b.title = 'The latest stats (refreshed every few minutes)';
      add(b, live);
    }
    current = current || (live ? 'LIVE' : snaps.length ? snaps[snaps.length - 1].period : 'PRE');
    buttons.forEach(function (x) { if (x.getAttribute('data-period') === current) x.classList.add('active'); });
    return bar;
  }

  /** One point in the match: score, window, checklist, stats table and (live or full time) shooters. */
  function drawView(view, snap, ev, full, prev) {
    view.replaceChildren();
    if (snap.period === 'PRE') {
      view.appendChild(el('div', 'text-muted', 'Match Not Started'));
      hostsSay('Match Not Started');
      cards(false);
      if (window.onLiveView) window.onLiveView(snap);
      return;
    }
    if (snap.live && !(snap.rows && snap.rows.length)) {   // kicked off, but no stats from GOAL API yet
      view.appendChild(el('div', 'text-muted', snap.late
        ? 'Past the kick-off time, but GOAL API hasn\'t marked it started yet (a late kick-off?). Checked at each Data Refresh.'
        : snap.loading
        ? 'Loading the live stats from GOAL API… (it can take a minute or two after kick-off)'
        : 'Kicked off · no stats from GOAL API yet (they usually appear a few minutes in).'));
      hostsSay('No Live Stats yet');
      cards(true);   // the live cards from kick-off (Team Profile has nothing to say once it has started)
      if (window.onLiveView) window.onLiveView(snap);
      return;
    }
    cards(true);
    var mo = momentumBox(snap, prev, ev);
    if (mo) view.appendChild(mo);
    var check = checklist(snap.rows);
    if (checklistHost) {
      checklistHost.replaceChildren(check.of ? checklistBox(check, ev, false) : el('div', 'text-muted', 'No Checklist'));
    } else if (check.of) {
      view.appendChild(checklistBox(check, ev, true));
    }
    view.appendChild(statsTable(snap.rows, ev));
    // Timeline: the events up to this point (only built while a game is followed live, refresh by refresh)
    var upTo = eventsUpTo(gameEvents, snap);
    if (playersHost) {
      playersHost.replaceChildren(upTo.length ? timelineBox(upTo, ev) : el('div', 'text-muted', gameEvents.length
        ? 'Nothing yet: goals, shots, cards, substitutions and penalties show here as they happen.'
        : 'No timeline for this game: it\'s built while a game is followed live, so start following before kick-off.'));
    } else if (upTo.length) {
      view.appendChild(timelineBox(upTo, ev));
    } else if (full) {   // a game with no timeline: who had shots
      var shots = shooters(full, true, ev);
      if (shots.childNodes.length) view.appendChild(shots);
    }
    if (window.onLiveView) window.onLiveView(snap);   // the match page's Best Bets switch to this point in the match
  }

  /** Momentum bars: the match so far, and since the previous point in the timeline (who's on top right now). */
  function momentumBox(snap, prev, ev) {
    var names = namesOf(ev);
    var all = momentum(snap.rows);
    if (!all) return null;
    var box = el('div', 'live-momentum mb-3');
    // One bar: who's on top right now, i.e. since the previous point (the whole match when there's none before)
    var recent = prev ? momentum(since(snap.rows, prev.rows)) : null;
    box.appendChild(recent ? momentumBar('Since ' + periodLabel(prev.period), recent, names) : momentumBar('Match so far', all, names));
    var tipText = 'Pressure from attacking actions: dangerous attacks x1, shots x3, shots on target x5, corners x2.';
    box.setAttribute('data-bs-toggle', 'tooltip');
    box.setAttribute('data-bs-title', tipText);
    return box;
  }
  function momentumBar(title, m, names) {
    var hp = Math.round(m.homeShare * 100);
    var row = el('div', 'mb-1');
    var top = el('div', 'd-flex justify-content-between small');
    top.appendChild(el('span', 'fw-semibold', hp + '%'));
    // just who's on top, easy to read; what it covers (since HT, the match so far) on hover
    var what = el('span', 'text-muted', momentumLabel(m, names));
    what.title = title;
    top.appendChild(what);
    top.appendChild(el('span', 'fw-semibold', (100 - hp) + '%'));
    row.appendChild(top);
    var bar = el('div', 'progress momentum-bar');
    var h = el('div', 'progress-bar momentum-home'), a = el('div', 'progress-bar momentum-away');
    h.style.width = hp + '%';
    a.style.width = (100 - hp) + '%';
    bar.appendChild(h); bar.appendChild(a);
    row.appendChild(bar);
    return row;
  }

  function checklistBox(check, ev, titled) {
    // In the stats card: a section title like Momentum; in its own card the card header is the title
    var box = el('div', 'live-checklist' + (titled ? ' mb-3' : ''));
    if (titled) box.appendChild(el('div', 'section-label', 'Checklist'));
    var head = el('div', 'd-flex justify-content-between fw-semibold border-bottom pb-1 mb-1');
    head.appendChild(el('span', 'text-nowrap', namesOf(ev)[0] + ' ' + check.home + '/' + check.of));
    head.appendChild(el('span', 'text-nowrap', check.away + '/' + check.of + ' ' + namesOf(ev)[1]));
    box.appendChild(head);
    check.items.forEach(function (it) {
      var row = el('div', 'd-flex justify-content-between py-1');
      // the side that leads an item: green tick and number
      row.appendChild(el('span', it.lead === 'home' ? 'fw-semibold text-good' : 'text-muted', (it.lead === 'home' ? '✓ ' : '') + it.home));
      row.appendChild(el('span', 'text-muted', it.label));
      row.appendChild(el('span', it.lead === 'away' ? 'fw-semibold text-good' : 'text-muted', it.away + (it.lead === 'away' ? ' ✓' : '')));
      box.appendChild(row);
    });
    return box;
  }

  function statsTable(rows, ev) {
    var table = el('table', 'table table-sm align-middle mb-2 stats-table');
    // the two number columns the same width, so the stat names sit in the middle (with room for "Shots inside box"
    // on one line); the team names in one header cell across the table, so a long name doesn't squeeze anything
    table.style.tableLayout = 'fixed';
    var cols = el('colgroup');
    ['22%', '56%', '22%'].forEach(function (wd) { var c = el('col'); c.style.width = wd; cols.appendChild(c); });
    table.appendChild(cols);
    var thead = el('thead'), hr = el('tr', 'text-muted');
    var th = el('th');
    th.colSpan = 3;
    var names = el('div', 'd-flex justify-content-between gap-2');
    names.appendChild(el('span', 'text-truncate', namesOf(ev)[0]));
    names.appendChild(el('span', 'text-truncate text-end', namesOf(ev)[1]));
    th.appendChild(names);
    hr.appendChild(th);
    thead.appendChild(hr); table.appendChild(thead);
    var tb = el('tbody');
    (rows || []).forEach(function (r) {
      var h = parseFloat(r.home), a = parseFloat(r.away);
      var tr = el('tr');
      tr.appendChild(el('td', 'text-start' + (h > a ? ' fw-semibold' : ''), r.home));
      var lab = el('td', 'text-center text-muted', r.label);
      if (r.label === 'xG (est.)') {
        lab.setAttribute('data-bs-toggle', 'tooltip');
        lab.setAttribute('data-bs-title', 'Estimated from shots: 0.12 per shot inside the box, 0.035 per shot outside, 0.76 per penalty. GOAL API has no real xG.');
        lab.style.cursor = 'help';
      }
      tr.appendChild(lab);
      tr.appendChild(el('td', 'text-end' + (a > h ? ' fw-semibold' : ''), r.away));
      tb.appendChild(tr);
    });
    table.appendChild(tb);
    return table;
  }

  var gameEvents = [];   // the followed game's timeline from the server (goals, cards, shots on target...)

  /** The events up to a point in the match: all for LIVE and FT, the first half for HT, up to the minute for 10'...80'. */
  function eventsUpTo(events, snap) {
    if (!events || !events.length || !snap || snap.period === 'PRE') return [];
    if (snap.live || snap.period === 'FT') return events.slice();
    if (snap.period === 'HT') return events.filter(function (e) { return e.half === 1; });
    var p = parseInt(snap.period, 10);
    if (isNaN(p)) return events.slice();
    return events.filter(function (e) {
      return e.kind !== 'ft' && (p <= 45 ? e.half === 1 && e.elapsed <= p : e.half === 1 || e.elapsed <= p);
    });
  }

  // Each event's tag: text, colour (Bootstrap badge classes) and what it means (hover)
  // Solid = changed the game (goal, card, sub, penalty); outline = a chance or set piece; faint = general play;
  // the match's phases all dark grey
  var OUTLINE = 'bg-transparent border ';
  var EVENT_TAGS = {
    goal:     ['GOAL',    'text-bg-success', 'Goal'],
    penalty:  ['PEN',     'tl-pen', 'Penalty'],
    yellow:   ['YELLOW',  'text-bg-warning', 'Yellow card'],
    red:      ['RED',     'text-bg-danger', 'Red card'],
    sub:      ['SUB',     'text-bg-info', 'Substitution: the player on, for the player off'],
    shot:     ['SOT',     OUTLINE + 'border-success text-success', 'Shot on target'],
    miss:     ['SHOT',    OUTLINE + 'text-secondary', 'Shot off target or blocked'],
    save:     ['SAVE',    OUTLINE + 'border-primary text-primary', 'Save by this team\'s keeper'],
    danger:   ['DANGER',  OUTLINE + 'border-danger text-danger', 'Dangerous attack (GOAL API\'s commentary: some, not all)'],
    corner:   ['CORNER',  OUTLINE + 'text-secondary', 'Corner (GOAL API has no player for it)'],
    freekick: ['FK',      OUTLINE + 'text-secondary', 'Free kick won (GOAL API\'s commentary: some, not all)'],
    offside:  ['OFFSIDE', OUTLINE + 'text-secondary', 'Offside (GOAL API has no player for it)'],
    goalkick: ['GK',      OUTLINE + 'text-secondary', 'Goal kick (GOAL API\'s commentary: some, not all)'],
    attack:   ['ATTACK',  'bg-transparent text-body-tertiary fw-normal', 'Attack (GOAL API\'s commentary: some, not all)'],
    kickoff:  ['KO',      'text-bg-secondary', 'Kick-off'],
    ht:       ['HT',      'text-bg-secondary', 'Half time'],
    second:   ['2H',      'text-bg-secondary', 'Second half'],
    ft:       ['FT',      'text-bg-secondary', 'Full time']
  };
  /**
   * Timeline: newest at the top, one row per event: Time | Event (GOAL, SOT, SHOT, YELLOW...) | Team | Player.
   * Goals show the new score; HT and FT the score then. Cards and penalties have no player (GOAL API only counts them).
   */
  /** The small stuff (grey): hidden when the Timeline is set to Key events. */
  var MINOR = ['shot', 'miss', 'save', 'corner', 'offside', 'freekick', 'danger', 'attack', 'goalkick'];
  /** Commentary too thin to tell anything (in possession): no longer saved; older games' are hidden. */
  var DROPPED = ['possession'];
  var timelineKeyOnly = false;
  try { timelineKeyOnly = localStorage.getItem('timelineKeyOnly') === '1'; } catch (e) { /* All */ }
  /**
   * Where an event goes in the Timeline: its minute, except half time after every first-half event (stoppage time
   * included) and full time after everything (a 90+3' substitution came before FT, not after it).
   */
  function orderOf(e) {
    if (e.kind === 'ft') return 1e9;
    if (e.kind === 'ht') return 199998;
    return (e.order || 0) + (e.sec != null ? e.sec / 100 : 0.6);   // within a minute, by the second (no seconds: last)
  }
  function timelineBox(events, ev) {
    var names = namesOf(ev);
    var table = el('table', 'table table-sm align-middle mb-0 event-timeline');
    var hr = el('tr');
    [['Time', 'text-nowrap'], ['Event', ''], ['Team', ''], ['Player', 'w-50']].forEach(function (h) { hr.appendChild(el('th', h[1], h[0])); });
    var thead = el('thead'); thead.appendChild(hr); table.appendChild(thead);
    var tb = el('tbody');
    // newest first; events in the same minute in reverse too (the later one in the list happened after: yellow, then red)
    events.filter(function (e) { return DROPPED.indexOf(e.kind) < 0; }).map(function (e, i) { return { e: e, i: i }; })
      .sort(function (a, b) { return orderOf(b.e) - orderOf(a.e) || b.i - a.i; })
      .map(function (x) { return x.e; }).forEach(function (e) {
      var tag = EVENT_TAGS[e.kind] || [String(e.kind).toUpperCase(), 'text-bg-secondary', ''];
      var minor = MINOR.indexOf(e.kind) >= 0;   // the small stuff in grey
      var tr = el('tr', minor ? 'text-muted tl-minor' : e.kind === 'goal' ? 'fw-semibold' : '');
      var time = el('td', 'text-nowrap', e.clock || e.minute || '');   // the exact time where GOAL API gives it (53:09)
      if (e.clock) time.title = 'Match minute ' + e.minute;
      tr.appendChild(time);
      var badge = el('span', 'badge ' + tag[1], tag[0]);
      badge.title = tag[2];
      var what = el('td', 'text-nowrap'); what.appendChild(badge);
      if (e.score && ['goal', 'ht', 'ft'].indexOf(e.kind) >= 0) what.appendChild(el('span', 'ms-1', e.score));
      tr.appendChild(what);
      var team = e.side === 'home' ? names[0] : e.side === 'away' ? names[1] : '';
      if (['ht', 'second', 'ft'].indexOf(e.kind) >= 0) {   // who's winning then, or Draw
        var sc = /(\d+)\s*[–-]\s*(\d+)/.exec(e.score || '');
        if (sc) team = +sc[1] > +sc[2] ? names[0] : +sc[2] > +sc[1] ? names[1] : 'Draw';
      }
      tr.appendChild(el('td', 'text-nowrap', team));
      var who = el('td');
      who.appendChild(document.createTextNode(e.player || (e.kind === 'goal' ? 'Scorer not known yet' : '-')));
      // (pen), (for D. Welbeck); "commentary" just marks where it came from, no note
      if (e.info && e.info !== 'commentary') who.appendChild(el('span', 'ms-1 text-muted fw-normal', /^penalty$/i.test(e.info) ? '(pen)' : '(' + e.info + ')'));
      if (e.assist) who.appendChild(el('div', 'small text-muted fw-normal', 'Assist: ' + e.assist));
      tr.appendChild(who);
      tb.appendChild(tr);
    });
    table.appendChild(tb);
    // All / Key events (goals, cards, subs, penalties, kick-off, HT, FT): the choice is remembered
    var box = el('div', timelineKeyOnly ? 'tl-key-only' : '');
    if (document.head && !document.getElementById('tl-style')) {
      var css = el('style'); css.id = 'tl-style';
      css.textContent = '.tl-key-only .tl-minor { display: none; } .tl-pen { background: #6f42c1; color: #fff; }';
      document.head.appendChild(css);
    }
    // the card's header has a place for the tabs (like the other cards' tabs); else above the table
    var host = document.getElementById && document.getElementById('timelineFilter');
    var pick = host ? el('ul', 'nav nav-pills small') : el('div', 'btn-group btn-group-sm mb-2');
    [['All', false], ['Key events', true]].forEach(function (o) {
      var b = el('button', (host ? 'nav-link py-0 px-2' : 'btn btn-outline-theme') + (o[1] === timelineKeyOnly ? ' active' : ''), o[0]);
      b.type = 'button';
      b.onclick = function () {
        timelineKeyOnly = o[1];
        try { localStorage.setItem('timelineKeyOnly', o[1] ? '1' : '0'); } catch (e) { /* this page only */ }
        box.classList.toggle('tl-key-only', o[1]);
        pick.querySelectorAll('button').forEach(function (x) { x.classList.toggle('active', x === b); });
      };
      if (host) { var li = el('li', 'nav-item'); li.appendChild(b); pick.appendChild(li); } else pick.appendChild(b);
    });
    if (host) { host.replaceChildren(pick); box.appendChild(table); } else box.append(pick, table);
    return box;
  }

  /** Players with shots on target (live, or full time). */
  /**
   * Players with shots: shots on target (shots) and ⚽ per goal, in the same home | away table as the stats
   * (home players on the left, away on the right).
   */
  function shooters(s, titled, ev) {
    var wrap = el('div');
    // the top 5 a side (the server keeps everyone with a shot, for the player pop-ups)
    var hp = (s.homePlayers || []).slice(0, 5), ap = (s.awayPlayers || []).slice(0, 5);
    if (!hp.length && !ap.length) return wrap;
    if (titled) wrap.appendChild(el('div', 'section-label', 'Shots on target (shots)'));
    var table = el('table', 'table table-sm align-middle mb-0 stats-table');
    var thead = el('thead'), hr = el('tr');
    hr.appendChild(el('th', 'text-start text-nowrap w-50', namesOf(ev)[0]));
    hr.appendChild(el('th', 'text-end text-nowrap w-50', namesOf(ev)[1]));
    thead.appendChild(hr); table.appendChild(thead);
    var tb = el('tbody');
    var line = function (p) { return p ? p.name + ' ' + p.onTarget + ' (' + p.shots + ')' + (p.goals > 0 ? ' ⚽'.repeat(Math.min(p.goals, 3)) : '') : ''; };
    for (var i = 0; i < Math.max(hp.length, ap.length); i++) {
      var tr = el('tr');
      tr.appendChild(el('td', 'text-start', line(hp[i]) || (i === 0 ? '–' : '')));
      tr.appendChild(el('td', 'text-end', line(ap[i]) || (i === 0 ? '–' : '')));
      tb.appendChild(tr);
    }
    table.appendChild(tb);
    wrap.appendChild(table);
    return wrap;
  }

  /** Called with the game once Post-Match Analysis has loaded it (the page shows the rest without a reload). */
  var replayed = [];
  function onReplayed(fn) { replayed.push(fn); }

  return { onReplayed: onReplayed, getState: getState, findFor: findFor, isTracked: isTracked, monitoring: monitoring, isLive: isLive,
           finished: finished, stuck: stuck, offWord: offWord, followingFor: followingFor, badge: badge, status: status, setTimelineHost: setTimelineHost, setHosts: setHosts, setTeamNames: setTeamNames, score: score, cardCounts: cardCounts, renderCard: renderCard,
           checklist: checklist, eventsUpTo: eventsUpTo, timelineBox: timelineBox, windowFor: windowFor, pointFor: pointFor, setup: setup, momentum: momentum, since: since,
           momentumLabel: momentumLabel, updatedText: updatedText, agoText: agoText, POST_MATCH_CALLS: POST_MATCH_CALLS, confirmCalls: confirmCalls };
})();
