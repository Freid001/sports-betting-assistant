// Reading a live game: the Betting Framework's in-play checklist (§7), the bet windows (30', HT, 60', 80'), the
// in-play setup, and momentum (who's pushing), with their boxes and the stats table (given the two team names as the
// card shows them). Loaded before live.js, which uses them.
window.LiveReading = (function () {
  var F = window.Football;
  var el = F.el;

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
    if (window.Live.finished(fx)) return 'FT';
    if (window.Live.minute(fx) === 'HT') return 'HT';
    var e = parseInt(fx.elapsed, 10);
    if (isNaN(e) || !window.Live.isLive(fx)) return null;
    return e < 25 ? 'WATCH' : e < 35 ? '25' : e < 46 ? 'HT' : e < 60 ? '45' : e < 70 ? '60' : e < 80 ? '70' : '80';
  }
  /**
   * The last timeline point a live game has passed (10, 25, HT, 60, 80), or null before 10' or when it's not live.
   * In-play prices fetched now are saved under it, so that point shows them again later.
   */
  function pointFor(fx) {
    if (!fx || !window.Live.isLive(fx)) return null;
    if (window.Live.minute(fx) === 'HT') return 'HT';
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

  // ---- drawn: momentum bars, the checklist and the stats table ----
  /** Momentum bars: the match so far, and since the previous point in the timeline (who's on top right now). */
  function momentumBox(snap, prev, names) {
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

  function checklistBox(check, names, titled) {
    // In the stats card: a section title like Momentum; in its own card the card header is the title
    var box = el('div', 'live-checklist' + (titled ? ' mb-3' : ''));
    if (titled) box.appendChild(el('div', 'section-label', 'Checklist'));
    var head = el('div', 'd-flex justify-content-between fw-semibold border-bottom pb-1 mb-1');
    head.appendChild(el('span', 'text-nowrap', names[0] + ' ' + check.home + '/' + check.of));
    head.appendChild(el('span', 'text-nowrap', check.away + '/' + check.of + ' ' + names[1]));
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

  function statsTable(rows, teams) {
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
    names.appendChild(el('span', 'text-truncate', teams[0]));
    names.appendChild(el('span', 'text-truncate text-end', teams[1]));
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

  return { CHECKS: CHECKS, checklist: checklist, windowFor: windowFor, pointFor: pointFor, setup: setup, periodLabel: periodLabel, num: num, momentum: momentum, since: since, momentumLabel: momentumLabel,
           momentumBox: momentumBox, checklistBox: checklistBox, statsTable: statsTable };
})();
