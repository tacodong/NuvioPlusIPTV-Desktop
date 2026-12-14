const test = require('node:test');
const assert = require('node:assert/strict');
const { liveChannelKeyAction, createLiveChannelKeyDebounce } =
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
