// The match page, part: The Bets card: Recommended (the value check's picks) and Markets (every market's prices, odds, chance and verdict), pre-match and at each bet window.
// One of the match page's scripts (football-match.html loads them before match-page.js): they share the page's
// state and each other's functions through window.MatchPage (M).
(function (M) {
  var F = window.Football, el = F.el;
  var $ = function (id) { return document.getElementById(id); };
  var matchId = $('page').getAttribute('data-match-id');
  // (from the page's other scripts, called as they're defined)
  function after() { return M.after.apply(this, arguments); }
  function logWindows() { return M.logWindows.apply(this, arguments); }
  function oddsAt() { return M.oddsAt.apply(this, arguments); }
  function periodName() { return M.periodName.apply(this, arguments); }
  function plainRows() { return M.plainRows.apply(this, arguments); }
  function playerCell() { return M.playerCell.apply(this, arguments); }
  function pointOf() { return M.pointOf.apply(this, arguments); }
  function prediction() { return M.prediction.apply(this, arguments); }
  function rowsOf() { return M.rowsOf.apply(this, arguments); }
  function scorerInfo() { return M.scorerInfo.apply(this, arguments); }
  function shortTeam() { return M.shortTeam.apply(this, arguments); }
  function showPrediction() { return M.showPrediction.apply(this, arguments); }
  function showPredictionCard() { return M.showPredictionCard.apply(this, arguments); }
  var tagBadge = F.chanceBadge;   // the chance label (Likely, Outsider...) with the % on hover (football-data.js)
  function verdictBadge(r) {
    return r ? ValueCheck.verdictBadge(r.verdict, M.confidenceName) : el('span', 'text-muted', '–');
  }

  /** An outcome's label, the same way the Value check names its rows. */
  function label(key, o) {
    if (key === 'halftime_fulltime') return o.name.replace('/', ' / ');
    if (key.indexOf('player_') === 0) return o.description || o.name;
    return [o.description, o.name, o.point].filter(function (x) { return x !== undefined && x !== null && x !== ''; }).join(' ');
  }
  function lineOf(o) { return (o.description || '') + '|' + o.point; }

  /**
   * One market as rows {label, o (priced outcome), r (Value check row or null), chance} in display order, and how
   * many go on the card (the rest in "Show all").
   */
  function marketRows(mk, checked) {
    var rows = mk.prices.map(function (o) {
      var name = label(mk.key, o);
      var r = (checked || []).find(function (x) {
        return mk.key.indexOf('player_') === 0 ? F.samePlayer(x.name, name) : x.name === name;
      }) || null;
      return { label: r && mk.key.indexOf('player_') === 0 ? r.name : name, o: o, r: r, chance: r ? r.ours : 1 / o.price };
    });
    // No Value check row: the bookmaker's chance with its margin taken out within each line or market
    var groups = {};
    rows.forEach(function (x) { if (!x.r) (groups[lineOf(x.o)] = groups[lineOf(x.o)] || []).push(x); });
    Object.keys(groups).forEach(function (g) {
      var list = groups[g];
      if (list.length < 2 || mk.key.indexOf('player_') === 0) return;
      var fair = F.fairChances(list.map(function (x) { return x.o.price; }));
      if (fair) list.forEach(function (x, i) { x.chance = fair.chances[i]; });
    });
    var show = rows.length;
    // Every market: best verdict first, then the more likely (our chance), then the bigger odds
    rows.sort(byVerdict);
    var ou = rows.length && rows.every(function (x) { return x.o.name === 'Over' || x.o.name === 'Under'; });
    if (mk.key.indexOf('player_') === 0) {
      // Players: the ones the Value check could check (they have a verdict, so they come first); else the top 5
      var checkedCount = rows.filter(function (x) { return x.r; }).length;
      show = checkedCount || Math.min(5, rows.length);
    } else if (rows.length > 6) {
      show = 5;
    }
    var lines = ou ? Object.keys(rows.reduce(function (set, x) { set[lineOf(x.o)] = 1; return set; }, {})).length : 0;
    return { rows: rows, show: show, more: ou && show < rows.length ? 'Show all ' + lines + ' lines' : null };
  }

  /** Order of the verdicts, best first; prices the Value check couldn't check come last. */
  var VERDICT_ORDER = ['Great Value', 'Good Value', 'Possible Value', 'Fair Price', 'Small Cost', 'Poor Price'];
  function verdictRank(x) {
    var i = x.r ? VERDICT_ORDER.indexOf(x.r.verdict.text) : -1;
    return i < 0 ? VERDICT_ORDER.length : i;
  }
  /** Best verdict first, then the more likely (our chance, e.g. 41% before 38%), then the bigger odds. */
  function byVerdict(a, b) { return verdictRank(a) - verdictRank(b) || (b.chance || 0) - (a.chance || 0) || (b.o.price || 0) - (a.o.price || 0); }

  /**
   * Outcome | Odds | Chance | Verdict. Every table uses the same fixed column widths, so the columns line up from
   * one market to the next (and in Recommended Bets).
   */
  var COLS = ['auto', '5rem', '5.5rem', '6.75rem'];   // Odds wide enough for returns too, e.g. "£2,050" at £50
  // Player markets add Team and Pos after the player's name (e.g. "Zian Flemming  Ipswich  FWD")
  var PLAYER_COLS = ['auto', '4.75rem', '2.75rem', '5rem', '5.5rem', '6.75rem'];
  var TYPED_COLS = ['auto', '4.25rem', '5rem', '5.5rem', '6.75rem'];   // a merged table: + Type (e.g. HT & FT)
  var STAKE_COLS = ['auto', '7.25rem', '5rem', '5.5rem', '6.75rem'];   // Recommended Bets: + Stake (left of Odds)
  function table(rows, title, players, withStake) {
    var typed = rows.some(function (x) { return x.type; });   // a merged table (Goalscorer, Half-Time)
    var fixed = !(typed && players);   // fixed widths so the columns line up from one market to the next
    var widths = (players ? PLAYER_COLS : typed ? TYPED_COLS : withStake ? STAKE_COLS : COLS).slice();
    var w = function () { var x = fixed ? widths.shift() : null; return x === 'auto' ? null : x; };
    var tip = function (node, text) {   // a dash or a reason, explained on hover
      node.setAttribute('data-bs-toggle', 'tooltip'); node.setAttribute('data-bs-title', text); node.style.cursor = 'help';
      return node;
    };
    var dash = function () { return el('span', 'text-muted', '–'); };
    // The market's name is the first heading (e.g. "Match Result  Odds  Chance  Verdict")
    var columns = [];
    if (players) {
      columns.push({ key: 'label', label: title || '', sort: false, width: w(),
        render: function (v) { var info = scorerInfo(v) || {}; return playerCell(info.name || v).firstChild || v; } });
      if (typed) columns.push({ key: 'type', label: 'Type', sort: false, cellClass: 'text-nowrap', width: w() });   // First or Anytime
      columns.push({ key: 'team', label: 'Team', sort: false, cellClass: 'text-muted text-truncate', width: w(),
        format: function (v, x) { var info = scorerInfo(x.label) || {}; return info.team ? shortTeam(info.team) : '–'; } });
      columns.push({ key: 'pos', label: 'Pos', sort: false, cellClass: 'text-muted', width: w(),
        format: function (v, x) { var p = (scorerInfo(x.label) || {}).position; return p ? M.POS_SHORT[p] || p : '–'; },
        cellTitle: function (v, x) { return (scorerInfo(x.label) || {}).position || null; } });
    } else {
      columns.push({ key: 'label', label: title || '', sort: false, width: w() });
      if (typed) columns.push({ key: 'type', label: 'Type', sort: false, cellClass: 'text-nowrap', width: w() });   // e.g. HT, FT or HT & FT
    }
    if (withStake) {   // the Betting Framework's stake for it (the same as the Bets page), the reason on hover
      columns.push({ key: 'stake', label: 'Suggested Stake', align: 'center', sort: false, cellClass: 'fw-semibold text-nowrap', width: w(),
        title: 'The stake the Betting Framework suggests for it: not a bet placed',
        render: function (v, x) {
          var st = x.r ? ValueCheck.stakeFor({ verdict: x.r.verdict, confidence: M.confidenceName, chance: x.r.ours,
                                                player: String(x.key || '').indexOf('player_') === 0 }) : null;
          if (!st) return '–';
          var s = el('span', null, '£' + st.amount);
          s.title = st.why; s.style.cursor = 'help';
          return s;
        } });
    }
    // Odds: coloured by the bookmaker's own chance (margin removed), its raw chance and the same without the margin on
    // hover ("10/3 · 23.1% (21.7% no margin)"). No odds for this point in the match: a dash (why on hover), no verdict.
    columns.push({ key: 'odds', label: 'Odds', align: 'center', sort: false, cellClass: 'text-nowrap', width: w(), render: function (v, x) {
      if (!x.o.price) return x.hint ? tip(dash(), x.hint) : dash();
      return F.oddsBadge(x.o.price, x.r ? x.r.fair : x.chance);
    } });
    columns.push({ key: 'chance', label: 'Chance', align: 'center', sort: false, cellClass: 'text-nowrap', width: w(), render: function (v, x) {
      return x.chance == null && !x.o.price ? dash() : tagBadge(x.chance);
    } });
    columns.push({ key: 'verdict', label: 'Verdict', align: 'center', sort: false, cellClass: 'text-nowrap', width: w(), render: function (v, x) {
      return x.o.price ? verdictBadge(x.r) : tip(dash(), 'No verdict without odds for this point in the match.');
    } });
    var t = UI.table({ columns: columns, rows: rows, className: 'stats-table market-table' });
    if (!fixed) t.classList.add('table-responsive');   // the merged table sizes itself; scrolls sideways if too narrow
    return t;
  }

  /**
   * The Bets card's footer: "Updated 5 minutes ago" (when the odds shown were fetched, counting up like the Live
   * Match card's), or a plain note when there's no time to show.
   */
  var oddsFetchedAt = null, oddsTimer = null;
  function oddsNote(iso, text) {
    oddsFetchedAt = iso || null;
    var show = function () { if (oddsFetchedAt) $('marketsNote').textContent = Live.updatedText(oddsFetchedAt); };
    $('marketsNote').textContent = text || '';
    show();
    if (oddsFetchedAt && !oddsTimer) oddsTimer = setInterval(show, 15000);
  }

  /**
   * Redraws Bets and Prediction (and logs the prediction) once what the page is waiting for has stopped arriving: the
   * calls made in the same moment (the stats, the squads, the odds, the live point as the page opens) make one draw,
   * so the sums are done once. drawNow: straight away.
   */
  var drawQueued = false;
  function draw() {
    if (drawQueued) return;
    drawQueued = true;
    setTimeout(function () { drawQueued = false; drawNow(); }, 0);
  }
  function drawNow() {
    if (!M.ev) return;
    var box = $('markets'), bk = F.pickBook(M.ev), name = F.bookmakerName();
    $('marketsTitle').textContent = 'Bets · ' + name + ' · Pre-Match';
    box.replaceChildren();
    // no pre-match odds (Refresh Odds not run for it) but a point in the match picked: that point's saved odds (the
    // bet window fetched them by itself) still show, as with pre-match odds; only Pre-Match says there are none
    if (!bk && M.liveView && M.liveView.period) bk = { key: F.bookmaker(), title: name, markets: [] };
    if (!bk) {
      // Refresh Odds has run for this competition but brought nothing for this match (or not from this bookmaker):
      // say so simply; not run yet: how to get them
      var tried = !!M.ev.fetchedAt;
      // (the template's Empty)
      box.appendChild(tried ? UI.empty('No ' + name + ' odds found')
        : UI.empty('No ' + name + ' odds yet', 'Refresh Odds on the Football page with ' + name + ' picked.'));
      $('bestBets').replaceChildren(tried ? UI.empty('No odds found', 'The bookmaker had none for this game when Refresh Odds last looked.')
      : UI.empty('No odds to check yet', 'Refresh Odds on the Football page.'));
      oddsNote(tried ? M.ev.fetchedAt : null, '');
      var noOdds = M.views ? ValueCheck.analyse(M.ev, M.views.home, M.views.away, ValueCheck.DEFAULT_STAKE) : null;   // needs no odds
      showPredictionCard(noOdds);
      if (noOdds) showPrediction(noOdds);   // Team Profile's Goals tab: Predicted Goals, and the better side in bold
      return;
    }
    var a = M.views ? ValueCheck.analyse(M.ev, M.views.home, M.views.away, F.stake() || ValueCheck.DEFAULT_STAKE) : null;
    M.confidenceName = a ? a.level.name : null;
    var checked = {};
    if (a) {
      checked.h2h = a.rows;
      (a.markets || []).forEach(function (mk) { checked[mk.key] = mk.rows; });
    }
    var all = [];   // every checked outcome, for Recommended Bets
    // Related markets share one table with a Type column (one row per bet), where the first of them would be:
    // First / Anytime Goalscorer, and the results: full time (FT), first half (HT) and half-time/full-time (HT & FT)
    var MERGED = [
      { title: 'Goalscorer', types: { player_first_goal_scorer: 'First', player_goal_scorer_anytime: 'Anytime' } },
      { title: 'Result', types: { h2h: 'FT', h2h_3_way_h1: 'HT', halftime_fulltime: 'HT & FT' } }
    ];
    var shown = {};
    var inPlay = M.liveView && M.liveView.period;   // a point in the match: the card shows that point's odds instead
    bk.markets.forEach(function (mk) {
      var title = F.MARKET_NAMES[mk.key] || mk.key;
      var m = marketRows(mk, checked[mk.key]);
      m.rows.forEach(function (x) { if (x.r) all.push({ market: title, key: mk.key, x: x }); });
      if (inPlay) return;   // Recommended Bets still gets the pre-match prices (for Pre-Match)
      var merge = MERGED.find(function (g) { return g.types[mk.key]; });
      var parts = merge ? bk.markets.filter(function (x) { return merge.types[x.key]; }) : [];
      if (parts.length > 1) {
        if (shown[merge.title]) return;
        shown[merge.title] = true;
        var rows = [];
        parts.forEach(function (pm) {
          marketRows(pm, checked[pm.key]).rows.forEach(function (x) { rows.push(Object.assign({ type: merge.types[pm.key] }, x)); });
        });
        rows.sort(byVerdict);   // best verdict first, then most likely, whichever type
        // 5 rows on the card (players: best verdict first), the rest in the Show all pop-up
        m = { rows: rows, show: Math.min(5, rows.length) };
        title = merge.title;
      }
      var players = mk.key.indexOf('player_') === 0;
      var t = table(m.rows.slice(0, m.show), title, players);
      if (box.children.length) t.classList.add('mt-3');   // a gap after the market above
      box.appendChild(t);
      if (m.rows.length > m.show) {
        var more = UI.link(m.more || 'Show all ' + m.rows.length, '#', { onClick: function () {   // (the kit's Link)
          UI.modal({ title: title + ' · ' + name, size: 'lg', body: table(m.sortAll ? m.sortAll(m.rows) : m.rows, title, players) });
        } });
        more.classList.add('small', 'd-inline-block', 'mt-1');
        box.appendChild(more);
      }
    });
    var h2h = bk.markets.find(function (mk) { return mk.key === 'h2h'; });
    var margin = h2h ? F.fairChances(h2h.prices.map(function (o) { return o.price; })) : null;
    oddsNote(M.ev.fetchedAt);   // "Updated 5 minutes ago": when these odds were fetched
    if (inPlay) inPlayMarkets(box, bk, M.liveView, name, a);
    bestBets(a, all, margin);
  }

  /**
   * Recommended Bets: value prices (Great / Good / Possible Value) across every market, best average return first.
   * None: "No Bet", as the framework says.
   */
  function bestBets(a, all, margin) {
    M.lastBest = [a, all, margin];
    var box = $('bestBets');
    box.replaceChildren();
    if (!a) {
      box.appendChild(M.views ? UI.empty('Not enough results yet', 'Refresh Matches on the Football page brings in more of both teams\' games.')
        : M.noStats ? UI.empty('No Bet', 'This game\'s teams aren\'t in the saved tables yet: run Refresh Matches on the Football page.') : UI.loading());
      return;
    }
    var live = M.liveView && M.liveView.period ? M.liveView : null;   // a point in the match (FT says there's nothing left)
    if (live) return inPlayBets(a, live);
    // little history (e.g. Champions League clubs: their games in it only, or internationals): say so, and how it's handled
    if (a.level && (a.level.name === 'Low' || a.level.name === 'Very Low')) {
      var thin = UI.block('info', 'Little history', a.games + ' game' + (a.games === 1 ? '' : 's') + ' each (confidence ' +
        a.level.name + '), so our stats move the bookmaker\'s chances by at most ' +
        Math.round(ValueCheck.CONSTANTS.MAX_NUDGE[a.level.name] * 100) + ' points, and Good Value shows as Possible Value.');   // (the kit's Info block)
      box.appendChild(thin);
    }
    // The same bets, in the same order, as this match on the Recommended Bets page (ValueCheck.recommend)
    var checked = all.map(function (b) {
      return { key: b.key, ret: b.x.r.ret, chance: b.x.r.ours, price: b.x.o.price, verdict: b.x.r.verdict, b: b };
    });
    var picks = ValueCheck.recommend(checked);
    if (!picks.length) {
      box.appendChild(UI.empty('No Bet', 'Nothing is worth betting on at these prices.'));
    } else {
      var rows = picks.map(function (p) { return Object.assign({}, p.b.x, { label: p.b.x.label + ' · ' + p.b.market, key: p.key }); });
      box.appendChild(table(rows, 'Bet', false, true));
    }

    showPredictionCard(a);
    // the prediction log (before kick-off only): scored against the result later, for the accuracy report
    if (a && new Date(M.ev.kickoffAt) > new Date()) {
      var preRec = ValueCheck.record(M.ev, a, M.teamIds[0], M.teamIds[1]);
      if (preRec) preRec.predictionRows = plainRows(rowsOf(function () { prediction(a); }));   // the card, kept at kick-off
      ValueCheck.log(preRec);
    }
    if (a) logWindows(a);   // and the bet windows saved so far
    showPrediction(a);
  }

  /**
   * In-play Recommended Bets for the point picked in Live Match Stats: our chances from the score, the time left and the
   * live stats, and the lowest price worth taking (no live odds yet: compare with the bookmaker's app).
   */
  /** Markets the bookmaker is asked for in-play (the rest close at kick-off). */
  var IN_PLAY_KEYS = ['h2h', 'draw_no_bet', 'alternate_totals', 'totals', 'btts'];
  /**
   * The Markets card at a point in the match: our in-play chance for each outcome (score so far + goals still to
   * come), with the prices saved for that point and their verdicts, or "–" for odds and verdict when none were saved.
   * FT: the markets are closed.
   */
  /**
   * In-play anytime goalscorer: his share of his team's goals (pre-match: his expected goals / the team's) times the
   * goals his team still has to come (InPlay.rates), so the chance he scores in the time left. Doesn't know who's on
   * the pitch (a player subbed off or on the bench still gets a chance). Null if he isn't in the scorer tables.
   */
  function scorerNow(a, r, o) {
    if (!a || !o || !o.description) return null;
    var p = ValueCheck.scorerChances(a.view || a.model).find(function (x) { return F.samePlayer(x.name, o.description); });
    if (!p || !(p.lam > 0)) return null;
    var left = p.side === 'home' ? r.home : r.away;
    return 1 - Math.exp(-(p.x / p.lam) * left);
  }
  function inPlayMarkets(box, bk, snap, name, a) {
    var point = pointOf(snap), saved = oddsAt(snap);
    var r = a && snap.period !== 'PRE' ? InPlay.rates(a.view || a.model, snap) : null, names = [M.ev.homeName, M.ev.awayName];
    $('marketsTitle').textContent = 'Bets · ' + name + ' · ' + periodName(point);
    if (point === 'FT') { box.appendChild(el('div', 'text-muted', 'Markets Closed')); oddsNote(null, ''); return; }
    var markets = saved ? saved.markets : bk.markets.filter(function (mk) { return IN_PLAY_KEYS.indexOf(mk.key) >= 0; });
    markets.forEach(function (mk) {
      var title = F.MARKET_NAMES[mk.key] || mk.key;
      var rows = saved ? marketRows(mk, null).rows : mk.prices.map(function (o) {
        return { label: label(mk.key, o), o: { name: o.name, point: o.point, price: null }, chance: null, r: null,
                 hint: 'No odds saved for this point in the match.' };
      });
      rows.forEach(function (x) {
        var ours = r ? (mk.key === 'player_goal_scorer_anytime' ? scorerNow(a, r, x.o) : InPlay.chanceFor(r, names, mk.key, x.o)) : null;
        if (ours === null || isNaN(ours)) { if (!saved) x.chance = null; return; }
        if (x.o.price) {   // the bookmaker's chance (margin removed) stays on the odds badge; ours on Chance + verdict
          var ret = ours * x.o.price - 1;
          x.r = { ours: ours, fair: x.chance, ret: ret, verdict: ValueCheck.label(ret, ours, a.level.name) };
        }
        x.chance = ours;
      });
      rows = rows.filter(function (x) { return x.chance === null || (x.chance > 0.005 && x.chance < 0.995); });   // settled ones
      if (saved) rows.sort(byVerdict);   // best verdict first; without odds, the bookmaker's own order (by line)
      var show = rows.length > 6 ? 5 : rows.length;
      var t = table(rows.slice(0, show), title);
      if (box.children.length) t.classList.add('mt-3');
      box.appendChild(t);
      if (rows.length > show) {
        var more = el('a', 'small d-inline-block mt-1 link-secondary', 'Show all ' + rows.length);
        more.href = '#';
        more.addEventListener('click', function (e) {
          e.preventDefault();
          UI.modal({ title: title + ' · ' + name + ' · ' + periodName(point), size: 'lg', body: table(rows, title) });
        });
        box.appendChild(more);
      }
    });
    // a window without odds: the bookmaker had its markets suspended then (the app tries again for a few minutes)
    if (saved) oddsNote(saved.fetchedAt);
    else oddsNote(null, !snap.live ? 'No ' + name + ' odds for this point: its in-play markets were suspended.' : '');
  }

  function loadFrozenBets() {
    if (M.frozenAsked || !M.ev) return;
    M.frozenAsked = true;
    F.allItems('/api/predictions').then(function (predictions) {
      predictions.forEach(function (p) {
        if (p.matchId !== M.ev.id) return;
        if (p.point !== 'PRE' && Array.isArray(p.recommended)) M.frozenBets[p.point] = p.recommended;
        if (Array.isArray(p.predictionRows)) M.frozenPred[p.point] = p.predictionRows;
      });
      if (Object.keys(M.frozenBets).length || Object.keys(M.frozenPred).length) draw();
    }).catch(function () { /* worked out as usual */ });
  }
  /** The rows the in-play Recommended Bets would list for a window, without drawing them (for the log). */
  function windowBets(a, snap) {
    var rows = [], check = Live.checklist(snap.rows);
    InPlay.render(el('div'), M.ev, a.view || a.model, snap, check, Live.setup(check, snap.homeScore, snap.awayScore), {
      table: function (r) { rows = r; return el('table'); }, confidence: a.level.name,
      markets: oddsAt(snap) ? oddsAt(snap).markets : null
    });
    return rows.map(function (x) {
      return { label: x.label, o: { price: x.o.price }, chance: x.chance, fits: x.fits, hint: x.hint,
               r: x.r && { ours: x.r.ours, fair: x.r.fair, ret: x.r.ret, verdict: x.r.verdict } };
    });
  }

  function inPlayBets(a, snap) {
    var box = $('bestBets');
    var check = Live.checklist(snap.rows);
    var holder = el('div');
    box.appendChild(holder);
    loadFrozenBets();
    var kept = !snap.live && M.frozenBets[pointOf(snap)];
    if (kept) {   // a bet window: what it recommended at the time
      if (kept.length) holder.appendChild(table(kept, 'In-play bet'));
      else holder.appendChild(el('div', 'text-muted', 'No Bet'));
      showPredictionCard(a);
      showPrediction(a);
      return;
    }
    var r = InPlay.render(holder, M.ev, a.view || a.model, snap, check, Live.setup(check, snap.homeScore, snap.awayScore), {
      table: table, confidence: a.level.name,
      markets: oddsAt(snap) ? oddsAt(snap).markets : null   // each point's odds: fetched when it's saved (30', HT...)
    });
    showPredictionCard(a);
    showPrediction(a);
  }


  Object.assign(M, { drawNow: drawNow, bestBets: bestBets, draw: draw, label: label, table: table, windowBets: windowBets });
})(window.MatchPage = window.MatchPage || {});
