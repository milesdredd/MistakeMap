import { useCallback, useEffect, useRef, useState } from 'react'
import { getTeacherStudents } from './api/client'

const METRICS = [
  {
    key: 'accuracy',
    label: 'Accuracy (%)',
    columnLabel: 'Accuracy',
    lowerBetter: false,
    value: (student) => student.accuracyPercent,
    display: (student) => `${student.accuracyPercent}%`,
  },
  {
    key: 'confidence',
    label: 'Confidence (avg 1–5)',
    columnLabel: 'Confidence',
    lowerBetter: false,
    value: (student) => student.averageConfidence,
    display: (student) =>
      student.totalAttempts === 0
        ? '—'
        : `${formatNumber(student.averageConfidence)} / 5`,
  },
  {
    key: 'speed',
    label: 'Speed (avg sec/question, faster first)',
    columnLabel: 'Speed',
    lowerBetter: true,
    value: (student) =>
      student.totalAttempts === 0 ? Infinity : student.averageTimeTakenSeconds,
    display: (student) =>
      student.totalAttempts === 0
        ? '—'
        : `${formatNumber(student.averageTimeTakenSeconds)}s / q`,
  },
  {
    key: 'marks',
    label: 'Marks (correct answers)',
    columnLabel: 'Marks',
    lowerBetter: false,
    value: (student) => student.marks,
    display: (student) => String(student.marks),
  },
  {
    key: 'percentage',
    label: 'Percentage (%)',
    columnLabel: 'Percentage',
    lowerBetter: false,
    value: (student) => student.percentage,
    display: (student) => `${student.percentage}%`,
  },
]

const EMPTY_FILTERS = {
  course: '',
  minAccuracy: '',
  minConfidence: '',
  maxSpeed: '',
  minMarks: '',
  minPercentage: '',
}

function formatNumber(value, digits = 2) {
  if (value == null || !Number.isFinite(value)) {
    return '—'
  }
  if (Number.isInteger(value)) {
    return String(value)
  }
  return value.toFixed(digits)
}

function messageFor(error, fallback) {
  return error && typeof error.message === 'string' && error.message.trim()
    ? error.message
    : fallback
}

function prefersReducedMotion() {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  )
}

function useAnimationFraction(duration, resetKey) {
  const [progress, setProgress] = useState(0)

  useEffect(() => {
    if (prefersReducedMotion()) {
      setProgress(1)
      return undefined
    }
    let frame = null
    let startTime = null
    setProgress(0)
    const step = (timestamp) => {
      if (startTime == null) {
        startTime = timestamp
      }
      const raw = Math.min(1, (timestamp - startTime) / duration)
      const eased = 1 - Math.pow(1 - raw, 3)
      setProgress(eased)
      if (raw < 1) {
        frame = window.requestAnimationFrame(step)
      }
    }
    frame = window.requestAnimationFrame(step)
    return () => {
      if (frame != null) {
        window.cancelAnimationFrame(frame)
      }
    }
  }, [duration, resetKey])

  return progress
}

function parseThreshold(value) {
  if (value == null) {
    return null
  }
  const trimmed = String(value).trim()
  if (trimmed === '') {
    return null
  }
  const parsed = Number(trimmed)
  return Number.isFinite(parsed) ? parsed : null
}

function matchesFilters(student, filters) {
  if (
    filters.course &&
    String(student.courseId ?? '') !== String(filters.course)
  ) {
    return false
  }
  const minAccuracy = parseThreshold(filters.minAccuracy)
  if (minAccuracy != null && student.accuracyPercent < minAccuracy) {
    return false
  }
  const minConfidence = parseThreshold(filters.minConfidence)
  if (minConfidence != null && student.averageConfidence < minConfidence) {
    return false
  }
  const maxSpeed = parseThreshold(filters.maxSpeed)
  if (maxSpeed != null) {
    if (student.totalAttempts === 0) {
      return false
    }
    if (student.averageTimeTakenSeconds > maxSpeed) {
      return false
    }
  }
  const minMarks = parseThreshold(filters.minMarks)
  if (minMarks != null && student.marks < minMarks) {
    return false
  }
  const minPercentage = parseThreshold(filters.minPercentage)
  if (minPercentage != null && student.percentage < minPercentage) {
    return false
  }
  return true
}

function lexicographicCompare(first, second) {
  const byName = first.username.localeCompare(second.username, undefined, {
    sensitivity: 'base',
  })
  if (byName !== 0) {
    return byName
  }
  return first.studentId - second.studentId
}

function compareStudents(metric, first, second) {
  const firstValue = metric.value(first)
  const secondValue = metric.value(second)
  if (firstValue !== secondValue) {
    if (firstValue === Infinity) {
      return 1
    }
    if (secondValue === Infinity) {
      return -1
    }
    return metric.lowerBetter
      ? firstValue - secondValue
      : secondValue - firstValue
  }
  return lexicographicCompare(first, second)
}

function barWidthFor(metric, value, minValue, maxValue) {
  if (!Number.isFinite(value)) {
    return 0
  }
  if (metric.key === 'speed') {
    if (!Number.isFinite(minValue) || value <= 0) {
      return value === 0 ? 100 : 0
    }
    return Math.max(0, Math.min(100, (minValue / value) * 100))
  }
  const ceiling = Math.max(1, maxValue)
  return Math.max(0, Math.min(100, (value / ceiling) * 100))
}

function TeacherRankings({ onUnauthorized }) {
  const [students, setStudents] = useState([])
  const [status, setStatus] = useState('loading')
  const [error, setError] = useState(null)
  const [metricKey, setMetricKey] = useState('accuracy')
  const [filters, setFilters] = useState(EMPTY_FILTERS)
  const activeRef = useRef(true)

  const loadStudents = useCallback(async () => {
    setStatus('loading')
    setError(null)
    try {
      const result = await getTeacherStudents()
      if (!activeRef.current) {
        return
      }
      setStudents(Array.isArray(result) ? result : [])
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
    loadStudents()
    return () => {
      activeRef.current = false
    }
  }, [loadStudents])

  const metric =
    METRICS.find((item) => item.key === metricKey) || METRICS[0]

  const filterSignature = JSON.stringify(filters)
  const progress = useAnimationFraction(800, `${metricKey}|${filterSignature}`)

  const filtered = students.filter((student) =>
    matchesFilters(student, filters),
  )
  const ranked = [...filtered].sort((first, second) =>
    compareStudents(metric, first, second),
  )

  const values = ranked
    .map((student) => metric.value(student))
    .filter((value) => Number.isFinite(value))
  const maxValue = values.length > 0 ? Math.max(...values) : 1
  const minValue = values.length > 0 ? Math.min(...values) : 1

  const hasFilters = Object.values(filters).some(
    (value) => String(value).trim() !== '',
  )

  const courseOptions = []
  const seenCourseKeys = new Set()
  students.forEach((student) => {
    const key = String(student.courseId ?? '')
    if (seenCourseKeys.has(key)) {
      return
    }
    seenCourseKeys.add(key)
    courseOptions.push({
      value: key,
      label: student.courseName || 'No course selected',
    })
  })

  function setFilter(field, value) {
    setFilters((previous) => ({ ...previous, [field]: value }))
  }

  function clearFilters() {
    setFilters(EMPTY_FILTERS)
  }

  return (
    <section className="card" aria-labelledby="rankings-title">
      <div className="card-heading">
        <div>
          <p className="eyebrow">Rank chart</p>
          <h2 id="rankings-title">Student leaderboard</h2>
        </div>
        <span className="count-chip">
          {ranked.length} of {students.length} students
        </span>
      </div>
      <p className="card-note">
        Rank students by accuracy, confidence, speed, marks, or percentage.
        Ordering is lexicographic: the selected metric decides the rank, and
        ties are broken alphabetically by username (A–Z), then student ID.
      </p>

      <div className="ranking-controls">
        <div className="field field-narrow">
          <label htmlFor="rank-metric">Rank by</label>
          <select
            id="rank-metric"
            value={metricKey}
            onChange={(event) => setMetricKey(event.target.value)}
          >
            {METRICS.map((item) => (
              <option key={item.key} value={item.key}>
                {item.label}
              </option>
            ))}
          </select>
        </div>

        <div className="ranking-filter-grid">
          <div className="field">
            <label htmlFor="rank-course">Course</label>
            <select
              id="rank-course"
              value={filters.course}
              onChange={(event) => setFilter('course', event.target.value)}
            >
              <option value="">All courses</option>
              {courseOptions.map((option) => (
                <option key={option.value || 'none'} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor="rank-min-accuracy">Min accuracy %</label>
            <input
              id="rank-min-accuracy"
              type="number"
              min="0"
              max="100"
              step="any"
              value={filters.minAccuracy}
              onChange={(event) => setFilter('minAccuracy', event.target.value)}
              placeholder="any"
            />
          </div>
          <div className="field">
            <label htmlFor="rank-min-confidence">Min confidence (1–5)</label>
            <input
              id="rank-min-confidence"
              type="number"
              min="0"
              max="5"
              step="any"
              value={filters.minConfidence}
              onChange={(event) =>
                setFilter('minConfidence', event.target.value)
              }
              placeholder="any"
            />
          </div>
          <div className="field">
            <label htmlFor="rank-max-speed">Max speed (avg sec/question)</label>
            <input
              id="rank-max-speed"
              type="number"
              min="0"
              step="any"
              value={filters.maxSpeed}
              onChange={(event) => setFilter('maxSpeed', event.target.value)}
              placeholder="any"
            />
          </div>
          <div className="field">
            <label htmlFor="rank-min-marks">Min marks</label>
            <input
              id="rank-min-marks"
              type="number"
              min="0"
              step="1"
              value={filters.minMarks}
              onChange={(event) => setFilter('minMarks', event.target.value)}
              placeholder="any"
            />
          </div>
          <div className="field">
            <label htmlFor="rank-min-percentage">Min percentage %</label>
            <input
              id="rank-min-percentage"
              type="number"
              min="0"
              max="100"
              step="any"
              value={filters.minPercentage}
              onChange={(event) =>
                setFilter('minPercentage', event.target.value)
              }
              placeholder="any"
            />
          </div>
          <div className="ranking-filter-actions">
            <button
              type="button"
              className="button button-small button-secondary"
              onClick={clearFilters}
              disabled={!hasFilters}
            >
              Clear filters
            </button>
          </div>
        </div>
      </div>

      {status === 'loading' && students.length === 0 && (
        <div className="state-block state-loading state-compact" role="status">
          <span className="spinner" aria-hidden="true" />
          Loading rankings…
        </div>
      )}

      {status === 'error' && (
        <div className="state-block state-error state-compact" role="alert">
          <strong>Could not load rankings.</strong>
          <p>{messageFor(error, 'Please try again.')}</p>
          <button
            type="button"
            className="button button-small button-secondary"
            onClick={loadStudents}
          >
            Retry
          </button>
        </div>
      )}

      {status === 'success' && ranked.length === 0 && (
        <div className="state-block state-empty state-compact">
          <strong>
            {hasFilters
              ? 'No students match these filters.'
              : 'No students to rank yet.'}
          </strong>
          {hasFilters && (
            <button
              type="button"
              className="button button-small button-secondary"
              onClick={clearFilters}
            >
              Clear filters
            </button>
          )}
        </div>
      )}

      {ranked.length > 0 && (
        <div className="rank-table-wrap">
          <table className="rank-table">
            <thead>
              <tr>
                <th scope="col">Rank</th>
                <th scope="col">Student</th>
                <th scope="col">Course</th>
                <th scope="col">Attempts</th>
                <th scope="col">Accuracy</th>
                <th scope="col">Confidence</th>
                <th scope="col">Speed</th>
                <th scope="col">Marks</th>
                <th scope="col">Percentage</th>
                <th scope="col">{metric.columnLabel} bar</th>
              </tr>
            </thead>
            <tbody>
              {ranked.map((student, index) => {
                const value = metric.value(student)
                const width =
                  barWidthFor(metric, value, minValue, maxValue) * progress
                return (
                  <tr key={student.studentId}>
                    <td>
                      <span
                        className={`rank-position ${
                          index === 0 ? 'rank-position-first' : ''
                        }`}
                      >
                        {index + 1}
                      </span>
                    </td>
                    <td>
                      <div className="rank-student">
                        <strong>{student.displayName}</strong>
                        <span className="form-hint">{student.username}</span>
                      </div>
                    </td>
                    <td>{student.courseName || '—'}</td>
                    <td>{student.totalAttempts}</td>
                    <td>{student.accuracyPercent}%</td>
                    <td>
                      {student.totalAttempts === 0
                        ? '—'
                        : `${formatNumber(student.averageConfidence)} / 5`}
                    </td>
                    <td>
                      {student.totalAttempts === 0
                        ? '—'
                        : `${formatNumber(student.averageTimeTakenSeconds)}s`}
                    </td>
                    <td>{student.marks}</td>
                    <td>{student.percentage}%</td>
                    <td>
                      <div className="rank-bar-cell">
                        <div
                          className="rank-bar-track"
                          role="img"
                          aria-label={`${metric.columnLabel}: ${metric.display(
                            student,
                          )}`}
                        >
                          <span
                            className={`rank-bar-fill ${
                              metric.key === 'confidence' ||
                              metric.key === 'speed'
                                ? 'rank-bar-fill-green'
                                : ''
                            }`}
                            style={{ width: `${width}%` }}
                          />
                        </div>
                        <span className="rank-bar-value">
                          {metric.display(student)}
                        </span>
                      </div>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}

export default TeacherRankings
