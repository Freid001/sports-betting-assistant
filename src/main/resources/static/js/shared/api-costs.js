// Show API Costs (Settings; off unless switched on): a small badge on each button that spends GOAL API calls or The
// Odds API's credits. A button says what it spends: data-spends="goal-api" or "odds-api", and data-cost (its number,
// when it's known; data-cost-about when it's an average: "~72 calls"). With the setting off nothing is added.
(function () {
  var APIS = { 'goal-api': ['GOAL API', 'call', 'calls'], 'odds-api': ['The Odds API', 'credit', 'credits'] };

  /** A button's badge: "2 calls", "~72 calls", or the API's name when its cost isn't known (null: not an API's). */
  function text(btn) {
    var api = APIS[btn.getAttribute('data-spends')];
    if (!api) return null;
    var n = parseInt(btn.getAttribute('data-cost'), 10);
    if (isNaN(n)) return api[0];
    return (btn.hasAttribute('data-cost-about') ? '~' : '') + n + ' ' + (n === 1 ? api[1] : api[2]);
  }

  /** Badges every button under root that spends calls, or brings its badge up to date (its cost can change). */
  function mark(root) {
    if (window.SHOW_API_COSTS !== true) return;
    var list = (root || document).querySelectorAll('[data-spends]');
    for (var i = 0; i < list.length; i++) {
      var btn = list[i], t = text(btn), old = btn.querySelector('[data-api-cost]');
      if (old && old.textContent === t) continue;
      if (old) old.remove();
      if (!t) continue;
      var b = document.createElement('span');
      b.className = 'badge rounded-pill text-bg-light border ms-1 fw-normal';
      b.setAttribute('data-api-cost', '');
      b.title = APIS[btn.getAttribute('data-spends')][0];
      b.textContent = t;
      btn.appendChild(b);
    }
  }

  // pages draw their buttons as they go: badge them once the page has settled after each change
  var observer = null, pending = false;
  function watch() {
    observer.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['data-spends', 'data-cost'] });
  }
  function later() {
    if (pending) return;
    pending = true;
    setTimeout(function () { pending = false; observer.disconnect(); mark(document); watch(); }, 0);
  }
  if (window.SHOW_API_COSTS === true && typeof MutationObserver === 'function') {
    observer = new MutationObserver(later);
    var start = function () { mark(document); watch(); };
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
  }

  window.ApiCosts = { mark: mark, text: text };
})();
