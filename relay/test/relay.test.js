import { test } from 'node:test';
import assert from 'node:assert/strict';
import { newCode, validCode, newKey, tag, untag } from '../src/lib.js';

test('codes are 9 digits', () => {
  for (let i = 0; i < 200; i++) assert.ok(validCode(newCode()));
  assert.equal(newCode(() => new Uint32Array([0, 7])), '000000007');
  assert.ok(!validCode('12345678'));
});

test('keys are long and url safe', () => {
  const k = newKey();
  assert.match(k, /^[A-Za-z0-9_-]{32}$/);
  assert.notEqual(k, newKey());
});

test('binary frames carry the helper id', () => {
  const f = tag(258, new Uint8Array([9, 8]));
  assert.deepEqual([...f], [0, 0, 1, 2, 9, 8]);
  const u = untag(f.buffer);
  assert.equal(u.id, 258);
  assert.deepEqual([...u.body], [9, 8]);
  assert.equal(untag(new Uint8Array([1])), null);
});

import { tunnelPath, cleanQuery } from '../src/lib.js';

test('tunnel paths', () => {
  const sid = 'a'.repeat(32);
  assert.deepEqual(tunnelPath(`/s/123456789/${sid}/api/x`), { code: '123456789', sid, rest: '/api/x' });
  assert.equal(tunnelPath(`/s/123456789/${sid}`).rest, '');
  assert.equal(tunnelPath('/s/12345678/' + sid + '/'), null);
  assert.equal(tunnelPath('/s/123456789/short/'), null);
});

test('the page token never reaches the device through the relay', () => {
  assert.equal(cleanQuery('?token=abc&x=1'), '?x=1');
  assert.equal(cleanQuery('?token=abc'), '');
  assert.equal(cleanQuery(''), '');
});
