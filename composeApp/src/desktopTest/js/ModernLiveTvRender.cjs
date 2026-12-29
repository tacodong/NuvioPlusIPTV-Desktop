// Run with a local Chrome binary and an output directory, then optionally the scenarios to run. Only invented fixtures are used.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const { pathToFileURL } = require('node:url');
const { chromium } = require('playwright-core');
const [chrome, output, ...only] = process.argv.slice(2);
const resources = path.join(__dirname, '../../desktopMain/resources/player-ui');
const tmp = fs.mkdtempSync(path.join(process.env.TMPDIR || os.tmpdir(), 'modern-player-render-'));
const labels = {
  play: 'Play', pause: 'Pause', goLive: 'Back to live', startOver: 'Start over', record: 'Record now', subtitles: 'Captions',
  previousChannel: 'Previous channel', audio: 'Audio', backups: 'Backups', multiview: 'Multiview', favorite: 'Add to favorites', channels: 'Channels',
  more: 'More controls', close: 'Close', nextPage: 'Next', previousPage: 'Previous', next: 'Next', live: 'Live', replay: 'Replay', guide: 'Guide', recent: 'Recent channels', remind: 'Remind me', seekBack: 'Back 30 seconds', seekForward: 'Forward 30 seconds',
  recordUntil: 'Record until', sleep: 'Sleep timer', reload: 'Reload stream', hide: 'Hide channel',
  options: 'Channel options', rename: 'Rename channel', number: 'Change channel number', groups: 'Custom groups', newGroup: 'New group',
  save: 'Save', cancel: 'Cancel', on: 'On', off: 'Off', minutes: '{n} min', untilEnd: 'Until the end of the show', empty: 'No listings',
  details: 'Show details', style: 'Playback bar style', panel: 'Panel', fade: 'Fade',
};
const row = {
  token: 52, number: 42, name: 'Harbour One', logo: 'https://images.example.invalid/harbour.svg', now: 'Across the Breakwater', times: '20:00 – 21:00',
  startTime: '20:00', next: 'Seaside Sketches', nextTime: '21:00', description: 'A quiet evening on the coast, from the lighthouse to the old railway pier.',
  quality: '1080p', progress: .42, playing: true,
};
const rows = [row, ...['Northbank News', 'Bluewater Cinema', 'Coastal Sports', 'Evening Arts', 'Marina Music', 'Windward Docs', 'River Radio']
  .map((name, i) => ({ ...row, token: i + 53, number: i + 43, name, now: i === 0 ? '<b>Northbank at Night</b>' : ['The Late Edition', 'Tidal Stories', 'Evening Match', 'Film Hour'][i % 4], playing: false }))];
const model = { enabled: true, revision: 1, style: 'fade', accent: '#89c5fb', card: '#242733', background: '#111218', channel: row,
  labels, actions: ['goLive', 'startOver', 'record', 'subtitles', 'audio', 'backups', 'favorite', 'multiview', 'channels', 'guide', 'recent', 'remind', 'sleep', 'reload', 'recordUntil', 'hide', 'options'],
  quick: rows, quickTabs: [{ token: 4, title: 'Recently watched' }, { token: 5, title: 'Favorites' }], selectedQuick: 4,
  timeLeft: '32 min left', openPanel: '', rows: [], tabs: [], categoryPage: 0, page: 0, keepOpen: true, score: 'NTH 2  –  CST 1' };
const start = {
  controlsVisible: true, title: 'Harbour One', continuousLive: true, liveTimeshiftTimeline: true,
  liveTimeshiftStartMs: 1000, liveTimeshiftEndMs: 765000, durationMs: 764000, positionMs: 460000,
  showExternalPlayer: true, externalPlayerLabel: 'External player', fullscreenLabel: 'Fullscreen', pipLabel: 'Picture in picture',
};
const still = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1440 900"><defs><linearGradient id="sky" x2="0.25" y2="1"><stop stop-color="#152948"/><stop offset=".7" stop-color="#c8887b"/><stop offset="1" stop-color="#29374b"/></linearGradient><linearGradient id="sea" x2="0.2" y2="1"><stop stop-color="#4b5b70"/><stop offset="1" stop-color="#1a2b45"/></linearGradient></defs><path fill="url(#sky)" d="M0 0h1440v900H0z"/><circle cx="1040" cy="387" r="71" fill="#f4c89f" opacity=".75"/><path fill="#253248" d="m0 490 105-27 138 17 140-41 91 20 135-58 64 65 113-26 102 39 214-48 124 17 214 57v395H0z"/><path fill="url(#sea)" d="M0 515h1440v385H0z"/><path fill="#162338" d="M0 658q170-4 253-48t197-75l217-9-78 13-230 93-28 23-103 25L0 761z"/><path fill="#27334a" d="M193 618h21l-2-117h-17zm-4-117h27v-9h-27z"/><path fill="#eabe9e" opacity=".2" d="M1020 518h42l98 135-221 37z"/></svg>`;
async function main() {
 const browser = await chromium.launch({ executablePath: chrome });
 try {
  fs.mkdirSync(output, { recursive: true });
  fs.cpSync(resources, tmp, { recursive: true });
  fs.writeFileSync(path.join(tmp, 'still.svg'), still);
  const html = fs.readFileSync(path.join(tmp, 'controls.html'), 'utf8');
  for (const scenario of ['fade', 'panel', 'channels', 'backups', 'more', 'options', 'catchup', 'live'].filter(s => !only.length || only.includes(s))) {
    const script = `
      const errors = [];
      window.onerror = message => errors.push(message);
      window.fixture = ${JSON.stringify(model)};
      const rows = ${JSON.stringify(rows)};
      const start = ${JSON.stringify(scenario === 'catchup' || scenario === 'live' ? { ...start, continuousLive: scenario === 'live', liveTimeshiftTimeline: false } : start)};
      ${scenario === 'catchup' ? "fixture.replay = 'The Long Tide'; fixture.timeLeft = null;" : ''}
      if ('${scenario}' === 'live') { fixture.channelKeysSession = 1; fixture.actions.push('previousChannel'); }
      const catalogue = [...rows, ...Array.from({ length: 72 }, (_, i) => ({ ...rows[i % rows.length], token: 100 + i, name: 'Regional ' + (i + 1), logo: null }))];
      const sendState = () => window.playerControls({ ...start, modernLiveTv: structuredClone(fixture) });
      const messages = [];
      window.webkit = { messageHandlers: { player: { postMessage(m) {
        messages.push(m);
        if (m.type === 'keyboardLiveChannelNumberPreview') {
          const match = rows.find(r => r.number === m.value);
          fixture.channelNumberMatch = match ? { number: match.number, name: match.name } : null;
          queueMicrotask(sendState);
        } else if (m.type === 'liveTv:options' || m.type === 'liveTv:more') {
          fixture.openPanel = m.type.split(':')[1];
          fixture.optionGroups = [{ token: 91, name: 'Local channels', selected: false }, { token: 92, name: 'Weather & Coast', selected: true }];
          queueMicrotask(sendState);
        } else if (m.type === 'liveTv:sleep') {
          fixture.sleepOn = m.value > 0;
          queueMicrotask(sendState);
        } else if (m.type === 'liveTv:channels' || m.type === 'liveTv:backups') {
          fixture.openPanel = m.type.split(':')[1];
          fixture.tabs = [{ token: 1, title: 'Favorites' }, { token: 2, title: 'Regional' }, { token: 3, title: 'News & culture' }];
          fixture.selectedCategory = 2;
          fixture.rows = fixture.openPanel === 'backups' ? rows.slice(0, 5).map((r, i) => ({ ...r, heading: i < 2 ? 'Harbour package' : 'Northbank', quality: i < 2 ? 'FHD' : 'HD' })) : catalogue.slice(0, 24);
          fixture.rowCount = fixture.openPanel === 'backups' ? fixture.rows.length : catalogue.length;
          fixture.page = 0;
          queueMicrotask(sendState);
        } else if (m.type === 'liveTv:page') {
          fixture.page = m.value;
          fixture.rows = catalogue.slice(m.value, m.value + 24);
          queueMicrotask(sendState);
        }
      } } } };
      window.addEventListener('load', () => {
        const scenario = '${scenario}';
        fixture.style = scenario === 'panel' ? 'panel' : 'fade';
        window.playerUpdate({ paused: false, loading: false, duration: 764, position: 460 });
        sendState();
        document.querySelector('[data-modern-action="' + (scenario === 'options' ? 'more' : scenario) + '"]')?.click();
        if (scenario === 'options') document.querySelector('button[aria-label="Channel options"]')?.click();
        setTimeout(() => {
          if (scenario === 'channels' && location.hash === '#behaviour') {
            document.getElementById('externalPlayerButton').click();
            if (messages.filter(m => m.type === 'external').length !== 1) errors.push('External action was not sent exactly once');
            const first = document.querySelector('.modern-live-list-row');
            first.focus();
            first.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
            if (document.activeElement.dataset.rowToken !== '53') errors.push('Arrow did not move focus');
            if (document.querySelector('.modern-live-list-row b')) errors.push('Provider string interpreted as HTML');
            first.dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true }));
            if (!document.querySelector('.modern-live-details')) errors.push('Right click did not show details');
            document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
            if (!document.querySelector('.modern-live-list-row')) errors.push('Escape did not close details first');
            document.querySelector('.modern-live-list-row').click();
            if (!messages.some(m => m.type === 'liveTv:tune' && m.value === 52)) errors.push('Tune was not sent');
            document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
            if (!document.querySelector('.modern-live-panel').hidden) errors.push('Escape did not close the panel');
            window.playerControls({ ...start, modernLiveTv: null });
            if (document.querySelector('.modern-live-active')) errors.push('Live UI stayed active for VOD');
          }
          document.body.dataset.fixtureResult = errors.join('; ') || 'pass';
        }, 300);
      });`;
    const fixture = path.join(tmp, `${scenario}.html`);
    fs.writeFileSync(fixture, html.replace('</head>', `<style>body {background:#101620 url(still.svg) center/cover !important}</style><script>${script}</script></head>`));
    const barScenario = ['fade', 'panel', 'catchup', 'live'].includes(scenario);
    for (const size of barScenario ? ['1440x900', '1000x650', '900x600', '320x180'] : ['1440x900', '1000x650']) {
      const [width, height] = size.split('x').map(Number);
      const page = await browser.newPage({ viewport: { width, height } });
      try {
        await page.route('https://images.example.invalid/harbour.svg', route => route.fulfill({ contentType: 'image/svg+xml', body: '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 56 44"><path fill="#a9d9ff" d="M3 30c12-18 20-20 25-7 7 11 13 9 25-6v10c-10 16-22 18-32 3-3-5-8-5-18 7z"/></svg>' }));
        await page.goto(pathToFileURL(fixture).href);
        await page.waitForFunction(() => document.body.dataset.fixtureResult);
        assert.equal(await page.locator('body').getAttribute('data-fixture-result'), 'pass');
        if (barScenario) {
          const checkBounds = () => page.locator('.modern-live-bar').evaluate(bar => {
            const nodes = [bar, ...bar.querySelectorAll('.modern-live-head, .modern-live-timeline, .modern-live-times, .modern-live-actions > button, .volume-control, #volumeSlider')];
            return nodes.filter(node => node.checkVisibility() && getComputedStyle(node).opacity !== '0').flatMap(node => {
              const r = node.getBoundingClientRect();
              return r.left < -0.5 || r.right > innerWidth + 0.5 || r.top < -0.5 || r.bottom > innerHeight + 0.5 ? [node.className] : [];
            });
          });
          assert.deepEqual(await checkBounds(), [], size);
          if (width <= 1000) {
            assert.equal(await page.locator('.modern-live-action-row').evaluate(e => e.classList.contains('modern-live-volume-compact')), true);
            await page.locator('#volumeButton').hover();
            assert.equal(await page.locator('#volumeSlider').evaluate(e => getComputedStyle(e).opacity), '1');
            assert.deepEqual(await checkBounds(), [], size + ' volume open');
            await page.mouse.move(width / 2, 1);
            if (width <= 900) {
              const hidden = await page.locator('.modern-live-actions > button[hidden]').evaluateAll(bs => bs.map(b => b.getAttribute('aria-label')));
              // Live without a buffer has no skip buttons, so its actions can all fit at 900.
              if (scenario !== 'live' || width < 900) assert.ok(hidden.length, `${scenario} ${size}`);
              await page.getByRole('button', { name: labels.more }).click();
              for (const item of hidden) assert.ok(await page.getByRole('button', { name: item, exact: true }).isVisible(), item);
              await page.keyboard.press('Escape');
              await page.locator('#playerRoot').focus();
            }
          }
        }
        await page.screenshot({ path: path.join(output, `${scenario}-${size}.png`), animations: 'disabled' });
      } finally { await page.close(); }
    }
    if (['channels', 'fade', 'options', 'catchup', 'live'].includes(scenario)) {
      const page = await browser.newPage({ viewport: { width: 1000, height: 650 } });
      try {
        await page.clock.install();
        await page.goto(`${pathToFileURL(fixture).href}#behaviour`);
        await page.clock.runFor(500);
        assert.equal(await page.locator('body').getAttribute('data-fixture-result'), 'pass');
        if (scenario === 'channels') {
          await page.reload();
          await page.goto(pathToFileURL(fixture).href);
          await page.clock.runFor(500);
          const list = page.locator('.modern-live-list');
          await list.evaluate(el => { el.scrollTop = 46 * 64; el.dispatchEvent(new Event('scroll')); });
          await page.clock.runFor(100);
          assert.ok(await page.locator('.modern-live-list-row').count() < 24);
          assert.ok(await page.locator('.modern-live-list-row[data-row-token="138"]').isVisible(), JSON.stringify(await list.evaluate(el => ({ scroll:el.scrollTop, h:el.scrollHeight, page:fixture.page, tokens:[...el.querySelectorAll('[data-row-token]')].map(n=>n.dataset.rowToken), messages }))));
        }
        if (scenario === 'options') {
          await page.getByRole('button', { name: labels.rename }).click();
          const input = page.getByRole('textbox', { name: labels.rename });
          await input.fill('Étoile & TV');
          await input.press('Space');
          assert.equal(await input.inputValue(), 'Étoile & TV ');
          await page.getByRole('button', { name: labels.save }).click();
          assert.ok(await page.evaluate(() => messages.some(m => m.type === 'liveTv:rename:c389746f696c652026205456' && m.value === 1)));
          await page.getByRole('button', { name: labels.groups }).click();
          await page.getByRole('button', { name: 'Weather & Coast' }).click();
          assert.ok(await page.evaluate(() => messages.some(m => m.type === 'liveTv:optionGroup' && m.value === 92)));
          await page.keyboard.press('Escape');
          await page.keyboard.press('Escape');
          await page.getByRole('button', { name: labels.sleep }).click();
          await page.getByRole('button', { name: '15 min', exact: true }).click();
          assert.ok(await page.getByRole('button', { name: 'Sleep timer · On' }).isVisible());
          await page.evaluate(() => { fixture.channel = { ...fixture.channel, name: 'Regional', number: 43 }; fixture.revision++; sendState(); });
          await page.getByRole('button', { name: 'Sleep timer · On' }).click();
          await page.getByRole('button', { name: labels.off, exact: true }).click();
          assert.ok(await page.getByRole('button', { name: labels.sleep, exact: true }).isVisible());
          assert.ok(await page.evaluate(() => messages.some(m => m.type === 'liveTv:sleep' && m.value === 0)));
        }
        if (scenario === 'live') {
          // Live with no buffer cannot be sought, even when the stream reports a length.
          assert.equal(await page.locator('#seek').isVisible(), false);
          assert.equal(await page.locator('[data-modern-action="seekBack"], [data-modern-action="seekForward"]').count(), 0);
          assert.ok(await page.locator('.modern-live-progress').isVisible());
          // A bar button that was just used keeps the focus; Up and Down still change the channel.
          await page.locator('[data-modern-action="play"]').focus();
          await page.keyboard.press('ArrowRight');
          assert.equal(await page.evaluate(() => document.activeElement.closest('.modern-live-bar') !== null), true);
          await page.keyboard.press('ArrowDown');
          await page.clock.runFor(250);
          assert.deepEqual(await page.evaluate(() => messages.filter(m => m.type === 'keyboardLiveChannel').map(m => m.value)), [1]);
          await page.keyboard.press('4');
          await page.keyboard.press('2');
          assert.equal(await page.locator('#liveChannelNumber').textContent(), '42 · Harbour One');
          await page.keyboard.press('Enter');
          assert.equal(await page.locator('#liveChannelNumber').isVisible(), false);
          await page.keyboard.press('Backspace');
          await page.getByRole('button', { name: labels.more }).click();
          await page.keyboard.press('7');
          assert.equal(await page.locator('#liveChannelNumber').isVisible(), false);
          await page.getByRole('button', { name: labels.previousChannel }).click();
          await page.keyboard.press('ArrowUp');
          await page.clock.runFor(250);
          assert.deepEqual(await page.evaluate(() => messages.filter(m => m.type.startsWith('keyboardLiveChannel')).map(m => [m.type, m.value])), [
            ['keyboardLiveChannel', 1], ['keyboardLiveChannelNumberPreview', 4], ['keyboardLiveChannelNumberPreview', 42],
            ['keyboardLiveChannelNumber', 42], ['keyboardLiveChannelPrevious', 0], ['keyboardLiveChannelPrevious', 0], ['keyboardLiveChannel', -1],
          ]);
        }
        if (scenario === 'catchup') {
          const track = page.locator('.modern-live-timeline #seek');
          assert.ok(await track.isVisible());
          assert.equal(await page.locator('.modern-live-progress').count(), 0);
          // The bar names the replayed show, not what the channel has on now.
          assert.deepEqual(await page.locator('.modern-live-epg').allInnerTexts().then(t => t.map(s => s.trim().split(/\n+/).at(-1))), ['The Long Tide']);
          assert.equal(await page.locator('.modern-live-current').count(), 0);
          assert.ok(await page.locator('[data-modern-action="seekBack"]').isVisible());
          await page.locator('[data-modern-action="seekForward"]').click();
          await page.clock.runFor(1500);
          assert.ok(await page.evaluate(() => messages.some(m => /seek|scrub/i.test(m.type) && m.value === 490000)), JSON.stringify(await page.evaluate(() => messages)));
          const rect = await track.boundingBox();
          await page.mouse.click(rect.x + rect.width / 2, rect.y + rect.height / 2);
          const target = await page.evaluate(() => messages.findLast(m => m.type === 'scrubFinish')?.value);
          assert.ok(Math.abs(target - 382000) < 8000, String(target));
          // The length can arrive after the bar is first drawn.
          await page.evaluate(() => window.playerUpdate({ paused: false, loading: false, duration: 0, position: 0 }));
          assert.equal(await track.isVisible(), false);
          await page.evaluate(() => window.playerUpdate({ paused: false, loading: false, duration: 764, position: 10 }));
          assert.ok(await track.isVisible());
        }
        if (scenario === 'fade') {
          const play = page.locator('[data-modern-action="play"]');
          assert.ok(await page.locator('.modern-live-timeline #seek').isVisible());
          assert.ok(await page.locator('.modern-live-action-row #volumeButton').isVisible());
          const track = page.locator('.modern-live-timeline #seek');
          const rect = await track.boundingBox();
          await page.mouse.move(rect.x + rect.width * 0.4, rect.y + rect.height / 2);
          await page.mouse.down();
          await page.mouse.move(rect.x + rect.width * 0.7, rect.y + rect.height / 2);
          await page.mouse.up();
          assert.equal(await page.evaluate(() => messages.some(m => m.type === 'scrubFinish')), true, JSON.stringify(await page.evaluate(({ x, y }) => ({ target: document.elementFromPoint(x, y)?.outerHTML?.slice(0, 160), messages }), {x: rect.x + rect.width * .7, y: rect.y + rect.height / 2})));
          await play.hover();
          assert.equal(await play.locator('.modern-live-tooltip').isVisible(), true);
          await page.clock.runFor(3650);
          assert.equal(await play.isVisible(), true);
          await page.mouse.move(480, 280);
          await page.clock.runFor(3800);
          assert.equal(await page.locator('.modern-live-bar').evaluate(el => el.classList.contains('modern-live-bar-hidden')), true);
          await page.mouse.move(485, 290);
          assert.equal(await page.locator('.modern-live-bar').evaluate(el => el.classList.contains('modern-live-bar-hidden')), false);
        }
      } finally { await page.close(); }
    }
  }
 } finally {
   await browser.close();
   fs.rmSync(tmp, { recursive: true, force: true });
 }
}
main().catch(e => { console.error(e); process.exitCode = 1; });
