import dotenv from 'dotenv';
import express from 'express';
import mongoose from 'mongoose';
import bcrypt from 'bcryptjs';
import helmet from 'helmet';
import cors from 'cors';
import compression from 'compression';
import {
    registerValidation,
    loginValidation,
    sessionValidation,
    analysisValidation,
    emailValidation
} from './middleware/validation.js';
import { errorHandler } from './middleware/errorHandler.js';
import { requireAuthSession, requireOwnUserId, requireSessionOwner, signToken, userForToken } from './middleware/auth.js';
import { clientIp } from './clientIp.js';
import { longestStreak } from './streak.js';


dotenv.config();

// Debugging: Log loaded environment variables (masked)
console.log("Server Startup: Checking Environment Variables...");
console.log("PORT:", process.env.PORT || 3000);
console.log("MONGODB_URI:", process.env.MONGODB_URI ? "Set" : "NOT SET");
console.log("EMAIL_USER:", process.env.EMAIL_USER ? process.env.EMAIL_USER : "NOT SET");
console.log("EMAIL_PASS:", process.env.EMAIL_PASS ? "******" : "NOT SET");
console.log("STRIPE_WEBHOOK_SECRET:", process.env.STRIPE_WEBHOOK_SECRET ? "Set" : "NOT SET");

const PLAN_LIMITS = {
    guest: { dailyCount: 1, maxDuration: 60, features: ['makes_misses'] },
    free: { weeklyCount: 3, maxDuration: 300, features: ['makes_misses'] },
    standard: { weeklyCount: 10, maxDuration: 3600, features: ['makes_misses', 'session_fg'] },
    pro: { weeklyCount: 25, maxDuration: 3600, features: ['makes_misses', 'session_fg', 'shot_angles', 'fg_progression', 'shot_locations', 'priority_support'] }
};

const app = express();
const PORT = process.env.PORT || 3000;
const STRIPE_SECRET_KEY = process.env.STRIPE_SECRET_KEY;

// MongoDB Connection
mongoose.connect(process.env.MONGODB_URI || 'mongodb://localhost:27017/nbnc')
    .then(() => console.log('MongoDB Connected'))
    .catch(err => console.log('MongoDB Connection Error:', err));

// Middleware
// Configure CORS - Allow specific origins
const allowedOrigins = [
    "http://localhost:5173",
    "http://localhost:5174",
    "http://localhost:3000",
    "https://nbnc-maseeeks-projects.vercel.app",
    "https://www.nbnc-maseeeks-projects.vercel.app",
    process.env.FRONTEND_URL,
    process.env.PRODUCTION_FRONTEND_URL
].filter(Boolean); // Filter out undefined values

app.use(cors({
    origin: function (origin, callback) {
        // Allow requests with no origin (like mobile apps or curl requests)
        if (!origin) return callback(null, true);
        if (allowedOrigins.indexOf(origin) === -1) {
            const msg = 'The CORS policy for this site does not allow access from the specified Origin.';
            return callback(new Error(msg), false);
        }
        return callback(null, true);
    },
    credentials: true // Important for sessions/cookies/auth headers
}));

// Stripe signs the exact bytes it sends, so the webhook needs them as well as the parsed body.
app.use(express.json({
    verify: (req, res, raw) => {
        if (req.originalUrl.split('?')[0] === '/api/webhook') req.rawBody = raw;
    }
}));
app.use(helmet());
app.use(compression());

// Models
import User from './models/User.js';
import Session from './models/Session.js';
import Analysis from './models/Analysis.js';
import crypto from 'crypto';
import nodemailer from 'nodemailer';
import path from 'path';
import { fileURLToPath } from 'url';
const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
import Stripe from 'stripe';
const stripe = new Stripe(STRIPE_SECRET_KEY || 'sk_test_placeholder');


// Email transporter setup
const transporter = nodemailer.createTransport({
    service: 'gmail',
    auth: {
        user: process.env.EMAIL_USER,
        pass: process.env.EMAIL_PASS
    }
});

app.post('/api/register', registerValidation, async (req, res) => {
    console.log('[Register] Request received');
    try {
        const { username, email, password } = req.body;
        const lowerCaseEmail = email && email.toLowerCase();
        const lowerCaseUsername = username && username.toLowerCase();

        console.log(`[Register] Checking existing user for: ${lowerCaseUsername}, ${lowerCaseEmail}`);
        // Check if a user with the same lowercase username or email already exists
        if (await User.findOne({ $or: [{ username: lowerCaseUsername }, { email: lowerCaseEmail }] })) {
            console.log('[Register] User already exists');
            return res.status(400).json({ error: 'Username or email already exists' });
        }

        console.log('[Register] Hashing password...');
        const hashedPassword = await bcrypt.hash(password, 10);

        const user = new User({
            username: lowerCaseUsername, // Save as lowercase
            email: lowerCaseEmail,       // Save as lowercase
            password: hashedPassword
        });

        // --- Email Verification Logic ---
        const token = crypto.randomBytes(32).toString('hex');
        user.verificationToken = token;
        user.verificationTokenExpires = Date.now() + 3600000;

        try {
            console.log('[Register] Saving user to DB...');
            await user.save();
            console.log('[Register] User saved to database');
        } catch (dbErr) {
            console.error('[Register] Database save error:', dbErr);
            return res.status(500).json({ error: 'Database save failed', details: dbErr.message });
        }

        const frontendUrl = process.env.FRONTEND_URL || 'http://localhost:5173';
        const verificationLink = `${frontendUrl}/verify-email/${token}`;

        console.log('[Register] Preparing email options...');
        console.log(`[Register] From: ${process.env.EMAIL_USER}, To: ${user.email}`);

        const mailOptions = {
            from: process.env.EMAIL_USER,
            to: user.email,
            subject: 'Welcome to NothingButNet! Please Verify Your Email',
            html: `
    <div style="background-color: #1e1e2f; color: #f0f0f0; padding: 40px; font-family: Arial, sans-serif; text-align: center; border-radius: 12px;">
        
        <img src="https://i.imgur.com/8m1GnbC.png" alt="NothingButNet Logo" style="width: 100px; margin-bottom: 20px;">
        
        <h2 style="color: #d64b17;">Welcome to NothingButNet, ${user.username}!</h2>
        
        <p style="color: #b0b0b0; font-size: 16px; line-height: 1.5;">
            We're excited to have you. Please click the button below to verify your email address and activate your account.
        </p>
        
        <a href="${verificationLink}" style="background-color: #d64b17; color: white; padding: 15px 25px; text-decoration: none; border-radius: 8px; display: inline-block; margin-top: 20px; font-weight: bold;">
            Verify My Email
        </a>
        
        <p style="margin-top: 30px; font-size: 12px; color: #888;">
            If you did not create this account, you can safely ignore this email. This link will expire in one hour.
        </p>
    </div>
`
        };

        try {
            console.log('[Register] Sending email...');
            // Check if transporter is defined
            if (!transporter) {
                throw new Error("Nodemailer transporter is not defined!");
            }
            await transporter.sendMail(mailOptions);
            console.log('[Register] Verification email sent');
        } catch (emailErr) {
            console.error('[Register] Email sending error:', emailErr);
            // We still fail the request if email fails, because verification is required
            // Optionally delete the user to allow retrying
            await User.deleteOne({ _id: user._id });
            console.log('[Register] User deleted due to email failure');
            return res.status(500).json({ error: 'Email sending failed', details: emailErr.message });
        }

        res.status(201).json({ message: 'User registered successfully! Please check your email.' });

    } catch (err) {
        console.error('[Register] CRITICAL Registration error:', err);
        res.status(500).json({ error: 'Server error', details: err.message });
    }
});

app.post('/api/login', loginValidation, async (req, res, next) => {
    try {
        const { username, password, client } = req.body;
        console.log(`[Login] Request received for user: ${username}`);

        // Convert input username to lowercase to match registration
        const lowerCaseUsername = username.toLowerCase();

        const user = await User.findOne({ username: lowerCaseUsername });
        if (!user) {
            console.log(`[Login] User not found: ${lowerCaseUsername}`);
            return res.status(401).json({ error: 'Invalid credentials' });
        }

        if (!await bcrypt.compare(password, user.password)) {
            console.log(`[Login] Invalid password for user: ${lowerCaseUsername}`);
            return res.status(401).json({ error: 'Invalid credentials' });
        }

        console.log(`[Login] Successful login for: ${lowerCaseUsername}`);

        // The phone apps stay signed in for longer. Nothing else depends on the client.
        const expiresIn = client === 'mobile' ? '30d' : '1h';

        const token = signToken(user, expiresIn);
        res.json({ token });

    } catch (err) {
        console.error('[Login] Error:', err);
        next(err);
    }
});

app.get('/api/profile', requireAuthSession, async (req, res, next) => {
    try {
        const { user } = req;

        res.json({
            userId: user._id,
            username: user.username,
            email: user.email,
            emailVerified: user.emailVerified,
            isPro: user.isPro
        });
    } catch (err) {
        next(err);
    }
});

app.post('/api/session', sessionValidation, requireSessionOwner, async (req, res, next) => {
    try {
        const userId = req.user?._id; // undefined for guests
        const {
            makes, misses, longest_streak, average_angle, average_make_angle,
            average_miss_angle, fg_percentage, shot_angles, shots_results, total_shots
        } = req.body;

        console.log("Incoming session data:", req.body);

        // Manual validation removed (handled by middleware)

        const session = new Session({
            userId, 
            ip: !userId ? clientIp(req) : undefined,
            makes, misses, longestStreak: longest_streak, average_angle, average_make_angle,
            average_miss_angle, fg_percentage, shot_angles, shots_results, total_shots, sessionDate: new Date()
        });
        await session.save();

        // Also save to Analysis for tracking
        const analysis = new Analysis({
            userId,
            ip: !userId ? clientIp(req) : undefined,
            totalShots: total_shots,
            madeShots: makes,
            fgPercentage: fg_percentage,
            date: session.sessionDate
        });
        await analysis.save();

        console.log("Session and Analysis saved successfully:", session._id);

        res.status(201).json({ message: "Session recorded successfully!", session });
    } catch (err) {
        next(err);
    }
});

app.get('/api/longest-streak/:userId', requireAuthSession, requireOwnUserId, async (req, res, next) => {
    try {
        const { userId } = req.params;

        const sessions = await Session.find({ userId }).select('longestStreak shots_results').lean();
        if (!sessions.length) {
            return res.status(404).json({ error: 'No sessions found for this user' });
        }

        res.json({ longestStreak: Math.max(...sessions.map(longestStreak)) });
    } catch (err) {
        next(err);
    }
});

app.get('/api/sessions/:userId', requireAuthSession, requireOwnUserId, async (req, res, next) => {
    try {
        const { userId } = req.params;

        const sessions = await Session.find({ userId })
            .select('sessionDate makes misses longestStreak fg_percentage shot_angles shots_results average_angle average_make_angle average_miss_angle total_shots')
            .sort({ sessionDate: -1 })
            .lean();

        // The web reads both names and the apps read longest_streak.
        res.json(sessions.map((session) => {
            const streak = longestStreak(session);
            return { ...session, longestStreak: streak, longest_streak: streak };
        })); // Returns [] if no sessions — empty state, not an error
    } catch (err) {
        next(err);
    }
});
app.get('/api/field-goal-percentage/:userId', requireAuthSession, requireOwnUserId, async (req, res, next) => {
    try {
        const { userId } = req.params;

        const stats = await Session.aggregate([
            { $match: { userId: new mongoose.Types.ObjectId(userId) } },
            {
                $group: {
                    _id: null,
                    totalMakes: { $sum: '$makes' },
                    totalMisses: { $sum: '$misses' }
                }
            }
        ]);

        if (!stats.length) {
            return res.status(404).json({ error: 'No sessions found for this user' });
        }

        const { totalMakes, totalMisses } = stats[0];
        const totalAttempts = totalMakes + totalMisses;
        const fgPercentage = totalAttempts > 0 ? (totalMakes / totalAttempts) * 100 : 0;

        res.json({ fieldGoalPercentage: fgPercentage.toFixed(2) });

    } catch (err) {
        next(err);
    }
});


app.post('/api/analyses', requireAuthSession, analysisValidation, async (req, res, next) => {
    try {
        const { totalShots, madeShots, fgPercentage } = req.body;
        const userId = req.user._id;

        const newAnalysis = new Analysis({
            userId,
            totalShots,
            madeShots,
            fgPercentage
        });

        await newAnalysis.save();
        res.status(201).json({ message: 'Analysis saved successfully!', analysis: newAnalysis });

    } catch (err) {
        next(err);
    }
});

app.get('/api/analyses', requireAuthSession, async (req, res, next) => {
    try {
        const userId = req.user._id;
        const analyses = await Analysis.find({ userId }).sort({ date: -1 }).lean();
        res.status(200).json(analyses);
    } catch (err) {
        next(err);
    }
});

app.get('/api/user-limits', async (req, res, next) => {
    try {
        let userId = null;
        let plan = 'guest';

        const authHeader = req.headers.authorization;
        if (authHeader && authHeader.startsWith('Bearer ')) {
            try {
                const token = authHeader.split(' ')[1];
                const user = await userForToken(token);
                if (user) {
                    userId = user._id;
                    plan = user.subscriptionPlan || (user.isPro ? 'pro' : 'free');
                }
            } catch (authErr) {
                // Ignore auth error, treat as guest
            }
        }

        const limits = PLAN_LIMITS[plan];
        let analysisCount = 0;

        if (plan === 'guest') {
            // Check last 24 hours for guest by IP
            const oneDayAgo = new Date(Date.now() - 24 * 60 * 60 * 1000);
            const ip = clientIp(req);
            analysisCount = ip ? await Analysis.countDocuments({
                ip,
                userId: null,
                date: { $gte: oneDayAgo }
            }) : 0;
        } else {
            // Check last 7 days for registered users
            const oneWeekAgo = new Date(Date.now() - 7 * 24 * 60 * 60 * 1000);
            analysisCount = await Analysis.countDocuments({
                userId,
                date: { $gte: oneWeekAgo }
            });
        }

        res.json({
            plan,
            limits,
            usage: {
                count: analysisCount,
                remaining: Math.max(0, (plan === 'guest' ? limits.dailyCount : limits.weeklyCount) - analysisCount)
            }
        });
    } catch (err) {
        next(err);
    }
});

// --- NODEMAILER TRANSPORTER SETUP ---
// Transporter was moved to the top of the file



// --- NEW API ROUTE: SEND VERIFICATION EMAIL ---
app.post('/api/send-verification-email', requireAuthSession, async (req, res, next) => {
    try {
        const user = req.user;

        // Generate a random, secure token
        const token = crypto.randomBytes(32).toString('hex');
        user.verificationToken = token;
        // Set the token to expire in 1 hour
        user.verificationTokenExpires = Date.now() + 3600000; // 1 hour in milliseconds
        await user.save();

        // Create the verification URL for the email
        const frontendUrl = process.env.FRONTEND_URL || 'http://localhost:5173';
        const verificationLink = `${frontendUrl}/verify-email/${token}`;

        // Email content
        const mailOptions = {
            from: process.env.EMAIL_USER,
            to: user.email,
            subject: 'Verify Your NothingButNet Account',
            html: `
                <div style="background-color: #1e1e2f; color: #f0f0f0; padding: 40px; font-family: Arial, sans-serif; text-align: center; border-radius: 12px;">
                    <img src="https://i.imgur.com/8m1GnbC.png" alt="NothingButNet Logo" style="width: 100px; margin-bottom: 20px;">
                    <h2 style="color: #d64b17;">Verify Your Email</h2>
                    <p style="color: #b0b0b0; font-size: 16px; line-height: 1.5;">Please click the button below to verify your email address for your NothingButNet account.</p>
                    <a href="${verificationLink}" style="background-color: #d64b17; color: white; padding: 15px 25px; text-decoration: none; border-radius: 8px; display: inline-block; margin-top: 20px; font-weight: bold;">
                        Verify My Email
                    </a>
                    <p style="margin-top: 30px; font-size: 12px; color: #888;">This link will expire in one hour.</p>
                </div>
            `
        };

        // Send the email
        await transporter.sendMail(mailOptions);

        res.status(200).json({ message: 'Verification email sent successfully.' });

    } catch (err) {
        next(err);
    }
});


// --- NEW API ROUTE: HANDLE EMAIL VERIFICATION ---
// Find your /api/verify-email/:token route and replace it with this

// Add this new route handler anywhere before your app.listen() call

app.post('/api/verify-email', async (req, res, next) => {
    try {
        const { token } = req.body;

        if (typeof token !== 'string' || !token) {
            return res.status(400).json({ error: 'Verification token is missing.' });
        }

        const user = await User.findOne({
            verificationToken: token,
            verificationTokenExpires: { $gt: Date.now() }
        });

        if (!user) {
            return res.status(400).json({ error: 'This link is invalid or has expired.' });
        }

        // Verification successful
        user.emailVerified = true;
        user.verificationToken = undefined;
        user.verificationTokenExpires = undefined;
        await user.save();

        // Create and send back a NEW token with the updated user info
        const newToken = signToken(user, '1h');

        res.status(200).json({
            message: 'Email verified successfully!',
            token: newToken
        });

    } catch (err) {
        next(err);
    }
});

app.post('/api/forgot-password', emailValidation, async (req, res, next) => {
    try {
        const { email } = req.body;
        // email is already validated and normalized by middleware
        const user = await User.findOne({ email: email.toLowerCase() });

        if (!user) {
            // Important: For security, don't reveal if the email exists or not.
            // Just send a generic success message.
            return res.status(200).json({ message: 'If an account with that email exists, a password reset link has been sent.' });
        }

        // Generate a token
        const token = crypto.randomBytes(32).toString('hex');
        user.resetPasswordToken = token;
        user.resetPasswordExpires = Date.now() + 3600000; // Expires in 1 hour
        await user.save();

        // Send the email
        const frontendUrl = process.env.FRONTEND_URL || 'http://localhost:5173';
        const resetLink = `${frontendUrl}/reset-password/${token}`;
        const mailOptions = {
            from: process.env.EMAIL_USER,
            to: user.email,
            subject: 'Password Reset Request for NothingButNet',
            html: `
        <div style="background-color: #1e1e2f; color: #f0f0f0; padding: 40px; font-family: Arial, sans-serif; text-align: center; border-radius: 12px;">
            
            <img src="https://i.imgur.com/8m1GnbC.png" alt="NothingButNet Logo" style="width: 100px; margin-bottom: 20px;">
            
            <h2 style="color: #d64b17;">Password Reset Request</h2>
            
            <p style="color: #b0b0b0; font-size: 16px; line-height: 1.5;">
                You are receiving this because you (or someone else) have requested the reset of the password for your account.
            </p>
            <p style="color: #b0b0b0; font-size: 16px; line-height: 1.5;">
                Please click the button below to choose a new password.
            </p>
            
            <a href="${resetLink}" style="background-color: #d64b17; color: white; padding: 15px 25px; text-decoration: none; border-radius: 8px; display: inline-block; margin-top: 20px; font-weight: bold;">
                Reset Your Password
            </a>
            
            <p style="margin-top: 30px; font-size: 12px; color: #888;">
                If you did not request this, please ignore this email. This link will expire in one hour.
            </p>
        </div>
    `
        };

        try {
            await transporter.sendMail(mailOptions);
            res.status(200).json({ message: 'If an account with that email exists, a password reset link has been sent.' });
        } catch (emailErr) {
            console.error('Forgot password email error:', emailErr);
            return res.status(500).json({ error: 'Email sending failed', details: emailErr.message });
        }

    } catch (err) {
        next(err);
    }
});

// What each Stripe price buys
const PLAN_BY_PRICE = {
    price_1Sr78K0lkHUim5wo9C2J6xhp: 'standard',
    price_1Sr77w0lkHUim5woxWcXdHbO: 'pro'
};

// --- NEW API ROUTE: STRIPE CHECKOUT ---
app.post('/api/create-checkout-session', requireAuthSession, async (req, res, next) => {
    try {
        const user = req.user;
        const { priceId } = req.body; // Expecting priceId from frontend
        const frontendUrl = process.env.FRONTEND_URL || 'http://localhost:5173';

        if (!priceId) {
            return res.status(400).json({ error: 'Price ID is required' });
        }

        const planType = Object.hasOwn(PLAN_BY_PRICE, priceId) ? PLAN_BY_PRICE[priceId] : undefined;
        if (!planType) {
            return res.status(400).json({ error: 'This plan is not available' });
        }

        const session = await stripe.checkout.sessions.create({
            payment_method_types: ['card'],
            customer_email: user.email,
            client_reference_id: user._id.toString(),
            metadata: {
                planType: planType
            },
            line_items: [
                {
                    price: priceId,
                    quantity: 1,
                },
            ],
            mode: 'subscription',
            success_url: `${frontendUrl}/profile?session_id={CHECKOUT_SESSION_ID}`,
            cancel_url: `${frontendUrl}/profile`,
        });

        res.json({ url: session.url });
    } catch (err) {
        next(err);
    }
});

// --- NEW API ROUTE: STRIPE WEBHOOK ---
app.post('/api/webhook', async (req, res, next) => {
    const sig = req.headers['stripe-signature'];
    const endpointSecret = process.env.STRIPE_WEBHOOK_SECRET?.trim();

    // Without the secret nothing can be checked. A 5xx makes Stripe try again later.
    if (!endpointSecret) {
        console.error('STRIPE_WEBHOOK_SECRET is not set, so Stripe events cannot be read.');
        return res.status(500).send('Webhook is not configured');
    }

    let event;
    try {
        event = stripe.webhooks.constructEvent(req.rawBody, sig, endpointSecret);
    } catch (err) {
        console.error(`Webhook signature verification failed: ${err.message}`);
        console.error(`Make sure STRIPE_WEBHOOK_SECRET matches the endpoint in the Stripe dashboard, or the one from 'stripe listen'`);
        return res.status(400).send(`Webhook Error: ${err.message}`);
    }

    console.log(`Webhook Event Type: ${event.type}`);

    if (event.type === 'checkout.session.completed') {
        const { client_reference_id: userId, metadata, payment_status, customer } = event.data.object;
        const planType = metadata?.planType;

        // Only checkouts this server created, once they are paid for.
        if (payment_status === 'unpaid' || !Object.values(PLAN_BY_PRICE).includes(planType) || !mongoose.isValidObjectId(userId)) {
            console.error(`Checkout not applied. User: ${userId}, plan: ${planType}, payment: ${payment_status}`);
            return res.status(200).send();
        }

        try {
            const user = await User.findById(userId);
            if (user) {
                user.isPro = true; // Legacy support
                user.subscriptionPlan = planType;
                user.stripeCustomerId = customer;
                await user.save();
                console.log(`SUCCESS: User ${user.username} upgraded to ${planType} via Stripe.`);
            } else {
                console.error(`User not found for ID: ${userId}`);
            }
        } catch (error) {
            // Not a 200, so that Stripe sends the event again.
            console.error('Error updating user status from webhook:', error);
            return res.status(500).send('Could not update the user');
        }
    }

    // The subscription has ended, after a cancellation or unpaid invoices.
    if (event.type === 'customer.subscription.deleted') {
        const { customer } = event.data.object;
        try {
            // Every checkout makes a new customer, so this is only the one that paid for the current plan.
            const user = typeof customer === 'string' && customer ? await User.findOne({ stripeCustomerId: customer }) : null;
            if (user) {
                user.isPro = false;
                user.subscriptionPlan = 'free';
                user.stripeCustomerId = null;
                await user.save();
                console.log(`Subscription of ${user.username} ended.`);
            }
        } catch (error) {
            console.error('Error ending a subscription from webhook:', error);
            return res.status(500).send('Could not update the user');
        }
    }

    res.status(200).send();
});


// --- 👇 ADD THIS NEW ROUTE: TO HANDLE THE ACTUAL PASSWORD RESET ---
app.post('/api/reset-password/:token', async (req, res, next) => {
    try {
        const user = await User.findOne({
            resetPasswordToken: req.params.token,
            resetPasswordExpires: { $gt: Date.now() } // Check if the token is not expired
        });

        if (!user) {
            return res.status(400).json({ error: 'Password reset token is invalid or has expired.' });
        }

        // Set the new password
        user.password = await bcrypt.hash(req.body.password, 10);
        user.resetPasswordToken = undefined; // Clear the token
        user.resetPasswordExpires = undefined;
        user.tokenVersion = (user.tokenVersion ?? 0) + 1; // Signs out every device
        await user.save();

        res.status(200).json({ message: 'Password has been successfully reset.' });

    } catch (err) {
        next(err);
    }
});

app.use(errorHandler);

app.use(express.static(path.join(__dirname, '../client')));

app.get(/^(?!\/api).*/, (req, res) => {
    res.sendFile(path.join(__dirname, '../../index.html'));
});

console.log(`Attempting to bind server to port ${PORT}...`);
app.listen(PORT, '0.0.0.0', () => {
    console.log(`Server running on port ${PORT}`);
});

export default app;