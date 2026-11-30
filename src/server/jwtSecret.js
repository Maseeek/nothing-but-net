import 'dotenv/config'; // Loaded here too, so .env is read before the secret whatever imports this first
import crypto from 'crypto';
import process from 'process';

// Values from the example files and the deployment guide
const EXAMPLE_VALUES = ['secret', 'your-secret-key-here', 'your_jwt_secret_here', 'your-secure-random-secret'];

export function resolveJwtSecret(env, warn = console.warn) {
    const secret = env.JWT_SECRET ?? '';
    let problem;
    if (!secret.trim()) problem = 'JWT_SECRET is not set.';
    else if (EXAMPLE_VALUES.includes(secret.trim().toLowerCase())) problem = 'JWT_SECRET is still an example value.';
    if (!problem) return secret;

    if (env.NODE_ENV === 'production') {
        throw new Error(
            `${problem} The server does not start in production without a real one. ` +
            'Set the JWT_SECRET environment variable to a long random value, for example from: openssl rand -hex 32'
        );
    }

    warn(`WARNING: ${problem} Using a random one until this process stops. Everybody has to sign in again after a restart.`);
    return crypto.randomBytes(32).toString('hex');
}

export const JWT_SECRET = resolveJwtSecret(process.env);
