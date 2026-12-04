// The followed game's events on the match page (goals, cards, shots, corners...) up to a point in the match, as
// tagged rows, and the Shots on Target table. Loaded before live.js, which uses them.
window.LiveEvents = (function () {
  var F = window.Football;
  var el = F.el;

  /** The teams' names as the match page shows them (Live's short names once it has them). */
  function namesOf(ev) {
    return window.Live && window.Live.namesOf ? window.Live.namesOf(ev) : [ev.homeName, ev.awayName];
  }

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

  return { eventsUpTo: eventsUpTo, timelineBox: timelineBox, shooters: shooters };
})();
