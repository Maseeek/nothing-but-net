// Run with: node --test src/server/tests/verifyEmail.test.js
import assert from 'node:assert/strict';
import { after, before, mock, test } from 'node:test';
import { startTestServer } from './testServer.js';

let server;

before(async () => { server = await startTestServer(); });
after(() => { server.stop(); mock.restoreAll(); });

test('the verification token is looked up as it was sent', async (t) => {
    const { alice } = server.users;
    t.mock.method(alice, 'save', async () => {});
    const find = t.mock.method(server.User, 'findOne', async () => alice);
    const response = await server.call('POST', '/api/verify-email', { body: { token: 'abc' } });
    assert.equal(response.status, 200);
    assert.equal(find.mock.calls[0].arguments[0].verificationToken, 'abc');
});

test('anything but text is a missing token', async (t) => {
    const find = t.mock.method(server.User, 'findOne', async () => server.users.alice);
    for (const token of [undefined, null, '', 0, 1, true, {}, { a: 1 }, [], ['abc']]) {
        const response = await server.call('POST', '/api/verify-email', { body: { token } });
        assert.equal(response.status, 400, JSON.stringify(token));
        assert.equal(response.body.token, undefined);
    }
    assert.equal(find.mock.callCount(), 0);
});
