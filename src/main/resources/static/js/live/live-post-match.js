// Post-Match Analysis for a finished game: what it can load (stats, goals and cards, commentary), what that costs in
// GOAL API calls, the pop-up that asks first, and loading it. Loaded before live.js, which shows the button.
window.LivePostMatch = (function () {
  var F = window.Football;
  var el = F.el;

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
    window.Live.getState().then(function (state) { usage = state.usage || {}; drawUsage(); })
      .catch(function () { top.replaceChildren(el('div', 'text-muted', 'Couldn\'t check the GOAL API usage.')); });
    // no odds: the time to bet has gone, so none are fetched; the page shows the ones saved before and during the game
    var extra = el('div');
    var noOdds = el('div', 'small text-muted mt-2', 'No odds fetched: the match page shows its pre-match odds and any ' +
      'bet-window odds (30\', HT, 60\', 80\') saved while it was followed.');
    noOdds.setAttribute('data-pm-no-odds', '');
    extra.append(parts, noOdds);
    return UI.confirm({ title: 'Post-Match Analysis', size: 'lg', top: top, extra: extra, ok: 'Load' }).then(function (yes) {
      if (!yes) return;
      try { localStorage.setItem('postMatchParts', JSON.stringify(choice)); } catch (e) { /* not remembered */ }
      onYes(asked());
    });
  }

  /**
   * Asks before a GOAL API call the user asked for (Look for Highlights): the kit's UI.confirm with
   * GOAL API's usage today on top and what it costs, what it fetches in a block, Cancel and ok. Resolves true on ok.
   */
  function confirmCalls(o) {
    var top = el('div', 'mb-2');
    top.appendChild(UI.loading('Checking…'));
    window.Live.getState().then(function (state) {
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

  return { POST_MATCH_CALLS: POST_MATCH_CALLS, confirmPostMatch: confirmPostMatch, confirmCalls: confirmCalls, replay: replay };
})();
