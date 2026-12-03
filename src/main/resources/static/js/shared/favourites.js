/**
 * Favourite teams: the Favourites pop-up, and checking whether a team is a favourite.
 * Saved on the server (by team id, or by name for a nation with no saved team), so they survive restarts.
 */
window.Favourites = (function () {
  var F = window.Football;
  var el = F.el;

  function load() {
    return F.getJson('/api/football/favourites').then(function (d) { return d.teams || []; });
  }

  /**
   * The favourite for a team, or null: by its id when the server matched it to a saved team (favourites carry the
   * team's id), else by name (a nation with no saved team).
   */
  function find(favs, name, id) { return favs && favs.length ? F.findTeam(favs, name, id) : null; }
  /** Is a favourite team playing in this match (an Odds API event: home_team(_id) / away_team(_id))? */
  function playing(favs, m) { return !!(find(favs, m.home_team, m.home_team_id) || find(favs, m.away_team, m.away_team_id)); }

  function crestOrFlag(t, size) {
    return F.logo(t.crest ? [t] : [], t.name, size);
  }

  /** The Favourites pop-up (a kit pop-up, made when it's opened): tick teams, Save. onSaved(teams) after Save. */
  function openModal(onSaved) {
    var chosen = [], groups = [];
    var count = el('span', null, '');
    var chips = el('div', 'd-flex flex-wrap gap-1 mb-2');
    count.setAttribute('data-count', ''); chips.setAttribute('data-chips', '');
    var find = UI.search('Search teams, e.g. Spurs, Wales', function () { drawGroups(); });
    find.classList.add('mb-2');
    find.input.setAttribute('data-search', '');
    var list = el('div');
    list.setAttribute('data-groups', '');
    list.appendChild(UI.loading('Loading teams…'));
    var m = UI.modal({ title: 'Favourites', size: 'lg', note: count, body: [
      el('p', 'mb-2', 'Tick your favourite clubs and national teams. Their matches get a ★ on the Football list, ' +
        'and you can show only them with the ★ Favourites filter.'), chips, find, list],
      buttons: [{ label: 'Cancel', kind: 'secondary' }, { label: 'Save', onClick: save }] });

    function same(a, b) { return a.id != null || b.id != null ? a.id === b.id : a.name === b.name; }
    function isChosen(t) { return chosen.some(function (c) { return same(c, t); }); }
    function toggle(t, on) {
      chosen = chosen.filter(function (c) { return !same(c, t); });
      if (on) chosen.push(t);
      drawChips();
    }
    function drawChips() {
      chips.replaceChildren();
      if (!chosen.length) chips.appendChild(el('span', 'text-muted', 'No favourites yet.'));
      chosen.forEach(function (t) {
        var chip = UI.chip(t.shortName || t.name, function () { toggle(t, false); drawGroups(); });
        chip.prepend(crestOrFlag(t, 14));
        chips.appendChild(chip);
      });
      count.textContent = UI.plural(chosen.length, 'favourite');
    }
    function drawGroups() {
      var term = F.norm(find.input.value);
      list.replaceChildren();
      groups.forEach(function (g) {
        var teams = g.teams.filter(function (t) {
          return !term || [t.name, t.shortName, t.tla].some(function (n) { return n && F.norm(n).indexOf(term) >= 0; });
        });
        if (!teams.length) return;
        list.appendChild(UI.heading(g.label));
        var grid = el('div', 'row row-cols-2 row-cols-md-3 g-1');
        teams.forEach(function (t, i) {
          var col = el('div', 'col');
          var wrap = el('div', 'form-check d-flex align-items-center gap-1 mb-0');
          var cb = el('input', 'form-check-input mt-0');
          cb.type = 'checkbox'; cb.id = 'fav-' + g.label.replace(/\W/g, '') + '-' + i; cb.checked = isChosen(t);
          cb.onchange = function () { toggle(t, cb.checked); };
          var lab = el('label', 'form-check-label d-inline-flex align-items-center gap-1');
          lab.htmlFor = cb.id;
          lab.appendChild(crestOrFlag(t, 16));
          lab.appendChild(el('span', null, t.shortName || t.name));
          wrap.appendChild(cb); wrap.appendChild(lab); col.appendChild(wrap); grid.appendChild(col);
        });
        list.appendChild(grid);
      });
      if (!list.children.length) list.appendChild(groups.length ? UI.empty('No Teams Found', 'No teams match that search.')
        : UI.empty('No Teams Yet', 'Click Refresh Matches first.'));
    }
    function save(btn) {
      UI.busy(btn, F.sendJson('/api/football/favourites', { teams: chosen }, 'PUT').then(function (d) {
        m.close();
        notify('Favourites saved: ' + (d.teams.length ? d.teams.map(function (t) { return t.shortName || t.name; }).join(', ') : 'none') + '.', 'success');
        if (onSaved) onSaved(d.teams);
      }).catch(function (e) { notify('Couldn\'t save favourites: ' + e.message, 'danger'); }));
      return false;   // stays open until it's saved
    }

    Promise.all([load(), F.getJson('/api/football/favourites/options')]).then(function (res) {
      chosen = res[0]; groups = res[1].groups || [];
      drawChips(); drawGroups();
    }).catch(function (e) {
      list.replaceChildren(UI.empty('Couldn\'t Load Teams', e.message));
      notify('Couldn\'t load teams: ' + e.message, 'danger');
    });
    return m;
  }

  return { load: load, find: find, playing: playing, openModal: openModal };
})();
