// The Guide pop-up: what every badge and colour means (the Football page's Guide button). A kit pop-up (UI.modal),
// made when it's opened. Guide.open().
window.Guide = (function () {
  var el = UI.el;

  /** A pill in one of the app's colours (app.css), e.g. odds-good. */
  function pill(text, cls) { return el('span', 'badge rounded-pill ' + cls, text); }

  /** A part of the guide: its heading, a line on what it is, then a row per badge: [badge, what it means]. */
  function part(title, text, list) {
    return [UI.heading(title), el('p', 'mb-2', text), UI.rows(list.map(function (r) { return [pill(r[0], r[1]), r[2]]; }))];
  }

  function open() {
    var stake = el('p', 'mb-0');
    stake.append(document.createTextNode('Type an amount or use '), el('strong', null, 'No bet · £5 · £10 · £20 · £50'),
      document.createTextNode(' in the top banner. With a stake, the odds badges show the total you\'d get back (stake + winnings).'));
    return UI.modal({ title: 'Guide to Labels and Colours', size: 'lg', body: [].concat(
      [UI.heading('Stake'), stake],
      part('Odds', 'The bookmaker\'s price (the one picked in Refresh Odds), shown as a fraction (or, with a stake set, what you\'d get back). The colour is how likely it is, with the bookmaker\'s margin removed.', [
        ['1/6', 'odds-very-good', '70% or more: very likely.'],
        ['4/6', 'odds-good', '50-69%: more likely than not.'],
        ['8/5', 'odds-ok', '25-49%: could go either way.'],
        ['13/2', 'odds-poor', '10-24%: unlikely.'],
        ['16/1', 'odds-very-poor', 'Under 10%: very unlikely.']]),
      part('Chance', 'How likely an outcome is, by our estimate (the bookmaker\'s chance nudged by the stats).', [
        ['Very Likely', 'chance-verylikely', '75%+. Expected to happen about 3 times in 4, or more.'],
        ['Likely', 'chance-likely', '50-74%. Expected to happen more often than not.'],
        ['Coin Flip', 'chance-tossup', '35-49%. A real chance either way.'],
        ['Outsider', 'chance-outsider', '20-34%. Happens, but usually doesn\'t.'],
        ['Long Shot', 'chance-longshot', '10-19%. Rarely happens.'],
        ['Moonshot', 'chance-moonshot', 'Under 10%. Very rarely happens.']]),
      part('Price Verdict', 'Whether the odds pay enough for that chance, over many bets like it.', [
        ['Great Value', 'odds-very-good', 'Pays clearly more than the risk deserves.'],
        ['Good Value', 'odds-good', 'Pays more than the risk deserves.'],
        ['Possible Value', 'verdict-possible', 'Looks like value, but there\'s little data yet, so treat it with caution.'],
        ['Fair Price', 'odds-ok', 'About right for the chance. An optional small bet at most.'],
        ['Small Cost', 'verdict-small-cost', 'Slightly short, but likely to win (35%+). Your framework allows a few of these, capped.'],
        ['Poor Price', 'odds-poor', 'The odds are too short for the chance: it doesn\'t pay enough, even if it usually wins.']]),
      [el('p', 'text-muted mt-2 mb-0', 'A value verdict doesn\'t mean a bet will win: long shots lose most of the time even at a good price.')]
    ) });
  }

  return { open: open };
})();
