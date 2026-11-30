import jwt from 'jsonwebtoken';
import User from '../models/User.js';

const JWT_SECRET = process.env.JWT_SECRET || 'secret';

export const requireAuthSession = async (req, res, next) => {
    let userId;
    try {
        const authHeader = req.headers.authorization;
        if (!authHeader || !authHeader.startsWith('Bearer ')) {
            return res.status(401).json({ error: 'Unauthorized: No token provided' });
        }

        const token = authHeader.split(' ')[1];
        // Read secret at runtime to ensure dotenv is loaded
        const secret = process.env.JWT_SECRET || 'secret';
        userId = jwt.verify(token, secret).userId;
    } catch (err) {
        if (err.name === 'TokenExpiredError') {
            return res.status(401).json({ error: 'Unauthorized: Token expired' });
        }
        return res.status(401).json({ error: 'Unauthorized: Invalid token' });
    }

    try {
        req.user = await User.findById(userId).select('-password');
    } catch (err) {
        // A database problem is not a reason to make somebody sign in again.
        return next(err);
    }
    if (!req.user) {
        return res.status(401).json({ error: 'Unauthorized: User not found' });
    }
    next();
};

const isSignedInUser = (req, userId) => req.user.id === String(userId).toLowerCase();

const forbidden = (res) => res.status(403).json({ error: 'Forbidden: Sessions belong to another user' });

// For routes with a :userId parameter. Use after requireAuthSession.
export const requireOwnUserId = (req, res, next) =>
    isSignedInUser(req, req.params.userId) ? next() : forbidden(res);

// For POST /api/session. A guest sends no token and no userId, and is counted by IP.
// With a token the session goes to the token's user, and a userId in the body has to match it.
export const requireSessionOwner = (req, res, next) => {
    const { userId } = req.body;
    if (userId === undefined && req.headers.authorization === undefined) return next();

    return requireAuthSession(req, res, (err) => {
        if (err) return next(err);
        if (userId !== undefined && !isSignedInUser(req, userId)) return forbidden(res);
        next();
    });
};
