import { useCallback, useEffect, useRef, useState } from 'react'
import PerformanceCharts from './PerformanceCharts'
import { getMyPerformance } from './api/client'

function formatDateTime(value) {
  if (!value) {
    return 'Not available'
  }
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return String(value)
  }
  return date.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  })
}

function messageFor(error, fallback) {
  return error && typeof error.message === 'string' && error.message.trim()
    ? error.message
    : fallback
}

function PerformanceBody({ data }) {
  const misconceptions = data.misconceptions || []
  const recentAttempts = data.recentAttempts || []

  return (
    <>
      <div className="perf-metric-grid">
        <div className="perf-metric">
          <span className="perf-metric-label">Attempts</span>
          <strong>{data.totalAttempts}</strong>
        </div>
        <div className="perf-metric">
          <span className="perf-metric-label">Correct</span>
          <strong>{data.correctAttempts}</strong>
        </div>
        <div className="perf-metric">
          <span className="perf-metric-label">Accuracy</span>
          <strong>{data.accuracyPercent}%</strong>
        </div>
        <div className="perf-metric">
          <span className="perf-metric-label">Mastered</span>
          <strong>
            {data.masteredMisconceptionCount}/{data.confirmedMisconceptionCount}
          </strong>
        </div>
      </div>

      {data.courseName && (
        <p className="form-hint">
          Course: <strong>{data.courseName}</strong> ({data.courseExam})
        </p>
      )}

      <p className="form-hint">
        Last attempt:{' '}
        {data.lastAttemptAt ? formatDateTime(data.lastAttemptAt) : 'None yet'}.
        Only your own performance is shown here; your teacher can also see it.
      </p>

      <PerformanceCharts performance={data} resetKey={data.studentId} />

      <h3 className="perf-section-title">Weakness topics</h3>
      {misconceptions.length === 0 ? (
        <p className="form-hint">
          No weakness topics yet. Incorrect answers receive an AI-proposed
          misconception; accept it during practice to add it to your dashboard.
        </p>
      ) : (
        <ul className="perf-list">
          {misconceptions.map((item) => (
            <li className="perf-list-item" key={item.misconceptionKey}>
              <div className="perf-list-heading">
                <strong>{item.label}</strong>
                <span
                  className={`status-badge ${
                    item.masteryStatus === 'MASTERED'
                      ? 'badge-confirmed'
                      : 'badge-progress'
                  }`}
                >
                  {item.masteryStatus === 'MASTERED' ? 'Mastered' : 'In progress'}
                </span>
              </div>
              <span className="teacher-key">{item.misconceptionKey}</span>
              {item.description && (
                <p className="analysis-description">{item.description}</p>
              )}
              <p className="form-hint">
                Accepted {item.confirmedCount} time
                {item.confirmedCount === 1 ? '' : 's'} ·{' '}
                {item.qualifyingAttemptCount} qualifying correct attempt
                {item.qualifyingAttemptCount === 1 ? '' : 's'}
                {item.masteredAt
                  ? ` · Mastered ${formatDateTime(item.masteredAt)}`
                  : ''}
              </p>
            </li>
          ))}
        </ul>
      )}

      <h3 className="perf-section-title">Recent attempts</h3>
      {recentAttempts.length === 0 ? (
        <p className="form-hint">No attempts submitted yet.</p>
      ) : (
        <ul className="perf-attempt-list">
          {recentAttempts.map((attempt) => (
            <li className="perf-attempt-item" key={attempt.attemptId}>
              <div>
                <strong>
                  Q#{attempt.questionId} · {attempt.topic}
                </strong>
                <span className="form-hint">
                  {attempt.exam} · {attempt.subtopic} ·{' '}
                  {formatDateTime(attempt.submittedAt)}
                </span>
              </div>
              <span
                className={`status-badge ${
                  attempt.correct ? 'badge-correct' : 'badge-wrong'
                }`}
              >
                {attempt.correct ? 'Correct' : 'Incorrect'}
              </span>
            </li>
          ))}
        </ul>
      )}
    </>
  )
}

function StudentPerformance({ onUnauthorized }) {
  const [status, setStatus] = useState('loading')
  const [data, setData] = useState(null)
  const [error, setError] = useState(null)
  const activeRef = useRef(true)

  const load = useCallback(async () => {
    setStatus('loading')
    setError(null)
    try {
      const result = await getMyPerformance()
      if (!activeRef.current) {
        return
      }
      setData(result)
      setStatus('success')
    } catch (requestError) {
      if (!activeRef.current) {
        return
      }
      if (requestError?.status === 401) {
        onUnauthorized()
        return
      }
      setError(requestError)
      setStatus('error')
    }
  }, [onUnauthorized])

  useEffect(() => {
    activeRef.current = true
    load()
    return () => {
      activeRef.current = false
    }
  }, [load])

  return (
    <section className="card performance-card" aria-labelledby="my-performance-title">
      <div className="card-heading">
        <div>
          <p className="eyebrow">My dashboard</p>
          <h2 id="my-performance-title">My performance</h2>
        </div>
        <button
          type="button"
          className="button button-small button-secondary"
          onClick={load}
          disabled={status === 'loading'}
        >
          {status === 'loading' ? 'Refreshing…' : 'Refresh'}
        </button>
      </div>

      {status === 'loading' && !data && (
        <div className="state-block state-loading state-compact" role="status">
          <span className="spinner" aria-hidden="true" />
          Loading your performance…
        </div>
      )}

      {status === 'error' && (
        <div className="state-block state-error state-compact" role="alert">
          <strong>Could not load your performance.</strong>
          <p>{messageFor(error, 'Please try again.')}</p>
          <button
            type="button"
            className="button button-small button-secondary"
            onClick={load}
          >
            Retry
          </button>
        </div>
      )}

      {data && status !== 'error' && <PerformanceBody data={data} />}
    </section>
  )
}

export default StudentPerformance
