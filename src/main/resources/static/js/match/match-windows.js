// The match page, part: each bet window's prediction (30', HT, 60', 80') for the prediction log, with the bookmaker's
// prices at that point, and sending them. One of the match page's scripts (football-match.html loads them before
// match-page.js): they share the page's state and each other's functions through window.MatchPage (M).
(function (M) {
  var F = window.Football;
  // (from the page's other scripts, called as they're defined)
  function oddsAt() { return M.oddsAt.apply(this, arguments); }
  function windowBets() { return M.windowBets.apply(this, arguments); }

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

  Object.assign(M, { windowRecord: windowRecord, logWindows: logWindows });
})(window.MatchPage = window.MatchPage || {});
