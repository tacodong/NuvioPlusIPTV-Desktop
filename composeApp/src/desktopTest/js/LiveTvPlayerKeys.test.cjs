const test = require('node:test');
const assert = require('node:assert/strict');
const { liveChannelKeyAction, createLiveChannelKeyDebounce, createLiveChannelNumberEntry } =
  require('../../desktopMain/resources/player-ui/live-tv-keys.js');

const live = { continuousLive: true, liveTimeshiftActive: false };
const timeshift = { ...live, liveTimeshiftActive: true };
const video = { ...live, continuousLive: false }; // VOD, catch-up, recordings, clips.
const action = (code, state, modifiers = {}) => liveChannelKeyAction({ code, ...modifiers }, state);

test('Page Up/Down switch channels with or without an active live buffer, never in video', () => {
  for (const [key, direction] of [['PageUp', -1], ['PageDown', 1]]) {
    assert.equal(action(key, live), direction);
    assert.equal(action(key, timeshift), direction);
    assert.equal(action(key, video), null);
    assert.equal(action(key, live, { shift: true }), null);
  }
});

test('plain Up/Down zap only unbuffered live; Shift+Up/Down pass through to volume', () => {
  for (const [key, direction] of [['ArrowUp', -1], ['ArrowDown', 1]]) {
    assert.equal(action(key, live), direction);
    assert.equal(action(key, live, { shift: true }), null);
    assert.equal(action(key, timeshift), null);
    assert.equal(action(key, video), null);
  }
});

test('Left/Right suppress seeking only on unbuffered live and blocked keys stay untouched', () => {
  for (const key of ['ArrowLeft', 'ArrowRight']) {
    assert.equal(action(key, live), 0);
    assert.equal(action(key, live, { shift: true }), 0);
    assert.equal(action(key, timeshift), null);
    assert.equal(action(key, video), null);
  }
  for (const key of ['ArrowUp', 'ArrowDown', 'PageUp', 'PageDown']) {
    assert.equal(action(key, live, { blocked: true }), null);
  }
});

function fixture() {
  let clock = 0;
  const queue = new Map();
  const tunes = [];
  const request = createLiveChannelKeyDebounce(
    direction => tunes.push(direction),
    (callback, delay) => {
      const token = Symbol();
      queue.set(token, { at: clock + delay, callback });
      return token;
    },
    token => queue.delete(token),
  );
  const advance = duration => {
    clock += duration;
    for (const [token, { at, callback }] of queue) {
      if (at > clock) continue;
      queue.delete(token);
      callback();
    }
  };
  return { request, advance, tunes };
}

test('three quick presses emit one tune three steps away after settling', () => {
  const { request, advance, tunes } = fixture();
  for (let i = 0; i < 3; i++) {
    request(1);
    advance(100);
  }
  advance(99);
  assert.deepEqual(tunes, []);
  advance(1);
  assert.deepEqual(tunes, [3]);
  request(-1);
  advance(200);
  assert.deepEqual(tunes, [3, -1]);
});

test('mixed directions emit the net step count', () => {
  const { request, advance, tunes } = fixture();
  request(1);
  request(1);
  request(-1);
  advance(200);
  assert.deepEqual(tunes, [1]);
});

test('opposite steps that cancel send nothing', () => {
  const { request, advance, tunes } = fixture();
  request(-1);
  request(1);
  advance(200);
  assert.deepEqual(tunes, []);
});

test('losing focus cancels a pending tune', () => {
  const { request, advance, tunes } = fixture();
  request(1);
  request.cancel();
  advance(200);
  assert.deepEqual(tunes, []);
  request(-1);
  advance(200);
  assert.deepEqual(tunes, [-1]);
});

test('holding a key neither postpones the first tune nor starts any more tunes', () => {
  const { request, advance, tunes } = fixture();
  request(1);
  for (let i = 0; i < 40; i++) {
    advance(50);
    request(1, true);
  }
  advance(200);
  assert.deepEqual(tunes, [1]);
});

const numberState = { ...live, canTuneNumbers: true, hasPrevious: true };
function numberFixture() {
  let clock = 0;
  const queue = new Map();
  const tunes = [];
  const shown = [];
  const entry = createLiveChannelNumberEntry({
    show: digits => shown.push(digits), tune: number => tunes.push(number), previous: () => tunes.push('previous'),
  }, (callback, delay) => {
    const token = Symbol();
    queue.set(token, { at: clock + delay, callback });
    return token;
  }, token => queue.delete(token));
  const advance = duration => {
    clock += duration;
    for (const [token, { at, callback }] of queue) {
      if (at > clock) continue;
      queue.delete(token);
      callback();
    }
  };
  const press = (key, props, state = numberState) => entry.key({ key, ...props }, state);
  return { press, advance, tunes, shown, clear: entry.clear };
}

test('number entry displays digits and waits 1300 ms after the last accepted digit', () => {
  const { press, advance, tunes, shown } = numberFixture();
  press('0');
  advance(800);
  press('4');
  press('2');
  advance(1299);
  assert.deepEqual(shown, ['0', '04', '042']);
  assert.deepEqual(tunes, []);
  advance(1);
  assert.deepEqual(shown, ['0', '04', '042', '']);
  assert.deepEqual(tunes, [42]);
});

test('Enter commits, Escape cancels, and clearing on focus or panel change prevents tuning', () => {
  const { press, advance, tunes, clear } = numberFixture();
  assert.equal(press('Enter'), false);
  assert.equal(press('Escape'), false);
  press('5');
  assert.equal(press('Enter'), true);
  press('6');
  assert.equal(press('Escape'), true);
  press('7');
  clear();
  advance(2000);
  assert.deepEqual(tunes, [5]);
});

test('entry ignores held and excess digits without extending the delay', () => {
  const { press, advance, tunes, shown } = numberFixture();
  for (const digit of '12345') press(digit);
  advance(1000);
  press('6');
  press('5', { repeat: true });
  advance(300);
  assert.deepEqual(shown, ['1', '12', '123', '1234', '12345', '']);
  assert.deepEqual(tunes, [12345]);
});

test('number and previous shortcuts are scoped to live, unobstructed player controls', () => {
  const { press, advance, tunes } = numberFixture();
  for (const key of ['0', 'Backspace']) {
    assert.equal(press(key, {}, video), false);
    assert.equal(press(key, { blocked: true }), false);
  }
  assert.equal(press('Backspace', {}, { ...numberState, hasPrevious: false }), false);
  press('3');
  assert.equal(press('Backspace'), true);
  assert.equal(press('Backspace', { repeat: true }), true);
  advance(1300);
  assert.deepEqual(tunes, ['previous']);
});
