const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const ui = path.join(__dirname, '../../desktopMain/resources/player-ui');

test('all player-ui scripts parse in a browser script context', () => {
  const scripts = fs.readdirSync(ui).filter(file => file.endsWith('.js'));
  assert.ok(scripts.length);
  for (const filename of scripts) new vm.Script(fs.readFileSync(path.join(ui, filename), 'utf8'), { filename });
});

test('the player page exposes only one external launch command', () => {
  const html = fs.readFileSync(path.join(ui, 'controls.html'), 'utf8');
  assert.equal([...html.matchAll(/\bid="externalPlayerButton"/g)].length, 1);
  assert.equal([...html.matchAll(/\bdata-command="external"/g)].length, 1);
});
