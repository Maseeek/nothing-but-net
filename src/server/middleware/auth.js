import jwt from 'jsonwebtoken';
import User from '../models/User.js';
import { JWT_SECRET } from '../jwtSecret.js';

export const signToken = (user, expiresIn) => jwt.sign(
    {
        userId: user._id,
        username: user.username,
        email: user.email,
        emailVerified: user.emailVerified,
        isPro: user.isPro,
        subscriptionPlan: user.subscriptionPlan,
        tokenVersion: user.tokenVersion ?? 0
    },
    JWT_SECRET,
    { expiresIn }
);

// Resolves to null when the user is gone, or has changed the password since the token was made.
// Rejects when the token is not valid. Tokens from before tokenVersion existed count as version 0.
export const userForToken = async (token) => {
    const { userId, tokenVersion = 0 } = jwt.verify(token, JWT_SECRET);
    const user = await User.findById(userId).select('-password');
    return user && (user.tokenVersion ?? 0) === tokenVersion ? user : null;
};

const isTokenError = (err) => err instanceof jwt.JsonWebTokenError; // also covers expired and not yet valid

export const requireAuthSession = async (req, res, next) => {
    const authHeader = req.headers.authorization;
    if (!authHeader || !authHeader.startsWith('Bearer ')) {
        return res.status(401).json({ error: 'Unauthorized: No token provided' });
    }

    try {
        req.user = await userForToken(authHeader.split(' ')[1]);
    } catch (err) {
        // A database problem is not a reason to make somebody sign in again.
        if (!isTokenError(err)) return next(err);
        const expired = err instanceof jwt.TokenExpiredError;
        return res.status(401).json({ error: `Unauthorized: ${expired ? 'Token expired' : 'Invalid token'}` });
    }
    if (!req.user) {
        return res.status(401).json({ error: 'Unauthorized: Sign in again' });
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
