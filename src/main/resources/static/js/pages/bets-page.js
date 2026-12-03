// The Bets page (templates/betting/bets.html): Recommended Bets across matches, Suggested Stake, Model Accuracy. Built from the
// template's kit (UI): the page's title, the filters, a card per day with its table, the Model Accuracy card.
// Needs football-data.js, value-check.js, match-stats.js and favourites.js loaded first.
(function () {
  var F = window.Football, el = F.el;
  var $ = function (id) { return document.getElementById(id); };
  var matches = [], teamsByComp = {}, results = {}, favs = [];   // results: match id -> analysis, or 'none'

  // ---- the page's title, then the filters: competition and ★ Favourites (remembered in this browser) ----
  $('head').replaceWith(UI.page('Recommended Bets'));
  var compSelect = UI.select([['', 'All competitions']], '', function () { render(); });
  compSelect.id = 'filterComp';
  var favToggle = UI.multiToggle('betsFavs', [['fav', '★ Favourites']], [], function () { render(); });
  $('filters').appendChild(UI.inline([compSelect, favToggle]));
  var SOURCES = [['the-odds-api.com', 'https://the-odds-api.com'], ['goal-api.com', 'https://goal-api.com']];

  /**
   * The page works on plain bets, the same for every sport (football now, horse racing later):
   *   { sport, time (ISO), event ("Forest v Chelsea"), where ("Premier League"), selection ("Draw"), market
   *     ("Match Result"), price, fair (bookmaker's chance), chance (ours), tag, verdict, ret, confidence, player, url,
   *     and optionally home / away / compKey: the two teams, shown with their badges, and fav: a favourite is playing }
   */
  /** A football match's recommended bets: the same as its match page's Best Bets (ValueCheck.recommend). */
  function footballBets(m, a) {
    var out = [];
    var add = function (market, rows, key) {
      rows.forEach(function (r) {
        out.push({ key: key, sport: 'Football', time: m.commence_time, event: m.home_team + ' v ' + m.away_team, where: m.comp,
                   home: m.home_team, away: m.away_team, compKey: m.compKey, fav: isFav(m),
                   selection: r.name, market: market, price: r.price, fair: r.fair, chance: r.ours, tag: r.tag,
                   verdict: r.verdict, ret: r.ret, confidence: a.level.name, player: key.indexOf('player_') === 0,
                   url: '/football/match/' + encodeURIComponent(m.id) });
      });
    };
    add('Match Result', a.rows || [], 'h2h');
    (a.markets || []).forEach(function (mk) { add(F.MARKET_NAMES[mk.key] || mk.key, mk.rows, mk.key); });
    return ValueCheck.recommend(out);
  }


  function isFav(m) { return Favourites.playing(favs, m); }

  /** Recommended stake: the Betting Framework's §2 rule, shared with the match page (ValueCheck.stakeFor). */
  function stakeFor(b) { return ValueCheck.stakeFor(b); }

  /** Each day's table: the same column widths in every day's card (like the Football list), best bet first. */
  var COLUMNS = [
    // ★ when a favourite team is playing, as on the Football list
    { key: 'fav', label: '', width: '1.5rem', sort: false, render: function (fav) {
      var star = el('span', fav ? 'text-body' : 'text-muted', fav ? '★' : '☆');
      star.title = fav ? 'Favourite team playing' : 'No favourite team playing (set them in Favourites on the Football page)';
      return star;
    } },
    { key: 'time', label: 'Time', width: '3.5rem', sort: false, cellClass: 'text-nowrap', format: function (v) { return F.time(v); } },
    // Event: what it is and where (any sport), e.g. "Forest v Chelsea" / "Football · Premier League"
    { key: 'event', label: 'Event', sort: false, render: function (v, b) { return eventCell(b); } },
    // Bet: the selection and its market, e.g. "Draw" / "Match Result"
    { key: 'selection', label: 'Bet', width: '10rem', sort: false, render: function (v, b) {
      return [el('div', 'fw-semibold', b.selection), el('div', 'text-muted', b.market)];
    } },
    // the stake the framework suggests, its rule on hover
    { key: 'stake', label: 'Suggested Stake', width: '7.25rem', align: 'center', sort: false, cellClass: 'fw-semibold',
      render: function (v, b) {
        var st = stakeFor(b), s = el('span', null, '£' + st.amount);
        s.setAttribute('data-bs-toggle', 'tooltip');
        s.setAttribute('data-bs-title', st.why + '. Daily limit £20 and 5 bets.');   // why this amount
        s.style.cursor = 'help';
        return s;
      } },
    { key: 'price', label: 'Odds', width: '5.5rem', align: 'center', sort: false, render: function (v, b) { return F.oddsBadge(b.price, b.fair); } },
    { key: 'tag', label: 'Chance', width: '6rem', align: 'center', sort: false, render: function (v, b) { return ValueCheck.tagBadge(b.tag, b.chance); } },
    { key: 'verdict', label: 'Verdict', width: '7rem', align: 'center', sort: false,
      render: function (v, b) { return ValueCheck.verdictBadge(b.verdict, b.confidence); } }
  ];

  /** The Event cell: the two teams with their badges (as on the Football list), then the sport and where. */
  function eventCell(b) {
    var out = [];
    if (b.home && b.away) {
      var teams = teamsByComp[b.compKey] || [];
      var line = el('div', 'fw-semibold d-flex flex-wrap align-items-center column-gap-1');
      var side = function (name) {   // badge and name stay together if the line wraps
        var t = el('span', 'd-inline-flex align-items-center gap-1 text-nowrap');
        t.appendChild(F.logo(teams, name, 20));
        t.appendChild(el('span', null, name));
        return t;
      };
      line.append(side(b.home), el('span', 'text-muted fw-normal mx-1', 'v'), side(b.away));
      out.push(line);
    } else {
      out.push(el('div', 'fw-semibold', b.event));
    }
    out.push(el('div', 'text-muted', b.sport + ' · ' + b.where));
    return out;
  }

  function render() {
    var list = $('list'), comp = compSelect.value, onlyFavs = favToggle.picked().length > 0;
    var shown = matches.filter(function (m) { return (!comp || m.comp === comp) && (!onlyFavs || isFav(m)); });
    var pending = shown.filter(function (m) { return results[m.id] === undefined; }).length;
    var unchecked = shown.filter(function (m) { return results[m.id] === 'none'; }).length;
    var bets = [];
    shown.forEach(function (m) { var a = results[m.id]; if (a && a !== 'none') bets = bets.concat(footballBets(m, a)); });
    list.replaceChildren();
    if (!bets.length) {
      list.appendChild(UI.card({ title: 'Bets', body: pending ? UI.loading('Checking the upcoming games…')
        : UI.empty('No Bets', 'Nothing in the upcoming games is worth a bet at these prices.') }));
    }
    // One card per day: the day's bets, best verdict first (as the match page's markets: best verdict, then the more
    // likely chance label, then bigger odds); a row opens its match
    var days = {};
    bets.forEach(function (b) { var d = F.day(b.time); (days[d] = days[d] || []).push(b); });
    Object.keys(days).forEach(function (d) {
      var card = Cards.table({ title: d, search: false, source: SOURCES, columns: COLUMNS, rows: days[d].sort(ValueCheck.byRecommendation),
        className: 'small match-list', onRow: function (b) { location.href = b.url; } });
      card.table.classList.add('table-responsive');
      card.table.querySelectorAll('th')[4].title = 'The stake the Betting Framework suggests for it: not a bet placed';
      list.appendChild(card);
    });
    if (unchecked) {
      list.appendChild(el('div', 'text-muted small', unchecked + ' game(s) couldn\'t be checked: not enough results saved (Refresh Matches on the Football page).'));
    }
  }

  /** Works out the value check for each upcoming game (saved odds and results: no API calls), then redraws. */
  function check() {
    var todo = matches.filter(function (m) { return results[m.id] === undefined && teamsByComp[m.compKey]; });
    return Promise.all(todo.map(function (m) {
      var teams = teamsByComp[m.compKey];
      var ht = F.findTeam(teams, m.home_team, m.home_team_id), at = F.findTeam(teams, m.away_team, m.away_team_id);
      if (!ht || !at || ht.id == null || at.id == null) { results[m.id] = 'none'; return null; }   // badge only: no results
      return MatchStats.loadViews(ht, at, m.commence_time).then(function (v) {
        results[m.id] = ValueCheck.analyse(m, v.homeVenue, v.awayVenue, F.stake() || ValueCheck.DEFAULT_STAKE) || 'none';
        // the prediction log (before kick-off only): scored against the result later, for the accuracy report
        if (results[m.id] !== 'none' && new Date(m.commence_time) > new Date()) ValueCheck.log(ValueCheck.record(m, results[m.id], ht.id, at.id));
      }).catch(function () { results[m.id] = 'none'; });
    })).then(render);
  }

  document.getElementById('navStake').appendChild(F.stakeInput(function () { results = {}; check(); }));   // returns at the new stake

  /**
   * Model Accuracy: every logged prediction with a result, scored (ValueCheck.report). For each point (Pre-Match,
   * and each bet window): games, how often the most likely result happened, and log loss, ours v the bookmaker's
   * (lower is better: it rewards being confident and right, and punishes confident and wrong). Then calibration
   * (when we said ~X%, how often it happened) and the Recommended Bets' profit at £1 each.
   */
  function accuracy() {
    var got = F.getJson('/api/predictions').then(function (d) { return ValueCheck.report(d.predictions || []); });
    var pc = function (x) { return x === null ? '–' : Math.round(x * 100) + '%'; };
    var NAMES = { PRE: 'Pre-Match', HT: 'Half time' };
    var end = function (key, label, format) { return { key: key, label: label, align: 'end', sort: false, format: format }; };
    // a tab's table, or an Empty saying why there's none yet
    var none = function (rep) {
      return { body: UI.empty(rep.pending ? rep.pending + ' Waiting for Results' : 'Nothing Logged Yet',
        'Predictions are saved before kick-off and at each bet window of a followed game, and scored once Refresh Matches ' +
        'brings in the results. A handful of games proves little: give it 100+ before reading much into it.') };
    };
    var failed = function (e) { return { body: UI.empty('Couldn\'t Load the Log', e.message) }; };
    var card = Cards.table({ title: 'Model Accuracy', search: false, tabs: [
      { label: 'Match Result', load: function () {
        return got.then(function (rep) {
          if (!rep.points.length) return none(rep);
          return { rows: rep.points, columns: [
            { key: 'point', label: 'When', sort: false, cellClass: 'text-nowrap', format: function (v) { return NAMES[v] || v + '\''; } },
            end('games', 'Games'), end('right', 'Right (ours)', pc), end('bookRight', 'Right (bookie)', pc),
            end('logLoss', 'Log loss (ours)', function (v) { return v.toFixed(3); }),
            end('bookLogLoss', 'Log loss (bookie)', function (v) { return v === null ? '–' : v.toFixed(3); }),
            { key: 'who', label: '', align: 'end', sort: false, render: function (v, p) {
              var who = p.bookLogLoss === null ? '' : p.logLoss < p.bookLogLoss ? 'Ours better' : 'Bookie better';
              return el('span', 'text-nowrap ' + (who === 'Ours better' ? 'text-success' : 'text-muted'), who);
            } }] };
        }, failed);
      } },
      { label: 'Calibration', load: function () {   // pre-match: when we said about X%, how often it happened
        return got.then(function (rep) {
          if (!rep.calibration.length) return none(rep);
          return { rows: rep.calibration, columns: [
            { key: 'from', label: 'Our chance', sort: false, format: function (v, b) { return Math.round(b.from * 100) + '–' + Math.round(b.to * 100) + '%'; } },
            end('n', 'Outcomes'), end('said', 'Average we said', pc), end('happened', 'Happened', pc)] };
        }, failed);
      } },
      { label: 'Recommended Bets', load: function () {   // pre-match, £1 each
        return got.then(function (rep) {
          var b = rep.bets;
          if (!b.n) return { body: UI.empty('None Settled Yet', 'The Recommended Bets\' profit (pre-match, £1 each) shows once games are played.') };
          var money = function (v) { return (v >= 0 ? '+' : '−') + '£' + Math.abs(v).toFixed(2); };
          return { rows: [b], columns: [end('n', 'Settled'), end('won', 'Won'), end('profit', 'Profit (£1 each)', money),
            end('ret', 'Return', function (v, x) { return (x.profit >= 0 ? '+' : '') + Math.round(100 * x.profit / x.n) + '%'; }),
            end('unsettled', 'Can\'t settle (e.g. scorers)')] };
        }, failed);
      } }],
      updated: ' ' });   // ("Updated …" once it's loaded; the model version on the right)
    card.classList.remove('mb-3');
    card.id = 'accuracy';
    card.querySelector('.card-footer').lastElementChild.textContent = 'Model version ' + ValueCheck.MODEL_VERSION;
    $('accuracyCard').replaceWith(card);
    card.classList.add('mt-4');
  }
  accuracy();

  F.loadAll().then(function (data) {
    // Upcoming games only: bets are placed before kick-off
    matches = data.matches.filter(function (m) { return new Date(m.commence_time) > new Date(); });
    data.tournaments.forEach(function (t) { var o = el('option', null, F.title(t.name)); o.value = F.title(t.name); compSelect.appendChild(o); });
    return Promise.all(data.tournaments.filter(function (t) { return t.cached; }).map(function (t) {
      return F.loadTeams(t.name).then(function (teams) { teamsByComp[t.name] = teams; });
    }));
  }).then(check).catch(function (e) {
    $('list').replaceChildren(UI.card({ title: 'Bets', body: UI.empty('Couldn\'t Load the Games', e.message) }));
  });
  Favourites.load().then(function (f) { favs = f; render(); }).catch(function () { /* no favourites yet */ });
})();
