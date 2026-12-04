// The Value Check card on the match page: each market's outcomes with their chance tag and price verdict, the
// Goalscorer table, and the badges the Football and Bets pages reuse. Part of ValueCheck (value-check.js, loaded
// first): adds render, rerender, pair and confidenceBadge to it.
(function () {
  var V = window.ValueCheck, F = window.Football, el = F.el;
  var last = null;          // last render arguments, so a stake change can redraw

  /** Coloured confidence badge (same colours as the odds badges), with an explanation on hover. */
  function confidenceBadge(a) {
    var cb = el('span', 'badge rounded-pill ' + a.level.cls, a.level.name);
    cb.style.cursor = 'help';
    cb.setAttribute('data-bs-toggle', 'tooltip');
    cb.setAttribute('data-bs-title', 'Confidence: how much to trust these verdicts.\nBased on ' + a.games +
      ' home/away games per team (Very Low under 4, Low 4-7, Medium 8-11, High 12-19, Very High 20+).');
    return cb;
  }

  function render(box, ev, homeViews, awayViews) {
    last = [box, ev, homeViews, awayViews];
    var stake = F.stake() || V.DEFAULT_STAKE;
    box.replaceChildren();
    var a = V.analyse(ev, homeViews, awayViews, stake);
    if (!a) { box.appendChild(el('p', 'text-muted mb-0', 'Not enough results yet to estimate chances.')); return; }
    var m = a.model;
    // Confidence isn't shown: it limits how far the stats move Sky Bet's chances and turns
    // "Good Value" into "Possible Value" when data is thin, so the verdict already reflects it.

    /** Each outcome with its chance tag and price verdict. */
    function table(rows) {
      var t = el('table', 'table table-sm align-middle mb-0 stats-table');
      var tb = el('tbody');
      rows.forEach(function (r) {
        var tr = el('tr');
        tr.appendChild(el('td', null, r.name));
        var verdict = el('td', 'text-nowrap text-end');
        var tag = V.tagBadge(r.tag, r.ours);
        tag.classList.add('me-1');
        verdict.appendChild(tag);
        verdict.appendChild(V.verdictBadge(r.verdict, a.level.name));
        tr.appendChild(verdict);
        tb.appendChild(tr);
      });
      t.appendChild(tb);
      return t;
    }

    /** One market: the first `show` rows on the card, everything in the "Show all" pop-up (like the odds card). */
    function section(title, rows, show, lines) {
      box.appendChild(el('div', 'section-label', title));
      box.appendChild(table(rows.slice(0, show)));
      if (rows.length > show) {
        var more = el('a', 'small d-inline-block mt-1 link-secondary', 'Show all ' + (lines ? rows.length / 2 + ' lines' : rows.length));
        more.href = '#';
        more.addEventListener('click', function (e) {
          e.preventDefault();
          // lines in order (0.5, 1.5...) in the pop-up; other markets most likely first
          var all = lines ? rows.slice().sort(function (x, y) { return parseFloat(x.name.split(' ').pop()) - parseFloat(y.name.split(' ').pop()); }) : rows;
          UI.modal({ title: title + ' · Value Check', size: 'lg', body: table(all) });
        });
        box.appendChild(more);
      }
    }

    /**
     * Goalscorer: one row per player, First and Anytime columns, each with its chance tag and price verdict side by side.
     * The 5 most likely (anytime) on the card, everyone checked in the "Show all" pop-up.
     */
    function scorerSection(first, any) {
      var cols = [first, any].filter(Boolean), heads = [first ? 'First' : null, any ? 'Anytime' : null].filter(Boolean);
      var names = [];
      [any, first].filter(Boolean).forEach(function (mk) {
        mk.rows.forEach(function (r) { if (names.indexOf(r.name) < 0) names.push(r.name); });
      });
      var find = function (mk, n) { return mk.rows.find(function (r) { return r.name === n; }); };
      function scorerTable(list) {
        var t = el('table', 'table table-sm align-middle mb-0 stats-table');
        var head = el('tr');   // bold, dark headers
        head.appendChild(el('th', 'fw-semibold', 'Player'));
        heads.forEach(function (h) { head.appendChild(el('th', 'fw-semibold', h)); });   // First / Anytime, left-aligned
        var thead = el('thead'); thead.appendChild(head); t.appendChild(thead);
        var tb = el('tbody');
        list.forEach(function (n) {
          var tr = el('tr');
          tr.appendChild(el('td', null, n));
          cols.forEach(function (mk) {
            var r = find(mk, n), td = el('td');
            if (r) {
              var stack = el('div', 'd-inline-flex align-items-center gap-1 text-nowrap');   // chance tag, then price verdict
              stack.append(V.tagBadge(r.tag, r.ours), V.verdictBadge(r.verdict, a.level.name));
              td.appendChild(stack);
            } else {
              td.appendChild(el('span', 'text-muted', '–'));
            }
            tr.appendChild(td);
          });
          tb.appendChild(tr);
        });
        t.appendChild(tb);
        return t;
      }
      box.appendChild(el('div', 'section-label', 'Goalscorer'));
      box.appendChild(scorerTable(names.slice(0, 5)));
      if (names.length > 5) {
        var more = el('a', 'small d-inline-block mt-1 link-secondary', 'Show all ' + names.length + ' players');
        more.href = '#';
        more.addEventListener('click', function (e) {
          e.preventDefault();
          UI.modal({ title: 'Goalscorer · Value Check', size: 'lg', body: scorerTable(names) });
        });
        box.appendChild(more);
      }
    }

    if (a.rows.length) section('Match Result', a.rows, 3);
    else box.appendChild(el('p', 'text-muted', 'No ' + F.bookmakerName() + ' match odds saved for this game: Refresh Odds on the Football page.'));
    var firstGs = a.markets.find(function (mk) { return mk.key === 'player_first_goal_scorer'; });
    var anyGs = a.markets.find(function (mk) { return mk.key === 'player_goal_scorer_anytime'; });
    var scorersDone = false;
    a.markets.forEach(function (mk) {
      if (mk === firstGs || mk === anyGs) {   // one Goalscorer table, where the first of them would be
        if (!scorersDone) scorerSection(firstGs, anyGs);
        scorersDone = true;
        return;
      }
      section(F.MARKET_NAMES[mk.key] || mk.key, mk.rows, mk.show, mk.lines);
    });
    if (!a.markets.length && a.rows.length) {
      box.appendChild(el('p', 'small text-muted mt-2 mb-0', 'Tick more markets in Refresh Odds to check them too.'));
    }
    if (a.skipped.length) {
      var names = a.skipped.map(function (k) { return F.MARKET_NAMES[k] || k; })
        .filter(function (n, i, all) { return all.indexOf(n) === i; }).join(', ');
      box.appendChild(el('p', 'small text-muted mt-2 mb-0', 'Not checked yet: ' + names + '.'));
    }

    box.appendChild(el('div', 'small text-muted mt-2',
      'Expected goals ' + m.lh.toFixed(1) + '–' + m.la.toFixed(1) + '. Verdicts judge the price, not the result. Not financial advice.'));
  }

  /**
   * "Team  [Coin Flip] [Fair Price]" for one outcome row from V.analyse(), with the same tooltips as the match page.
   * withName: include the team name in front.
   */
  function pair(r, withName) {
    var wrap = el('span', 'd-inline-flex align-items-center gap-1 text-nowrap');
    if (withName) wrap.appendChild(el('span', 'fw-semibold me-1', r.name));
    if (r.tag) wrap.appendChild(V.tagBadge(r.tag, r.ours));   // the Football page's pick column
    var vb = V.verdictBadge(r.verdict, r.confidence);
    wrap.appendChild(vb);
    return wrap;
  }

  /** Redraw with the current Stake box value (called when the stake changes). */
  function rerender() { if (last) render.apply(null, last); }

  V.render = render;
  V.rerender = rerender;
  V.pair = pair;
  V.confidenceBadge = confidenceBadge;
})();
