// Run with: node --test src/server/tests/jwtSecret.test.js
import assert from 'node:assert/strict';
import process from 'node:process';
import { test } from 'node:test';

process.env.JWT_SECRET = 'a-secret-only-used-by-these-tests';
const { JWT_SECRET, resolveJwtSecret } = await import('../jwtSecret.js');

const unusable = [undefined, '', '   ', 'secret', ' Secret ', 'your-secret-key-here', 'your_jwt_secret_here', 'your-secure-random-secret'];
const noWarning = () => assert.fail('unexpected warning');

test('a real secret is used as it is', () => {
    assert.equal(JWT_SECRET, 'a-secret-only-used-by-these-tests');
    for (const NODE_ENV of ['production', 'development', undefined]) {
        assert.equal(resolveJwtSecret({ JWT_SECRET: 'f3a9-real ', NODE_ENV }, noWarning), 'f3a9-real ');
    }
});

test('production does not start without a real secret', () => {
    for (const value of unusable) {
        assert.throws(() => resolveJwtSecret({ JWT_SECRET: value, NODE_ENV: 'production' }, noWarning), /Set the JWT_SECRET/, `${value}`);
    }
});

test('elsewhere a missing or example secret becomes a random one with a warning', () => {
    for (const NODE_ENV of ['development', 'test', undefined]) {
        for (const value of unusable) {
            const warnings = [];
            const warn = (text) => warnings.push(text);
            const first = resolveJwtSecret({ JWT_SECRET: value, NODE_ENV }, warn);
            const second = resolveJwtSecret({ JWT_SECRET: value, NODE_ENV }, warn);
            assert.match(first, /^[0-9a-f]{64}$/);
            assert.notEqual(first, second);
            assert.equal(warnings.length, 2);
            assert.match(warnings[0], /WARNING: JWT_SECRET/);
        }
    }
});
