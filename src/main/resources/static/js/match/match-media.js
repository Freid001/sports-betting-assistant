// The match page, part: Highlights (a finished game's video, looked for when asked) and the Live card's TV & Radio tab (BBC).
// One of the match page's scripts (football-match.html loads them before match-page.js): they share the page's
// state and each other's functions through window.MatchPage (M).
(function (M) {
  var F = window.Football, el = F.el;
  var $ = function (id) { return document.getElementById(id); };
  var matchId = $('page').getAttribute('data-match-id');
  // (from the page's other scripts, called as they're defined)
  function after() { return M.after.apply(this, arguments); }
  var highlightsAsked = false, highlightsReady = false;
  /** Highlights only while FT is picked on the timeline (and the finished game's card is ready): Bets' place then. */
  function placeHighlights() {
    $('highlightsCard').classList.toggle('d-none', !(highlightsReady && M.liveView && M.liveView.period === 'FT'));
  }
  /** Full time: the game's highlights video if GOAL API has one (asked once per page; the server checks at most every 6h). */
  function showHighlights(gameId) {
    if (highlightsAsked || !gameId) return;
    highlightsAsked = true;
    var url = '/api/football/live/match/' + encodeURIComponent(gameId) + '/highlights';
    var box = $('highlights');
    var show = function (v) {
      highlightsReady = true;
      placeHighlights();
      // only YouTube's embed player (what GOAL API sends)
      if (v && /^https:\/\/www\.youtube(-nocookie)?\.com\/embed\/[\w-]+/.test(v.url || '')) {
        var frame = document.createElement('iframe');
        frame.src = v.url;
        frame.title = (v.title || 'Highlights') + ': ' + M.ev.homeName + ' v ' + M.ev.awayName;
        frame.allow = 'accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture';
        frame.allowFullscreen = true;
        frame.loading = 'lazy';
        frame.referrerPolicy = 'strict-origin-when-cross-origin';
        box.className = 'ratio ratio-16x9';
        box.replaceChildren(frame);
        return;
      }
      // none saved: how to get it (asked only with the button, after its usage pop-up)
      var looked = v && v.checkedAt ? ' Last looked at ' + F.time(v.checkedAt) + ': none then.' : '';
      box.className = 'p-3';
      box.replaceChildren(UI.empty('No Highlights Yet', 'GOAL API often has a video a few hours after full time.' + looked,
        costed(UI.button('Look for Highlights', { size: 'sm', onClick: function () {
          return Live.confirmCalls({ title: 'Look for Highlights', action: 'highlights', calls: 1, ok: 'Look for Highlights',
            points: ['The game\'s highlights video (GOAL API, from YouTube)', 'Kept once found'] }).then(function (yes) {
            if (!yes) return;
            $('highlightsCard').loading();
            return F.sendJson(url).then(function (got) {
              $('highlightsCard').loading(false);
              if (!got.url) notify('No highlights yet: try again later.', 'info');
              show(got);
            }).catch(function (e) { $('highlightsCard').loading(false); notify('Couldn\'t look for highlights: ' + e.message, 'danger'); });
          });
        } }))));
    };
    /** Show API Costs: Steward's cost for one look (the template's badges). */
    function costed(btn) { btn.setAttribute('data-action', 'highlights'); btn.setAttribute('data-units', '1'); return btn; }
    F.getJson(url).then(show).catch(function () { /* couldn't read it: the card stays hidden */ });
  }
  /**
   * The Live card's BBC tab: whether BBC has the game on the radio or TV, and a button to its live page (BBC's player,
   * in a new tab). Asked while the game is live (the server checks BBC a few times at most and keeps what it found);
   * at most once a minute from here.
   */
  var bbcAskedAt = 0, bbcFound = null;
  function bbcButton(fx) {
    var box = $('bbc');
    if (!box) return;
    var show = function (c) {
      c = c || {};
      box.replaceChildren();
      if (c.url) {
        bbcFound = c;
        var radio = c.kind === 'radio';
        var a = el('a', 'btn btn-outline-theme', (radio ? '🎧 Listen live on ' : '📺 Watch live on ') + c.station);
        a.id = 'bbcLink';
        a.href = c.url;
        a.target = '_blank';
        a.rel = 'noopener noreferrer';
        box.appendChild(el('div', 'mb-2', 'BBC has this game on ' + (radio ? 'the radio' : 'TV') + ':'));
        box.appendChild(a);
      } else if (c.checks) {
        box.appendChild(el('span', 'text-muted', c.done ? 'BBC doesn\'t have this game on the radio or TV.'
          : 'BBC doesn\'t have this game on the radio or TV yet (checked ' + Live.agoText(Date.now() - new Date(c.checkedAt).getTime()) +
            '; it can add commentary after kick-off, so it\'s checked again for a few minutes).'));
      } else {
        box.appendChild(UI.empty('No TV or Radio Yet', 'BBC\'s coverage shows here while the game\'s live and followed (▶ on the Live card).'));
      }
    };
    if (bbcFound) { show(bbcFound); return; }
    if (!Live.isLive(fx) || Date.now() - bbcAskedAt < 60000) return;
    bbcAskedAt = Date.now();
    F.getJson('/api/football/live/match/' + encodeURIComponent(fx.id) + '/bbc').then(show).catch(function () { /* nothing to show */ });
  }


  Object.assign(M, { bbcButton: bbcButton, placeHighlights: placeHighlights, showHighlights: showHighlights });
})(window.MatchPage = window.MatchPage || {});
