export class ApiError extends Error {
  constructor({ message, status, error, fieldErrors, timestamp }) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.error = error || ''
    this.fieldErrors = fieldErrors || {}
    this.timestamp = timestamp || null
  }
}

function buildQuery(params = {}) {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value === undefined || value === null) {
      return
    }
    const normalized = String(value).trim()
    if (normalized === '') {
      return
    }
    search.set(key, normalized)
  })
  const query = search.toString()
  return query ? `?${query}` : ''
}

async function request(path, { method = 'GET', body, headers = {} } = {}) {
  const requestHeaders = { Accept: 'application/json', ...headers }
  const init = {
    method,
    credentials: 'same-origin',
    headers: requestHeaders,
  }

  if (body !== undefined) {
    requestHeaders['Content-Type'] = 'application/json'
    init.body = JSON.stringify(body)
  }

  let response
  try {
    response = await fetch(path, init)
  } catch {
    throw new ApiError({
      status: 0,
      error: 'Network error',
      message: 'Could not reach the backend. Check that it is running and try again.',
    })
  }

  if (response.status === 204) {
    return null
  }

  const text = await response.text()
  let payload = null
  if (text) {
    try {
      payload = JSON.parse(text)
    } catch {
      payload = null
    }
  }

  if (!response.ok) {
    const fallbackMessage = `Request failed (${response.status}${
      response.statusText ? ` ${response.statusText}` : ''
    })`
    const message =
      payload &&
      typeof payload === 'object' &&
      typeof payload.message === 'string' &&
      payload.message.trim()
        ? payload.message
        : fallbackMessage
    const fieldErrors =
      payload &&
      typeof payload === 'object' &&
      payload.fieldErrors &&
      typeof payload.fieldErrors === 'object'
        ? payload.fieldErrors
        : {}
    throw new ApiError({
      status: response.status,
      error: payload && typeof payload === 'object' ? payload.error : '',
      message,
      fieldErrors,
      timestamp: payload && typeof payload === 'object' ? payload.timestamp : null,
    })
  }

  return payload
}

export function getHealth() {
  return request('/api/health')
}

export function demoLogin(username) {
  return request('/api/v1/auth/demo-login', {
    method: 'POST',
    body: { username },
  })
}

export function getMe() {
  return request('/api/v1/auth/me')
}

export function demoLogout() {
  return request('/api/v1/auth/demo-logout', { method: 'POST' })
}

export function listQuestions({ exam, topic, limit } = {}) {
  return request(`/api/v1/questions${buildQuery({ exam, topic, limit })}`)
}

export function listAdaptiveQuestions({ exam, topic, limit } = {}) {
  return request(`/api/v1/questions/adaptive${buildQuery({ exam, topic, limit })}`)
}

export function submitAttempt(payload, idempotencyKey) {
  const headers = {}
  if (idempotencyKey) {
    headers['Idempotency-Key'] = idempotencyKey
  }
  return request('/api/v1/attempts', {
    method: 'POST',
    body: payload,
    headers,
  })
}

export function getAttempt(attemptId) {
  return request(`/api/v1/attempts/${encodeURIComponent(String(attemptId))}`)
}

export function confirmAnalysis(attemptId, confirmedMisconceptionKey) {
  return request(
    `/api/v1/attempts/${encodeURIComponent(String(attemptId))}/confirm-analysis`,
    {
      method: 'POST',
      body: { confirmedMisconceptionKey },
    },
  )
}

export function getMemoryBriefing() {
  return request('/api/v1/memory/briefing')
}

export function getTeacherMisconceptionAnalytics({ topic, exam } = {}) {
  return request(
    `/api/v1/teacher/analytics/misconceptions${buildQuery({ topic, exam })}`,
  )
}
