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
   * GOAL API's usage box for work about to run, from Steward's offer (/api/allowances/actions/{action}/confirmation?units=; no API
   * call): what's used and remaining, when it starts again, and Steward's cost line ("Estimated cost: 6 calls"), with why it
   * would ask when it doesn't fit or crosses a line. Drawn into top.
   */
  var asking = 0;
  function stewardUsage(top, action, units) {
    var mine = ++asking;
    return F.getJson('/api/allowances/actions/' + encodeURIComponent(action) + '/confirmation?units=' + units).then(function (o) {
      if (mine !== asking) return;   // a newer tick asked since
      var u = o.usage || {}, all = (o.choices || []).filter(function (c) { return c.kind === 'ALL'; })[0];
      var line = String(all ? all.text : (o.why || '').split(' needed')[0]).split(' · ')[0].replace(/^about /, '~');
      var reset = u.resetsAt ? new Date(u.resetsAt).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', timeZone: 'Europe/London' }) : null;
      top.replaceChildren(F.usage({ api: u.label || 'GOAL API', plan: u.limit > 1000 ? 'Paid' : 'Free',
        used: u.limit - u.remaining, limit: u.limit, unit: u.unit || 'calls', period: 'today',
        reset: reset, cost: all ? all.cost : units, costText: 'Estimated cost: ' + line }));
      if (o.ask && o.why) top.appendChild(el('div', 'small text-warning-emphasis mt-1', o.why));
    }).catch(function () { top.replaceChildren(el('div', 'text-muted', 'Couldn\'t check the GOAL API usage.')); });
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
    var choice = postMatchChoice(), tiles = {}, off = {};   // off: turned off in Settings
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
    function drawUsage() { return stewardUsage(top, 'post-match', postMatchCost(asked(), ev)); }   // Steward's numbers
    // Live Commentary off in Settings: its tile is greyed out and not fetched (the choice kept for when it's back on)
    F.getJson('/api/settings').then(function (s) {
      if (s.liveCommentary !== false || !tiles.commentary) return;
      F.tileOff(tiles.commentary, 'Off in Settings');
      off.commentary = true;
      drawUsage();
    }).catch(function () { /* as ticked */ });
    drawUsage();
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
    stewardUsage(top, o.action, o.calls);   // o.action: the Steward action it runs (e.g. "highlights")
    return UI.confirm({ title: o.title, size: 'lg', top: top, block: o.points, ok: o.ok });
  }

  function replay(ev, choice) {
    choice = choice || { events: true, commentary: true };
    return F.sendJson('/api/football/live/replay?eventId=' + encodeURIComponent(ev.id) +
      '&events=' + !!choice.events + '&commentary=' + !!choice.commentary);
  }

  /** What Post-Match would load with the ticks remembered: its calls (the units Steward prices). */
  function postMatchUnits(ev) { return postMatchCost(postMatchChoice(), ev); }

  return { POST_MATCH_CALLS: POST_MATCH_CALLS, postMatchUnits: postMatchUnits, confirmPostMatch: confirmPostMatch, confirmCalls: confirmCalls, replay: replay };
})();
