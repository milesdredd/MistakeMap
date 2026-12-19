#!/usr/bin/env node
import http from 'node:http';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';

export const DEFAULT_HOST = '127.0.0.1';
export const DEFAULT_PORT = 8099;

const MAX_BODY_BYTES = 64 * 1024;

function stubError(statusCode, code, message) {
    return Object.assign(new Error(message), { statusCode, code });
}

function sendJson(res, statusCode, payload, headers = {}) {
    const body = JSON.stringify(payload);
    res.writeHead(statusCode, {
        'Content-Type': 'application/json; charset=utf-8',
        'Content-Length': Buffer.byteLength(body),
        ...headers
    });
    res.end(body);
}

function sendError(res, statusCode, code, message, headers = {}) {
    sendJson(res, statusCode, { error: { code, message } }, headers);
}

function headerValue(req, name) {
    const value = req.headers[name.toLowerCase()];
    return Array.isArray(value) ? value[0] : value;
}

function readJsonBody(req) {
    return new Promise((resolveBody, rejectBody) => {
        let settled = false;
        let totalBytes = 0;
        const chunks = [];

        const fail = (error) => {
            if (!settled) {
                settled = true;
                rejectBody(error);
            }
        };

        req.on('data', (chunk) => {
            if (settled) {
                return;
            }
            totalBytes += chunk.length;
            if (totalBytes > MAX_BODY_BYTES) {
                fail(stubError(413, 'payload_too_large', 'Request body is too large'));
                req.resume();
                return;
            }
            chunks.push(chunk);
        });

        req.on('end', () => {
            if (settled) {
                return;
            }
            if (totalBytes === 0) {
                settled = true;
                rejectBody(stubError(400, 'invalid_json', 'JSON request body is required'));
                return;
            }
            try {
                const parsed = JSON.parse(Buffer.concat(chunks).toString('utf8'));
                settled = true;
                resolveBody(parsed);
            } catch {
                settled = true;
                rejectBody(stubError(400, 'invalid_json', 'Request body must be valid JSON'));
            }
        });

        req.on('error', () => {
            fail(stubError(400, 'invalid_request', 'Request body could not be read'));
        });
    });
}

function requireBearerAuth(req, res) {
    const authorization = headerValue(req, 'authorization');
    if (typeof authorization !== 'string'
            || !/^Bearer\s+\S+$/i.test(authorization.trim())) {
        sendError(res, 401, 'unauthorized', 'Authorization bearer token required');
        return false;
    }
    return true;
}

function requireSpace(req, res) {
    const rawSpace = headerValue(req, 'x-geniffy-space');
    if (typeof rawSpace !== 'string' || rawSpace.trim() === '') {
        sendError(res, 400, 'invalid_space', 'X-Geniffy-Space header is required');
        return null;
    }
    return rawSpace.trim();
}

function validateAddMemoryBody(body) {
    if (body === null || typeof body !== 'object' || Array.isArray(body)) {
        throw stubError(400, 'invalid_request', 'Request body must be a JSON object');
    }
    if (typeof body.text !== 'string' || body.text.trim() === '') {
        throw stubError(400, 'invalid_request', 'text must be a non-blank string');
    }
    if (body.title !== undefined && body.title !== null && typeof body.title !== 'string') {
        throw stubError(400, 'invalid_request', 'title must be a string');
    }
    if (body.said_at !== undefined && body.said_at !== null && typeof body.said_at !== 'string') {
        throw stubError(400, 'invalid_request', 'said_at must be a string');
    }
    if (body.external_id !== undefined
            && body.external_id !== null
            && typeof body.external_id !== 'string') {
        throw stubError(400, 'invalid_request', 'external_id must be a string');
    }
    if (body.labels !== undefined
            && body.labels !== null
            && (typeof body.labels !== 'object' || Array.isArray(body.labels))) {
        throw stubError(400, 'invalid_request', 'labels must be an object');
    }
}

function validateBriefingBody(body) {
    if (body === null || typeof body !== 'object' || Array.isArray(body)) {
        throw stubError(400, 'invalid_request', 'Request body must be a JSON object');
    }
}

function sourceResponse(memory) {
    return {
        source: {
            id: memory.sourceId,
            kind: memory.kind,
            title: memory.title,
            status: memory.status,
            external_id: memory.externalId
        }
    };
}

export function createDemoGeniffyStub({ log = () => {} } = {}) {
    const spaces = new Map();
    let nextMemoryId = 1;

    const stateForSpace = (space) => {
        let state = spaces.get(space);
        if (!state) {
            state = { memories: [], byExternalId: new Map() };
            spaces.set(space, state);
        }
        return state;
    };

    const handleAddMemory = async (req, res) => {
        const space = requireSpace(req, res);
        if (!space) {
            return;
        }
        const body = await readJsonBody(req);
        validateAddMemoryBody(body);

        const state = stateForSpace(space);
        const externalId = typeof body.external_id === 'string' && body.external_id !== ''
                ? body.external_id
                : null;
        if (externalId && state.byExternalId.has(externalId)) {
            const existing = state.byExternalId.get(externalId);
            log('POST /v1/memories -> 200 (existing external_id)');
            sendJson(res, 200, sourceResponse(existing));
            return;
        }

        const numericId = nextMemoryId;
        nextMemoryId += 1;
        const memory = {
            numericId,
            sourceId: `demo-memory-${numericId}`,
            text: body.text,
            title: typeof body.title === 'string' ? body.title : '',
            saidAt: typeof body.said_at === 'string' ? body.said_at : null,
            externalId,
            labels: body.labels && typeof body.labels === 'object' ? { ...body.labels } : {},
            kind: 'detail',
            status: 'current'
        };
        state.memories.push(memory);
        if (externalId) {
            state.byExternalId.set(externalId, memory);
        }

        log('POST /v1/memories -> 201');
        sendJson(res, 201, sourceResponse(memory));
    };

    const handleBriefing = async (req, res) => {
        const space = requireSpace(req, res);
        if (!space) {
            return;
        }
        const body = await readJsonBody(req);
        validateBriefingBody(body);

        const state = stateForSpace(space);
        const memories = state.memories.map((memory) => ({
            id: memory.numericId,
            text: memory.text,
            kind: memory.kind,
            status: memory.status
        }));
        const briefing = memories.length === 0
                ? ''
                : `Offline demo recall: ${memories.length} stored memory item(s) for this space.`;

        log('POST /v1/briefing -> 200');
        sendJson(res, 200, {
            briefing,
            memories,
            cursor: null
        });
    };

    const handleRequest = async (req, res) => {
        const pathname = new URL(req.url || '/', 'http://localhost').pathname;
        const isMemories = pathname === '/v1/memories';
        const isBriefing = pathname === '/v1/briefing';

        if (isMemories || isBriefing) {
            if (req.method !== 'POST') {
                sendError(res, 405, 'method_not_allowed', 'Use POST for this endpoint', {
                    Allow: 'POST'
                });
                return;
            }
            if (!requireBearerAuth(req, res)) {
                return;
            }
            if (isMemories) {
                await handleAddMemory(req, res);
            } else {
                await handleBriefing(req, res);
            }
            return;
        }

        sendError(res, 404, 'not_found', 'Endpoint not found');
    };

    return http.createServer((req, res) => {
        handleRequest(req, res).catch((error) => {
            if (res.headersSent) {
                res.end();
                return;
            }
            const statusCode = Number.isInteger(error?.statusCode)
                    ? error.statusCode
                    : 500;
            const code = typeof error?.code === 'string' ? error.code : 'internal_error';
            const message = statusCode >= 500
                    ? 'Offline Geniffy stub could not process the request'
                    : error.message;
            log(`${req.method} ${req.url} -> ${statusCode}`);
            sendError(res, statusCode, code, message);
        });
    });
}

export function parsePort(rawValue) {
    const port = Number(rawValue);
    if (!Number.isInteger(port) || port < 0 || port > 65535) {
        throw new Error('DEMO_GENIFFY_PORT must be an integer between 0 and 65535');
    }
    return port;
}

const isMain = process.argv[1]
        && resolve(process.argv[1]) === fileURLToPath(import.meta.url);

if (isMain) {
    try {
        const host = (process.env.DEMO_GENIFFY_HOST || '').trim() || DEFAULT_HOST;
        const port = parsePort(process.env.DEMO_GENIFFY_PORT ?? String(DEFAULT_PORT));
        const server = createDemoGeniffyStub({
            log: (message) => console.log(message)
        });
        server.on('error', (error) => {
            console.error(`Offline Geniffy demo stub failed to start: ${error.message}`);
            process.exitCode = 1;
        });
        server.listen(port, host, () => {
            const address = server.address();
            console.log(`Offline Geniffy demo stub listening on http://${address.address}:${address.port}`);
            console.log('Local in-memory stub only; not live Geniffy. Press Ctrl-C to stop.');
        });
        const shutdown = () => {
            server.close(() => process.exit(0));
        };
        process.once('SIGINT', shutdown);
        process.once('SIGTERM', shutdown);
    } catch (error) {
        console.error(error.message);
        process.exitCode = 1;
    }
}
