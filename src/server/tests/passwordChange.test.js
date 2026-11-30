// Run with: node --test src/server/tests/passwordChange.test.js
import assert from 'node:assert/strict';
import { after, before, mock, test } from 'node:test';
import jwt from 'jsonwebtoken';
import mongoose from 'mongoose';
import { startTestServer, tokenFor } from './testServer.js';

let server;
let alice;

before(async () => {
    server = await startTestServer();
    alice = server.users.alice;
    mock.method(alice, 'save', async () => {});
});
after(() => { server.stop(); mock.restoreAll(); });

const signIn = async (password, client) =>
    (await server.call('POST', '/api/login', { body: { username: 'alice', password, client } })).body.token;
const reads = async (token) => [
    (await server.call('GET', `/api/sessions/${alice.id}`, { token })).status,
    (await server.call('GET', '/api/profile', { token })).status,
];

test('a token from before tokenVersion existed still works', async () => {
    assert.equal(jwt.decode(tokenFor(alice)).tokenVersion, undefined);
    assert.deepEqual(await reads(tokenFor(alice)), [200, 200]);
});

test('changing the password signs out every device', async (t) => {
    const before = [await signIn('local-pass'), await signIn('local-pass', 'mobile'), tokenFor(alice)];
    for (const token of before) assert.deepEqual(await reads(token), [200, 200]);

    t.mock.method(server.User, 'findOne', async () => alice);
    assert.equal((await server.call('POST', '/api/reset-password/abc', { body: { password: 'another-pass' } })).status, 200);
    t.mock.restoreAll();

    for (const token of before) assert.deepEqual(await reads(token), [401, 401]);
    assert.deepEqual(await reads(await signIn('another-pass')), [200, 200]);
    assert.deepEqual(await reads(tokenFor(server.users.bob)), [403, 200]);
});

test('a signed-out token is a guest when plan limits are read', async (t) => {
    const { default: Analysis } = await import('../models/Analysis.js');
    t.mock.method(Analysis, 'countDocuments', async () => 0);
    const plan = async (token) => (await server.call('GET', '/api/user-limits', { token })).body.plan;
    assert.equal(await plan(tokenFor(server.users.bob)), 'free');
    assert.equal(await plan(tokenFor(alice)), 'guest');
});

test('field goal percentage is worked out for the signed-in user', async (t) => {
    const { default: Session } = await import('../models/Session.js');
    const aggregate = t.mock.method(Session, 'aggregate', async () => [{ totalMakes: 6, totalMisses: 4 }]);
    const { bob } = server.users;
    const response = await server.call('GET', `/api/field-goal-percentage/${bob.id}`, { token: tokenFor(bob) });
    assert.equal(response.status, 200);
    assert.equal(response.body.fieldGoalPercentage, '60.00');
    const { userId } = aggregate.mock.calls[0].arguments[0][0].$match;
    assert.ok(userId instanceof mongoose.Types.ObjectId && userId.equals(bob._id));
});
