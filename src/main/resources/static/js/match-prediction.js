// The match page, part: The Prediction card: our calls (Score, Goals, Cards), pre-match and at each bet window, settled as the game goes; the prediction log.
// One of the match page's scripts (football-match.html loads them before match-page.js): they share the page's
// state and each other's functions through window.MatchPage (M).
(function (M) {
  var F = window.Football, el = F.el;
  var $ = function (id) { return document.getElementById(id); };
  var matchId = $('page').getAttribute('data-match-id');
  // (from the page's other scripts, called as they're defined)
  function draw() { return M.draw.apply(this, arguments); }
  function explain() { return M.explain.apply(this, arguments); }
  function explainTeamLine() { return M.explainTeamLine.apply(this, arguments); }
  function label() { return M.label.apply(this, arguments); }
  function oddsAt() { return M.oddsAt.apply(this, arguments); }
  function periodName() { return M.periodName.apply(this, arguments); }
  function playerCell() { return M.playerCell.apply(this, arguments); }
  function shortTeam() { return M.shortTeam.apply(this, arguments); }
  function step() { return M.step.apply(this, arguments); }
  function table() { return M.table.apply(this, arguments); }
  function windowBets() { return M.windowBets.apply(this, arguments); }
  /** The rows a prediction function would draw on the card, without drawing them. */
  function rowsOf(fn) {
    var keep = predCapture, rows = [];
    predCapture = rows;
    try { fn(); } finally { predCapture = keep; }
    return rows;
  }
  /** Rows as plain data, to keep in the prediction log: [label, text or [{player, text}]]. */
  function plainRows(rows) {
    return (rows || []).map(function (r) {
      return [r[0], Array.isArray(r[1]) ? r[1].map(function (x) { return x && x.player ? { player: x.player, text: x.text } : x; }) : r[1]];
    });
  }
  /** Kept rows, with the live ones' "how we worked this out" links where they still say the same. */
  function withLinks(kept, live) {
    return kept.map(function (k) {
      var same = (live || []).find(function (r) { return r[0] === k[0] && JSON.stringify(plainRows([r])[0][1]) === JSON.stringify(k[1]); });
      return same || [k[0], k[1]];
    });
  }

  function predictionNote(point) {
    var stats = M.liveMatch && M.liveMatch.stats;
    M.predFrom = point && point !== 'PRE' ? (stats && stats.updatedAt) || null : M.matchesRefreshedAt;
    var show = function () { if ($('predictionNote')) $('predictionNote').textContent = M.predFrom ? Live.updatedText(M.predFrom) : ''; };
    show();
    if (!M.predTimer) M.predTimer = setInterval(show, 15000);
  }
  function showPredictionCard(a) {
    var card = $('prediction');
    var pre = rowsOf(function () { prediction(a); });
    if (M.frozenPred.PRE && new Date(M.ev.commence_time) <= new Date()) pre = withLinks(M.frozenPred.PRE, pre);
    if (!a || !a.model) { prediction(a); return; }
    var point = M.liveView ? (M.liveView.live ? 'LIVE' : M.liveView.period) : 'PRE';
    predictionNote(point);
    var draw = function (title, rows, note) {
      rows.forEach(function (r) { settle(r, r.from || 'PRE'); });
      $('predictionTitle').textContent = title;
      predictionPanes(null);   // (working out the windows' lines touches the card)
      predictionSummary(card, rows);
    };
    if (point === 'PRE') {
      draw('Prediction · Pre-Match', pre.map(function (r) { return r.slice(); }), null);
      return;
    }
    // the windows up to the point picked (FT: all of them; LIVE: all so far, then the live lines on top)
    var windows = M.liveSnaps.filter(function (sn) { return ['30', 'HT', '60', '80'].indexOf(sn.period) >= 0; });
    var upTo = windows.findIndex(function (sn) { return sn.period === point; });
    if (upTo >= 0) windows = windows.slice(0, upTo + 1);
    var merged = pre.map(function (r) { var x = r.slice(); x.from = 'PRE'; return x; }), own = [];
    var swapIn = function (rows, from) {
      rows.forEach(function (r) {
        var x = r.slice(); x.from = from;
        var i = merged.findIndex(function (y) { return y[0] === r[0]; });
        if (i >= 0) merged[i] = x; else merged.push(x);
      });
    };
    // what had been predicted GOING INTO the point (pre-match + the earlier windows), how each did. FT: every window's.
    windows.forEach(function (sn) {
      var rows = rowsOf(function () { inPlayPrediction(a, sn); });
      if (M.frozenPred[sn.period]) rows = withLinks(M.frozenPred[sn.period], rows);
      if (sn.period === point) own = rows;
      else swapIn(rows, sn.period);
    });
    if (point === 'LIVE') {   // where the game is now (not kept: it moves with every refresh)
      own = rowsOf(function () { inPlayPrediction(a, M.liveView); });
    }
    if (point === 'FT') {
      draw('Prediction · FT', merged, null);
      return;
    }
    var name = point === 'LIVE' ? (M.liveView.label || 'LIVE') : periodName(point);
    draw('Prediction · ' + name, merged, null);
  }

  /** Minute each bet window stands for, and whether an event (from the Timeline) came after it. */
  var WINDOW_MINUTE = { PRE: 0, '30': 30, HT: 45, '60': 60, '80': 80 };
  function after(e, from) {
    if (from === 'PRE') return true;
    if (from === 'LIVE') return M.liveView && M.liveView.minute != null ? (e.elapsed || 0) > M.liveView.minute : false;
    if (from === 'HT') return e.half === 2;
    return (e.half === 2 && WINDOW_MINUTE[from] < 45) || (e.elapsed || 0) > WINDOW_MINUTE[from];
  }
  /**
   * Is a line settled? Sets r.settled (true / false) or, for player lists, each player's. Settled as soon as the
   * answer is known: the HT score at half time, BTTS yes once both have scored, over 2.5 at the third goal, a
   * scorer when he scores, the rest at full time. Lines from a bet window count from that point (Another goal: one
   * more than the score then; Next goal: the first one after it).
   */
  function settle(r, from) {
    r.settled = null;
    var fx = M.liveMatch && M.liveMatch.fixture;
    if (!fx) return;
    var ft = Live.finished(fx), h = parseInt(fx.homeScore, 10) || 0, w = parseInt(fx.awayScore, 10) || 0;
    var events = (M.liveMatch.events || []), names = [shortTeam(M.ev.home_team), shortTeam(M.ev.away_team)];
    var text = typeof r[1] === 'string' ? r[1] : '';
    var nums = /(\d+)\s*–\s*(\d+)/.exec(text);
    var side = text.indexOf(names[0]) === 0 ? 'home' : text.indexOf(names[1]) === 0 ? 'away' : null;
    var htSnap = M.liveSnaps.find(function (x) { return x.period === 'HT'; });
    var base = from === 'LIVE' ? M.liveView : M.liveSnaps.find(function (x) { return x.period === from; });
    var baseGoals = base ? (parseInt(base.homeScore, 10) || 0) + (parseInt(base.awayScore, 10) || 0) : 0;
    var label = r[0];
    // A score is lost as soon as either side has more goals than it says (goals can't be taken back)
    var beyond = function (sh, sw) { return sh > +nums[1] || sw > +nums[2]; };
    if (label === 'HT Score' && nums && htSnap) r.settled = +nums[1] === +htSnap.homeScore && +nums[2] === +htSnap.awayScore;
    else if (label === 'HT Score' && nums) {
      // before half time: the score now while it's the first half, else the first-half goals in the Timeline
      var firstHalf = (parseInt(fx.elapsed, 10) || 0) <= 45 && !events.some(function (e) { return e.half === 2; });
      var half1 = function (sd) { return events.filter(function (e) { return e.kind === 'goal' && e.half === 1 && e.side === sd; }).length; };
      if (beyond(firstHalf ? Math.max(h, half1('home')) : half1('home'), firstHalf ? Math.max(w, half1('away')) : half1('away'))) r.settled = false;
    }
    else if (label === 'FT Score' && nums && ft) r.settled = +nums[1] === h && +nums[2] === w;
    else if (label === 'FT Score' && nums && beyond(h, w)) r.settled = false;
    else if (label === 'Result' && ft) r.settled = /^Draw/.test(text) ? h === w : side === 'home' ? h > w : side === 'away' ? w > h : null;
    else if (label === 'Goals') {
      var g = /(Over|Under)\s+([\d.]+)/.exec(text);
      if (g) { var over = h + w > +g[2]; if (over || ft) r.settled = g[1] === 'Over' ? over : !over; }
    } else if (label === 'Both teams to score') {
      var both = h > 0 && w > 0;
      if (both || ft) r.settled = /^Yes/.test(text) ? both : !both;
    } else if (label === 'Another goal') {
      var more = h + w > baseGoals;
      if (more || ft) r.settled = /^Yes/.test(text) ? more : !more;
    } else if (label === 'Next goal') {
      var next = events.find(function (e) { return e.kind === 'goal' && after(e, from); });
      if (next) r.settled = /^No more/.test(text) ? false : next.side === side;
      else if (ft) r.settled = /^No more/.test(text);
    } else if (label === 'Another yellow card') {
      var card = events.some(function (e) { return (e.kind === 'yellow' || e.kind === 'red') && after(e, from); });
      if (card || ft) r.settled = /^Yes/.test(text) ? card : !card;
    } else if ((label === 'Most cards' || label === 'Most fouls') && ft && side) {
      var row = ((M.liveMatch.stats && M.liveMatch.stats.rows) || []).find(function (x) { return x.label === (label === 'Most cards' ? 'Yellow cards' : 'Fouls'); });
      if (row) { var hv = parseInt(row.home, 10) || 0, wv = parseInt(row.away, 10) || 0; r.settled = side === 'home' ? hv > wv : wv > hv; }
    } else if ((label === 'Likely scorers' || label === 'Likely booked') && Array.isArray(r[1])) {
      var kinds = label === 'Likely scorers' ? ['goal'] : ['yellow', 'red'];
      r[1] = r[1].map(function (x) {
        if (!x || !x.player) return x;
        var did = events.some(function (e) { return kinds.indexOf(e.kind) >= 0 && e.player && F.samePlayer(e.player, x.player) && after(e, from); });
        return Object.assign({}, x, { settled: did ? true : ft ? false : null });
      });
    }
  }

  /**
   * Prediction at a point in the match (a bet window or LIVE): the rest of the game from the score and the time
   * left (InPlay.rates: the pre-match model, the live xG, who's chasing): final result, more goals,
   * next goal, likely final score, and cards still to come (each team's cards a game, for the time left, plus the
   * cards so far). A bet window's prediction goes in the prediction log (kept as first made). Its lines are
   * collected with rowsOf() and drawn by showPredictionCard(); nothing at full time or before the stats are in.
   */
  function inPlayPrediction(a, snap) {
    if (!a || !a.model || snap.period === 'FT') return;
    var pois = ValueCheck.pois, names = [M.ev.home_team, M.ev.away_team];
    var r = InPlay.rates(a.view || a.model, snap), lh = r.home, la = r.away, h0 = r.score[0], a0 = r.score[1];
    var pc = function (p) { return Math.round(p * 100) + '%'; };
    var grid = function (f) { return F.grid(lh, la, f); };   // chance of a scoreline condition (football-data.js)
    var H = grid(function (i, j) { return h0 + i > a0 + j; }), D = grid(function (i, j) { return h0 + i === a0 + j; }), A = 1 - H - D;
    var none = Math.exp(-(lh + la));
    // the final score: agrees with the result and the "Another goal" call (see likelyScore)
    var moreGoals = 1 - Math.exp(-(lh + la)) >= 0.5;
    var ft = likelyScore(lh, la, h0, a0, [function (h, w) { return (h + w > h0 + a0) === moreGoals; }]);
    // cards to come: each team's yellow cards a game (squad season stats) for the share of the game left
    var ts = window.TopScorers || {}, left = InPlay.shareLeft(r.minute || 0);
    var perGame = function (side) {
      var y = 0, games = 0;
      ((ts[side] || {}).squad || []).forEach(function (p) {
        var st = p.stats || {}; y += parseFloat(st.yellowCards) || 0; games = Math.max(games, parseFloat(st.matchPlayed) || 0);
      });
      return games >= 3 ? y / games : null;
    };
    var yh = perGame('home'), ya = perGame('away');
    var next = (1 - none) * Math.max(lh, la) / (lh + la);
    var top3 = [[shortTeam(names[0]) + ' Win', H], ['Draw', D], [shortTeam(names[1]) + ' Win', A]].sort(function (x, y) { return y[1] - x[1]; })[0];
    var sum = [];
    if ((r.minute || 0) < 45 && snap.period !== 'HT') {
      // goals still to come before half-time: the first half's share of what's left
      var t = r.minute || 0, leftAll = InPlay.shareLeft(t), leftHT = Math.max(0, leftAll - InPlay.shareLeft(45));
      var f = leftAll > 0 ? leftHT / leftAll : 0, hts = htOnTheWay(ft.h, ft.a, h0, a0, f);   // on the way to the FT score
      sum.push(['HT Score', shortTeam(names[0]) + ' ' + hts.h + ' – ' + hts.a + ' ' + shortTeam(names[1])]);
    }
    sum = sum.concat([
      ['FT Score', shortTeam(names[0]) + ' ' + ft.h + ' – ' + ft.a + ' ' + shortTeam(names[1])],
      ['Result', top3[0] + ' (' + pc(top3[1]) + ')'],
      ['Another goal', (1 - none >= 0.5 ? 'Yes' : 'No') + ' (' + pc(Math.max(1 - none, none)) + ')'],
      ['Next goal', none > next ? 'No more goals (' + pc(none) + ')' : shortTeam(lh >= la ? names[0] : names[1]) + ' (' + pc(next) + ')']
    ]);
    if (yh !== null && ya !== null) {
      var more = 1 - Math.exp(-(yh + ya) * left);
      sum.push(['Another yellow card', (more >= 0.5 ? 'Yes' : 'No') + ' (' + pc(Math.max(more, 1 - more)) + ')', function () {
        explain('Another yellow card', function (box) {
          step(box, 1, 'Each team\'s season', [shortTeam(names[0]) + ' ' + yh.toFixed(2) + ' and ' + shortTeam(names[1]) + ' ' + ya.toFixed(2) +
            ' yellow cards a game (squads\' player stats: a guide).']);
          step(box, 2, 'The time left', ['About ' + Math.round(left * 100) + '% of a game\'s cards are still to come at ' + r.minute + '\' ' +
            '(allowing for stoppage time and more cards late on), so ' + ((yh + ya) * left).toFixed(2) + ' more expected.',
            'Chance of at least one more: 1 − e^(−' + ((yh + ya) * left).toFixed(2) + ') = ' + M.pcx(more) + '.']);
        });
      }]);
    }
    // the working behind the rest of the game's lines: the score, the time left, the pre-match view and the live xG
    var inPlayHow = function (label, finalLine) {
      return function () {
        explain(label, function (box) {
          var C = ValueCheck.CONSTANTS, n = [shortTeam(names[0]), shortTeam(names[1])];
          step(box, 1, 'Before kick-off', ['Our view expected ' + n[0] + ' ' + (a.view || a.model).lh.toFixed(2) + ' – ' +
            (a.view || a.model).la.toFixed(2) + ' ' + n[1] + ' goals over the whole game (see the Pre-Match prediction).']);
          step(box, 2, 'Where the game is', ['Score ' + h0 + '–' + a0 + ' at ' + r.minute + '\': about ' + Math.round(left * 100) +
            '% of the game\'s goals are still to come.',
            'Pre-match pace for the time left: ' + r.pre[0].toFixed(2) + ' – ' + r.pre[1].toFixed(2) + '.',
            r.live ? 'Live xG pace (from shots so far): ' + r.live[0].toFixed(2) + ' – ' + r.live[1].toFixed(2) + ', counted as ' +
              Math.round((1 - r.weight) * 100) + '% (more as the game goes on).' : 'No live xG yet: the pre-match pace only.',
            h0 !== a0 ? 'The side behind chases (more goals for them), the side ahead protects its lead (fewer).' : null,
            'So we expect ' + n[0] + ' ' + lh.toFixed(2) + ' – ' + la.toFixed(2) + ' ' + n[1] + ' more goals.']);
          step(box, 3, 'The chance', [finalLine]);
        });
      };
    };
    sum.forEach(function (row) {
      if (row[2]) return;
      var t = row[0];
      if (t === 'FT Score' || t === 'HT Score') row.push(inPlayHow(t, 'The likeliest ' + (t === 'HT Score' ? 'half-time' : 'final') +
        ' score (Poisson on the goals still to come, on top of ' + h0 + '–' + a0 + ') that agrees with the Result and Another goal calls.'));
      else if (t === 'Result') row.push(inPlayHow('Result', 'Adding every way the goals still to come can fall: ' + shortTeam(names[0]) + ' Win ' +
        M.pcx(H) + ', Draw ' + M.pcx(D) + ', ' + shortTeam(names[1]) + ' Win ' + M.pcx(A) + '.'));
      else if (t === 'Another goal') row.push(inPlayHow('Another goal', 'No more goals: e^(−' + (lh + la).toFixed(2) + ') = ' + M.pcx(none) +
        ', so at least one more: ' + M.pcx(1 - none) + '.'));
      else if (t === 'Next goal') row.push(inPlayHow('Next goal', 'A goal comes ' + M.pcx(1 - none) + ' of the time, and it\'s ' + shortTeam(names[0]) +
        '\'s ' + M.pcx(lh / (lh + la)) + ' of those (their share of the goals expected).'));
    });
    predictionSummary(null, sum);   // (collected by rowsOf)
    // logged (and its Recommended Bets kept) once the window's odds are in; without them, logWindows logs it once a
    // later window has passed
    if (oddsAt(snap)) {
      var rec = windowRecord(a, snap);
      if (rec) rec.predictionRows = plainRows(sum);   // what this window predicted, kept as it was
      ValueCheck.log(rec);
    }
  }

  /**
   * The most likely scoreline (goals still to come: lh, la; already: h0, a0) among those giving the most likely
   * result, so the score never contradicts the Result row. {h, a, p}.
   */
  function likelyScore(lh, la, h0, a0, also) {
    var pois = ValueCheck.pois, P = { H: 0, D: 0, A: 0 };
    for (var i = 0; i <= 6; i++) for (var j = 0; j <= 6; j++) {
      P[h0 + i > a0 + j ? 'H' : h0 + i < a0 + j ? 'A' : 'D'] += pois(i, lh) * pois(j, la);
    }
    var want = P.H >= P.D && P.H >= P.A ? 'H' : P.A >= P.D ? 'A' : 'D';
    // also: the card's other calls the score must agree with (e.g. Over 2.5, BTTS No), dropped from the end if
    // no scoreline fits them all
    var conds = (also || []).slice();
    for (;;) {
      var best = null;
      for (var x = 0; x <= 6; x++) for (var y = 0; y <= 6; y++) {
        var fh = h0 + x, fa = a0 + y, side = fh > fa ? 'H' : fh < fa ? 'A' : 'D';
        if (side !== want || !conds.every(function (c) { return c(fh, fa); })) continue;
        var p = pois(x, lh) * pois(y, la);
        if (!best || p > best.p) best = { h: fh, a: fa, p: p };
      }
      if (best || !conds.length) return best;
      conds.pop();
    }
  }

  /**
   * The half-time score on the way to a full-time score: each of a side's goals still to come falls before the break
   * with chance f (independently), so the likeliest split of each side's goals (binomial), added to the goals so far.
   * Keeps HT and FT telling one story (not HT 0-0 then three second-half goals).
   */
  function htOnTheWay(ftH, ftA, h0, a0, f) {
    var split = function (n) {   // most likely number of n goals before the break
      var best = 0, bestP = -1, c = 1;
      for (var k = 0; k <= n; k++) {
        if (k > 0) c = c * (n - k + 1) / k;
        var p = c * Math.pow(f, k) * Math.pow(1 - f, n - k);
        if (p > bestP) { bestP = p; best = k; }
      }
      return best;
    };
    return { h: h0 + split(ftH - h0), a: a0 + split(ftA - a0) };
  }

  /** The Prediction card: a few lines, label | our call (e.g. "Match result | Chelsea Win (42%)"). */
  var predCapture = null;   // while set (rowsOf): the rows are collected here instead of drawn
  function predictionSummary(card, rows) {
    if (predCapture) { predCapture.push.apply(predCapture, rows); return; }
    var mark = function (node, ok) {   // a settled call: green and ✓ if it came true, red and ✗ if not
      if (ok === true || ok === false) {
        node.classList.add(ok ? 'text-success' : 'text-danger');
        node.appendChild(el('span', 'ms-1', ok ? '✓' : '✗'));
        node.querySelectorAll('a').forEach(function (a) {   // the percentage and player links take the line's colour
          a.classList.remove('link-body-emphasis');
          a.style.color = 'inherit';
        });
      }
    };
    // in groups, in a reading order (the in-play lines go with their kind, not at the end): the score, goals, cards
    var GROUPS = [['Score', ['HT Score', 'FT Score', 'Result']],
                  ['Goals', ['Goals', 'Both teams to score', 'Another goal', 'Next goal', 'Likely scorers']],
                  ['Cards & fouls', ['Most fouls', 'Most cards', 'Another yellow card', 'Likely booked']]];
    var groupOf = function (r) {
      for (var g = 0; g < GROUPS.length; g++) {
        var i = GROUPS[g][1].indexOf(r[0]);
        if (i >= 0) return [g, i];
      }
      return [GROUPS.length, 0];   // anything else: last, as it came
    };
    rows = rows.map(function (r, n) { return { r: r, k: groupOf(r), n: n }; })
      .sort(function (a, b) { return a.k[0] - b.k[0] || a.k[1] - b.k[1] || a.n - b.n; })
      .map(function (x) { return x.r; });
    // a click on the call (or a player's percentage) opens how we worked it out
    var howLink = function (text, how) {
      if (!how) return document.createTextNode(text);
      var a = el('a', 'link-body-emphasis text-decoration-none', text);
      a.href = '#'; a.title = 'How we worked this out';
      a.style.borderBottom = '1px dotted currentColor';
      a.addEventListener('click', function (e) { e.preventDefault(); how(); });
      return a;
    };
    // the prediction: what it is, and which one it is as a label ([Pre-Match], [30']: black on white)
    var what = function (r) {
      var out = [r[0]];
      if (r.from && !r.noTag) {
        var tag = el('span', 'badge bg-body text-body border fw-normal ms-1', periodName(r.from));
        tag.title = periodName(r.from) + ' prediction';
        tag.setAttribute('data-from', r.from);
        out.push(tag);
      }
      return out;
    };
    // our call: one line each (a list: one per line; {player, text, how}: his name opens his stats), ✓ / ✗ once settled
    var call = function (r) {
      return [].concat(r[1]).map(function (line) {
        var div = el('div');
        if (line && line.player) {
          var cell = playerCell(line.player);
          while (cell.firstChild) div.appendChild(cell.firstChild);
          if (!div.firstChild) div.appendChild(document.createTextNode(line.player));
          div.appendChild(document.createTextNode(' '));
          div.appendChild(howLink((line.text || '').trim(), line.how));
          mark(div, line.settled);
        } else {
          // only the percentage is the link, not the team or call beside it
          var m = r[2] && /^(.*?)(\d+(?:\.\d+)?%)(.*)$/.exec(String(line));
          if (m) {
            if (m[1]) div.appendChild(document.createTextNode(m[1]));
            div.appendChild(howLink(m[2], r[2]));
            if (m[3]) div.appendChild(document.createTextNode(m[3]));
          } else {
            div.appendChild(howLink(line, r[2]));
          }
          mark(div, r.settled);
        }
        return div;
      });
    };
    // each group its own table (the kit's: Score, Goals or Cards & Fouls first, then Our Call), in its tab of the card
    // (Score | Goals | Cards; anything else goes with Cards)
    var groups = [];
    rows.forEach(function (r) {
      var g = groupOf(r)[0];
      if (!groups.length || groups[groups.length - 1].g !== g) groups.push({ g: g, rows: [] });
      groups[groups.length - 1].rows.push(r);
    });
    var panes = predictionPanes(null);
    groups.forEach(function (x) {
      var name = x.g < GROUPS.length ? GROUPS[x.g][0] : 'Other';
      // (no heading row: each line says what it is; the group is the tab)
      var t = UI.table({ headers: false, rows: x.rows.map(function (r) { return { r: r }; }), className: 'stats-table', columns: [
        { key: 'what', label: name, sort: false, cellClass: 'text-muted text-nowrap align-top', render: function (v, x) { return what(x.r); } },
        { key: 'call', label: 'Our Call', align: 'end', sort: false, cellClass: 'fw-semibold', render: function (v, x) { return call(x.r); } }] });
      t.setAttribute('data-group', name);
      var pane = panes[Math.min(x.g, 2)];
      if (pane.querySelector('.ui-empty')) pane.replaceChildren();
      pane.appendChild(t);
    });
  }

  /**
   * The Prediction card's three tabs (Score, Goals, Cards), each emptied and given what make() makes (e.g. an Empty;
   * none: "Nothing yet", until its table comes). Returns them.
   */
  function predictionPanes(make) {
    return ['predScore', 'predGoals', 'predCards'].map(function (id) {
      var pane = $(id);
      pane.replaceChildren(make ? make() : UI.empty('Nothing Yet', 'No calls of this kind for this game.'));
      return pane;
    });
  }

  /**
   * A bet window's prediction for the log (null for LIVE, which moves every minute, or without the teams' ids):
   * the final result from the score and time left then, more goals, and the bookmaker's prices at that point.
   */
  function windowRecord(a, snap) {
    if (!a || !a.model || snap.live || ['30', 'HT', '60', '80'].indexOf(String(snap.period)) < 0) return null;
    if (M.teamIds[0] == null || M.teamIds[1] == null) return null;
    var pois = ValueCheck.pois, r = InPlay.rates(a.view || a.model, snap), lh = r.home, la = r.away, h0 = r.score[0], a0 = r.score[1];
    var grid = function (f) { return F.grid(lh, la, f); };   // chance of a scoreline condition (football-data.js)
    var H = grid(function (i, j) { return h0 + i > a0 + j; }), D = grid(function (i, j) { return h0 + i === a0 + j; });
    var rec = { matchId: M.ev.id, point: String(snap.period), kickoff: M.ev.commence_time, competition: M.ev.compKey,
                home: M.ev.home_team, away: M.ev.away_team, homeTeamId: M.teamIds[0], awayTeamId: M.teamIds[1],
                version: ValueCheck.MODEL_VERSION, score: [h0, a0], minute: r.minute,
                chances: { home: H, draw: D, away: 1 - H - D, moreGoals: 1 - Math.exp(-(lh + la)), lh: lh, la: la } };
    rec.recommended = windowBets(a, snap);   // kept with the window: shown as it was from now on
    if (!M.frozenBets[rec.point] && oddsAt(snap)) M.frozenBets[rec.point] = rec.recommended;
    var saved = oddsAt(snap), h2h = saved && (saved.markets || []).find(function (mk) { return mk.key === 'h2h'; });
    if (h2h) {
      var price = function (n) { var o = h2h.outcomes.find(function (x) { return x.name === n; }); return o ? o.price : null; };
      var p3 = [price(M.ev.home_team), price('Draw'), price(M.ev.away_team)];
      if (p3.every(Boolean)) {
        var fc = F.fairChances(p3).chances;
        rec.odds = { home: p3[0], draw: p3[1], away: p3[2] };
        rec.bookmaker = { home: fc[0], draw: fc[1], away: fc[2] };
      }
    }
    return rec;
  }
  var FIRST_HALF_SHARE = 0.45;   // share of a match's goals scored before half-time (as the value check uses)
  /** Logs every bet window saved so far (the server keeps the first of each; this page sends each once). */
  function logWindows(a) {
    M.liveSnaps.forEach(function (snap, i) {
      // wait for the window's odds (they come a few seconds after it), unless a later window has passed (none coming)
      var later = M.liveSnaps.slice(i + 1).some(function (x) { return x.period !== 'FT'; }) || M.liveSnaps.some(function (x) { return x.period === 'FT'; });
      if (oddsAt(snap) || later) ValueCheck.log(windowRecord(a, snap));
    });
  }



  /**
   * The last row of the Goals Profile table: our goals model's predicted goals for each team in this match, e.g.
   * "Predicted Goals  2.0  1.5", with how it's worked out on hover. Average goals each team is expected to score
   * (from goals scored and conceded in recent home / away games), not shot-based xG.
   */
  /**
   * Prediction (Pre-Match): our chances, including markets the app gets no odds for:
   * the result, likely score, goals; cards (each team's yellow and red cards a game from its squad's season stats);
   * players likely to score, to have a shot, and to be booked.
   */
  function prediction(a) {
    var card = $('prediction');
    $('predictionTitle').textContent = 'Prediction · Pre-Match';
    if (!a || !a.model) { predictionPanes(function () { return M.noStats ? UI.empty('No Data', 'This game\'s teams aren\'t in the saved tables yet: run Refresh Matches on the Football page.') : UI.loading('Waiting for the stats…'); }); return; }
    // our view (fitted to the chances the verdicts use), so the card agrees with Markets and Recommended Bets
    var m = a.view || a.model, pois = ValueCheck.pois, names = [M.ev.home_team, M.ev.away_team];
    var pc = function (p) { return Math.round(p * 100) + '%'; };
    var under = function (line, l) { var p = 0; for (var k = 0; k <= Math.floor(line); k++) p += pois(k, l); return p; };
    var total = m.lh + m.la;
    var ts = window.TopScorers || {};
    // players: likely to score (the goalscorer model) and to be booked
    var perGame = function (key, min) {
      var out = [];
      ['home', 'away'].forEach(function (side) {
        ((ts[side] || {}).squad || []).forEach(function (p) {
          var st = p.stats || {}, g = parseFloat(st.matchPlayed) || 0, v = parseFloat(st[key]);
          if (g >= min && !isNaN(v) && v > 0) out.push({ name: p.name, side: side, chance: 1 - Math.exp(-v / g), rate: v / g });
        });
      });
      return out.sort(function (a, b) { return b.chance - a.chance; });
    };
    // the card: our call on each, in a few lines
    var o25 = 1 - under(2.5, total);
    var result = [[short(names[0]) + ' Win', m.home], ['Draw', m.draw], [short(names[1]) + ' Win', m.away]].sort(function (x, y) { return y[1] - x[1]; })[0];
    // the FT score agrees with every call below: the result, over / under 2.5 and both teams to score
    var over = o25 >= 0.5, btts = m.btts >= 0.5;
    var ft = likelyScore(m.lh, m.la, 0, 0, [
      function (h, w) { return (h + w > 2.5) === over; },
      function (h, w) { return (h > 0 && w > 0) === btts; }]);
    var ht = htOnTheWay(ft.h, ft.a, 0, 0, FIRST_HALF_SHARE);   // the half-time score on the way to it
    var resKey = result[1] === m.home ? 'home' : result[1] === m.away ? 'away' : 'draw';
    var scoreHow = function (title, line) {
      return function () {
        explain(title, function (box) {
          step(box, 1, 'Expected goals', ['Our view: ' + short(names[0]) + ' ' + m.lh.toFixed(2) + ' – ' + m.la.toFixed(2) + ' ' + short(names[1]) +
            ' (fitted to our chances for the result and over / under 2.5; see Result).']);
          step(box, 2, 'The score', [line]);
        });
      };
    };
    var sum = [
      ['HT Score', short(names[0]) + ' ' + ht.h + ' – ' + ht.a + ' ' + short(names[1]), scoreHow('HT Score',
        'The likeliest half-time score on the way to the FT score: each goal comes before the break about ' +
        Math.round(FIRST_HALF_SHARE * 100) + '% of the time, so we take each side\'s likeliest split.')],
      ['FT Score', short(names[0]) + ' ' + ft.h + ' – ' + ft.a + ' ' + short(names[1]), scoreHow('FT Score',
        'The likeliest scoreline (Poisson on those expected goals) that agrees with every call on the card: ' + result[0] + ', ' +
        (over ? 'over' : 'under') + ' 2.5 goals and both teams to score: ' + (btts ? 'yes' : 'no') + '. It has a ' + M.pcx(ft.p) + ' chance on its own.')],
      ['Result', result[0] + ' (' + pc(result[1]) + ')', function () { explainTeamLine(a, resKey, result[0], pc(result[1])); }],
      ['Goals', (o25 >= 0.5 ? 'Over 2.5' : 'Under 2.5') + ' (' + pc(Math.max(o25, 1 - o25)) + ')',
        function () { explainTeamLine(a, o25 >= 0.5 ? 'over' : 'under', o25 >= 0.5 ? 'Over 2.5 goals' : 'Under 2.5 goals', pc(Math.max(o25, 1 - o25))); }],
      ['Both teams to score', (m.btts >= 0.5 ? 'Yes' : 'No') + ' (' + pc(Math.max(m.btts, 1 - m.btts)) + ')',
        function () { explainTeamLine(a, m.btts >= 0.5 ? 'yes' : 'no', 'Both teams to score: ' + (m.btts >= 0.5 ? 'yes' : 'no'), pc(Math.max(m.btts, 1 - m.btts))); }]
    ];
    // most cards / fouls: each team's season rate from its squad
    var teamRate = function (side, key) {
      var v = 0, games = 0;
      ((ts[side] || {}).squad || []).forEach(function (p) {
        var st = p.stats || {}; v += parseFloat(st[key]) || 0; games = Math.max(games, parseFloat(st.matchPlayed) || 0);
      });
      return games >= 3 && v > 0 ? v / games : null;
    };
    // the chance that side gets more than the other in this match (Poisson on each side's rate a game; level
    // is possible, so the two don't add up to 100%). The rates are in Discipline Profile.
    var more = function (l1, l2) {
      var p = 0, c1 = 0;
      for (var x = 0; x <= 40; x++) { c1 += x > 0 ? pois(x - 1, l2) : 0; p += pois(x, l1) * c1; }
      return p;
    };
    var most = function (label, key) {
      var h = teamRate('home', key), w = teamRate('away', key);
      if (h === null || w === null) return;
      var home = h >= w;
      var p = home ? more(h, w) : more(w, h);
      sum.push([label, short(home ? names[0] : names[1]) + ' (' + pc(p) + ')', function () {
        explain(label, function (box) {
          step(box, 1, 'Each team\'s season', [short(names[0]) + ': ' + h.toFixed(2) + ' a game; ' + short(names[1]) + ': ' + w.toFixed(2) +
            ' a game (from the squads\' player stats; GOAL API misses some players, so a guide).']);
          step(box, 2, 'This match', ['Treating each side\'s count as a Poisson with those averages, ' + short(home ? names[0] : names[1]) +
            ' gets more than ' + short(home ? names[1] : names[0]) + ' ' + M.pcx(p) + ' of the time (the rest: the same, or fewer).']);
        });
      }]);
    };
    most('Most cards', 'yellowCards');
    most('Most fouls', 'foulsCommitted');
    // the top 3 of each, one per line
    var C = ValueCheck.CONSTANTS;
    var top3 = function (list, how) { return list.slice(0, 3).map(function (x) { return { player: x.name, text: '(' + pc(x.chance) + ')', how: function () { how(x); } }; }); };
    var scorers = top3(ValueCheck.scorerChances(m), function (x) {
      explain(x.name + ' to score', function (box) {
        var typical = C.POSITION_RATE[x.position] !== undefined ? C.POSITION_RATE[x.position] : C.UNKNOWN_RATE;
        step(box, 1, 'His season', [
          x.goals + ' goals in ' + x.games + ' games' + (x.pens ? ' (' + x.pens + ' penalties, taken out: they don\'t come at a steady rate)' : '') + '.',
          'A typical ' + (x.position || 'player').toLowerCase() + ' scores ' + typical + ' a game: counted as ' + C.PRIOR_GAMES +
            ' extra games, so a hot or cold start doesn\'t count for too much.',
          x.shots > 0 && x.shotGames > 0 ? x.shots + ' shots in ' + x.shotGames + ' games (each worth about ' + C.SHOT_VALUE +
            ' goals), blended half and half with his goals.' : 'No shots recorded: goals only.',
          x.taker ? 'His team\'s penalty taker: +' + C.PENALTY_RATE + ' goals a game.' : null,
          'So he scores about ' + x.rate.toFixed(2) + ' goals a game.']);
        step(box, 2, 'This match', ['His team is expected to score ' + x.lam.toFixed(2) + ' here, against its usual ' + x.avg.toFixed(2) +
          ', so his rate becomes ' + x.x.toFixed(2) + '.', 'Chance of at least one goal: 1 − e^(−' + x.x.toFixed(2) + ') = ' + M.pcx(x.chance) + '.']);
      });
    }), booked = top3(perGame('yellowCards', 3), function (x) {
      explain(x.name + ' booked', function (box) {
        step(box, 1, 'His season', [x.rate.toFixed(2) + ' yellow cards a game.',
          'Chance of at least one booking: 1 − e^(−' + x.rate.toFixed(2) + ') = ' + M.pcx(x.chance) + ' (if he plays the whole game).']);
      });
    });
    if (scorers.length) sum.push(['Likely scorers', scorers]);
    if (booked.length) sum.push(['Likely booked', booked]);
    predictionSummary(card, sum);
    function short(n) { return shortTeam(n); }
  }

  function showPrediction(a) {
    var tables = $('stats').querySelectorAll('table'), table = tables[tables.length - 1];
    var body = table && table.querySelector('tbody');
    if (!body) return;
    ['predictedRow', 'shotsRow', 'injuredRow'].forEach(function (id) { var old = $(id); if (old) old.remove(); });
    var short = function (n) { return n.split(' ')[0]; };
    var inp = a.model.inputs || {}, hp = (inp.home || {}).profile, ap = (inp.away || {}).profile;
    // The season data the model also uses (squad stats from Refresh Matches): shots per game and who's injured
    function extraRow(id, text, tip, home, away) {   // a row of the Goals comparison (the kit's)
      body.add({ id: id, label: text, tip: tip, left: home, right: away });
    }
    if ((hp && hp.shotsPerGame) || (ap && ap.shotsPerGame)) {
      extraRow('shotsRow', 'Shots per game', 'Season so far, from the squad\'s player stats. Steadier than goals: the ' +
        'predicted goals use them half and half with recent goals.',
        hp && hp.shotsPerGame ? hp.shotsPerGame.toFixed(1) : '–', ap && ap.shotsPerGame ? ap.shotsPerGame.toFixed(1) : '–');
    }
    var inj = function (p) {
      if (!p || !p.injured.length) return '–';
      return p.injured.length + ' (−' + Math.round(100 * (1 - p.attackFactor)) + '%)';
    };
    if ((hp && hp.injured.length) || (ap && ap.injured.length)) {
      extraRow('injuredRow', 'Injured', 'Players GOAL API lists as injured, and how much that lowers the predicted goals ' +
        '(their share of the team\'s goals and shots). ' + [hp, ap].map(function (p, i) {
          return p && p.injured.length ? short(i ? M.ev.away_team : M.ev.home_team) + ': ' + p.injured.join(', ') : null;
        }).filter(Boolean).join('. '), inj(hp), inj(ap));
    }
    var used = ['goals scored and conceded in recent home games (' + short(M.ev.home_team) + ') and away games (' + short(M.ev.away_team) + ')'];
    if ((hp && hp.shotGoals) || (ap && ap.shotGoals)) used.push('season shots per game');
    if ((hp && hp.keeperGoals) || (ap && ap.keeperGoals)) used.push('the keepers\' shots faced');
    if ((hp && hp.injured.length) || (ap && ap.injured.length)) used.push('injured players');
    // home | label | away, like the other rows, all in bold
    body.add({ id: 'predictedRow', label: 'Predicted Goals', bold: true,
      left: (a.view || a.model).lh.toFixed(1), right: (a.view || a.model).la.toFixed(1),
      tip: 'Goals each team is expected to score in this match: our view, the bookmaker\'s ' +
        'odds nudged towards our stats (' + used.join(', ').replace(/, ([^,]*)$/, ' and $1') + '), the same as the ' +
        'Prediction, Markets and Recommended Bets. Stats alone say ' + a.model.lh.toFixed(1) + ' – ' + a.model.la.toFixed(1) +
        '. Confidence: ' + a.level.name + ' (' + a.games + ' games each).' });
    // the better side of each row in bold (like Discipline Profile): more is better, except conceding / failing to score
    var BETTER = { 'Avg scored': 1, 'Avg conceded': -1, 'Over 2.5 goals': 1, 'Both teams scored': 1, 'Clean sheets': 1,
                   'Failed to score': -1, 'Leading at half-time': 1, 'Shots per game': 1 };
    body.querySelectorAll('tr').forEach(function (tr) {
      var c = tr.children;
      if (c.length !== 3) return;
      var dir = BETTER[c[1].textContent.trim()];
      c[0].classList.remove('fw-bold'); c[2].classList.remove('fw-bold');
      if (!dir) return;
      var h = parseFloat(c[0].textContent), w = parseFloat(c[2].textContent);
      if (isNaN(h) || isNaN(w) || h === w) return;
      c[(h - w) * dir > 0 ? 0 : 2].classList.add('fw-bold');
    });
  }


  Object.assign(M, { after: after, logWindows: logWindows, plainRows: plainRows, prediction: prediction, predictionNote: predictionNote, rowsOf: rowsOf, showPrediction: showPrediction, showPredictionCard: showPredictionCard });
})(window.MatchPage = window.MatchPage || {});
