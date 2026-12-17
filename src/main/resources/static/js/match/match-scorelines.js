// The match page, part: the Prediction card's scorelines (out of match-prediction.js, js-tidy): the most likely final
// score that agrees with the card's other calls, and the half-time score on the way to it. Plain maths (ValueCheck's
// Poisson); shared through window.MatchPage (M). football-match.html loads it before match-prediction.js.
(function (M) {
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

  Object.assign(M, { likelyScore: likelyScore, htOnTheWay: htOnTheWay });
})(window.MatchPage = window.MatchPage || {});
