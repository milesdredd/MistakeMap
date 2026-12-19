import test from 'node:test';
import assert from 'node:assert/strict';

import { createDemoGeniffyStub } from './demo-geniffy-stub.mjs';

const AUTH_HEADERS = {
    Authorization: 'Bearer offline-demo-key',
    'Content-Type': 'application/json'
};

function headers(space = 'student_1') {
    return {
        ...AUTH_HEADERS,
        'X-Geniffy-Space': space
    };
}

async function startStub(t) {
    const server = createDemoGeniffyStub();
    await new Promise((resolve, reject) => {
        server.once('error', reject);
        server.listen(0, '127.0.0.1', resolve);
    });
    t.after(() => new Promise((resolve) => server.close(resolve)));
    const { address, port } = server.address();
    return `http://${address}:${port}`;
}

async function postJson(baseUrl, path, body, requestHeaders = headers()) {
    const response = await fetch(baseUrl + path, {
        method: 'POST',
        headers: requestHeaders,
        body: JSON.stringify(body)
    });
    const json = await response.json();
    return { status: response.status, body: json, headers: response.headers };
}

function memoryRequest(overrides = {}) {
    return {
        text: 'Confirmed misconception logic.quantifier_error (Quantifier reasoning error): '
                + 'Draws a conclusion that the quantifiers do not support. '
                + 'Question logic-syllogism-quantifiers [ISI_BSTAT / Logic / Quantifiers]: '
                + 'All A are B. Some B are C.',
        title: 'Confirmed misconception: Quantifier reasoning error',
        said_at: '2026-12-18',
        external_id: 'confirmed-misconception-42',
        labels: {
            kind: 'confirmed_misconception',
            misconception: 'logic.quantifier_error',
            exam: 'ISI_BSTAT',
            topic: 'Logic',
            question: 'logic-syllogism-quantifiers'
        },
        ...overrides
    };
}

test('write response and briefing match the backend contract and stay isolated per space', async (t) => {
    const baseUrl = await startStub(t);

    const firstWrite = await postJson(baseUrl, '/v1/memories', memoryRequest(), headers('student_1'));
    assert.equal(firstWrite.status, 201);
    assert.equal(firstWrite.headers.get('content-type'), 'application/json; charset=utf-8');
    assert.deepEqual(Object.keys(firstWrite.body), ['source']);
    assert.equal(typeof firstWrite.body.source.id, 'string');
    assert.deepEqual(Object.keys(firstWrite.body.source).sort(), [
        'external_id', 'id', 'kind', 'status', 'title'
    ]);
    assert.equal(firstWrite.body.source.kind, 'detail');
    assert.equal(firstWrite.body.source.status, 'current');
    assert.equal(firstWrite.body.source.title, memoryRequest().title);
    assert.equal(firstWrite.body.source.external_id, 'confirmed-misconception-42');

    const retry = await postJson(
            baseUrl,
            '/v1/memories',
            memoryRequest({ text: 'Replacement text must not replace an existing external_id.' }),
            headers('student_1')
    );
    assert.equal(retry.status, 200);
    assert.equal(retry.body.source.id, firstWrite.body.source.id);

    const otherSpaceWrite = await postJson(
            baseUrl,
            '/v1/memories',
            memoryRequest({
                external_id: 'confirmed-misconception-42',
                text: 'Confirmed misconception arithmetic.denominator_addition for student 2.'
            }),
            headers('student_2')
    );
    assert.equal(otherSpaceWrite.status, 201);
    assert.notEqual(otherSpaceWrite.body.source.id, firstWrite.body.source.id);

    const firstBriefing = await postJson(baseUrl, '/v1/briefing', {
        cue: "Recall this student's confirmed misconceptions for the next tutoring session.",
        project: 'mistakemap',
        budget_chars: 2000
    }, headers('student_1'));
    assert.equal(firstBriefing.status, 200);
    assert.deepEqual(Object.keys(firstBriefing.body).sort(), ['briefing', 'cursor', 'memories']);
    assert.equal(firstBriefing.body.cursor, null);
    assert.equal(typeof firstBriefing.body.briefing, 'string');
    assert.equal(firstBriefing.body.memories.length, 1);
    assert.deepEqual(Object.keys(firstBriefing.body.memories[0]).sort(), [
        'id', 'kind', 'status', 'text'
    ]);
    assert.equal(Number.isInteger(firstBriefing.body.memories[0].id), true);
    assert.equal(firstBriefing.body.memories[0].kind, 'detail');
    assert.equal(firstBriefing.body.memories[0].status, 'current');
    assert.equal(firstBriefing.body.memories[0].text, memoryRequest().text);

    const secondBriefing = await postJson(baseUrl, '/v1/briefing', {
        cue: 'Recall',
        project: 'mistakemap',
        budget_chars: 2000
    }, headers('student_2'));
    assert.equal(secondBriefing.status, 200);
    assert.equal(secondBriefing.body.memories.length, 1);
    assert.equal(
            secondBriefing.body.memories[0].text,
            'Confirmed misconception arithmetic.denominator_addition for student 2.'
    );

    const emptyBriefing = await postJson(baseUrl, '/v1/briefing', {
        cue: 'Recall',
        project: 'mistakemap',
        budget_chars: 2000
    }, headers('shared_syllabus_catalog_v1'));
    assert.equal(emptyBriefing.status, 200);
    assert.deepEqual(emptyBriefing.body, {
        briefing: '',
        memories: [],
        cursor: null
    });
});

test('rejects malformed requests without crashing', async (t) => {
    const baseUrl = await startStub(t);
    const briefingBody = { cue: 'Recall', project: 'mistakemap', budget_chars: 2000 };

    const noAuth = await postJson(baseUrl, '/v1/memories', memoryRequest(), {
        'Content-Type': 'application/json',
        'X-Geniffy-Space': 'student_1'
    });
    assert.equal(noAuth.status, 401);
    assert.equal(noAuth.body.error.code, 'unauthorized');

    const missingSpace = await postJson(baseUrl, '/v1/briefing', briefingBody, {
        Authorization: AUTH_HEADERS.Authorization,
        'Content-Type': 'application/json'
    });
    assert.equal(missingSpace.status, 400);
    assert.equal(missingSpace.body.error.code, 'invalid_space');

    const wrongMethod = await fetch(baseUrl + '/v1/memories', {
        method: 'GET',
        headers: headers('student_1')
    });
    assert.equal(wrongMethod.status, 405);
    assert.equal(wrongMethod.headers.get('allow'), 'POST');

    const unknownRoute = await postJson(baseUrl, '/v1/spaces/student_1', {
        anything: true
    }, headers('student_1'));
    assert.equal(unknownRoute.status, 404);

    const malformed = await fetch(baseUrl + '/v1/briefing', {
        method: 'POST',
        headers: headers('student_1'),
        body: '{'
    });
    assert.equal(malformed.status, 400);
    assert.equal((await malformed.json()).error.code, 'invalid_json');

    const invalidBriefing = await postJson(
            baseUrl,
            '/v1/briefing',
            [],
            headers('student_1')
    );
    assert.equal(invalidBriefing.status, 400);
    assert.equal(invalidBriefing.body.error.code, 'invalid_request');

    const invalidWrite = await postJson(
            baseUrl,
            '/v1/memories',
            memoryRequest({ text: '   ' }),
            headers('student_1')
    );
    assert.equal(invalidWrite.status, 400);
    assert.equal(invalidWrite.body.error.code, 'invalid_request');
});
