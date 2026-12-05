// The match page's cards (templates/betting/football-match.html), from the template's kit (UI.card): built first, before the
// page's other scripts, which fill them in by id. Left: Prediction, then Bets; right: Highlights, Live, Team Profile and
// Players. Each card: its title (and tabs) in the header, "Source: ..." on the footer's right, and a note on its left
// that the page keeps up to date (predictionNote, marketsNote, liveNote...).
(function () {
  var el = UI.el;
  var GOAL = ['goal-api.com', 'https://goal-api.com'], ODDS = ['the-odds-api.com', 'https://the-odds-api.com'];
  var loading = function () { return el('span', 'text-muted', 'Loading…'); };

  /**
   * A kit card for this page: no gap under it (the columns space them), its title's and footer note's ids. make: the
   * template (UI.card, or Cards.table for a card of tables).
   */
  function card(opts, ids, make) {
    var c = (make || UI.card)(opts);
    c.classList.remove('mb-3');
    if (ids.card) c.id = ids.card;
    if (ids.title) c.querySelector('.card-header .ui-title').id = ids.title;
    if (ids.note) {   // the footer's left: a note the page fills in (the kit's "Updated" spot)
      var spot = c.querySelector('.card-footer span');
      spot.id = ids.note;
      spot.textContent = '';
    }
    return c;
  }

  // ---- left (wide): what our model expects, then what to bet on ----
  // Prediction: a Card Table, a tab each group of calls (Score, Goals, Cards: match-page.js puts each one's table in);
  // the tab picked last opens again next time
  var predictionCard = card({ title: 'Prediction', updated: ' ', source: 'our model · ', search: false, remember: 'predictionTab', tabs: [
    ['Score', { id: 'predScore', body: UI.loading() }], ['Goals', { id: 'predGoals', body: UI.loading() }],
    ['Cards', { id: 'predCards', body: UI.loading() }]] }, { title: 'predictionTitle', note: 'predictionNote' }, Cards.table);
  // its source: our model, from goal-api.com's numbers
  predictionCard.querySelector('.card-footer').lastElementChild.appendChild(UI.link(GOAL[0], GOAL[1], { external: true }));
  predictionCard.querySelector('.tab-content').id = 'prediction';   // (its tabs' tables, all together)

  // Bets: a Card Table, a tab each: Recommended, and every market's table (match-page.js puts them in)
  var betsCard = card({ title: 'Bets', updated: ' ', source: ODDS, search: false,
    tabs: [['Recommended', { id: 'bestBets', body: UI.loading() }], ['Markets', { id: 'markets', body: UI.loading() }]] },
    { title: 'marketsTitle', note: 'marketsNote' }, Cards.table);
  // TEMPORARY test button: fetch the in-play odds for the ticked markets now (not saved)
  var test = UI.button('Test: Fetch Live Odds', { kind: 'outline', size: 'sm' });
  test.id = 'testLiveOdds';
  test.classList.add('py-0');
  betsCard.querySelector('#marketsNote').after(test);

  // ---- right: the stats behind it ----
  // a finished game's highlights (YouTube, from GOAL API): only shown when there's a video
  var highlights = el('div', 'ratio ratio-16x9');
  highlights.id = 'highlights';
  var highlightsCard = card({ title: 'Highlights', body: highlights, source: 'goal-api.com · YouTube' }, { card: 'highlightsCard' });
  highlightsCard.classList.add('d-none');
  highlightsCard.querySelector('.card-body').classList.add('p-0');

  // Live: the live stats, GOAL API's running commentary and BBC's radio / TV, one per tab; the footer's note and the
  // refresh bar under the heading follow the tab shown (match-page.js)
  var liveCard = card({ title: 'Live', updated: ' ', source: GOAL, tabs: [
    ['liveStats', 'Stats', 'Loading…'],
    ['commentary', 'Timeline', el('div', 'text-muted p-3', 'Follow the game live (▶) to see GOAL API\'s commentary.')],
    ['bbc', 'TV & Radio', UI.empty('No TV or Radio Yet', 'BBC\'s coverage shows here while the game\'s live and followed (▶).')]] },
    { card: 'liveCard', note: 'liveNote' });
  liveCard.querySelector('#liveStats').classList.add('text-muted');
  liveCard.querySelector('#commentary').classList.add('p-0');
  var talkNote = el('span', 'd-none');
  talkNote.id = 'commentaryNote';
  liveCard.querySelector('#liveNote').after(talkNote);

  // Team Profile: form & league position, head to head, goals and discipline, one per tab
  // (a Card Table: every tab a table, or the kit's comparison; match-page.js and match-stats.js put them in)
  var profileCard = card({ title: 'Team Profile', source: GOAL, search: false, tabs: [['Form', { id: 'form', body: UI.loading() }],
    ['H2H', { id: 'h2h', body: UI.loading() }], ['Goals', { id: 'stats', body: UI.loading() }],
    ['Discipline', { id: 'discipline', body: UI.loading() }]] }, {}, Cards.table);
  profileCard.querySelector('[data-bs-target="#h2h"]').title = 'Head to Head';

    // Players: the line-ups (match-page.js asks for them), then each side's top 10s; a Card Table, a tab each
  var playersCard = card({ title: 'Players', source: GOAL, search: false, tabs: [['Line-ups', { id: 'lineups', body: UI.loading() }],
    ['Top Scorers', { id: 'topScorers', body: UI.loading() }], ['Top Foulers', { id: 'topFoulers', body: UI.loading() }],
    ['Top Defenders', { id: 'topDefenders', body: UI.loading() }]] }, { card: 'playersCard' }, Cards.table);

  // (their tables sit in the card's body, in its padding, as the template's Card Table's do)

  // Highlights under Bets: shown only at FT, where Bets is hidden (the markets are closed), so it takes its place
  document.getElementById('leftCards').append(predictionCard, betsCard, highlightsCard);
  document.getElementById('rightCards').prepend(liveCard, profileCard, playersCard);
})();
