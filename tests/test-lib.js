/* Pruebas de la lógica base: node tests/test-lib.js */
var fs = require('fs'), path = require('path'), assert = require('assert');
global.window = global;
global.localStorage = { getItem: function () { return null; }, setItem: function () {}, removeItem: function () {} };
eval(fs.readFileSync(path.join(__dirname, '../js/lib.js'), 'utf8'));
var txt = fs.readFileSync(path.join(__dirname, '../pruebas/lista-prueba.m3u'), 'utf8');
var chs = Z.parseM3U(txt, 'l1');
assert.strictEqual(chs.length, 4);
assert.strictEqual(chs[1].group, 'Deportes, Fútbol');
assert.strictEqual(chs[3].group, 'Infantil');
assert.strictEqual(chs[0].num, '1');
var vl = Z.parseM3U('#EXTM3U\n#EXTINF:-1,Canal X\n#EXTVLCOPT:http-referrer=https://a.com/\n#EXTVLCOPT:http-user-agent=Mozilla/5.0 X\nhttp://s.com/x.m3u8\n', 'l2');
var sp = Z.splitUrl(vl[0].url);
assert.strictEqual(sp.url, 'http://s.com/x.m3u8');
assert.strictEqual(sp.ref, 'https://a.com/');
assert.strictEqual(sp.ua, 'Mozilla/5.0 X');
assert.strictEqual(Z.splitUrl(chs[0].url).url, chs[0].url);
Z.data.channels = chs.map(Z.index);
function names(q, g) { return Z.search(q, g).items.map(function (i) { return i.ch.name; }); }
assert.deepStrictEqual(names('futbol'), ['ESPN Fútbol Colombia']);
assert.deepStrictEqual(names('colombia espn'), ['ESPN Fútbol Colombia']);
assert.deepStrictEqual(names('noticas'), ['Canal Uno Noticias']);
assert.deepStrictEqual(names('noticias uno'), ['Canal Uno Noticias']);
assert.deepStrictEqual(names('notcias'), ['Canal Uno Noticias']);
assert.deepStrictEqual(names('infantil'), ['Caricaturas Niños']);
assert.deepStrictEqual(names('ninos'), ['Caricaturas Niños']);
assert.deepStrictEqual(names('', 'Películas'), ['Cine Acción HD']);
assert.deepStrictEqual(names('2'), ['ESPN Fútbol Colombia']);
console.log('OK: todas las pruebas pasaron');
