/* Zintonia - lógica base: utilidades, lector M3U, almacenamiento y búsqueda.
   Escrito en ES5 a propósito: el navegador de los LG con webOS 3 es antiguo. */
(function () {
  'use strict';
  var Z = window.Z = window.Z || {};

  /* ---------- utilidades ---------- */
  var hasNormalize = typeof ''.normalize === 'function';

  // Minúsculas y sin tildes, conservando la longitud (sirve para resaltar coincidencias).
  Z.norm = function (s) {
    s = String(s === null || s === undefined ? '' : s);
    if (!/[^\x00-\x7f]/.test(s)) { return s.toLowerCase(); }
    var out = '', i, c;
    for (i = 0; i < s.length; i++) {
      c = s.charAt(i);
      if (c.charCodeAt(0) > 127 && hasNormalize) {
        c = c.normalize('NFD').replace(/[̀-ͯ]/g, '');
        if (c === '') { c = ' '; }
      }
      out += c.toLowerCase();
    }
    return out;
  };

  var ESC = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
  Z.esc = function (s) {
    return String(s === null || s === undefined ? '' : s).replace(/[&<>"']/g, function (c) { return ESC[c]; });
  };

  Z.initials = function (name) {
    var w = String(name || '').replace(/[^A-Za-z0-9À-ſ ]/g, ' ').trim().split(/\s+/), out = '', i;
    for (i = 0; i < w.length && out.length < 2; i++) {
      if (w[i].length > 0) { out += w[i].charAt(0).toUpperCase(); }
    }
    return out || '?';
  };

  /* ---------- almacenamiento ---------- */
  Z.store = {
    get: function (k, d) {
      try {
        var v = window.localStorage.getItem('z.' + k);
        return v === null ? d : JSON.parse(v);
      } catch (e) { return d; }
    },
    set: function (k, v) {
      try { window.localStorage.setItem('z.' + k, JSON.stringify(v)); return true; } catch (e) { return false; }
    },
    del: function (k) {
      try { window.localStorage.removeItem('z.' + k); } catch (e) { /* nada */ }
    }
  };

  /* ---------- lector M3U ---------- */
  function splitInf(line) {
    var inQ = false, i, c, comma = -1;
    for (i = 8; i < line.length; i++) {
      c = line.charAt(i);
      if (c === '"') { inQ = !inQ; }
      else if (c === ',' && !inQ) { comma = i; break; }
    }
    var head = comma < 0 ? line.substring(8) : line.substring(8, comma);
    var name = comma < 0 ? '' : line.substring(comma + 1).trim();
    var attrs = {}, re = /([A-Za-z0-9_\-]+)="([^"]*)"/g, m;
    while ((m = re.exec(head))) { attrs[m[1].toLowerCase()] = m[2]; }
    return { name: name, attrs: attrs, group: attrs['group-title'] || '' };
  }

  /* Separa la URL real de las cabeceras guardadas en el fragmento #zh= */
  Z.splitUrl = function (u) {
    var i = String(u).indexOf('#zh='), ua = '', ref = '', p;
    if (i < 0) { return { url: u, ua: '', ref: '' }; }
    try { p = decodeURIComponent(u.substring(i + 4)).split('\n'); ua = p[0] || ''; ref = p[1] || ''; } catch (e) { /* nada */ }
    return { url: u.substring(0, i), ua: ua, ref: ref };
  };

  Z.parseM3U = function (text, listId) {
    var lines = String(text).split(/\r?\n/), out = [], cur = null, n = 0, i, line, name;
    for (i = 0; i < lines.length; i++) {
      line = lines[i].trim();
      if (!line) { continue; }
      if (line.indexOf('#EXTINF') === 0) { cur = splitInf(line); continue; }
      if (line.indexOf('#EXTGRP:') === 0) {
        if (cur && !cur.group) { cur.group = line.substring(8).trim(); }
        continue;
      }
      if (line.indexOf('#EXTVLCOPT:') === 0) {
        // Cabeceras que pide el canal (iptv-org): agente de usuario y referer
        var opt = line.substring(11), eq = opt.indexOf('=');
        if (eq > 0 && cur) {
          var key = opt.substring(0, eq).toLowerCase(), val = opt.substring(eq + 1).trim();
          if (key === 'http-user-agent') { cur.ua = val; }
          if (key === 'http-referrer' || key === 'http-referer') { cur.ref = val; }
        }
        continue;
      }
      if (line.charAt(0) === '#') { continue; }
      n++;
      if (cur && (cur.ua || cur.ref)) {
        line += '#zh=' + encodeURIComponent((cur.ua || '') + '\n' + (cur.ref || ''));
      }
      name = cur ? (cur.name || cur.attrs['tvg-name'] || '') : '';
      if (!name) { name = 'Canal ' + n; }
      out.push({
        list: listId,
        num: String(cur && cur.attrs['tvg-chno'] ? cur.attrs['tvg-chno'] : n),
        name: name,
        group: (cur && cur.group) || 'Sin grupo',
        url: line,
        logo: cur ? (cur.attrs['tvg-logo'] || '') : ''
      });
      cur = null;
    }
    return out;
  };

  /* ---------- índice de búsqueda ---------- */
  function words(s) {
    var out = [], re = /\S+/g, m;
    while ((m = re.exec(s))) { out.push({ w: m[0], start: m.index }); }
    return out;
  }

  Z.index = function (ch) {
    ch.nn = Z.norm(ch.name);
    ch.w = words(ch.nn);
    ch.gw = words(Z.norm(ch.group));
    return ch;
  };

  Z.lev = function (a, b) {
    var m = a.length, n = b.length, d = [], i, j;
    for (i = 0; i <= m; i++) { d[i] = [i]; }
    for (j = 1; j <= n; j++) { d[0][j] = j; }
    for (i = 1; i <= m; i++) {
      for (j = 1; j <= n; j++) {
        d[i][j] = Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + (a.charAt(i - 1) === b.charAt(j - 1) ? 0 : 1));
      }
    }
    return d[m][n];
  };

  // Puntúa una palabra contra un fragmento escrito: 3 empieza igual, 2 lo contiene, 1 casi igual (un error).
  function wordScore(t, w) {
    if (w.indexOf(t) === 0) { return { s: 3, off: 0 }; }
    var p = w.indexOf(t);
    if (t.length >= 3 && p > 0) { return { s: 2, off: p }; }
    if (t.length >= 4 && w.length >= 3) {
      var k, L;
      for (k = -1; k <= 1; k++) {
        L = t.length + k;
        if (L >= 3 && L <= w.length && Z.lev(t, w.substr(0, L)) <= 1) { return { s: 1, off: 0 }; }
      }
    }
    return null;
  }

  // Devuelve {items:[{ch, score, ranges}], total}. group = nombre de grupo para filtrar (opcional).
  Z.search = function (query, group, limit) {
    var tokens = Z.norm(query).trim().split(/\s+/), found = [], chs = Z.data.channels, a, b, c, ch, t, best, x, sc, score, ranges, ok, num;
    if (tokens.length === 1 && tokens[0] === '') { tokens = []; }
    limit = limit || 120;
    for (a = 0; a < chs.length; a++) {
      ch = chs[a];
      if (group && ch.group !== group) { continue; }
      if (!tokens.length) { found.push({ ch: ch, score: 0, ranges: [] }); continue; }
      score = 0; ranges = []; ok = true;
      for (b = 0; b < tokens.length; b++) {
        t = tokens[b]; best = null;
        for (c = 0; c < ch.w.length; c++) {
          sc = wordScore(t, ch.w[c].w);
          if (sc && (!best || sc.s > best.s)) { best = { s: sc.s, start: ch.w[c].start + sc.off, len: Math.min(t.length, ch.w[c].w.length - sc.off), name: true }; }
        }
        if (!best || best.s < 3) {
          for (c = 0; c < ch.gw.length; c++) {
            sc = wordScore(t, ch.gw[c].w);
            if (sc && (!best || sc.s > best.s)) { best = { s: sc.s, name: false }; }
          }
          num = ch.num;
          if (/^\d+$/.test(t) && num.indexOf(t) === 0 && (!best || best.s < 3)) { best = { s: 3, name: false }; }
        }
        if (!best) { ok = false; break; }
        score += best.s;
        if (best.name) { ranges.push([best.start, best.start + best.len]); }
      }
      if (ok) { found.push({ ch: ch, score: score, ranges: ranges }); }
    }
    found.sort(function (p, q) {
      if (q.score !== p.score) { return q.score - p.score; }
      return (parseInt(p.ch.num, 10) || 0) - (parseInt(q.ch.num, 10) || 0);
    });
    return { items: found.slice(0, limit), total: found.length };
  };

  // Parte un nombre en trozos resaltados / normales según los rangos de coincidencia.
  Z.parts = function (name, ranges) {
    var mark = [], i, parts = [], last;
    for (i = 0; i < name.length; i++) { mark[i] = false; }
    for (i = 0; i < ranges.length; i++) {
      var k;
      for (k = ranges[i][0]; k < ranges[i][1] && k < mark.length; k++) { mark[k] = true; }
    }
    for (i = 0; i < name.length; i++) {
      last = parts[parts.length - 1];
      if (last && last.hl === mark[i]) { last.t += name.charAt(i); }
      else { parts.push({ t: name.charAt(i), hl: mark[i] }); }
    }
    return parts;
  };

  /* ---------- datos: listas, canales, favoritos, recientes ---------- */
  Z.data = { lists: [], channels: [], groups: [] };
  Z.favs = [];
  Z.recents = [];

  function compact(chs) {
    var out = [], i;
    for (i = 0; i < chs.length; i++) { out.push([chs[i].name, chs[i].group, chs[i].url, chs[i].num, chs[i].logo]); }
    return out;
  }
  function expand(rows, listId) {
    var out = [], i;
    for (i = 0; i < rows.length; i++) {
      out.push({ list: listId, name: rows[i][0], group: rows[i][1], url: rows[i][2], num: rows[i][3], logo: rows[i][4] });
    }
    return out;
  }

  function rebuildGroups() {
    var map = {}, order = [], i, g, chs = Z.data.channels;
    for (i = 0; i < chs.length; i++) {
      g = chs[i].group;
      if (!map.hasOwnProperty(g)) { map[g] = 0; order.push(g); }
      map[g]++;
    }
    order.sort(function (a, b) { return map[b] - map[a]; });
    Z.data.groups = [];
    for (i = 0; i < order.length; i++) { Z.data.groups.push({ name: order[i], count: map[order[i]] }); }
  }

  Z.loadAll = function () {
    var lists = Z.store.get('lists', []), i, rows, chs = [], j, listChs;
    Z.data.lists = lists;
    for (i = 0; i < lists.length; i++) {
      rows = Z.store.get('ch.' + lists[i].id, null);
      if (rows) {
        listChs = expand(rows, lists[i].id);
        for (j = 0; j < listChs.length; j++) { chs.push(Z.index(listChs[j])); }
      }
    }
    Z.data.channels = chs;
    rebuildGroups();
    Z.favs = Z.store.get('fav', []);
    Z.recents = Z.store.get('recent', []);
  };

  Z.fetchText = function (url, cb) {
    var x = new XMLHttpRequest(), done = false;
    function end(err, text) { if (!done) { done = true; cb(err, text); } }
    try {
      x.open('GET', url, true);
      x.timeout = 60000;
      x.onload = function () {
        if (x.status >= 200 && x.status < 300) { end(null, x.responseText); }
        else { end('El servidor respondió con el código ' + x.status + '.'); }
      };
      x.onerror = function () { end('No se pudo conectar. Revisa el enlace, la red o los permisos del servidor.'); };
      x.ontimeout = function () { end('El servidor tardó demasiado en responder.'); };
      x.send();
    } catch (e) { end('El enlace no es válido.'); }
  };

  function saveList(list, chs) {
    var all = Z.data.lists, i, found = false;
    for (i = 0; i < all.length; i++) { if (all[i].id === list.id) { all[i] = list; found = true; } }
    if (!found) { all.push(list); }
    Z.store.set('lists', all);
    var cached = Z.store.set('ch.' + list.id, compact(chs));
    Z.loadAll();
    return cached;
  }

  // Descarga la lista, la lee y la guarda. cb(error, cantidadDeCanales, seGuardoEnCache)
  Z.downloadList = function (list, cb) {
    Z.fetchText(list.url, function (err, text) {
      if (err) { cb(err); return; }
      if (text.indexOf('#EXTM3U') < 0 && text.indexOf('#EXTINF') < 0) {
        cb('El enlace no parece una lista M3U.');
        return;
      }
      var chs = Z.parseM3U(text, list.id);
      if (!chs.length) { cb('La lista no tiene canales.'); return; }
      list.count = chs.length;
      list.updated = new Date().getTime();
      var cached = saveList(list, chs);
      cb(null, chs.length, cached);
    });
  };

  Z.addList = function (name, url, cb) {
    var list = { id: 'l' + new Date().getTime(), name: name || 'Mi lista', url: url, count: 0, updated: 0 };
    Z.downloadList(list, cb);
  };

  Z.removeList = function (id) {
    var all = Z.data.lists, out = [], i;
    for (i = 0; i < all.length; i++) { if (all[i].id !== id) { out.push(all[i]); } }
    Z.store.set('lists', out);
    Z.store.del('ch.' + id);
    Z.loadAll();
  };

  Z.isFav = function (url) { return Z.favs.indexOf(url) >= 0; };
  Z.toggleFav = function (url) {
    var i = Z.favs.indexOf(url);
    if (i >= 0) { Z.favs.splice(i, 1); } else { Z.favs.push(url); }
    Z.store.set('fav', Z.favs);
    return i < 0;
  };

  Z.pushRecent = function (ch) {
    var out = [{ name: ch.name, group: ch.group, url: ch.url, num: ch.num, logo: ch.logo || '' }], i;
    for (i = 0; i < Z.recents.length && out.length < 12; i++) {
      if (Z.recents[i].url !== ch.url) { out.push(Z.recents[i]); }
    }
    Z.recents = out;
    Z.store.set('recent', out);
  };

  Z.channelByUrl = function (url) {
    var chs = Z.data.channels, i;
    for (i = 0; i < chs.length; i++) { if (chs[i].url === url) { return chs[i]; } }
    return null;
  };
})();
