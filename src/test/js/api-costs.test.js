// Show API Costs (api-costs.js): a badge on each button that spends GOAL API calls or The Odds API's credits.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load-scripts');

function page(on) {
  const w = load(['api-costs.js'], { before: win => { win.SHOW_API_COSTS = on; } });
  const button = (spends, cost, about) => {
    const b = w.document.createElement('button');
    b.textContent = 'Go';
    if (spends) b.setAttribute('data-spends', spends);
    if (cost !== undefined) b.setAttribute('data-cost', cost);
    if (about) b.setAttribute('data-cost-about', '');
    w.document.body.appendChild(b);
    return b;
  };
  return { w, button };
}
const badge = b => { const x = b.querySelector('[data-api-cost]'); return x && x.textContent; };

test('each button that spends calls gets a badge: its cost, number first, or the API\'s name when not known', () => {
  const { w, button } = page(true);
  const two = button('goal-api', 2), one = button('goal-api', 1), match = button('goal-api', 72, true),
        odds = button('odds-api'), credits = button('odds-api', 6), plain = button();
  w.ApiCosts.mark();
  assert.equal(badge(two), '2 calls');
  assert.equal(badge(one), '1 call');
  assert.equal(badge(match), '~72 calls');
  assert.equal(badge(odds), 'The Odds API');
  assert.equal(badge(credits), '6 credits');
  assert.equal(badge(plain), null);
  assert.equal(two.querySelector('[data-api-cost]').title, 'GOAL API');
});

test('a cost that changes updates the badge (never two); with the setting off nothing is added', () => {
  const { w, button } = page(true);
  const b = button('goal-api');
  w.ApiCosts.mark();
  b.setAttribute('data-cost', '48');
  w.ApiCosts.mark();
  assert.equal(b.querySelectorAll('[data-api-cost]').length, 1);
  assert.equal(badge(b), '48 calls');

  const off = page(false);
  const c = off.button('goal-api', 2);
  off.w.ApiCosts.mark();
  assert.equal(badge(c), null);
  assert.equal(c.textContent, 'Go');
});
