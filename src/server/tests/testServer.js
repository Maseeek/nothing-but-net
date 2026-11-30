// Starts the real Express app on a free port with the database calls replaced, so the route tests
// need neither MongoDB nor extra packages.
import http from 'node:http';
import process from 'node:process';
import { mock } from 'node:test';
import bcrypt from 'bcryptjs';
import jwt from 'jsonwebtoken';
import mongoose from 'mongoose';

export const SECRET = 'a-secret-only-used-by-these-tests';

process.env.JWT_SECRET = SECRET;
process.env.PORT = '0';

const query = (value) => {
    const q = { select: () => q, sort: () => q, limit: () => q, lean: () => q, then: (ok, fail) => Promise.resolve(value).then(ok, fail) };
    return q;
};

export async function startTestServer() {
    mock.method(mongoose, 'connect', async () => mongoose);
    let server;
    const listen = http.Server.prototype.listen;
    mock.method(http.Server.prototype, 'listen', function (...args) {
        server = this;
        return listen.apply(this, args);
    });

    await import('../server.js');
    if (!server.listening) await new Promise((resolve) => server.once('listening', resolve));

    const [{ default: User }, { default: Session }, { default: Analysis }] = await Promise.all([
        import('../models/User.js'), import('../models/Session.js'), import('../models/Analysis.js'),
    ]);
    const password = await bcrypt.hash('local-pass', 4);
    const user = (username) => new User({ username, email: `${username}@example.invalid`, password });
    const users = { alice: user('alice'), bob: user('bob') };
    const all = Object.values(users);

    const saved = { sessions: [], analyses: [] };
    mock.method(User, 'findById', (id) => query(all.find((u) => u.id === String(id)) ?? null));
    mock.method(User, 'findOne', async ({ username }) => all.find((u) => u.username === username) ?? null);
    mock.method(Session, 'find', ({ userId }) => query([{ userId, longestStreak: 3, makes: 6, misses: 4 }]));
    mock.method(Session, 'aggregate', async () => [{ totalMakes: 6, totalMisses: 4 }]);
    mock.method(Session.prototype, 'save', async function () { saved.sessions.push(this); });
    mock.method(Analysis.prototype, 'save', async function () { saved.analyses.push(this); });
    mock.method(console, 'log', () => {});
    mock.method(console, 'error', () => {});

    const url = `http://127.0.0.1:${server.address().port}`;

    // A body that is already text is sent byte for byte.
    const call = async (method, path, { token, body, headers: extra } = {}) => {
        const headers = { ...extra };
        if (token !== undefined) headers.Authorization = `Bearer ${token}`;
        if (body !== undefined) headers['Content-Type'] = 'application/json';
        const response = await fetch(`${url}${path}`, {
            method, headers, body: body === undefined || typeof body === 'string' ? body : JSON.stringify(body),
        });
        return { status: response.status, body: await response.json().catch(() => null) };
    };

    return { call, users, saved, User, stop: () => { server.closeAllConnections(); server.close(); } };
}

export const tokenFor = (user, { expiresIn = '1h', secret = SECRET } = {}) =>
    jwt.sign({ userId: user.id }, secret, { expiresIn });
