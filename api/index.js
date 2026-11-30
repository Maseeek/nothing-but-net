let app;

try {
    ({ default: app } = await import('../src/server/server.js'));
} catch (err) {
    // Answer every API call instead of crashing the function, so the cause is easy to find in its logs.
    console.error('The API did not start:', err);
    app = (req, res) => {
        res.statusCode = 503;
        res.setHeader('Content-Type', 'application/json');
        res.end(JSON.stringify({ error: 'The API did not start. The reason is in the function logs.' }));
    };
}

export default app;
