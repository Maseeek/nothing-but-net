// Run with: node --test src/server/tests/clientIp.test.js
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { clientIp } from '../clientIp.js';

const req = (headers) => ({ ip: '10.0.0.1', headers });
const both = { 'cf-connecting-ip': '1.1.1.1', 'x-real-ip': '2.2.2.2', 'x-forwarded-for': '3.3.3.3' };

test('each host has its own header', () => {
    assert.equal(clientIp(req(both), { NODE_ENV: 'production' }), '1.1.1.1');
    assert.equal(clientIp(req(both), { NODE_ENV: 'production', VERCEL: '1' }), '2.2.2.2');
});

test('visitors are never counted together under the address of the proxy', () => {
    assert.equal(clientIp(req({}), { NODE_ENV: 'production' }), undefined);
    assert.equal(clientIp(req({ 'x-forwarded-for': '3.3.3.3' }), { NODE_ENV: 'production' }), undefined);
    assert.equal(clientIp(req({ 'cf-connecting-ip': '1.1.1.1' }), { NODE_ENV: 'production', VERCEL: '1' }), undefined);
});

test('in development it is the address of the connection', () => {
    assert.equal(clientIp(req({}), {}), '10.0.0.1');
});
