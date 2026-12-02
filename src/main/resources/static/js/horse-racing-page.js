// The Horse Racing page (templates/betting/horse-racing.html), from the template's kit: its title, and a card saying what's
// coming. Needs football-data.js loaded first.
(function () {
  document.getElementById('page').append(UI.page('Horse Racing'), UI.card({ title: 'Races', body: UI.empty('Coming Soon',
    'Today\'s UK and Irish races with Sky Bet odds, each-way terms and the value check.') }));
  // the Stake bar in the top banner, as on every page
  document.getElementById('navStake').appendChild(Football.stakeInput(function () {}));
})();
