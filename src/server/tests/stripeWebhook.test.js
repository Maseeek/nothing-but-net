// Run with: node --test src/server/tests/stripeWebhook.test.js
import assert from 'node:assert/strict';
import process from 'node:process';
import { after, before, beforeEach, mock, test } from 'node:test';
import Stripe from 'stripe';
import { startTestServer, tokenFor } from './testServer.js';

const SECRET = 'whsec_only_used_by_these_tests';
const stripe = new Stripe('sk_test_placeholder');
let server;
let alice;
let saves;

before(async () => {
    server = await startTestServer();
    alice = server.users.alice;
    mock.method(alice, 'save', async () => { saves++; });
});
beforeEach(() => {
    process.env.STRIPE_WEBHOOK_SECRET = SECRET;
    saves = 0;
    alice.subscriptionPlan = 'free';
    alice.isPro = false;
});
after(() => { server.stop(); mock.restoreAll(); });

const checkout = (changes = {}) => ({
    id: 'evt_1', object: 'event', type: 'checkout.session.completed',
    data: { object: { client_reference_id: alice.id, metadata: { planType: 'standard' }, payment_status: 'paid', customer: 'cus_1', ...changes } },
});

// Spaced out on purpose: parsing it and writing it again would not give the same bytes.
function send(event, { secret = SECRET, body = JSON.stringify(event, null, 3), header } = {}) {
    const signature = header ?? stripe.webhooks.generateTestHeaderString({ payload: JSON.stringify(event, null, 3), secret });
    return server.call('POST', '/api/webhook', { body, headers: { 'stripe-signature': signature } });
}

test('a paid checkout upgrades its user', async () => {
    for (const plan of ['standard', 'pro']) {
        assert.equal((await send(checkout({ metadata: { planType: plan } }))).status, 200);
        assert.equal(alice.subscriptionPlan, plan);
        assert.equal(alice.isPro, true);
        assert.equal(alice.stripeCustomerId, 'cus_1');
    }
    assert.equal(saves, 2);
});

test('an event Stripe did not sign changes nothing', async () => {
    const event = checkout();
    const changed = JSON.stringify(checkout({ metadata: { planType: 'pro' } }), null, 3);
    assert.equal((await send(event, { secret: 'whsec_another' })).status, 400);
    assert.equal((await send(event, { body: changed })).status, 400);
    assert.equal((await send(event, { header: '' })).status, 400);
    assert.equal((await send(event, { header: 'nonsense' })).status, 400);
    assert.equal(saves, 0);
});

test('without a webhook secret no event is accepted, and Stripe is asked to try again', async () => {
    for (const secret of [undefined, '', '   ']) {
        if (secret === undefined) delete process.env.STRIPE_WEBHOOK_SECRET;
        else process.env.STRIPE_WEBHOOK_SECRET = secret;
        assert.equal((await send(checkout(), { secret: secret || ' ' })).status, 500);
    }
    assert.equal(saves, 0);
});

test('only paid checkouts made by this server count', async () => {
    for (const changes of [
        { payment_status: 'unpaid' }, { metadata: {} }, { metadata: null }, { metadata: { planType: 'gold' } },
        { client_reference_id: null }, { client_reference_id: 'nobody' },
    ]) {
        assert.equal((await send(checkout(changes))).status, 200, JSON.stringify(changes));
    }
    assert.equal(saves, 0);
    assert.equal((await send({ ...checkout(), type: 'invoice.paid' })).status, 200);
    assert.equal(saves, 0);
});

const ended = (customer) => ({ id: 'evt_2', object: 'event', type: 'customer.subscription.deleted', data: { object: { customer } } });

test('the plan ends with its subscription', async (t) => {
    const find = t.mock.method(server.User, 'findOne', async ({ stripeCustomerId }) => stripeCustomerId === alice.stripeCustomerId ? alice : null);
    await send(checkout());
    assert.equal((await send(ended('cus_old'))).status, 200);
    assert.equal(alice.subscriptionPlan, 'standard');
    assert.equal((await send(ended('cus_1'), { secret: 'whsec_another' })).status, 400);
    assert.equal(alice.subscriptionPlan, 'standard');
    assert.equal((await send(ended('cus_1'))).status, 200);
    assert.equal(alice.subscriptionPlan, 'free');
    assert.equal(alice.isPro, false);

    // Everybody who never paid has no customer, so an event without one must not match them.
    const before = find.mock.callCount();
    for (const none of [null, undefined, '', {}, { id: 'cus_1' }]) assert.equal((await send(ended(none))).status, 200);
    assert.equal(find.mock.callCount(), before);
});

test('a database problem asks Stripe to send the event again', async (t) => {
    t.mock.method(alice, 'save', async () => { throw new Error('down'); });
    assert.equal((await send(checkout())).status, 500);
});

test('checkout is refused for a price that is not one of the plans', async () => {
    for (const priceId of ['price_other', 'toString', '__proto__', { a: 1 }, ['price_x'], 7]) {
        const response = await server.call('POST', '/api/create-checkout-session', { token: tokenFor(alice), body: { priceId } });
        assert.equal(response.status, 400, JSON.stringify(priceId));
    }
    const none = await server.call('POST', '/api/create-checkout-session', { token: tokenFor(alice), body: {} });
    assert.equal(none.status, 400);
});
