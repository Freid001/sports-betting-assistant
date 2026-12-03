// The match page, part: "How we worked this out": the pop-up behind each of the Prediction card's percentages.
// One of the match page's scripts (football-match.html loads them before match-page.js): they share the page's
// state and each other's functions through window.MatchPage (M).
(function (M) {
  var F = window.Football, el = F.el;
  var $ = function (id) { return document.getElementById(id); };
  var matchId = $('page').getAttribute('data-match-id');
  // (from the page's other scripts, called as they're defined)
  function draw() { return M.draw.apply(this, arguments); }
  function label() { return M.label.apply(this, arguments); }
  function shortTeam() { return M.shortTeam.apply(this, arguments); }
  // ---- "How we worked this out": the Prediction card's percentages open the working behind them ----

  var pcx = function (p) { return (Math.round(p * 1000) / 10) + '%'; };
  /** Opens the pop-up (the kit's): title, then build(box) fills it. */
  function explain(title, build) {
    var box = el('div');
    build(box);
    return UI.modal({ title: 'How we worked this out · ' + title, size: 'lg', body: box });
  }
  /** One numbered step: a heading and its lines. */
  function step(box, n, title, lines) {
    box.appendChild(el('div', 'section-label', n + '. ' + title));
    var ul = el('ul', 'mb-2 ps-3');
    lines.filter(Boolean).forEach(function (l) { ul.appendChild(el('li', null, l)); });
    box.appendChild(ul);
  }
  /** What the stats model looked at for this match: recent games, shots, keepers, injuries, home advantage. */
  function statsLines(a) {
    var inp = a.model.inputs || {}, h = inp.home || {}, w = inp.away || {}, C = ValueCheck.CONSTANTS;
    var n = [shortTeam(M.ev.home_team), shortTeam(M.ev.away_team)], any = M.views && M.views.home && M.views.home.anyVenue;
    var lines = [
      any ? 'Recent games at any venue (too few home / away games yet): ' + a.games + ' each, with home advantage added back (home ×' +
            C.ANY_VENUE_HOME + ', away ÷' + C.ANY_VENUE_HOME + ').'
          : 'Recent home games for ' + n[0] + ' and away games for ' + n[1] + ': ' + a.games + ' each.',
      n[0] + ' scored ' + (h.recent || 0).toFixed(2) + ' and conceded ' + (h.conceded || 0).toFixed(2) + ' a game; ' +
        n[1] + ' scored ' + (w.recent || 0).toFixed(2) + ' and conceded ' + (w.conceded || 0).toFixed(2) + '.'
    ];
    [[n[0], h], [n[1], w]].forEach(function (t) {
      var pr = t[1].profile;
      if (!pr) { lines.push(t[0] + ': no squad stats (Refresh Matches), so recent goals only.'); return; }
      lines.push(t[0] + ' shots: ' + (t[1].shotsUsed ? pr.shotsPerGame.toFixed(1) + ' a game, blended ' + Math.round(C.SHOT_WEIGHT * 100) +
        '% with recent scoring (steadier than goals).' : 'not used (too many players without shots recorded in GOAL API).'));
      if (pr.keeperGoals !== null) lines.push(t[0] + ' keepers: shots faced suggest ' + pr.keeperGoals.toFixed(2) +
        ' goals against a game, counted as ' + Math.round(C.KEEPER_WEIGHT * 100) + '% of conceding.');
      if (pr.injured.length) lines.push(t[0] + ' injured: ' + pr.injured.join(', ') + ' (attack −' + Math.round(100 * (1 - pr.attackFactor)) + '%).');
    });
    lines.push('So our stats expect ' + n[0] + ' ' + a.model.lh.toFixed(2) + ' – ' + a.model.la.toFixed(2) + ' ' + n[1] +
      ' goals: each side\'s scoring averaged with the other\'s conceding.');
    return lines;
  }
  /**
   * A team market line (result, over / under 2.5, both teams to score): stats → bookmaker → our chance → the card.
   * which: 'home', 'draw', 'away', 'over', 'under', 'yes', 'no'.
   */
  function explainTeamLine(a, which, label, shown) {
    var m = a.model, C = ValueCheck.CONSTANTS;
    var stats = { home: m.home, draw: m.draw, away: m.away, over: m.over25, under: 1 - m.over25, yes: m.btts, no: 1 - m.btts }[which];
    var row = null;
    if (['home', 'draw', 'away'].indexOf(which) >= 0) row = (a.rows || [])[['home', 'draw', 'away'].indexOf(which)];
    var want = { over: 'Over 2.5', under: 'Under 2.5', yes: 'Yes', no: 'No' }[which];
    if (want) (a.markets || []).forEach(function (mk) {
      if (row) return;
      if ((which === 'yes' || which === 'no') ? mk.key === 'btts' : (mk.key === 'totals' || mk.key === 'alternate_totals')) {
        row = mk.rows.find(function (r) { return r.name === want; }) || null;
      }
    });
    explain(label, function (box) {
      step(box, 1, 'Our stats', statsLines(a).concat(['Stats alone give ' + label + ': ' + pcx(stats) + ' (Poisson on those expected goals).']));
      if (row) {
        var cap = Math.min(C.MAX_NUDGE[a.level.name], row.fair * C.MAX_RELATIVE);
        step(box, 2, 'The bookmaker', [F.bookmakerName() + ' has it at ' + F.fraction(row.price) + ': ' + pcx(1 / row.price) +
          ' with its margin, ' + pcx(row.fair) + ' once the margin is taken out.']);
        step(box, 3, 'Our chance', ['We move ' + Math.round(C.MODEL_WEIGHT * 100) + '% of the way from the bookmaker\'s ' + pcx(row.fair) +
          ' towards our stats\' ' + pcx(stats) + ', but no more than ' + (cap * 100).toFixed(1) + ' points (confidence ' + a.level.name +
          ', ' + a.games + ' games each: the stats can only move the bookmaker\'s view a little).', 'Our chance: ' + pcx(row.ours) +
          '. The verdict compares this with the odds: ' + row.verdict.text + '.']);
        step(box, 4, 'The card', ['The Prediction card uses our view: the expected goals (' + shortTeam(M.ev.home_team) + ' ' +
          a.view.lh.toFixed(2) + ' – ' + a.view.la.toFixed(2) + ' ' + shortTeam(M.ev.away_team) + ') that best fit our chances for the ' +
          'result and over / under 2.5, so every line agrees: ' + label + ' ' + shown + '.']);
      } else {
        step(box, 2, 'No odds', ['No ' + F.bookmakerName() + ' odds for this market, so the card uses our view as it stands: ' + label + ' ' + shown + '.']);
      }
    });
  }


  Object.assign(M, { explain: explain, explainTeamLine: explainTeamLine, pcx: pcx, step: step });
})(window.MatchPage = window.MatchPage || {});
