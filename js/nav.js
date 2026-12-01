/* Zintonia - navegación con control remoto (flechas) por cercanía espacial. ES5. */
(function () {
  'use strict';
  var Z = window.Z = window.Z || {};

  Z.hasClass = function (el, c) { return (' ' + el.className + ' ').indexOf(' ' + c + ' ') >= 0; };
  Z.addClass = function (el, c) { if (!Z.hasClass(el, c)) { el.className = (el.className + ' ' + c).replace(/^\s+/, ''); } };
  Z.removeClass = function (el, c) { el.className = (' ' + el.className + ' ').replace(' ' + c + ' ', ' ').replace(/^\s+|\s+$/g, ''); };

  function scrollerOf(el) {
    var p = el.parentNode;
    while (p && p.nodeType === 1) {
      if (Z.hasClass(p, 'scroller')) { return p; }
      p = p.parentNode;
    }
    return null;
  }

  function isVisible(el) {
    if (!el.offsetParent && el.tagName !== 'BODY') {
      var cs = window.getComputedStyle(el);
      if (cs.position !== 'fixed') { return false; }
    }
    var r = el.getBoundingClientRect();
    if (r.width === 0 || r.height === 0) { return false; }
    var sc = scrollerOf(el);
    if (sc) {
      var s = sc.getBoundingClientRect();
      if (r.bottom <= s.top + 1 || r.top >= s.bottom - 1) { return false; }
    }
    return true;
  }

  // Mantiene visible el elemento enfocado dentro de su lista con scroll.
  Z.ensureVisible = function (el) {
    var sc = scrollerOf(el);
    if (!sc) { return; }
    var top = el.offsetTop, bottom = el.offsetTop + el.offsetHeight, pad = 8;
    if (top < sc.scrollTop + pad) { sc.scrollTop = Math.max(0, top - pad); }
    else if (bottom > sc.scrollTop + sc.clientHeight - pad) { sc.scrollTop = bottom - sc.clientHeight + pad; }
  };

  Z.focusEl = function (el) {
    if (!el) { return; }
    el.focus();
    Z.ensureVisible(el);
  };

  // Elementos que se pueden enfocar ahora mismo (barra lateral + vista activa, o el reproductor).
  Z.candidates = function () {
    var roots = Z.scopeRoots ? Z.scopeRoots() : [document.body], out = [], i, j, list;
    for (i = 0; i < roots.length; i++) {
      list = roots[i].querySelectorAll('.f');
      for (j = 0; j < list.length; j++) { if (isVisible(list[j])) { out.push(list[j]); } }
    }
    return out;
  };

  Z.focusFirst = function (root) {
    var list = (root || document.getElementById('main')).querySelectorAll('.f'), i, first = null;
    for (i = 0; i < list.length; i++) {
      if (list[i].getAttribute('data-first') === '1' && isVisible(list[i])) { Z.focusEl(list[i]); return; }
      if (!first && isVisible(list[i])) { first = list[i]; }
    }
    Z.focusEl(first);
  };

  Z.nav = function (dir) {
    var cur = document.activeElement;
    if (!cur || !Z.hasClass(cur, 'f')) {
      var c0 = Z.candidates();
      if (c0.length) { Z.focusEl(c0[0]); }
      return;
    }
    var r = cur.getBoundingClientRect(), cx = r.left + r.width / 2, cy = r.top + r.height / 2;
    var cands = Z.candidates(), best = null, bestScore = 1e9, i, el, q, dx, dy, prim, orth, score;
    for (i = 0; i < cands.length; i++) {
      el = cands[i];
      if (el === cur) { continue; }
      q = el.getBoundingClientRect();
      dx = (q.left + q.width / 2) - cx;
      dy = (q.top + q.height / 2) - cy;
      if (dir === 'left') { prim = -dx; orth = Math.abs(dy); }
      else if (dir === 'right') { prim = dx; orth = Math.abs(dy); }
      else if (dir === 'up') { prim = -dy; orth = Math.abs(dx); }
      else { prim = dy; orth = Math.abs(dx); }
      if (prim <= 2) { continue; }
      if (orth > prim * 3 + r.height) { continue; }
      score = prim + orth * 2;
      if (score < bestScore) { bestScore = score; best = el; }
    }
    if (best) { Z.focusEl(best); }
  };
})();
