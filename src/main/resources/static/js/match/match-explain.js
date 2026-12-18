// The match page, part: "How we worked this out": the pop-up behind each of the Prediction card's percentages, and
// how a player's stat grades against a typical player in his position (the player pop-up).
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
    var n = [shortTeam(M.ev.homeName), shortTeam(M.ev.awayName)], any = M.views && M.views.home && M.views.home.anyVenue;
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
        step(box, 4, 'The card', ['The Prediction card uses our view: the expected goals (' + shortTeam(M.ev.homeName) + ' ' +
          a.view.lh.toFixed(2) + ' – ' + a.view.la.toFixed(2) + ' ' + shortTeam(M.ev.awayName) + ') that best fit our chances for the ' +
          'result and over / under 2.5, so every line agrees: ' + label + ' ' + shown + '.']);
      } else {
        step(box, 2, 'No odds', ['No ' + F.bookmakerName() + ' odds for this market, so the card uses our view as it stands: ' + label + ' ' + shown + '.']);
      }
    });
  }


  // ---- a player's stat graded against a typical player in his position (the player pop-up, match-players.js) ----
  /**
   * How a stat compares with a typical top-flight player in his position: Exceptional, Good, Average, Poor or Very
   * Poor. Rough benchmarks [poor below, average from, good from, exceptional from] per position (F, M, D, G; '*' for
   * any); low: less is better (fouls, cards, goals conceded). Null when there's too little to judge.
   */
  var GRADES = {
    goals:         { F: [0.12, 0.25, 0.4, 0.55], M: [0.03, 0.08, 0.16, 0.25], D: [0.01, 0.03, 0.07, 0.11] },
    assists:       { F: [0.04, 0.1, 0.18, 0.28], M: [0.04, 0.1, 0.18, 0.28], D: [0.02, 0.05, 0.1, 0.16] },
    shots:         { F: [1.2, 2, 2.8, 3.6], M: [0.5, 1, 1.7, 2.4], D: [0.2, 0.5, 0.9, 1.3] },
    conversion:    { '*': [0.06, 0.1, 0.15, 0.22] },
    keyPasses:     { F: [0.3, 0.7, 1.2, 1.8], M: [0.4, 0.9, 1.5, 2.2], D: [0.2, 0.4, 0.8, 1.2] },
    passAcc:       { F: [0.62, 0.7, 0.78, 0.85], M: [0.75, 0.82, 0.87, 0.91], D: [0.75, 0.82, 0.87, 0.91], G: [0.55, 0.65, 0.75, 0.85] },
    dribbles:      { '*': [0.35, 0.45, 0.55, 0.65] },
    tackles:       { F: [0.3, 0.6, 1, 1.5], M: [0.8, 1.3, 1.9, 2.6], D: [1, 1.5, 2.1, 2.8] },
    interceptions: { F: [0.1, 0.25, 0.5, 0.8], M: [0.4, 0.7, 1.1, 1.6], D: [0.6, 1, 1.5, 2.1] },
    clearances:    { M: [0.3, 0.7, 1.2, 2], D: [1, 2, 3.2, 4.5] },
    duels:         { '*': [0.4, 0.47, 0.54, 0.6] },
    rating:        { '*': [6.3, 6.6, 7.0, 7.4] },
    saveRate:      { G: [0.6, 0.67, 0.73, 0.79] },
    fouls:         { low: true, '*': [1.8, 1.3, 0.9, 0.5] },
    yellows:       { low: true, '*': [0.3, 0.2, 0.12, 0.06] },
    conceded:      { low: true, G: [1.8, 1.4, 1.1, 0.8] }
  };
  var GRADE_LABELS = [
    { text: 'Very Poor', cls: 'bg-danger-subtle text-danger-emphasis' },
    { text: 'Poor', cls: 'bg-warning-subtle text-warning-emphasis' },
    { text: 'Average', cls: 'text-bg-light border' },
    { text: 'Good', cls: 'bg-success-subtle text-success-emphasis' },
    { text: 'Exceptional', cls: 'text-bg-success' }
  ];
  // how much 'typical player' we blend in before trusting his own numbers: attempts for percentages; for per-game
  // counts, enough games to expect ~4 of the thing (rare things like assists need longer to say anything)
  var GRADE_PRIOR = { conversion: 30, passAcc: 60, dribbles: 15, duels: 30, saveRate: 20 };
  function statGrade(metric, v, position) {
    var g = GRADES[metric];
    if (!g || v === null || v === undefined) return null;
    var key = { Forward: 'F', Midfielder: 'M', Defender: 'D', Goalkeeper: 'G' }[position];
    var t = (key && g[key]) || g['*'];
    if (!t) return null;
    var pctMetric = /conversion|passAcc|dribbles|duels|saveRate/.test(metric);
    var raw = v, orig = v, note = '';
    if (Array.isArray(v)) {
      // small samples are noisy (0 assists in 9 games happens to plenty of decent forwards), so pull the figure
      // towards a typical player's until there's enough to go on; with lots of games it barely moves
      var made = v[0], tries = v[1], typical = (t[1] + t[2]) / 2;
      if (made === null || !tries) return null;
      var k = GRADE_PRIOR[metric] || Math.max(8, 4 / typical);
      raw = made / tries;
      v = (made + typical * k) / (tries + k);
    }
    if (isNaN(v)) return null;
    var levelOf = function (x) { var l = 0; for (var i = 0; i < 4; i++) if (g.low ? x <= t[i] : x >= t[i]) l = i + 1; return l; };
    var level = levelOf(v);
    if (Array.isArray(orig) && levelOf(raw) !== level)
      note = ' Only ' + orig[1] + (pctMetric ? ' attempts' : ' games') + ' so far, so this leans towards average until there\'s more to go on.';
    var fmt = function (x) { return metric === 'rating' ? x.toFixed(1) : pctMetric ? Math.round(x * 100) + '%' : String(x); };
    var why = 'Typical ' + (key && g[key] ? position.toLowerCase() : 'player') + ': average ' + (g.low ? fmt(t[1]) + ' or less' : 'from ' + fmt(t[1])) +
      ', good ' + (g.low ? fmt(t[2]) + ' or less' : 'from ' + fmt(t[2])) + ', exceptional ' + (g.low ? fmt(t[3]) + ' or less' : 'from ' + fmt(t[3])) + '.' + note;
    return Object.assign({ why: why }, GRADE_LABELS[level]);
  }

  Object.assign(M, { explain: explain, explainTeamLine: explainTeamLine, pcx: pcx, step: step, statGrade: statGrade });
})(window.MatchPage = window.MatchPage || {});
