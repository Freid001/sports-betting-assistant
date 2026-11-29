// The Setup page (templates/setup.html): its three steps, one at a time. settings-page.js draws each step's controls
// and calls window.setupState({chosen, ready}) when the storage or keys change.
(function () {
  var step = 1, state = { chosen: false, ready: false };
  var $ = function (id) { return document.getElementById(id); };

  /** Shows step n: its card, and the pills (done: ticked, this one: filled, later: outlined). */
  function show(n) {
    step = n;
    document.querySelectorAll('.setup-step').forEach(function (c) { c.classList.toggle('d-none', +c.dataset.step !== n); });
    document.querySelectorAll('.setup-pill').forEach(function (p) {
      var s = +p.dataset.step;
      p.className = 'badge rounded-pill setup-pill ' + (s === n ? 'theme-bg' : s < n ? 'text-bg-success' : 'text-bg-light border');
      p.textContent = (s < n ? '✓ ' : s + ' · ') + p.textContent.replace(/^(✓ |\d · )/, '');
    });
    window.scrollTo(0, 0);
  }
  document.querySelectorAll('[data-next]').forEach(function (b) { b.addEventListener('click', function () { show(step + 1); }); });
  document.querySelectorAll('[data-back]').forEach(function (b) { b.addEventListener('click', function () { show(step - 1); }); });

  /** From settings-page.js: Next (Storage) once a location's saved, Finish once both keys are too. */
  window.setupState = function (s) {
    if (s.chosen !== undefined) state.chosen = s.chosen;
    if (s.ready !== undefined) state.ready = s.ready;
    $('setupStorageNext').disabled = !state.chosen;
    $('setupFinish').disabled = !state.ready;
  };
  $('setupFinish').addEventListener('click', function () { location.href = '/football'; });   // set up: the app
  show(1);
})();
