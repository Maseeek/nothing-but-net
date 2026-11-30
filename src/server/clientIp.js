import process from 'process';

// The address guests are counted by. Behind a host's proxy, req.ip is the proxy, which every visitor
// shares, so the host's own header is used: Vercel sets x-real-ip, and Render is behind Cloudflare,
// which sets cf-connecting-ip. In production without either, there is no address to count by, and
// nobody is counted rather than everybody together.
export function clientIp(req, env = process.env) {
    const header = req.headers[env.VERCEL ? 'x-real-ip' : 'cf-connecting-ip'];
    return header || (env.NODE_ENV === 'production' ? undefined : req.ip);
}
