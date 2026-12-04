// The match page, part: The player pop-up (his match and season, graded), and the Players card: Line-ups, Top Scorers, Top Foulers and Top Defenders; Team Profile's Discipline.
// One of the match page's scripts (football-match.html loads them before match-page.js): they share the page's
// state and each other's functions through window.MatchPage (M).
(function (M) {
  var F = window.Football, el = F.el;
  var $ = function (id) { return document.getElementById(id); };
  var matchId = $('page').getAttribute('data-match-id');
  // (from the page's other scripts, called as they're defined)
  function after() { return M.after.apply(this, arguments); }
  function label() { return M.label.apply(this, arguments); }
  function shortTeam() { return M.shortTeam.apply(this, arguments); }
  function table() { return M.table.apply(this, arguments); }
  var POS_SHORT = { Goalkeeper: 'GK', Defender: 'DEF', Midfielder: 'MID', Forward: 'FWD' };

  /** A player's squad entry (with his season stats) from either team's squad, and his team's name; null if none. */
  function playerFor(name) {
    var ts = window.TopScorers || {}, out = null;
    ['home', 'away'].forEach(function (side) {
      ((ts[side] || {}).squad || []).forEach(function (p) {
        if (!out && p.stats && F.samePlayer(p.name, name)) out = { p: p, team: ts[side].team };
      });
    });
    return out;
  }
  /** A table cell with the player's name: a link to his stats pop-up when we have his season stats. */
  function playerCell(name) {
    var td = el('td');
    td.appendChild(playerLink(name));
    return td;
  }
  /** The player's name: a link to his stats pop-up when we have his season stats, else just his name. */
  function playerLink(name) {
    var found = playerFor(name);
    if (!found) return document.createTextNode(name);
    var a = el('a', 'link-body-emphasis text-decoration-none', name);
    a.href = '#';
    a.style.borderBottom = '1px dotted currentColor';
    a.title = 'Season stats';
    a.addEventListener('click', function (e) { e.preventDefault(); showPlayer(found.p, found.team); });
    return a;
  }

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

  /**
   * "This match" at the top of the player pop-up, once the game has kicked off and its stats are loaded (no calls):
   * Match stats from GOAL API's own feeds and the stats call (goals, assists, shots, cards, subs: accurate when GOAL
   * API covers the game), and his lines in the Commentary (a sample of moments), in order. Null before kick-off or
   * when nothing's loaded.
   */
  function matchSection(p, team) {
    var m = M.liveMatch;
    if (!m || !m.fixture) return null;
    var ts = window.TopScorers || {};
    var side = ts.home && ts.home.team === team ? 'home' : ts.away && ts.away.team === team ? 'away' : null;
    var his = function (name, s) { return !!name && F.samePlayer(name, p.name) && (!side || !s || s === side); };
    var events = (m.events || []).filter(function (e) { return e.source !== 'seen'; });
    var feeds = events.filter(function (e) { return e.info !== 'commentary'; });
    var goals = feeds.filter(function (e) { return e.kind === 'goal' && his(e.player, e.side); });
    var assists = feeds.filter(function (e) { return e.kind === 'goal' && his(e.assist, e.side); });
    var cards = feeds.filter(function (e) { return (e.kind === 'yellow' || e.kind === 'red') && his(e.player, e.side); });
    var on = feeds.filter(function (e) { return e.kind === 'sub' && his(e.player, e.side); });
    var off = feeds.filter(function (e) {   // the sub's info: "for <the player off>"
      return e.kind === 'sub' && his(String(e.info || '').replace(/^for\s+/, ''), e.side);
    });
    var st = m.stats || {}, shooters = (st.homePlayers || []).map(function (x) { return [x, 'home']; })
      .concat((st.awayPlayers || []).map(function (x) { return [x, 'away']; }));
    var shooter = shooters.find(function (x) { return his(x[0].name, x[1]); });
    shooter = shooter ? shooter[0] : null;
    var num = function (v) { var n = parseInt(v, 10); return isNaN(n) ? 0 : n; };
    var rows = [];
    // [what, the number or minute, a note under it]
    // every stat, 0 too; shots from the stats call: not listed is none, unless his side's listed shots don't add up
    // to its total (a game saved when only the top 5 were kept): then not known, "–"
    var sideShots = function (sd) {
      var r = (st.rows || []).find(function (x) { return x.label === 'Shots'; });
      return r ? num(r[sd]) : null;
    };
    var listed = function (sd) {
      return (st[sd + 'Players'] || []).reduce(function (t, x) { return t + num(x.shots); }, 0);
    };
    var known = !!shooter || !side || sideShots(side) === null || listed(side) >= sideShots(side);
    var shots = shooter ? num(shooter.shots) : 0, target = shooter ? num(shooter.onTarget) : 0;
    var yellows = cards.filter(function (e) { return e.kind === 'yellow'; });
    var reds = cards.filter(function (e) { return e.kind === 'red'; });
    rows.push(['Goals', goals.length]);
    rows.push(['Assists', assists.length]);
    rows.push(['Shots', known ? shots : '–']);
    rows.push(['On target', known ? target : '–']);
    rows.push(['Off target', known ? Math.max(0, shots - target) : '–']);
    rows.push(['Yellow cards', yellows.length]);   // (the minutes are in his Commentary moments)
    rows.push(['Red cards', reds.length]);
    on.forEach(function (e) { rows.push(['Came on', e.minute, e.info || '']); });
    off.forEach(function (e) { rows.push(['Went off', e.minute, e.player ? 'for ' + e.player : '']); });
    // his lines in the Commentary card (its moments and the feeds' goals, cards and subs)
    var subOff = function (l) { return l.kind === 'sub' && l.official && his(String(l.text || '').replace(/^for\s+/, ''), l.side); };
    var moments = window.Commentary ? Commentary.lines().filter(function (l) {
      return l.side && (his(l.player, l.side) || subOff(l));
    }).reverse() : [];   // newest first, like the Commentary card
    var box = el('div', 'mb-2');
    // each stat a small box, like the Football page's pop-ups: the number big, what it is under it; all the same
    // width, in one row where there's room
    var strip = el('div', 'mb-2');
    strip.style.display = 'grid';
    strip.style.gap = '.5rem';
    strip.style.gridTemplateColumns = 'repeat(auto-fill, minmax(5.5rem, 1fr))';   // a narrow window: the same size, wrapped
    box.appendChild(strip);
    rows.forEach(function (r) {
      var tile = el('div', 'border rounded px-2 py-1 text-center');
      tile.setAttribute('data-stat', r[0]);
      tile.appendChild(el('div', 'fs-5 fw-semibold lh-sm', String(r[1])));
      tile.appendChild(el('div', 'small text-muted', r[0]));
      if (r[2]) tile.appendChild(el('div', 'small text-muted text-truncate', r[2]));   // the minutes, who for
      strip.appendChild(tile);
    });
    var review = matchReview(p, { goals: goals.length, assists: assists.length, shots: known ? shots : null, yellows: yellows.length,
      reds: reds.length, on: on[0], off: off[0], seen: !!(shots || goals.length || assists.length || cards.length || on.length || off.length || moments.length) });
    // Match Performance and his Commentary moments side by side (a row each on a narrow screen)
    // (both always shown: an empty one says why)
    var pair = el('div', 'row g-2');
    var half = function (node) {
      var col = el('div', 'col-lg-6');
      node.classList.add('h-100');
      col.appendChild(node);
      pair.appendChild(col);
    };
    half(review);
    var mb = el('div', 'border rounded');
    mb.setAttribute('data-moments', '');
    mb.appendChild(el('div', 'small fw-semibold px-2 pt-1 mb-1', 'Commentary Moments'));
    if (!moments.length) {
      mb.appendChild(el('div', 'small text-muted px-2 pb-1', 'GOAL API\'s commentary doesn\'t name him in this game.'));
    } else {
      // drawn like the Commentary card's lines: minute, crest, face, what happened and who
      var list = el('div', 'cm-list');
      list.style.maxHeight = '14rem';
      // without his team's name (it's his pop-up): "73' [crest] [face] Shot on goal · J Diamond"
      var own = Object.assign({}, M.commentaryOpts, { team: function () { return ''; } });
      moments.forEach(function (l) { list.appendChild(Commentary.row(l, own)); });
      mb.appendChild(list);
    }
    half(mb);
    box.appendChild(pair);
    return box;
  }

  /**
   * Match Performance: his game against his season so far, scaled to the minutes he played (90, or from coming on / until
   * going off): goals, assists, shots and cards, each Good / Average / Poor, and overall. Says why instead when his
   * season has too little to go on (under 3 games) or nothing says he played.
   */
  function matchReview(p, g) {
    var st = p.stats || {}, n = function (k) { var v = parseFloat(st[k]); return isNaN(v) ? null : v; };
    var games = n('matchPlayed'), minutes = n('minutes');
    // the box is always there; without enough to go on, it says why
    var empty = function (why) {
      var b = el('div', 'border rounded px-2 py-1');
      b.setAttribute('data-review', '');
      b.appendChild(el('div', 'small fw-semibold mb-1', 'Match Performance'));
      b.appendChild(el('div', 'small text-muted', why));
      return b;
    };
    if (!g.seen) return empty('Nothing in this game\'s data says he played.');
    if (!games || games < 3) return empty('Too few games this season to compare with (3 needed).');
    var minute = function (e) { var v = parseInt(String(e && e.minute || ''), 10); return isNaN(v) ? null : Math.min(90, v); };
    var played = g.off ? minute(g.off) : 90;
    if (g.on && minute(g.on) !== null) played = (played || 90) - minute(g.on);
    played = Math.max(5, played || 90);
    // his usual for those minutes: per 90 from his season minutes (per game if GOAL API has no minutes)
    var usual = function (k) {
      var v = n(k);
      if (v === null) return null;
      return minutes && minutes >= 180 ? v / minutes * played : v / games * (played / 90);
    };
    // [what, this game, his usual, more is better]
    var lines = [['Goals', g.goals, usual('goals'), true], ['Assists', g.assists, usual('assists'), true],
                 ['Shots', g.shots, usual('shotsTotal'), true], ['Yellow cards', g.yellows, usual('yellowCards'), false]]
      .filter(function (l) { return l[1] !== null && l[2] !== null; });   // (shots not known: left out)
    if (!lines.length) return empty('GOAL API has no season stats for him to compare with.');
    var score = 0;
    // the season tab's labels and colours
    var LOOK = { better: ['Good', 'bg-success-subtle text-success-emphasis'], usual: ['Average', 'text-bg-light border'],
                 worse: ['Poor', 'bg-warning-subtle text-warning-emphasis'] };
    var box = el('div', 'border rounded px-2 py-1');
    box.setAttribute('data-review', '');
    var head = el('div', 'd-flex align-items-center gap-2 mb-1');
    head.appendChild(el('span', 'small fw-semibold', 'Match Performance'));
    box.appendChild(head);
    var t = el('table', 'table table-sm mb-1 stats-table'), tb = el('tbody');
    lines.forEach(function (l) {
      var got = l[1], exp = l[2];
      // a clear gap, not a fraction of a goal: at least 1 more (or 1 fewer) than usual, and half as much again (or less)
      var more = got - exp >= 1 && got >= exp * 1.5, less = exp - got >= 1 && got <= exp * 0.5;
      var verdict = more ? (l[3] ? 'better' : 'worse') : less ? (l[3] ? 'worse' : 'better') : 'usual';
      score += verdict === 'better' ? 1 : verdict === 'worse' ? -1 : 0;
      var tr = el('tr');
      tr.appendChild(el('td', 'text-muted text-nowrap', l[0]));
      tr.appendChild(el('td', 'text-end fw-semibold', String(got)));
      tr.appendChild(el('td', 'text-muted text-nowrap', 'usually ' + (Math.round(exp * 10) / 10)));
      var vc = el('td', 'text-end');
      vc.appendChild(el('span', 'badge ' + LOOK[verdict][1], LOOK[verdict][0]));
      tr.appendChild(vc);
      tb.appendChild(tr);
    });
    if (g.reds) score -= 2;   // sent off: a bad day whatever else
    var overall = LOOK[score > 0 ? 'better' : score < 0 ? 'worse' : 'usual'];
    var badge = el('span', 'badge ' + overall[1], overall[0]);
    badge.setAttribute('data-verdict', overall[0]);
    head.appendChild(badge);
    t.appendChild(tb);
    box.appendChild(t);
    box.title = 'Against his season so far, for the ' + played + ' minutes he played' + (g.reds ? ' (sent off)' : '');   // on hover
    return box;
  }

  /**
   * The player pop-up (the kit's Profile pop-up, UI.profile): his picture (or his initials), his name, his team, his
   * position, shirt, age, games and rating; then, once the game's under way, This Match and Season tabs, else just his
   * season so far from GOAL API's squad list, in boxes (only what it filled in): Appearances, Attacking, Passing,
   * Defending, Discipline and, for keepers, Goalkeeping. Opened from another pop-up (Show all), that one comes back
   * when this one closes.
   */
  function showPlayer(p, team) {
    var st = p.stats || {};
    var n = function (k) { var v = parseFloat(st[k]); return isNaN(v) ? null : v; };
    var per = function (a, b) { return a !== null && b ? (a / b).toFixed(2) : null; };
    var pct = function (a, b) { return a !== null && b ? Math.round(100 * a / b) + '%' : null; };
    // his photo (GOAL API's image server only); his initials (first and last name) if there's none or it doesn't load
    var url = /^https:\/\/media\.goal-api\.com\//.test(st.image || '') ? st.image : null;
    var words = String(p.name || '').split(/\s+/).filter(Boolean);
    var initials = (words.length > 1 ? words[0][0] + words[words.length - 1][0] : (words[0] || '?')[0]).toUpperCase();
    var thisMatch = matchSection(p, team);   // the game on this page, once it's under way
    // what each label is judged on: [count, games] or [made, attempts], so small samples can be weighed
    var g = n('matchPlayed'), pg = function (k) { var v = n(k); return v !== null && g >= 3 ? [v, g] : null; };
    var ratio = function (a, b) { return a !== null && b ? [a, b] : null; };
    var pos = p.position;
    // [label, value shown, metric for the label, the number it's judged on]
    var sections = [
      // (games and rating are at the top)
      ['Appearances', [['Minutes', n('minutes')],
        ['Subbed off', n('substituteOut')], ['On the bench', n('substitutesOnBench')]]],
      ['Attacking', [['Goals', n('goals')], ['Goals per game', per(n('goals'), n('matchPlayed')), 'goals', pg('goals')],
        ['Assists', n('assists')], ['Assists per game', per(n('assists'), n('matchPlayed')), 'assists', pg('assists')],
        ['Shots', n('shotsTotal')], ['Shots per game', per(n('shotsTotal'), n('matchPlayed')), 'shots', pg('shotsTotal')],
        ['Shots that went in', n('shotsTotal') ? pct(n('goals') || 0, n('shotsTotal')) : null, 'conversion',
          n('shotsTotal') >= 5 ? ratio(n('goals') || 0, n('shotsTotal')) : null],
        ['Penalties scored', n('penScored')], ['Penalties missed', n('penMissed')], ['Penalties won', n('penWon')],
        ['Hit the woodwork', n('woodworks')]]],
      ['Passing', [['Passes', n('passes')], ['Accurate passes', n('passesAccuracy') !== null ? n('passesAccuracy') +
        (n('passes') ? ' (' + pct(n('passesAccuracy'), n('passes')) + ')' : '') : null, 'passAcc',
        n('passes') >= 50 ? ratio(n('passesAccuracy'), n('passes')) : null],
        ['Key passes', n('keyPasses'), 'keyPasses', pg('keyPasses')],
        ['Crosses', n('crossesTotal')], ['Dribbles won', n('dribbleSucc') !== null ? n('dribbleSucc') +
        (n('dribbleAttempts') ? ' of ' + n('dribbleAttempts') : '') : null, 'dribbles',
        n('dribbleAttempts') >= 5 ? ratio(n('dribbleSucc'), n('dribbleAttempts')) : null]]],
      ['Defending', [['Tackles', n('tackles'), 'tackles', pg('tackles')], ['Interceptions', n('interceptions'), 'interceptions', pg('interceptions')],
        ['Blocks', n('blocks')], ['Clearances', n('clearances'), 'clearances', pg('clearances')],
        ['Duels won', n('duelsWon') !== null ? n('duelsWon') +
        (n('duelsTotal') ? ' of ' + n('duelsTotal') + ' (' + pct(n('duelsWon'), n('duelsTotal')) + ')' : '') : null, 'duels',
        n('duelsTotal') >= 10 ? ratio(n('duelsWon'), n('duelsTotal')) : null],
        ['Lost the ball', n('dispossessed')]]],
      ['Discipline', [['Fouls', n('foulsCommitted'), 'fouls', pg('foulsCommitted')], ['Yellow cards', n('yellowCards'), 'yellows', pg('yellowCards')],
        ['Red cards', n('redCards')], ['Penalties given away', n('penCommitted')]]]
    ];
    if (p.position === 'Goalkeeper' || n('saves')) {
      var faced = (n('saves') || 0) + (n('goalsConceded') || 0);
      sections.push(['Goalkeeping', [['Saves', n('saves')], ['Save rate', faced ? pct(n('saves') || 0, faced) : null, 'saveRate',
        faced >= 10 ? ratio(n('saves') || 0, faced) : null], ['Saves inside the box', n('insideBoxSaves')],
        ['Goals conceded', n('goalsConceded'), 'conceded', pg('goalsConceded')]]]);
    }
    // each section a box of figures (the kit's), with its label for his position (Exceptional ... Very Poor, why on hover)
    var boxes = sections.map(function (sec) {
      var rows = sec[1].filter(function (r) { return r[1] !== null && r[1] !== undefined && r[1] !== ''; });
      return { title: sec[0], rows: rows.map(function (r) {
        var grade = r[2] ? statGrade(r[2], r[3], pos) : null;
        return [r[0], r[1], grade ? [grade.text, grade.cls, grade.why] : null];
      }) };
    }).filter(function (b) { return b.rows.length; });
    var season = el('div');
    var filed = String(st.filedUnder || '').toLowerCase(), club = String(team || '').toLowerCase();
    var elsewhere = filed && club && filed.indexOf(club) < 0 && club.indexOf(filed) < 0;   // e.g. Cole Palmer under England
    if (boxes.length) season.appendChild(UI.columns(boxes.map(function (b) { return UI.figures(b.title, b.rows); })));
    else season.appendChild(el('div', 'text-muted', elsewhere
      ? 'GOAL API lists him under ' + st.filedUnder + ', not ' + team + ', so it has no club season stats for him. His goals and assists are in Players › Top Scorers.'
      : 'No stats for him yet this season.'));
    if (elsewhere && boxes.length) {
      season.appendChild(el('div', 'text-muted mt-2', 'GOAL API lists him under ' + st.filedUnder + ': these are the stats it has for him there.'));
    }
    // at the top: his team (and captain, injured), then position, shirt, age, games and his rating (with its label)
    var rating = st.rating ? statGrade('rating', parseFloat(st.rating), p.position) : null;
    var badges = [/^(true|1|yes)$/i.test(st.isCaptain || '') ? ['Captain', 'theme'] : null,
      st.injured && !/^no$/i.test(st.injured) ? ['Injured', 'danger'] : null,
      rating ? [rating.text + ' Rating', rating.cls] : null].filter(Boolean);
    var facts = [['Position', p.position], ['Shirt', st.number ? '#' + st.number : null], ['Age', st.age || null],
                 ['Games', n('matchPlayed')], ['Rating', st.rating || null]]
      .filter(function (f) { return f[1] !== null && f[1] !== undefined && f[1] !== ''; });
    return UI.profile({ title: p.name, image: url, initials: initials, subtitle: shortTeam(team), badges: badges, facts: facts,
      tabs: thisMatch ? [['This Match', thisMatch], ['Season', season]] : null, body: thisMatch ? null : season });
  }

  /**
   * A player's team and position: from the scorer tables (from the Top Scorers card), or else either team's squad
   * (saved by Refresh Matches), so players who haven't scored yet get them too. Null if he's in neither.
   */
  function scorerInfo(name) {
    var ts = window.TopScorers || {}, out = null;
    ['home', 'away'].forEach(function (side) {
      ((ts[side] || {}).scorers || []).forEach(function (p) {
        if (!out && F.samePlayer(p.name, name)) out = { name: p.name, team: ts[side].team, position: p.position };
      });
    });
    ['home', 'away'].forEach(function (side) {
      ((ts[side] || {}).squad || []).forEach(function (p) {
        if (!out && F.samePlayer(p.name, name)) out = { team: ts[side].team, position: p.position };
        else if (out && !out.position && F.samePlayer(p.name, name)) out.position = p.position;
      });
    });
    return out;
  }

  /**
   * Top Scorers, Top Foulers and Top Defenders: the top 5 players of both teams together, one table each like
   * Goalscorer (Player | Team | Pos | the numbers), names open the player pop-up. Scorers come from the scorer tables
   * (and squads); fouls and defending from the squads' season stats (Refresh Matches). Waits for both teams.
   */
  function topScorers() {
    var ts = window.TopScorers || {};
    if (!ts.home || !ts.away) return;   // wait for both teams
    // from the squads' season stats
    var squadRows = function (pick) {
      var out = [];
      ['home', 'away'].forEach(function (side) {
        ((ts[side] || {}).squad || []).forEach(function (p) {
          var st = p.stats || {}, num = function (k) { var v = parseInt(st[k], 10); return isNaN(v) ? 0 : v; };
          var cols = pick(num);
          if (cols && cols.some(function (v) { return parseFloat(v) > 0; })) out.push({ name: p.name, position: p.position, team: ts[side].team, cols: cols });
        });
      });
      return out;
    };
    var noStatsText = 'No player stats yet: run Refresh Matches on the Football page.';
    // Top Scorers, with their shooting: goals and assists from the scorer tables, shots from the squads (GOAL API
    // gives total shots, not on target). Conversion only ranks players with 5+ shots, so 1 from 1 isn't top.
    var scorers = [];
    var find = function (id) {   // our player id: the same in the scorer tables and the squads
      for (var i = 0; i < scorers.length; i++) if (scorers[i].id === id) return scorers[i];
      return null;
    };
    ['home', 'away'].forEach(function (side) {
      ((ts[side] || {}).scorers || []).forEach(function (p) {
        if (p.goals > 0) scorers.push({ id: p.id, name: p.name, position: p.position, team: ts[side].team, goals: p.goals, assists: p.assists || 0 });
      });
      ((ts[side] || {}).squad || []).forEach(function (p) {
        var st = p.stats || {}, num = function (k) { var v = parseInt(st[k], 10); return isNaN(v) ? 0 : v; };
        var shots = num('shotsTotal');
        if (!shots && !num('goals')) return;
        var x = find(p.id);
        if (!x) { x = { id: p.id, name: p.name, position: p.position, team: ts[side].team, goals: num('goals'), assists: num('assists') }; scorers.push(x); }
        x.position = x.position || p.position;
        // fewer shots than goals: not his club season (e.g. his England record), so no shooting numbers
        if (shots >= x.goals) { x.shots = shots; x.games = num('matchPlayed'); }
      });
    });
    scorers.forEach(function (x) {
      var conv = x.shots ? Math.round(100 * x.goals / x.shots) : null;
      x.cols = [x.goals, x.assists, x.shots || '–', x.shots && x.games ? (x.shots / x.games).toFixed(1) : '–', conv !== null ? conv + '%' : '–'];
      x.sort = [x.goals, x.assists, x.shots || 0, x.shots && x.games ? x.shots / x.games : 0, x.shots >= 5 ? conv : -1];
    });
    leaderboard('topScorers', scorers, ['Goals', 'Assists', 'Shots', 'Per game', 'Conv.'], 'No players in the scorer tables yet: run Refresh Matches on the Football page.',
      // most goals; level on goals: the better finisher (conversion, 5+ shots), then more shots
      function (c, x) { return x.goals * 1e6 + (x.shots >= 5 ? Math.round(1000 * x.goals / x.shots) : 0) * 1000 + Math.min(x.shots || 0, 999); });
    leaderboard('topFoulers', squadRows(function (n) { return [n('foulsCommitted'), n('yellowCards'), n('redCards')]; }),
      ['Fouls', 'Yellow', 'Red'], noStatsText, function (c) { return c[0] * 1e4 + c[1] * 100 + c[2]; });   // most fouls, then cards
    leaderboard('topDefenders', squadRows(function (n) {
      return [n('tackles'), n('interceptions'), n('clearances'), n('blocks')];
    }), ['Tackles', 'Int', 'Clr', 'Blocks'], noStatsText, function (c) { return c[0] + c[1] + c[2] + c[3]; });
  }

  /**
   * One top-5 table, the kit's (UI.table as a leaderboard): rows [{name, position, team, cols, sort?}], by score
   * (default: the first column, then the next). Click a number column's heading to rank by that column (highest
   * first); click it again for the other way. Names open the player pop-up.
   */
  var FULL = { Int: 'Interceptions', Clr: 'Clearances', Yellow: 'Yellow cards', Red: 'Red cards',
               'Per game': 'Shots per game', 'Conv.': 'Conversion: goals per shot (5+ shots to rank)', Shots: 'Total shots' };
  function leaderboard(id, rows, heads, empty, score) {
    var box = $(id);
    var by = score || function (c) { return c[0] * 1000 + (c[1] || 0); };
    rows = rows.slice().sort(function (a, b) { return by(b.cols, b) - by(a.cols, a); });
    if (!rows.length) { box.replaceChildren(UI.empty(empty)); return; }
    var val = function (x, c) { var v = x.sort ? x.sort[c] : parseFloat(x.cols[c]); return isNaN(v) || v === null ? -1 : v; };
    var columns = [
      // his name (a link to his pop-up), and under it his team and position: one column, so the table fits the card
      { key: 'name', label: 'Player', sort: false, cellClass: 'text-nowrap', render: function (v, x) {
        var who = el('div');
        who.appendChild(playerCell(v).firstChild || document.createTextNode(v));
        var pos = x.position ? POS_SHORT[x.position] || x.position : '';
        who.appendChild(el('div', 'small text-muted', [shortTeam(x.team), pos].filter(Boolean).join(' · ')));
        return who;
      } }
    ].concat(heads.map(function (h, c) {
      return { key: 'c' + c, label: h, align: 'center', desc: true, title: (FULL[h] || h) + ' · click to rank by this',
        sortValue: function (x) { return val(x, c); }, format: function (v, x) { return String(x.cols[c]); } };
    }));
    var t = UI.table({ columns: columns, rows: rows, limit: 5, className: 'stats-table' });   // (the top 5: the card stays short)
    t.classList.add('table-responsive');   // 8 columns in the narrow card: scrolls sideways rather than spilling out
    box.replaceChildren(t);
  }

  /**
   * Players › Line-ups: each side's starting XI, then the subs and who's missing, side by side (home | away), each name
   * opening his stats. Only what's saved (no API call): they come in when the game's followed (▶: saved at kick-off at
   * no extra cost) or with Fetch Line-ups (after its usage pop-up), from about an hour before kick-off.
   */
  var lastLineups = null;   // the line-ups shown: drawn again (no call) once the squads are in, so names become links
  /** The line-ups again, once the squads (season stats) have loaded: each player a link to his pop-up. */
  function redrawLineups() { if (lastLineups) lineups(lastLineups); }
  function lineups(fetched) {
    var box = $('lineups');
    var got = fetched ? Promise.resolve(fetched) : F.getJson('/api/football/live/game/' + encodeURIComponent(matchId) + '/lineups');
    return got.then(function (l) {
      if (!l.announced) return box.replaceChildren(lineupsNotYet(l));
      lastLineups = l;
      var names = [shortTeam(M.ev.homeName), shortTeam(M.ev.awayName)];
      var who = function (p) {   // his name (a link to his stats), and his number and position under it
        if (!p) return '';
        var d = el('div');
        d.appendChild(playerLink(p.name));
        var more = [p.number ? '#' + p.number : '', p.position || ''].filter(Boolean).join(' · ');
        if (more) d.appendChild(el('div', 'small text-muted', more));
        return d;
      };
      box.replaceChildren();
      [['start', 'Starting XI'], ['sub', 'Subs'], ['missing', 'Missing']].forEach(function (r) {
        var home = l.players.filter(function (p) { return p.role === r[0] && p.side === 'home'; });
        var away = l.players.filter(function (p) { return p.role === r[0] && p.side === 'away'; });
        if (!home.length && !away.length) return;
        var rows = [];
        for (var i = 0; i < Math.max(home.length, away.length); i++) rows.push({ home: home[i], away: away[i] });
        if (box.children.length) box.appendChild(el('div', 'mt-3'));
        box.appendChild(UI.heading(r[1]));
        box.appendChild(UI.table({ rows: rows, className: 'stats-table', columns: [
          { key: 'home', label: names[0], sort: false, render: function (v) { return who(v); } },
          { key: 'away', label: names[1], sort: false, render: function (v) { return who(v); } }] }));
      });
    }).catch(function (e) { box.replaceChildren(UI.empty('Couldn\'t Load the Line-ups', e.message)); });
  }
  /** Line-ups not in yet: how to get them (follow the game, or fetch them now: off until 90 minutes before kick-off). */
  function lineupsNotYet(l) {
    var opens = l.from ? new Date(l.from) : null, early = opens && opens > new Date();
    var looked = l.checkedAt ? ' Last looked at ' + F.time(l.checkedAt) + ': not out then.' : '';
    var btn = UI.button('Fetch Line-ups', { size: 'sm', disabled: !!early, onClick: function () {
      return Live.confirmCalls({ title: 'Fetch Line-ups', calls: l.calls || 1, ok: 'Fetch Line-ups',
        points: ['Both sides\' starting XI, subs and who\'s missing (GOAL API)', 'Saved once they\'re in: never fetched again'] })
        .then(function (yes) {
          if (!yes) return;
          $('playersCard').loading();
          return F.sendJson('/api/football/live/game/' + encodeURIComponent(matchId) + '/lineups').then(function (got) {
            $('playersCard').loading(false);
            if (!got.announced) notify('The line-ups aren\'t out yet: try again nearer kick-off.', 'info');
            return lineups(got);
          }).catch(function (e) { $('playersCard').loading(false); notify('Couldn\'t fetch the line-ups: ' + e.message, 'danger'); });
        });
    } });
    if (early) btn.title = 'From ' + F.time(l.from) + ' (90 minutes before kick-off)';
    btn.setAttribute('data-spends', 'goal-api');   // Show API Costs (api-costs.js)
    btn.setAttribute('data-cost', l.calls || 1);
    return UI.empty('No Line-ups Yet', 'They come out about an hour before kick-off. Follow the game (▶ on the Live card) and ' +
      'they\'re saved at kick-off at no extra cost, or fetch them now' + (early ? ' from ' + F.time(l.from) : '') + '.' + looked, btn);
  }

  /**
   * Discipline Profile: each team's season so far a game, side by side like Goals Profile: fouls, yellow cards,
   * red cards, and penalties given away, from the squads' player stats (Refresh Matches). Prediction's Most cards and
   * Most fouls come from the same numbers.
   */
  function discipline() {
    var box = $('discipline'), ts = window.TopScorers || {};
    if (!ts.home || !ts.away) return;   // wait for both teams
    box.replaceChildren();
    var rate = function (side, key) {
      var v = 0, games = 0, any = false;
      ((ts[side] || {}).squad || []).forEach(function (pl) {
        var st = pl.stats || {}, x = parseFloat(st[key]);
        if (!isNaN(x)) { v += x; any = true; }
        games = Math.max(games, parseFloat(st.matchPlayed) || 0);
      });
      return games >= 3 && any ? v / games : null;
    };
    var rows = [['Fouls', 'foulsCommitted', 1], ['Yellow cards', 'yellowCards', 1], ['Red cards', 'redCards', 2],
                ['Penalties given away', 'penCommitted', 2]].map(function (d) {
      return { label: d[0], home: rate('home', d[1]), away: rate('away', d[1]), dp: d[2] };
    }).filter(function (r) { return r.home !== null || r.away !== null; });
    if (!rows.length) { box.appendChild(UI.empty('No Player Stats Yet', 'Run Refresh Matches on the Football page.')); return; }
    // home | what | away (the kit's UI.compare), the higher number in bold, like Goals
    var t = UI.compare({ left: shortTeam(M.ev.homeName), right: shortTeam(M.ev.awayName),   // (each a game: no heading for it)
      rows: rows.map(function (r) {
        var f = function (v) { return v === null ? null : v.toFixed(r.dp); };
        return { label: r.label, left: f(r.home), right: f(r.away), higher: true };
      }) });
    // Predicted Cards: each team's yellow + red cards a game (like Predicted Goals), the match total on hover
    var cards = function (side) {
      var y = rate(side, 'yellowCards'), red = rate(side, 'redCards');
      return y === null ? null : y + (red || 0);
    };
    var ch = cards('home'), ca = cards('away');
    if (ch !== null && ca !== null) {
      t.add({ label: 'Predicted Cards', left: ch.toFixed(1), right: ca.toFixed(1), bold: true,
        tip: 'Cards each team is expected to get in this match (yellow and red cards a game this season): about ' +
          (ch + ca).toFixed(1) + ' in all.' });
    }
    box.appendChild(t);
  }


  Object.assign(M, { POS_SHORT: POS_SHORT, discipline: discipline, lineups: lineups, redrawLineups: redrawLineups, playerCell: playerCell, playerLink: playerLink, playerFor: playerFor, scorerInfo: scorerInfo, showPlayer: showPlayer, topScorers: topScorers });
})(window.MatchPage = window.MatchPage || {});
