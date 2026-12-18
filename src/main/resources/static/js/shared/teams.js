// Teams on the app's pages (out of football-data.js): the saved teams of a competition, a team found by id or name
// (the bookmaker's and GOAL API's names differ), its logo (crest, else a flag, else initials), and players' names and
// positions compared. Adds them to window.Football (F.loadTeams, F.findTeam, F.logo, F.samePlayer, F.positionName);
// load it straight after football-data.js.
(function () {
  var F = window.Football, getJson = F.getJson, el = F.el, norm = F.norm;

  var teamCache = {};
  var FLAGS = { england: 'gb-eng', scotland: 'gb-sct', wales: 'gb-wls', 'northern ireland': 'gb-nir',
    'republic of ireland': 'ie', ireland: 'ie', france: 'fr', germany: 'de', spain: 'es', italy: 'it', portugal: 'pt',
    netherlands: 'nl', belgium: 'be', croatia: 'hr', denmark: 'dk', switzerland: 'ch', austria: 'at', poland: 'pl',
    sweden: 'se', norway: 'no', serbia: 'rs', turkey: 'tr', ukraine: 'ua', 'czech republic': 'cz', czechia: 'cz',
    hungary: 'hu', greece: 'gr', romania: 'ro', slovakia: 'sk', slovenia: 'si', albania: 'al',
    georgia: 'ge', finland: 'fi', iceland: 'is', israel: 'il', bosnia: 'ba', 'bosnia and herzegovina': 'ba',
    brazil: 'br', argentina: 'ar', uruguay: 'uy', colombia: 'co', usa: 'us', 'united states': 'us', mexico: 'mx',
    canada: 'ca', japan: 'jp', 'south korea': 'kr', australia: 'au', morocco: 'ma', senegal: 'sn', nigeria: 'ng' };

  function loadTeams(tournament) {
    if (!teamCache[tournament]) {
      teamCache[tournament] = getJson('/api/football/teams/' + tournament)
        .then(function (d) {
          var list = d.teams || [];
          if (d.all) list.strict = true;   // every saved team (competition not on the free plan): match names strictly
          return list;
        })
        .catch(function () { return []; });
    }
    return teamCache[tournament];
  }

  /**
   * Odds API name -> saved team name, for clubs the two sites name differently.
   * Add a line here if a logo is missing (both sides are compared after norm()).
   */
  var ALIASES = {
    'aek athens': 'pae aek',
    'sporting lisbon': 'sporting clube portugal',
    'lyon': 'olympique lyonnais'
  };

  /**
   * The saved team (id, name, crest...) for an Odds API team: by its id when the server matched the name to a team
   * (the event's homeTeamId / awayTeamId), else by the name, or null.
   */
  function findTeam(teams, name, id) {
    if (id != null) {
      var byId = teams.find(function (t) { return t.id === id; });
      if (byId) return byId;
    }
    var n = norm(name);
    if (ALIASES[n]) n = ALIASES[n];
    if (!n) return null;
    var best = null;
    teams.forEach(function (t) {
      [t.name, t.shortName, t.tla].forEach(function (cand) {
        if (!best && norm(cand) === n) best = t;
      });
    });
    if (!best && teams.strict) {
      // all the words of one full name are in the other ("Benfica" / "Sport Lisboa e Benfica", "AZ Alkmaar" / "AZ"),
      // so "Sparta Prague" isn't taken for Sparta Rotterdam or "Lillestrom" for Lille
      var words = n.split(' ');
      teams.forEach(function (t) {
        var c = norm(t.name).split(' ');
        if (!best && c[0] && (words.every(function (w) { return c.indexOf(w) >= 0; })
            || c.every(function (w) { return words.indexOf(w) >= 0; }))) best = t;
      });
      return best;
    }
    if (!best) {
      teams.forEach(function (t) {
        if (best) return;
        var c = norm(t.name), s = norm(t.shortName);
        if ((c && (c.indexOf(n) >= 0 || n.indexOf(c) >= 0)) || (s && s.length > 3 && (s.indexOf(n) >= 0 || n.indexOf(s) >= 0))) best = t;
      });
    }
    return best;
  }

  function findCrest(teams, name, id) {
    var t = findTeam(teams, name, id);
    return t && t.crest ? t.crest : null;
  }

  /** A logo element: crest if found, else a country flag for national teams, else initials. */
  function logo(teams, name, size, id) {
    size = size || 48;
    var url = findCrest(teams, name, id);
    if (!url) {
      var code = FLAGS[name.toLowerCase()];
      if (code) url = 'https://flagcdn.com/w80/' + code + '.png';
    }
    var box = el('span', 'd-inline-flex align-items-center justify-content-center flex-shrink-0');
    box.style.width = box.style.height = size + 'px';
    if (url) {
      var img = el('img');
      img.src = url; img.alt = name; img.loading = 'lazy';
      img.style.maxWidth = img.style.maxHeight = size + 'px';
      img.onerror = function () { box.replaceChildren(initials(name, size)); };
      box.appendChild(img);
    } else {
      box.appendChild(initials(name, size));
    }
    return box;
  }

  function initials(name, size) {
    var words = norm(name).split(' ').filter(Boolean);
    var text = (words.length > 1 ? words[0][0] + words[1][0] : (words[0] || '?').slice(0, 3)).toUpperCase();
    var c = el('span', 'rounded-circle bg-secondary-subtle text-secondary fw-semibold d-inline-flex align-items-center justify-content-center', text);
    c.style.width = c.style.height = size + 'px';
    c.style.fontSize = Math.round(size / 3) + 'px';
    return c;
  }

  /** Same player? Bookmakers and GOAL API don't always spell names the same way. */
  function samePlayer(a, b) {
    var x = norm(a).split(" "), y = norm(b).split(" ");
    if (!x[0] || !y[0]) return false;
    if (x.join(' ') === y.join(' ')) return true;
    if (x[x.length - 1] === y[y.length - 1] && x[0][0] === y[0][0]) return true;   // same surname and first initial
    // One name inside the other, e.g. "Emersonn" and "Emersonn Correia da Silva"
    var shorter = x.length <= y.length ? x : y, longer = shorter === x ? y : x;
    return shorter.every(function (w) { return longer.indexOf(w) >= 0; });
  }

  /** A position ("Forwards", "Offence", "Centre-Forward"...) as a short word: Forward, Midfielder... */
  function positionName(raw) {
    if (!raw) return null;
    var r = raw.toLowerCase();
    if (r.indexOf('goal') >= 0 || r === 'keeper') return 'Goalkeeper';
    if (r.indexOf('def') >= 0 || r.indexOf('back') >= 0) return 'Defender';
    if (r.indexOf('mid') >= 0) return 'Midfielder';
    if (r.indexOf('off') >= 0 || r.indexOf('forward') >= 0 || r.indexOf('wing') >= 0 || r.indexOf('striker') >= 0 || r.indexOf('attack') >= 0) return 'Forward';
    return raw;
  }

  F.loadTeams = loadTeams;
  F.findTeam = findTeam;
  F.logo = logo;
  F.samePlayer = samePlayer;
  F.positionName = positionName;
})();
