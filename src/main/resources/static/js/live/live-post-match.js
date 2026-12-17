// Post-Match Analysis for a finished game: what it can load (stats, goals and cards, commentary), Steward's price of
// each (the page knows none), the pop-up that asks first, and loading it. Loaded before live.js, which shows the button.
window.LivePostMatch = (function () {
  var F = window.Football;
  var el = F.el;

  /**
   * Post-Match on a finished game's match page: its stats always (half time and full time come together), and,
   * ticked, its goals, cards and subs and its commentary. Each part is a Steward action that prices it; the whole is
   * the post-match action with what's ticked. The ticks are remembered in this browser.
   */
  var POST_MATCH_PARTS = [
    { key: 'stats', action: 'post-match-stats', title: 'Stats', text: 'Half-time and full-time: shots, possession, corners and the rest (one call brings both).', always: true },
    { key: 'events', action: 'post-match-events', title: 'Goals, cards and subs', text: 'Who scored, who was booked and who came on.' },
    { key: 'commentary', action: 'post-match-commentary', title: 'Commentary', text: 'The running commentary, to read back through the game.' }];
  /** The parts ticked last time ({events, commentary}); both by default. */
  function postMatchChoice() {
    try {
      var c = JSON.parse(localStorage.getItem('postMatchParts') || 'null');
      if (c) return { events: c.events !== false, commentary: c.commentary !== false };
    } catch (e) { /* defaults */ }
    return { events: true, commentary: true };
  }
  /** Whether its stats need the game found first: Refresh Matches hasn't saved its result yet (its day's games are read). */
  function lookup(ev) { return !(ev && ev.result); }
  /** The post-match action's fields for these ticks, as a query: what Steward prices (lookup, events, commentary). */
  function postMatchFields(choice, ev) {
    return 'lookup=' + lookup(ev) + '&events=' + !!choice.events + '&commentary=' + !!choice.commentary;
  }

  /**
   * GOAL API's usage box for work about to run, from Steward's offer (/api/allowances/actions/{action}/confirmation?{fields};
   * no API call): what's used and remaining, when it starts again, and Steward's cost line ("Estimated cost: 6 calls"),
   * with why it would ask when it doesn't fit or crosses a line. Drawn into top. query: the action's fields, if any.
   */
  var asking = 0;
  function stewardUsage(top, action, query) {
    var mine = ++asking;
    return F.getJson('/api/allowances/actions/' + encodeURIComponent(action) + '/confirmation' + (query ? '?' + query : '')).then(function (o) {
      if (mine !== asking) return;   // a newer tick asked since
      var u = o.usage || {}, all = (o.choices || []).filter(function (c) { return c.kind === 'ALL'; })[0];
      var line = String(all ? all.text : (o.why || '').split(' needed')[0]).split(' · ')[0].replace(/^about /, '~');
      var reset = u.resetsAt ? new Date(u.resetsAt).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', timeZone: 'Europe/London' }) : null;
      top.replaceChildren(F.usage({ api: u.label || 'GOAL API', plan: u.limit > 1000 ? 'Paid' : 'Free',
        used: u.limit - u.remaining, limit: u.limit, unit: u.unit || 'calls', period: 'today',
        reset: reset, cost: all ? all.cost : 0, costText: 'Estimated cost: ' + line }));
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
      var t = F.tickTile({ id: 'pm-' + p.key, title: p.title, always: p.always, checked: !!choice[p.key], note: '…',
        text: p.key === 'stats' && lookup(ev)
          ? p.text + ' Its result isn\'t saved yet (Refresh Matches since it finished), so 1 more call finds it.' : p.text,
        onChange: function (on) { choice[p.key] = on; drawUsage(); } });
      // Steward's price of this part (the stats with the look-up when it's needed)
      F.getJson('/api/allowances/actions/' + p.action + '/price' + (p.key === 'stats' ? '?lookup=' + lookup(ev) : ''))
        .then(function (pr) { t.note.textContent = pr.text; }, function () { t.note.textContent = '–'; });
      t.cb.setAttribute('data-pm-' + p.key, '');
      tiles[p.key] = t;
      var col = el('div', 'col-md-4');
      col.appendChild(t.tile);
      parts.appendChild(col);
    });
    var asked = function () {   // what Load asks for: the ticks, less anything off in Settings
      return { events: !!choice.events, commentary: !!choice.commentary && !off.commentary };
    };
    function drawUsage() { return stewardUsage(top, 'post-match', postMatchFields(asked(), ev)); }   // Steward's numbers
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
    stewardUsage(top, o.action, o.fields);   // o.action: the Steward action it runs (e.g. "highlights"); o.fields: its fields, if any
    return UI.confirm({ title: o.title, size: 'lg', top: top, block: o.points, ok: o.ok });
  }

  function replay(ev, choice) {
    choice = choice || { events: true, commentary: true };
    return F.sendJson('/api/football/live/replay?eventId=' + encodeURIComponent(ev.id) +
      '&events=' + !!choice.events + '&commentary=' + !!choice.commentary);
  }

  /** What Post-Match would load with the ticks remembered, as the post-match action's fields (Show API Costs prices them). */
  function postMatchBadge(btn, ev) {
    var c = postMatchChoice();
    btn.setAttribute('data-action', 'post-match');
    btn.setAttribute('data-field-lookup', String(lookup(ev)));
    btn.setAttribute('data-field-events', String(!!c.events));
    btn.setAttribute('data-field-commentary', String(!!c.commentary));
  }

  return { postMatchBadge: postMatchBadge, confirmPostMatch: confirmPostMatch, confirmCalls: confirmCalls, replay: replay };
})();
