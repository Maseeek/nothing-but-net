// Run with: node --test src/server/tests/sessionAuth.test.js
import assert from 'node:assert/strict';
import { after, before, beforeEach, describe, mock, test } from 'node:test';
import { startTestServer, tokenFor } from './testServer.js';

let server, alice, bob;

before(async () => {
    server = await startTestServer();
    ({ alice, bob } = server.users);
});
beforeEach(() => {
    server.saved.sessions.length = 0;
    server.saved.analyses.length = 0;
});
after(() => server.stop());

const badTokens = () => ({
    'no token': undefined,
    'an expired token': tokenFor(alice, { expiresIn: -60 }),
    'a malformed token': 'abc.def.ghi',
    'a token signed with another secret': tokenFor(alice, { secret: 'another-secret' }),
    'a token for a user that does not exist': tokenFor({ id: 'ffffffffffffffffffffffff' }),
});

const session = (userId) => ({
    userId, makes: 1, misses: 1, longest_streak: 1, average_angle: 50, average_make_angle: 51,
    average_miss_angle: 49, fg_percentage: 50, shot_angles: [51, 49], shots_results: [1, 0], total_shots: 2,
});

const nothingSaved = () => assert.equal(server.saved.sessions.length + server.saved.analyses.length, 0);

describe('reading sessions', () => {
    for (const route of ['sessions', 'longest-streak', 'field-goal-percentage']) {
        test(`GET /api/${route} answers 401 without a valid token`, async () => {
            for (const [label, token] of Object.entries(badTokens())) {
                const { status } = await server.call('GET', `/api/${route}/${alice.id}`, { token });
                assert.equal(status, 401, label);
            }
        });

        test(`GET /api/${route} answers 403 for another user's token`, async () => {
            const { status } = await server.call('GET', `/api/${route}/${alice.id}`, { token: tokenFor(bob) });
            assert.equal(status, 403);
        });

        test(`GET /api/${route} answers 403 for an id that is not one`, async () => {
            const { status } = await server.call('GET', `/api/${route}/abc`, { token: tokenFor(alice) });
            assert.equal(status, 403);
        });
    }

    test('the signed-in user gets their sessions and streak', async () => {
        const token = tokenFor(alice);
        const sessions = await server.call('GET', `/api/sessions/${alice.id}`, { token });
        assert.equal(sessions.status, 200);
        assert.equal(sessions.body[0].userId, alice.id);
        const streak = await server.call('GET', `/api/longest-streak/${alice.id.toUpperCase()}`, { token });
        assert.deepEqual(streak, { status: 200, body: { longestStreak: 3 } });
    });

    test('a database error is not reported as a sign-in problem', async (t) => {
        t.mock.method(server.User, 'findById', () => ({ select: async () => { throw new Error('no database'); } }));
        const { status } = await server.call('GET', `/api/sessions/${alice.id}`, { token: tokenFor(alice) });
        assert.equal(status, 500);
    });
});

describe('POST /api/session', () => {
    const post = (body, token) => server.call('POST', '/api/session', { body, token });

    test('saves a session for the signed-in user', async () => {
        assert.equal((await post(session(alice.id), tokenFor(alice))).status, 201);
        const [saved] = server.saved.sessions;
        assert.equal(String(saved.userId), alice.id);
        assert.equal(saved.ip, undefined);
        assert.equal(String(server.saved.analyses[0].userId), alice.id);
    });

    test('answers 401 to a userId without a valid token', async () => {
        for (const [label, token] of Object.entries(badTokens())) {
            assert.equal((await post(session(alice.id), token)).status, 401, label);
        }
        nothingSaved();
    });

    test('answers 403 to a userId that is not the token\'s user', async () => {
        assert.equal((await post(session(alice.id), tokenFor(bob))).status, 403);
        for (const userId of [[], [alice.id, bob.id]]) {
            assert.equal((await post(session(userId), tokenFor(bob))).status, 403);
        }
        nothingSaved();
    });

    test('a list counts as a userId', async () => {
        for (const userId of [[], [alice.id]]) assert.equal((await post(session(userId))).status, 401);
        nothingSaved();
    });

    test('a guest needs no token and is counted by IP', async () => {
        assert.equal((await post(session())).status, 201);
        for (const saved of [...server.saved.sessions, ...server.saved.analyses]) {
            assert.equal(saved.userId, undefined);
            assert.ok(saved.ip);
        }
        assert.equal(server.saved.sessions.length, 1);
        assert.equal(server.saved.analyses.length, 1);
    });

    test('a token without a userId saves to the token\'s user', async () => {
        assert.equal((await post(session(), tokenFor(alice))).status, 201);
        assert.equal(String(server.saved.sessions[0].userId), alice.id);
        assert.equal(server.saved.sessions[0].ip, undefined);
    });

    test('an invalid token without a userId is not treated as a guest', async () => {
        for (const [label, token] of Object.entries(badTokens())) {
            if (token === undefined) continue;
            assert.equal((await post(session(), token)).status, 401, label);
        }
        nothingSaved();
    });

    test('still validates the body', async () => {
        assert.equal((await post({ userId: alice.id }, tokenFor(alice))).status, 400);
        assert.equal((await post(session('not-an-id'), tokenFor(alice))).status, 400);
        assert.equal((await post({})).status, 400);
        nothingSaved();
    });
});

after(() => mock.restoreAll());
