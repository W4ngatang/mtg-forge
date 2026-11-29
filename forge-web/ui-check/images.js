// Card images in a game: each image request fails once (as when the server is waking up or Scryfall is
// busy), then works; every card on the board must end up showing its picture. Also checks that the
// permanent "no image" list an older version kept (which hid every card of a name after one failure)
// is gone, and that the picked printing of each basic is the one asked for.
//
//   FORGE_WEB_PASSWORD=... node forge-web/ui-check/images.js <screenshot folder>
const { chromium, devices } = require('playwright');
const SHOTS = process.argv[2] || '.';
const BASE = process.env.FORGE_URL || 'http://localhost:8080/';
const COLORS = { Plains: '#e9e2c0', Island: '#3b78c4', Swamp: '#3a3340', Mountain: '#c2452d', Forest: '#2f7d4a' };
(async () => {
  const basics = await (await fetch(BASE + 'api/basics')).json();
  const picks = Object.fromEntries(Object.entries(basics).map(([n, keys]) => [n, { key: keys[2], small: '', normal: '' }]));
  const browser = await chromium.launch();
  const ctx = await browser.newContext({ ...devices['iPhone 13'] });
  const asked = new Map(); // image address -> times asked
  await ctx.route(url => new URL(url).pathname === '/img', async route => {
    const u = new URL(route.request().url());
    const key = u.search.replace(/&retry=1/, '');
    const n = (asked.get(key) || 0) + 1;
    asked.set(key, n);
    if (n === 1) return route.fulfill({ status: 503, headers: { 'Retry-After': '3' }, body: '' });
    const name = u.searchParams.get('name');
    await route.fulfill({ status: 200, contentType: 'image/svg+xml',
      body: `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 63 88"><rect width="63" height="88" fill="${COLORS[name] || '#777'}"/></svg>` });
  });
  // a browser that used an older version: Plains on its permanent "no image" list, and picks saved
  await ctx.addInitScript(p => {
    localStorage.setItem('forge.noImage', JSON.stringify({ Plains: 1, Island: 1 }));
    localStorage.setItem('forge.basics', JSON.stringify(p));
  }, picks);
  const page = await ctx.newPage();
  const errors = [];
  page.on('pageerror', e => errors.push(e.message));
  await page.goto(BASE);
  await page.fill('input[type=password]', process.env.FORGE_WEB_PASSWORD || '');
  await page.click('text=Continue');
  await page.click('text=New game');
  await page.click('button:has-text("Basic Land Game")');
  await page.click('button:has-text("Computer")');
  await page.click('text=Start game');
  await page.waitForSelector('.game', { timeout: 60000 });
  for (let i = 0; i < 150; i++) { // up to a minute: starting a game can be slow
    if (await page.$('.ask-sheet')) {
      const b = (await page.$('.ask-sheet .btn.primary:not([disabled])')) || (await page.$('.ask-sheet .opt'));
      if (b) await b.click();
      await page.waitForTimeout(400);
      continue;
    }
    if ((await page.$$('.hand .card')).length >= 5) break;
    const go = await page.$('.action-bar .btn.primary:not([disabled])'); // play first, keep the hand
    if (go) await go.click();
    await page.waitForTimeout(400);
  }
  await page.waitForTimeout(6000); // past the retry
  const cards = await page.$$eval('.hand .card, .field .card', cs => cs.map(c => {
    const img = c.querySelector('img');
    return { name: (c.querySelector('.text-face b') || {}).textContent, mine: !c.closest('.field.opp'),
      shown: !!(img && img.complete && img.naturalWidth > 0), src: img ? img.getAttribute('src') : null };
  }));
  await page.screenshot({ path: `${SHOTS}/images-hand.png` });
  const notShown = cards.filter(c => !c.shown);
  console.log('cards on the board:', cards.length, '| showing their picture:', cards.length - notShown.length);
  if (notShown.length) console.log('not showing:', JSON.stringify(notShown));
  // the computer's basics have a random printing; only mine follow the picks
  const wrong = cards.filter(c => c.mine && picks[c.name] && c.src && !c.src.includes(`set=${picks[c.name].key.split(':')[0]}&num=${encodeURIComponent(picks[c.name].key.split(':')[1])}`));
  console.log('basics not the picked printing:', wrong.length ? JSON.stringify(wrong) : 'none');
  console.log('old "no image" list cleared:', await page.evaluate(() => localStorage.getItem('forge.noImage') === null));
  console.log('ERRORS', JSON.stringify(errors));
  const ok = cards.length >= 5 && !notShown.length && !wrong.length && !errors.length;
  console.log(ok ? 'PASS' : 'FAIL');
  await browser.close();
  process.exit(ok ? 0 : 1);
})().catch(e => { console.error('FAILED', e); process.exit(1); });
