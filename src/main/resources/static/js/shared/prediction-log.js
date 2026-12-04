// The prediction log: what the Value Check predicted before (and during) each game, sent to the server, and the
// accuracy report scored against results. Part of ValueCheck (value-check.js, loaded first): adds record, log, settle,
// report and MODEL_VERSION to it.
(function () {
  var V = window.ValueCheck;

  var MODEL_VERSION = '2026-12-03';   // change when the model changes (the report compares versions). v3: spec 001

  /**
   * A pre-match prediction to log: our chances, the bookmaker's (margin removed) and prices, and the Recommended
   * Bets. ids: the teams' saved ids (to find the result later). Null without a model.
   */
  function record(ev, a, homeTeamId, awayTeamId) {
    if (!a || !a.model || homeTeamId == null || awayTeamId == null) return null;
    var m = a.model, h2h = a.rows || [];
    var rec = { matchId: ev.id, point: 'PRE', kickoff: ev.kickoffAt, competition: ev.compKey, home: ev.homeName,
                away: ev.awayName, homeTeamId: homeTeamId, awayTeamId: awayTeamId, version: MODEL_VERSION,
                confidence: a.level ? a.level.name : null,
                chances: { home: m.home, draw: m.draw, away: m.away, over25: m.over25, btts: m.btts, lh: m.lh, la: m.la } };
    if (a.view && a.view.fitted) {   // what the Prediction card showed (the stats model is chances)
      rec.view = { home: a.view.home, draw: a.view.draw, away: a.view.away, over25: a.view.over25, btts: a.view.btts,
                   lh: a.view.lh, la: a.view.la };
    }
    if (h2h.length === 3) {
      rec.odds = { home: h2h[0].price, draw: h2h[1].price, away: h2h[2].price };
      rec.bookmaker = { home: h2h[0].fair, draw: h2h[1].fair, away: h2h[2].fair };
      rec.ours = { home: h2h[0].ours, draw: h2h[1].ours, away: h2h[2].ours };   // after the nudge (what the verdicts use)
    }
    var all = [];
    h2h.forEach(function (x) { all.push({ key: 'h2h', x: x }); });
    (a.markets || []).forEach(function (mk) { (mk.rows || []).forEach(function (x) { all.push({ key: mk.key, x: x }); }); });
    rec.recommended = V.recommend(all.map(function (b) {
      return { key: b.key, name: b.x.name, ret: b.x.ret, chance: b.x.ours, price: b.x.price, verdict: b.x.verdict };
    })).map(function (b) { return { key: b.key, name: b.name, price: b.price, chance: b.chance }; });
    return rec;
  }

  var sent = {};
  /** Sends a prediction to the log (once per page load per match and point; the server keeps the last pre-match one). */
  function log(rec) {
    if (!rec || !window.fetch) return;
    var k = rec.matchId + '|' + rec.point, body = JSON.stringify(rec);
    // a bet window once; pre-match again whenever it changes (e.g. once the squads are in), until kick-off
    if (sent[k] && (rec.point !== 'PRE' || sent[k] === body)) return;
    sent[k] = body;
    fetch('/api/predictions', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: body })
      .catch(function () { delete sent[k]; });
  }

  /**
   * Settles a logged bet against the final score: true (won), false (lost) or null (can't tell from the score:
   * goalscorers, half-time markets...). For the report's Recommended Bets profit.
   */
  function settle(b, home, away, result) {
    var h = result.home, a = result.away, n = String(b.name);
    if (b.key === 'h2h') return n === home ? h > a : n === away ? a > h : n === 'Draw' ? h === a : null;
    if (b.key === 'btts') return n === 'Yes' ? h > 0 && a > 0 : n === 'No' ? !(h > 0 && a > 0) : null;
    if (b.key === 'totals' || b.key === 'alternate_totals') {
      var mt = /^(Over|Under)\s+([\d.]+)$/.exec(n);
      if (!mt) return null;
      var line = parseFloat(mt[2]);
      return mt[1] === 'Over' ? h + a > line : h + a < line;
    }
    if (b.key === 'draw_no_bet') return h === a ? null : n === home ? h > a : a > h;
    return null;
  }

  /**
   * The accuracy report from logged predictions with results: for each point (PRE, HT, 60...), how many games, how
   * often the most likely result happened, and log loss (lower is better) for ours and the bookmaker's chances; a
   * calibration table (when we said ~X%, how often it happened); and Recommended Bets' profit at £1 each.
   */
  function report(rows) {
    var byPoint = {}, buckets = [], bets = { n: 0, won: 0, staked: 0, returned: 0, unsettled: 0 };
    for (var i = 0; i < 10; i++) buckets.push({ from: i / 10, said: 0, n: 0, happened: 0 });
    (rows || []).forEach(function (p) {
      if (!p.result || !p.chances) return;
      var r = p.result, out = r.home > r.away ? 'home' : r.home === r.away ? 'draw' : 'away';
      var pt = byPoint[p.point] = byPoint[p.point] || { point: p.point, n: 0, right: 0, ours: 0, book: 0, nBook: 0, bookRight: 0 };
      var ch = p.ours || p.chances, top = ['home', 'draw', 'away'].reduce(function (x, y) { return ch[y] > ch[x] ? y : x; });
      pt.n++;
      if (top === out) pt.right++;
      pt.ours += -Math.log(Math.max(1e-6, ch[out]));
      if (p.bookmaker) {
        var bk = p.bookmaker, btop = ['home', 'draw', 'away'].reduce(function (x, y) { return bk[y] > bk[x] ? y : x; });
        pt.nBook++;
        pt.book += -Math.log(Math.max(1e-6, bk[out]));
        if (btop === out) pt.bookRight++;
      }
      if (p.point === 'PRE') {
        ['home', 'draw', 'away'].forEach(function (o) {   // calibration: pre-match chances only
          var c = ch[o], b = buckets[Math.min(9, Math.floor(c * 10))];
          b.n++; b.said += c; if (o === out) b.happened++;
        });
        (p.recommended || []).forEach(function (b) {
          var won = settle(b, p.home, p.away, r);
          if (won === null) { bets.unsettled++; return; }
          bets.n++; bets.staked += 1;
          if (won) { bets.won++; bets.returned += b.price; }
        });
      }
    });
    var pending = (rows || []).filter(function (p) { return !p.result; }).length;
    var points = Object.keys(byPoint).map(function (k) {
      var x = byPoint[k];
      return { point: k, games: x.n, right: x.right / x.n, logLoss: x.ours / x.n,
               bookGames: x.nBook, bookRight: x.nBook ? x.bookRight / x.nBook : null, bookLogLoss: x.nBook ? x.book / x.nBook : null };
    });
    var ORDER = ['PRE', '10', '25', '30', 'HT', '60', '80'];   // 10, 25: older logs
    points.sort(function (a, b) { return ORDER.indexOf(a.point) - ORDER.indexOf(b.point); });
    return { points: points, calibration: buckets.filter(function (b) { return b.n; }).map(function (b) {
               return { from: b.from, to: b.from + 0.1, n: b.n, said: b.said / b.n, happened: b.happened / b.n };
             }),
             bets: { n: bets.n, won: bets.won, profit: bets.returned - bets.staked, unsettled: bets.unsettled },
             pending: pending };
  }

  V.record = record;
  V.log = log;
  V.settle = settle;
  V.report = report;
  V.MODEL_VERSION = MODEL_VERSION;
})();
