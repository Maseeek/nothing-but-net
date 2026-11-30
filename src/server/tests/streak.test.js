// Run with: node --test src/server/tests/streak.test.js
import assert from 'node:assert/strict';
import { after, before, mock, test } from 'node:test';
import { longestStreak } from '../streak.js';
import { startTestServer, tokenFor } from './testServer.js';

let server;
let alice;
let token;

before(async () => {
    server = await startTestServer();
    alice = server.users.alice;
    token = tokenFor(alice);
});
after(() => { server.stop(); mock.restoreAll(); });

test('the longest run of makes', () => {
    assert.equal(longestStreak({ longestStreak: 0, shots_results: [1, 1, 0, 1, 1, 1, 0] }), 3);
    assert.equal(longestStreak({ longestStreak: 0, shots_results: [0, 0] }), 0);
    assert.equal(longestStreak({ longestStreak: 4, shots_results: [] }), 4);
    assert.equal(longestStreak({ longestStreak: 4 }), 4);
    assert.equal(longestStreak({}), 0);
});

test('a session is saved with its streak', async () => {
    const body = { makes: 3, misses: 0, longest_streak: 3, average_angle: 1, average_make_angle: 1, average_miss_angle: 0, fg_percentage: 100, shot_angles: [1, 1, 1], shots_results: [1, 1, 1], total_shots: 3 };
    assert.equal((await server.call('POST', '/api/session', { token, body })).status, 201);
    assert.equal(server.saved.sessions.at(-1).longestStreak, 3);
});

test('sessions come back with their streak under both names, old ones included', async (t) => {
    const { default: Session } = await import('../models/Session.js');
    const rows = [{ longestStreak: 0, shots_results: [1, 1, 0] }, { longestStreak: 5, shots_results: [] }];
    const query = { select: () => query, sort: () => query, lean: async () => rows };
    t.mock.method(Session, 'find', () => query);
    const list = await server.call('GET', `/api/sessions/${alice.id}`, { token });
    assert.deepEqual(list.body.map((s) => [s.longestStreak, s.longest_streak]), [[2, 2], [5, 5]]);
    const best = await server.call('GET', `/api/longest-streak/${alice.id}`, { token });
    assert.equal(best.body.longestStreak, 5);
});

test('a body that cannot be read is the sender\'s mistake', async () => {
    for (const path of ['/api/login', '/api/session', '/api/webhook']) {
        assert.equal((await server.call('POST', path, { body: '{"a":' })).status, 400, path);
    }
    assert.equal((await server.call('POST', '/api/login', { body: JSON.stringify({ a: 'x'.repeat(200_000) }) })).status, 413);
});
