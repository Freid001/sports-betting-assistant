// Steward's costs on the app's pages (js-tidy: out of football-data.js): its cost lines, its offers for an action
// (by units, or from its own calls list) and an API's usage box. Adds them to window.Football (F.costLine, F.offerFor,
// F.offerCalls, F.usage); load it straight after football-data.js. No prices here: every number is Steward's.
(function () {
  var F = window.Football, getJson = F.getJson;

  /** Steward's words for a cost, number first: "up to 45 credits" reads "45 credits (max)". */
  function numberFirst(t) {
    t = String(t || '');
    return /^up to /.test(t) ? t.slice(6) + ' (max)' : t;
  }
  /** Steward's cost line, number first: All's "6 calls · 533 remaining": "6 calls" (else its why's); "up to 75 calls": "75 calls (max)". */
  function costLine(o) {
    var all = ((o && o.choices) || []).filter(function (c) { return c.kind === 'ALL'; })[0];
    var t = String((all ? all.text : ((o && o.why) || '').split(' needed')[0]) || '').split(' · ')[0].replace(/^about /, '~');
    return numberFirst(t);
  }
  /** Steward's offer for one declared action and this many units (no API call). */
  function offerFor(action, units) { return getJson('/api/allowances/actions/' + encodeURIComponent(action) + '/confirmation?units=' + (units || 0)); }
  /** Steward's offer for an action's own calls list ('due', or 'all' as from fresh): it counts and prices them (no API call). */
  function offerCalls(action, which) { return getJson('/api/allowances/actions/' + encodeURIComponent(action) + '/confirmation?calls=' + (which || 'due')); }

  /**
   * An API's allowance as the kit's usage box (UI.usage, as Settings shows it): its name, its plan, a bar of what's
   * used with what this refresh will cost as a lighter piece on the end, "used · remaining · resets" under it and on the
   * right what this refresh will cost, then when it was last refreshed.
   * u: { api, plan, used, limit, unit ('calls'/'credits'), period ('today'/'this month'), reset, cost, costText, last, warning }.
   */
  function usage(u) {
    var known = u.limit > 0 && u.used !== null && u.used !== undefined && !isNaN(u.used);
    var fmt = function (n) { return Math.round(n).toLocaleString('en-GB'); };
    return UI.usage({
      api: u.api,
      // the plan from the allowance the API reported (no API names it); not checked yet until the first call
      level: u.plan ? [u.plan + ' Plan', 'muted'] : ['Plan Not Checked Yet', 'muted'],
      used: known ? u.used : null, limit: u.limit, next: u.cost,
      text: known ? fmt(u.used) + ' of ' + fmt(u.limit) + ' ' + u.unit + ' used ' + u.period + ' · ' + fmt(u.limit - u.used) +
        ' remaining' + (u.reset ? ' · resets ' + u.reset : '') : 'Usage shows after the first call.',
      right: u.costText ? [u.costText] : null,
      notes: [u.last ? 'Last refreshed ' + u.last : null, u.warning || null]
    });
  }

  Object.assign(F, { numberFirst: numberFirst, costLine: costLine, offerFor: offerFor, offerCalls: offerCalls, usage: usage });
})();
