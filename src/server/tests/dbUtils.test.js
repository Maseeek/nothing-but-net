// Run with: node --test src/server/tests/dbUtils.test.js
import assert from 'node:assert/strict';
import { mock, test } from 'node:test';
import mongoose from 'mongoose';
import Session from '../models/Session.js';
import { getFieldGoalPercentage, getGraphData, getLongestStreak, getSessionsByUser } from '../dbUtils.js';

const userId = new mongoose.Types.ObjectId();
const rows = [
    { userId, makes: 5, misses: 3, longestStreak: 4, shots_results: [], fg_percentage: 62.5, sessionDate: new Date(2) },
    { userId, makes: 2, misses: 6, longestStreak: 2, shots_results: [], fg_percentage: 25, sessionDate: new Date(1) },
];
let found = rows;
const query = { sort: () => query, select: () => query, limit: () => query, lean: async () => found };
const find = mock.method(Session, 'find', () => query);

test('sessions are the ones of the user', async () => {
    assert.deepEqual(await getSessionsByUser(userId), rows);
    assert.deepEqual(find.mock.calls.at(-1).arguments[0], { userId });
});

test('longest streak', async () => {
    assert.equal(await getLongestStreak(userId), 4);
    found = [];
    assert.equal(await getLongestStreak(userId), 0);
    found = rows;
});

test('field goal percentage', async (t) => {
    const aggregate = t.mock.method(Session, 'aggregate', async () => [{ totalMakes: 7, totalMisses: 9 }]);
    assert.equal(await getFieldGoalPercentage(String(userId)), 43.75);
    assert.ok(aggregate.mock.calls[0].arguments[0][0].$match.userId.equals(userId));
    aggregate.mock.mockImplementation(async () => []);
    assert.equal(await getFieldGoalPercentage(userId), 0);
});

test('graph data', async () => {
    assert.deepEqual((await getGraphData(userId))[0], { date: rows[0].sessionDate, makes: 5, misses: 3, fgPercentage: 62.5 });
});
