const test = require('node:test');
const assert = require('node:assert/strict');
const { safeImageUrl, encodeEdit } = require('../../desktopMain/resources/player-ui/live-tv.js');

test('only absolute HTTP(S) logos are allowed', () => {
  assert.equal(safeImageUrl('HTTPS://example.invalid/logo.svg'), 'https://example.invalid/logo.svg');
  for (const url of [null, '', '../logo.svg', '//example.invalid/logo.svg', 'file:///logo.svg', 'javascript:alert(1)',
    'data:image/svg+xml,x', 'https://user:password@example.invalid/logo.svg']) assert.equal(safeImageUrl(url), '');
});

test('text edits use only ASCII hex across native web bridges', () => {
  assert.equal(encodeEdit('Étoile & «TV»'), 'c389746f696c65202620c2ab5456c2bb');
  assert.equal(encodeEdit(''), '');
});
