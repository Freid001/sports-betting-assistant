// The match page, part: each bet window's prediction (30', HT, 60', 80') for the prediction log, with the bookmaker's
// prices at that point, and sending them; and settling a prediction's lines as the game goes on. One of the match page's scripts (football-match.html loads them before
// match-page.js): they share the page's state and each other's functions through window.MatchPage (M).
(function (M) {
  var F = window.Football;
  // (from the page's other scripts, called as they're defined)
  function oddsAt() { return M.oddsAt.apply(this, arguments); }
  function windowBets() { return M.windowBets.apply(this, arguments); }
  function shortTeam() { return M.shortTeam.apply(this, arguments); }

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
    var rec = { matchId: M.ev.id, point: String(snap.period), kickoff: M.ev.kickoffAt, competition: M.ev.compKey,
                home: M.ev.homeName, away: M.ev.awayName, homeTeamId: M.teamIds[0], awayTeamId: M.teamIds[1],
                version: ValueCheck.MODEL_VERSION, score: [h0, a0], minute: r.minute,
                chances: { home: H, draw: D, away: 1 - H - D, moreGoals: 1 - Math.exp(-(lh + la)), lh: lh, la: la } };
    rec.recommended = windowBets(a, snap);   // kept with the window: shown as it was from now on
    if (!M.frozenBets[rec.point] && oddsAt(snap)) M.frozenBets[rec.point] = rec.recommended;
    var saved = oddsAt(snap), h2h = saved && (saved.markets || []).find(function (mk) { return mk.key === 'h2h'; });
    if (h2h) {
      var price = function (n) { var o = h2h.prices.find(function (x) { return x.name === n; }); return o ? o.price : null; };
      var p3 = [price(M.ev.homeName), price('Draw'), price(M.ev.awayName)];
      if (p3.every(Boolean)) {
        var fc = F.fairChances(p3).chances;
        rec.odds = { home: p3[0], draw: p3[1], away: p3[2] };
        rec.bookmaker = { home: fc[0], draw: fc[1], away: fc[2] };
      }
    }
    return rec;
  }
  /** Logs every bet window saved so far (the server keeps the first of each; this page sends each once). */
  function logWindows(a) {
    M.liveSnaps.forEach(function (snap, i) {
      // wait for the window's odds (they come a few seconds after it), unless a later window has passed (none coming)
      var later = M.liveSnaps.slice(i + 1).some(function (x) { return x.period !== 'FT'; }) || M.liveSnaps.some(function (x) { return x.period === 'FT'; });
      if (oddsAt(snap) || later) ValueCheck.log(windowRecord(a, snap));
    });
  }

  // ---- settling a prediction's lines as the game goes on (the Prediction card and the prediction log) ----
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
    var events = (M.liveMatch.events || []), names = [shortTeam(M.ev.homeName), shortTeam(M.ev.awayName)];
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

  Object.assign(M, { windowRecord: windowRecord, logWindows: logWindows, after: after, settleLine: settle });
})(window.MatchPage = window.MatchPage || {});
