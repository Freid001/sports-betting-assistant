// Commentary card (match page): GOAL API's running commentary of a live game, one thin line per moment, newest on top.
// The server reads it every minute while the game is live (not at half time); this card re-reads the server's copy every 5 seconds
// (no API call). New lines slide in (unless animations are off in Settings or the computer asks for reduced motion).
var Commentary = (function () {
  'use strict';

  /** What each kind of line looks like: label shown, and its style (colour of the line's left edge and its dot). */
  var KINDS = {
    goal:       { label: 'Goal', cls: 'cm-goal' },
    disallowed: { label: 'Goal disallowed', cls: 'cm-other' },   // a goal the score never counted (VAR, offside)
    shot:       { label: 'Shot on goal', cls: 'cm-shot' },
    miss:       { label: 'Shot off goal', cls: 'cm-miss' },
    danger:     { label: 'Dangerous attack', cls: 'cm-danger' },
    attack:     { label: 'Attack', cls: 'cm-attack' },
    possession: { label: 'In possession', cls: 'cm-ball' },
    freekick:   { label: 'Free kick', cls: 'cm-set' },
    corner:     { label: 'Corner', cls: 'cm-set' },
    goalkick:   { label: 'Goal kick', cls: 'cm-set' },
    throw:      { label: 'Throw-in', cls: 'cm-set' },
    penalty:    { label: 'Penalty', cls: 'cm-danger' },
    offside:    { label: 'Offside', cls: 'cm-set' },
    yellow:     { label: 'Yellow card', cls: 'cm-yellow' },
    red:        { label: 'Red card', cls: 'cm-red' },
    sub:        { label: 'Substitution', cls: 'cm-sub' },
    mark:       { label: '', cls: 'cm-mark' }
  };
  var NAMED = ['goal', 'yellow', 'red', 'sub'];   // the moments that should say who
  var MAX_LINES = 120;

  var CSS = '.cm-list{max-height:560px;overflow-y:auto}' +   // about as tall as the Stats tab, then it scrolls
    '.cm-line{display:flex;align-items:center;gap:.5rem;padding:.2rem .4rem;border-left:3px solid transparent;border-bottom:1px solid rgba(127,127,127,.12);line-height:1.25;white-space:nowrap}' +
    '.cm-min{width:2.6rem;flex-shrink:0;text-align:right;font-variant-numeric:tabular-nums;color:var(--bs-secondary-color)}' +
    '.cm-face{width:20px;height:20px;border-radius:50%;flex-shrink:0;object-fit:cover;background:rgba(127,127,127,.18);font-size:.6rem;font-weight:600;display:inline-flex;align-items:center;justify-content:center;overflow:hidden}' +
    '.cm-what{overflow:hidden;text-overflow:ellipsis}' +
    '.cm-who{color:var(--bs-secondary-color)}' +
    '.cm-goal{border-left-color:var(--bs-success);font-weight:600;background:rgba(25,135,84,.10)}' +
    '.cm-shot{border-left-color:var(--bs-success)}' +
    '.cm-miss{border-left-color:var(--bs-secondary)}' +
    '.cm-danger{border-left-color:var(--bs-danger)}' +
    '.cm-attack{border-left-color:var(--bs-warning)}' +
    '.cm-ball{border-left-color:rgba(127,127,127,.35);color:var(--bs-secondary-color)}' +
    '.cm-set{border-left-color:var(--bs-info)}' +
    '.cm-mark{border-left-color:var(--theme);font-weight:600;background:rgba(var(--theme-rgb),.06)}' +
    '.cm-yellow{border-left-color:#f2c12e}' +
    '.cm-red{border-left-color:var(--bs-danger);font-weight:600;background:rgba(220,53,69,.08)}' +
    '.cm-yellow{background:rgba(242,193,46,.10)}' +
    '.cm-sub{border-left-color:var(--bs-info);background:rgba(13,202,240,.07)}' +
    '.cm-away{flex-direction:row}' +
    // new since the last read: slides in (one after another), glows in the theme's colour for a few seconds, and
    // carries a NEW pill; goals, cards, shots and dangerous attacks flash three times too
    '.cm-new{animation:cm-in .5s ease-out both,cm-glow 5s ease-out backwards}' +
    '.cm-new.cm-danger,.cm-new.cm-goal,.cm-new.cm-shot,.cm-new.cm-yellow,.cm-new.cm-red{animation:cm-in .5s ease-out both,cm-flash .7s ease-in-out .5s 3,cm-glow 5s ease-out backwards}' +
    '.cm-pill{margin-left:auto;flex-shrink:0;font-size:.6rem;font-weight:700;letter-spacing:.03em;padding:.05rem .4rem;border-radius:1rem;background:var(--theme);color:var(--theme-text);animation:cm-pill 12s ease-in forwards}' +
    '.cm-count{font-size:.7rem;font-weight:600;padding:.05rem .45rem;border-radius:1rem;background:color-mix(in srgb, var(--theme) 55%, #fff);color:#fff;animation:cm-pop .4s ease-out both}' +   // (no fade: it's taken away when seen, so it never sits there invisible)
    '@keyframes cm-glow{0%,80%{background:color-mix(in srgb, var(--theme) 22%, transparent)}100%{background:transparent}}' +   // new rows: lit 4s (like the badge), then a 1s fade
    '@keyframes cm-pill{0%,75%{opacity:1}100%{opacity:0}}' +
    '@keyframes cm-pop{from{transform:scale(.4);opacity:0}to{transform:none;opacity:1}}' +
    '.cm-latest .cm-min::before{content:"";display:inline-block;width:6px;height:6px;border-radius:50%;background:var(--bs-danger);margin-right:4px;vertical-align:middle;animation:cm-blink 1.2s ease-in-out infinite}' +
    '@keyframes cm-in{from{opacity:0;transform:translateY(-8px)}to{opacity:1;transform:none}}' +
    '@keyframes cm-flash{0%,100%{background:transparent}50%{background:rgba(var(--bs-warning-rgb),.45)}}' +
    '@keyframes cm-blink{50%{opacity:.2}}' +
    // animations off: no movement, but the new lines still stand out (a still tint and the NEW pill)
    '.cm-still .cm-new,.cm-still .cm-latest .cm-min::before,.cm-still .cm-pill{animation:none}' +
    '.cm-still .cm-new{background:color-mix(in srgb, var(--theme) 14%, transparent)}' +
    '@media (prefers-reduced-motion:reduce){.cm-new,.cm-latest .cm-min::before,.cm-pill,.cm-count{animation:none}.cm-new{background:color-mix(in srgb, var(--theme) 14%, transparent)}}';

  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined && text !== null) e.textContent = text;
    return e;
  }
  function styles() {
    if (document.getElementById('commentaryCss')) return;
    var s = el('style'); s.id = 'commentaryCss'; s.textContent = CSS;
    (document.head || document.body).appendChild(s);
  }
  function animationsOn() { return !(window.GoalAlert && GoalAlert.animationsOn && !GoalAlert.animationsOn()); }
  function key(l) { return l.sec + '|' + l.side + '|' + l.text + '|' + (l.player || ''); }
  function initials(name) {
    return String(name || '').split(/\s+/).filter(Boolean).map(function (w) { return w[0]; }).slice(-2).join('').toUpperCase();
  }
  function capital(s) { s = String(s || ''); return s.charAt(0).toUpperCase() + s.slice(1); }

  /**
   * One line: minute · team crest · player's photo (or initials; nothing when the line names no one) · what happened.
   * opts.team(side) the team's short name, opts.logo(side) its crest element, opts.photo(side, name) a photo URL or null.
   */
  function line(l, opts, fresh, latest) {
    var kind = KINDS[l.kind];
    var row = el('div', 'cm-line ' + (kind ? kind.cls : 'cm-other') + (fresh ? ' cm-new' : '') + (latest ? ' cm-latest' : ''));
    row.setAttribute('data-kind', l.kind || 'other');
    row.appendChild(el('span', 'cm-min', l.minute || ''));
    if (l.side) {
      var crest = opts.logo ? opts.logo(l.side) : null;
      if (crest) row.appendChild(crest);
      // opts.player(side, name): opens his profile (the match page's player pop-up), or null when we have no stats
      var open = l.player && opts.player ? opts.player(l.side, l.player) : null;
      var clickable = function (node) {
        if (!open) return node;
        node.style.cursor = 'pointer';
        node.setAttribute('data-player', l.player);
        node.addEventListener('click', function (e) { e.preventDefault(); open(); });
        return node;
      };
      if (l.player) {
        var url = opts.photo ? opts.photo(l.side, l.player) : null;
        if (url) {
          var img = clickable(el('img', 'cm-face')); img.src = url; img.alt = l.player; img.loading = 'lazy';
          img.onerror = function () { img.replaceWith(clickable(el('span', 'cm-face', initials(l.player)))); };
          row.appendChild(img);
        } else {
          row.appendChild(clickable(el('span', 'cm-face', initials(l.player))));
        }
      }
      var team = opts.team ? opts.team(l.side) : l.side;
      var what = el('span', 'cm-what');
      // no team name (e.g. a player's own moments in his pop-up): "Shot on goal"
      what.appendChild(el('span', '', team ? team + ' ' + (kind ? kind.label.toLowerCase() : l.text) : (kind ? kind.label : capital(l.text))));
      if (l.player) {
        what.appendChild(el('span', l.official ? 'fw-semibold' : 'cm-who', ' · '));
        var who = el(open ? 'a' : 'span', l.official ? 'fw-semibold' : 'cm-who', l.player);
        if (open) {   // like the player names in the stats tables: a dotted underline, his season stats on click
          who.href = '#';
          who.className += ' link-body-emphasis text-decoration-none';
          who.style.borderBottom = '1px dotted currentColor';
          who.title = 'Season stats';
          clickable(who);
        }
        what.appendChild(who);
      }
      // a goal, card or sub GOAL API never named (its commentary names no one for these, and its own feeds had nothing)
      else if (l.official || NAMED.indexOf(l.kind) >= 0) what.appendChild(el('span', 'cm-who fst-italic', ' · (unknown)'));
      if (l.official && l.text) what.appendChild(el('span', 'cm-who', ' ' + l.text));   // the score; "for X" off
      row.appendChild(what);
    } else {
      row.appendChild(el('span', 'cm-what' + (l.kind === 'mark' ? '' : ' text-muted'), capital(l.text)));   // "Half time", "Second half started"...
    }
    if (fresh) row.appendChild(el('span', 'cm-pill', 'NEW'));
    row.title = (l.clock ? l.clock + ' · ' : '') + (l.side ? (opts.team ? opts.team(l.side) + ' ' : '') + l.text : l.text) + (l.player ? ' · ' + l.player : '');
    return row;
  }

  /** The match events GOAL API's own feeds name in full: they go in with the commentary (which doesn't name them). */
  var OFFICIAL = ['goal', 'yellow', 'red', 'sub', 'penalty'];
  /**
   * The commentary with the game's own goals (scorer and score), cards and substitutions put in at their minute. A
   * commentary line for a goal, card or substitution within 2 minutes of the same side's makes way for it (it doesn't
   * say who).
   * events: the Timeline's events ({kind, side, player, info, score, minute "16'", elapsed, order}).
   */
  function merge(lines, events) {
    var named = (events || []).filter(function (e) { return OFFICIAL.indexOf(e.kind) >= 0 && e.side && e.source !== 'seen'; });
    // a goal or card the app saw (the score or the stats' count went up) that GOAL API's feeds haven't named: it goes in
    // anyway, as "(unknown)" (the app stops asking after 2 more tries, to save calls)
    var close = function (a, b) { return a.kind === b.kind && a.side === b.side && Math.abs((a.elapsed || 0) - (b.elapsed || 0)) <= 2; };
    var own = named.concat((events || []).filter(function (e) {
      return ['goal', 'yellow', 'red'].indexOf(e.kind) >= 0 && e.side && e.source === 'seen'
        && !named.some(function (n) { return close(n, e); });
    }));
    // a commentary line for a goal, card or substitution makes way for the named one (same side, within 2 minutes)
    var out = (lines || []).filter(function (l) {
      if (['goal', 'yellow', 'red', 'sub'].indexOf(l.kind) < 0) return true;
      var m = parseInt(l.minute, 10);   // 45+1' counts as 45
      return !own.some(function (e) { return e.kind === l.kind && e.side === l.side && Math.abs((e.elapsed || 0) - m) <= 2; });
    });
    // the app's own Kick-off, Second half and Full time (it sees the status change), so a quiet feed doesn't look stuck
    var MARKS = { kickoff: [100000, 'Kick-off', "0'", /kick.?off|first half (start|begin)/i],
                  second: [200000, 'Second half', "46'", /second half/i], ft: [299999, 'Full time', "90'", /full.?time|match (ended|finished)/i] };
    var marked = {};
    (lines || []).forEach(function (l) {   // GOAL API wrote its own: ours isn't needed
      Object.keys(MARKS).forEach(function (k) { if (!l.side && MARKS[k][3].test(l.text || '')) marked[k] = true; });
    });
    (events || []).forEach(function (e) {
      var m = MARKS[e.kind];
      if (!m || marked[e.kind]) return;
      marked[e.kind] = true;
      out.push({ minute: m[2], sec: m[0], side: null, player: null, kind: 'mark', text: m[1] });
    });
    // our Full time at the stoppage time played, like GOAL API's: the minute of the second half's last line (90+5')
    var lastSecond = (lines || []).filter(function (l) { return l.half === 2 && /^90\+/.test(l.minute || ''); })
      .sort(function (a, b) { return (b.sec || 0) - (a.sec || 0); })[0];
    out.forEach(function (l) { if (l.kind === 'mark' && l.sec === 299999 && lastSecond) l.minute = lastSecond.minute; });
    own.forEach(function (e) {
      var o = e.order || 0, half = Math.floor(o / 100000), min = Math.floor((o % 100000) / 100), extra = Math.round((o % 100) / 2);
      var el = (min || e.elapsed || 0) + extra;   // 45+2' is the 47th minute
      // in the commentary's order: half * 100000 + seconds on GOAL API's clock (the end of the event's minute)
      out.push({ minute: e.minute, sec: (half || e.half || 1) * 100000 + Math.max(0, el - 1) * 60 + 59, side: e.side,
                 player: e.player || null, kind: e.kind, official: true,
                 text: e.kind === 'goal' ? (e.score ? e.score : '') + (e.info ? ' (' + e.info + ')' : '')
                     : e.kind === 'sub' ? (e.info || '') : (e.info || '') });
    });
    // GOAL API's typos ("shot off gsoal"): still a shot off / on goal
    out.forEach(function (l) {
      if (l.kind === 'other' && l.side && /^shot off/i.test(l.text || '')) l.kind = 'miss';
      else if (l.kind === 'other' && l.side && /^shot on/i.test(l.text || '')) l.kind = 'shot';
    });
    // Half time and Full time at the half's last stoppage-time minute, counting the goals, cards and subs too (a
    // card at 45+4' after the commentary's last 45+3' line: Half time 45+4')
    [[199999, 100000, '45'], [299999, 200000, '90']].forEach(function (h) {
      var latest = null;
      out.forEach(function (l) {
        if ((l.sec || 0) < h[1] || (l.sec || 0) >= h[0]) return;   // (Half time / Full time themselves: sec 199999 / 299999)
        var x = /^(\d+)\+(\d+)/.exec(l.minute || '');
        if (x && x[1] === h[2] && (!latest || +x[2] > latest)) latest = +x[2];
      });
      out.forEach(function (l) {
        if (l.sec === h[0] && !l.side && latest) {   // GOAL API's own Half time line, or ours
          var now = /^\d+\+(\d+)/.exec(l.minute || '');
          if (!now || +now[1] < latest) l.minute = h[2] + '+' + latest + '\'';
        }
      });
    });
    return out;
  }

  /** "+3 new" by the card's heading for a few seconds; the NEW pills go too (also when animations are off). */
  var countTimer = null;
  /** How long a new line stays lit (and the "+N new" badge and NEW pills stay): 4 seconds, then a 1-second fade. */
  var LIT_MS = 4000;
  /** When each line first came in (its key -> time), so it stays lit through redraws. */
  var freshAt = {};
  /** New lines while the Timeline tab isn't shown: how many, and which (they light up when it's opened). */
  var unseen = 0, unseenKeys = [];
  /**
   * The Timeline tab shown again: drawn again, so a line still lit carries on from where it is now (a hidden tab
   * restarts its animations: without this they'd replay), and one already done stays plain.
   */
  function watchTab(box) {
    var card = box.closest ? box.closest('.card') : null;
    var tab = card && box.id && card.querySelector('[data-bs-target="#' + box.id + '"]');
    if (!tab || tab.getAttribute('data-cm-shown')) return;
    tab.setAttribute('data-cm-shown', '1');
    tab.addEventListener('shown.bs.tab', function () { if (!unseen) redraw(); });   // (unseen lines: see newCount)
  }

  function newCount(box, n, keys) {
    var card = box.closest ? box.closest('.card') : null, head = card && card.querySelector('.card-header');
    if (!head) return;
    // on the Timeline tab when the card has tabs (the Live card), else by the heading
    var tab = box.id && card.querySelector('[data-bs-target="#' + box.id + '"]');
    if (tab) head = tab;
    var hidden = !!tab && !tab.classList.contains('active');
    var old = head.querySelector('.cm-count');
    if (old) old.remove();
    clearTimeout(countTimer);
    if (hidden) {
      // not being looked at: the count adds up and stays until the tab is opened, and those lines light up then
      unseen += n;
      unseenKeys = unseenKeys.concat(keys || []);
      head.appendChild(el('span', 'cm-count ms-2', '+' + unseen));
      if (!tab.getAttribute('data-cm-watch')) {
        tab.setAttribute('data-cm-watch', '1');
        tab.addEventListener('shown.bs.tab', function () {
          if (!unseen) return;
          var now = Date.now();
          unseenKeys.forEach(function (k, i) { freshAt[k] = now + i * 120; });
          unseenKeys = [];
          redraw();
          countTimer = setTimeout(function () {   // seen: gone after the same 4 seconds
            var b = tab.querySelector('.cm-count');
            if (b) b.remove();
            unseen = 0;
            box.querySelectorAll('.cm-pill').forEach(function (p) { p.remove(); });
          }, LIT_MS);
        });
      }
      return;
    }
    unseen = 0;
    var badge = el('span', 'cm-count ms-2', '+' + n);
    head.appendChild(badge);
    countTimer = setTimeout(function () {
      badge.remove();
      box.querySelectorAll('.cm-pill').forEach(function (p) { p.remove(); });
    }, LIT_MS);
  }


  var seen = null;   // the lines already drawn (null: none yet, so the first lot doesn't animate)
  var lastDrawn = '';

  /** Draws the lines newest first; ones not drawn before slide in. Returns how many were new. */
  function render(box, lines, opts) {
    opts = opts || {};
    styles();
    last = { box: box, lines: lines, opts: opts };   // for redraw (a point picked on the timeline)
    var upTo = opts.upTo ? opts.upTo() : null;   // a point in the match (HT, 60'...): only what had happened by then
    lines = disallowed(merge(lines, opts.events ? opts.events() : null), opts.score ? opts.score() : null)
      .filter(function (l) { return upTo === null || upTo === undefined || (l.sec || 0) <= upTo; })
      .sort(function (a, b) { return (b.sec || 0) - (a.sec || 0); }).slice(0, MAX_LINES);
    var sig = lines.map(key).join('\n');
    if (sig === lastDrawn && box.firstChild) return 0;
    lastDrawn = sig;
    if (!lines.length) {
      box.replaceChildren(el('div', 'text-muted', opts.empty || 'No commentary yet: GOAL API starts it at kick-off.'));
      return 0;
    }
    var first = seen === null, fresh = 0, now = Date.now(), freshKeys = [];
    seen = seen || {};
    var list = el('div', 'cm-list' + (animationsOn() ? '' : ' cm-still'));
    lines.forEach(function (l, i) {
      var k = key(l), isNew = !first && !seen[k];
      if (isNew) { freshAt[k] = now + fresh * 120; freshKeys.push(k); }   // one after another, newest first
      // a new line stays lit as long as the "+N new" badge (4s), redraws or not: it carries on from where it was
      var age = freshAt[k] !== undefined ? now - freshAt[k] : null, lit = age !== null && age < LIT_MS + 1000;
      var row = line(l, opts, lit, i === 0 && !!opts.live);
      if (lit) {
        row.style.animationDelay = (-age) + 'ms';
        // done: no longer "new", so showing the tab again doesn't replay it (a hidden tab restarts its animations)
        setTimeout(function () { row.classList.remove('cm-new'); }, Math.max(0, LIT_MS + 1000 - age));
      }
      if (lit && age >= LIT_MS) row.querySelectorAll('.cm-pill').forEach(function (p) { p.remove(); });
      if (isNew) fresh++;
      seen[k] = true;
      list.appendChild(row);
    });
    box.replaceChildren(list);
    watchTab(box);
    if (fresh) newCount(box, fresh, freshKeys);
    return fresh;
  }

  var timer = null, ageTimer = null, updatedAt = null, footer = null, paused = null, off = false;
  /** "Updated 12 seconds ago", "Updated 3 minutes ago" (from the server's last read of the commentary): the Stats tab's
   *  wording (live.js), so both tabs read the same. */
  function ago(ms) {
    if (window.Live && Live.agoText) return Live.agoText(ms);
    var secs = Math.max(0, Math.round(ms / 1000));
    if (secs < 5) return 'just now';
    if (secs < 60) return secs + ' seconds ago';
    var mins = Math.floor(secs / 60);
    if (mins < 60) return mins === 1 ? '1 minute ago' : mins + ' minutes ago';
    var hours = Math.floor(mins / 60);
    return hours === 1 ? '1 hour ago' : hours + ' hours ago';
  }
  function showAge() {
    if (!footer) return;
    // half time: the server doesn't read the commentary again until the second half
    footer.textContent = off ? 'Commentary off (Settings) · goals, cards and subs only'
      : paused && paused() ? 'Paused for half time' : updatedAt ? 'Updated ' + ago(Date.now() - updatedAt) : '';
    if (updatedAt) footer.title = 'Last read ' + new Date(updatedAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit' });
  }
  /**
   * Keeps the card up to date: every 5 seconds reads /api/football/live/match/{id}/commentary (the server's copy,
   * no API call). gameId() gives GOAL API's id of the game (null until it's known); live() whether it's being played;
   * opts.onRead(answer, live) after each read (the page's refresh bar); opts.paused() true at half time (the footer
   * says so).
   */
  function start(box, foot, gameId, live, opts) {
    function read() {
      var id = gameId();
      if (!id) return Promise.resolve();
      return window.Football.getJson('/api/football/live/match/' + encodeURIComponent(id) + '/commentary').then(function (c) {
        var on = live();
        render(box, c.lines, Object.assign({}, opts, { live: on,
          empty: c.off ? 'Commentary is off in Settings: goals, cards and subs show here as they happen.'
            : on ? 'Waiting for GOAL API\'s commentary (read every ' + (c.everySeconds || 60) + ' seconds).'
                    : 'No commentary saved for this game.' }));
        updatedAt = c.updatedAt ? new Date(c.updatedAt).getTime() : null;
        footer = foot;
        paused = opts && opts.paused;
        off = !!c.off;   // Settings: Live Commentary Off (the card still shows goals, cards and subs)
        showAge();
        if (opts && opts.onRead) opts.onRead(c, on);
        if (!on && timer) { clearInterval(timer); timer = null; }
      }).catch(function () { /* keep what's shown */ });
    }
    if (!ageTimer) ageTimer = setInterval(showAge, 1000);   // "Updated 12 seconds ago" counts up
    if (!timer) timer = setInterval(read, 5000);   // the server's copy (free): a new read shows within 5 seconds
    return read();
  }
  function reset() { seen = null; lastDrawn = ''; }
  var last = null;
  /** Draws the last lines again (a different point picked: its cut-off), without marking any as new. */
  function redraw() {
    if (!last) return;
    var wasSeen = seen;
    seen = null;   // nothing slides in or gets a NEW pill when going back and forth
    lastDrawn = '';   // drawn again even with the same lines (e.g. the squads came in: player names become links)
    render(last.box, last.lines, last.opts);
    seen = Object.assign(wasSeen || {}, seen);
  }
  /**
   * The commentary's order key (half * 100000 + seconds on the clock) at the end of a point in the match: 30' and
   * other minutes, HT (the end of the first half, its stoppage time too); null for LIVE, FT and Pre-Match (everything).
   */
  function cutoff(point) {
    if (point === 'HT') return 199999;
    var m = parseInt(point, 10);
    if (isNaN(m)) return null;
    return m <= 45 ? 100000 + m * 60 : 200000 + m * 60;
  }

  /**
   * Goals the score never counted: GOAL API's commentary says "goal" the moment the ball goes in, before VAR or an
   * offside flag. When a side's score is already made up by the goals feed's named goals (or is 0), its other
   * commentary "goal" lines were ruled out: shown as Goal disallowed. Only once a line is 3 minutes old (the score
   * can take a minute or two to catch up), and only when it's clear-cut (no guessing which of two was ruled out).
   * score: {home, away} now, or null (not known: nothing changes).
   */
  function disallowed(lines, score) {
    if (!score || isNaN(score.home) || isNaN(score.away)) return lines;
    var newest = lines.reduce(function (t, l) { return Math.max(t, l.sec || 0); }, 0);
    var out = lines;
    ['home', 'away'].forEach(function (side) {
      var namedGoals = out.filter(function (l) { return l.kind === 'goal' && l.side === side && l.official; })
        .sort(function (x, y) { return (y.sec || 0) - (x.sec || 0); });
      // more named goals than the score: VAR took one back after GOAL API named it; the latest ones are the ones
      var takenBack = namedGoals.slice(0, Math.max(0, namedGoals.length - score[side]));
      if (takenBack.length) {
        out = out.map(function (l) { return takenBack.indexOf(l) >= 0 ? Object.assign({}, l, { kind: 'disallowed', text: '' }) : l; });
      }
      var named = namedGoals.length;
      if (named < score[side]) return;   // some of its goals only in the commentary: can't tell which didn't count
      out = out.map(function (l) {
        var settled = newest - (l.sec || 0) >= 180 || newest >= 290000;   // 3 minutes on, or the game's over (FT)
        return l.kind === 'goal' && l.side === side && !l.official && settled ? Object.assign({}, l, { kind: 'disallowed' }) : l;
      });
    });
    return out;
  }

  /** The lines last drawn, with the game's goals, cards and subs merged in (all of them, oldest first). */
  function lines() {
    if (!last) return [];
    return disallowed(merge(last.lines, last.opts.events ? last.opts.events() : null), last.opts.score ? last.opts.score() : null).slice()
      .sort(function (a, b) { return (a.sec || 0) - (b.sec || 0); });
  }

  /** One line drawn as the Commentary card draws it (e.g. a player's moments in his pop-up). */
  function row(l, opts) { styles(); return line(l, opts || {}, false, false); }

  return { row: row, lines: lines, render: render, start: start, reset: reset, redraw: redraw, cutoff: cutoff, merge: merge, ago: ago, KINDS: KINDS };
})();
if (typeof window !== 'undefined') window.Commentary = Commentary;
