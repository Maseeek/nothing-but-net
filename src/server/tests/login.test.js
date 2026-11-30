// Run with: node --test src/server/tests/login.test.js
import assert from 'node:assert/strict';
import { after, before, mock, test } from 'node:test';
import jwt from 'jsonwebtoken';
import { SECRET, startTestServer } from './testServer.js';

const HOUR = 3600;
let server;

before(async () => { server = await startTestServer(); });
after(() => { server.stop(); mock.restoreAll(); });

const login = (body) => server.call('POST', '/api/login', { body: { username: 'alice', password: 'local-pass', ...body } });

async function payload(body) {
    const response = await login(body);
    assert.equal(response.status, 200);
    return jwt.verify(response.body.token, SECRET);
}

test('a login from the phone app lasts 30 days', async () => {
    const { iat, exp } = await payload({ client: 'mobile' });
    assert.equal(exp - iat, 30 * 24 * HOUR);
});

test('every other login lasts an hour', async () => {
    for (const client of [undefined, null, '', 'web', 'Mobile', 'mobile ', true, ['mobile'], { mobile: true }]) {
        const { iat, exp } = await payload({ client });
        assert.equal(exp - iat, HOUR, JSON.stringify(client));
    }
});

test('the client changes nothing else in the token', async () => {
    const { iat: i1, exp: e1, ...web } = await payload({});
    const { iat: i2, exp: e2, ...mobile } = await payload({ client: 'mobile' });
    assert.ok(i1 && e1 && i2 && e2);
    assert.deepEqual(mobile, web);
    assert.equal(web.userId, server.users.alice.id);
});

test('the client does not replace the password', async () => {
    assert.equal((await login({ password: 'wrong', client: 'mobile' })).status, 401);
});
