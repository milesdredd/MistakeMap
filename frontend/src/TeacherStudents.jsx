import { useCallback, useEffect, useRef, useState } from 'react'
import PerformanceCharts from './PerformanceCharts'
import {
  getTeacherStudentPerformance,
  getTeacherStudents,
} from './api/client'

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

function StudentDetail({ performance }) {
  const misconceptions = performance.misconceptions || []
  const recentAttempts = performance.recentAttempts || []

  return (
    <div className="student-detail">
      <p className="form-hint">
        Subscribed course:{' '}
        <strong>{performance.courseName || 'No course selected'}</strong>
        {performance.courseExam ? ` (${performance.courseExam})` : ''}
      </p>

      <div className="perf-metric-grid">
        <div className="perf-metric">
          <span className="perf-metric-label">Attempts</span>
          <strong>{performance.totalAttempts}</strong>
        </div>
        <div className="perf-metric">
          <span className="perf-metric-label">Correct</span>
          <strong>{performance.correctAttempts}</strong>
        </div>
        <div className="perf-metric">
          <span className="perf-metric-label">Accuracy</span>
          <strong>{performance.accuracyPercent}%</strong>
        </div>
        <div className="perf-metric">
          <span className="perf-metric-label">Mastered</span>
          <strong>
            {performance.masteredMisconceptionCount}/
            {performance.confirmedMisconceptionCount}
          </strong>
        </div>
      </div>

      <PerformanceCharts
        performance={performance}
        resetKey={performance.studentId}
      />

      <p className="form-hint">
        Last attempt:{' '}
        {performance.lastAttemptAt
          ? formatDateTime(performance.lastAttemptAt)
          : 'None yet'}
        .
      </p>

      <h3 className="perf-section-title">Student misconceptions</h3>
      {misconceptions.length === 0 ? (
        <p className="form-hint">
          No student-accepted misconceptions yet.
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
              </p>
            </li>
          ))}
        </ul>
      )}

      <h3 className="perf-section-title">Recent attempts</h3>
      {recentAttempts.length === 0 ? (
        <p className="form-hint">No attempts recorded yet.</p>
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
    </div>
  )
}

function TeacherStudents({ onUnauthorized }) {
  const [students, setStudents] = useState([])
  const [listStatus, setListStatus] = useState('loading')
  const [listError, setListError] = useState(null)
  const [selectedId, setSelectedId] = useState(null)
  const [detailStatus, setDetailStatus] = useState('idle')
  const [detail, setDetail] = useState(null)
  const [detailError, setDetailError] = useState(null)
  const activeRef = useRef(true)
  const detailRequestRef = useRef(0)

  const loadStudents = useCallback(async () => {
    setListStatus('loading')
    setListError(null)
    try {
      const result = await getTeacherStudents()
      if (!activeRef.current) {
        return
      }
      const list = Array.isArray(result) ? result : []
      setStudents(list)
      setListStatus('success')
      setSelectedId((previous) => {
        if (previous != null && list.some((item) => item.studentId === previous)) {
          return previous
        }
        return list.length > 0 ? list[0].studentId : null
      })
    } catch (error) {
      if (!activeRef.current) {
        return
      }
      if (error?.status === 401) {
        onUnauthorized()
        return
      }
      setListError(error)
      setListStatus('error')
    }
  }, [onUnauthorized])

  useEffect(() => {
    activeRef.current = true
    loadStudents()
    return () => {
      activeRef.current = false
      detailRequestRef.current += 1
    }
  }, [loadStudents])

  const loadDetail = useCallback(
    async (studentId) => {
      if (studentId == null) {
        return
      }
      const requestId = detailRequestRef.current + 1
      detailRequestRef.current = requestId
      setDetailStatus('loading')
      setDetailError(null)
      try {
        const result = await getTeacherStudentPerformance(studentId)
        if (!activeRef.current || requestId !== detailRequestRef.current) {
          return
        }
        setDetail(result)
        setDetailStatus('success')
      } catch (error) {
        if (!activeRef.current || requestId !== detailRequestRef.current) {
          return
        }
        if (error?.status === 401) {
          onUnauthorized()
          return
        }
        setDetailError(error)
        setDetailStatus('error')
      }
    },
    [onUnauthorized],
  )

  useEffect(() => {
    if (selectedId == null) {
      return
    }
    setDetail(null)
    loadDetail(selectedId)
  }, [selectedId, loadDetail])

  async function handleRefresh() {
    if (detailStatus === 'loading' || listStatus === 'loading') {
      return
    }
    await loadStudents()
    if (selectedId != null) {
      await loadDetail(selectedId)
    }
  }

  const selectedStudent = students.find(
    (item) => item.studentId === selectedId,
  )

  return (
    <div className="teacher-students">
      <section className="card" aria-labelledby="students-title">
        <div className="card-heading">
          <div>
            <p className="eyebrow">Student dashboards</p>
            <h2 id="students-title">Students</h2>
          </div>
          <span className="count-chip">{students.length} students</span>
        </div>
        <p className="card-note">
          Choose a student from the dropdown to see their performance dashboard
          with data, pie and bar charts. Only teachers can see every student;
          each student can only see their own dashboard.
        </p>

        {listStatus === 'loading' && students.length === 0 && (
          <div className="state-block state-loading state-compact" role="status">
            <span className="spinner" aria-hidden="true" />
            Loading students…
          </div>
        )}

        {listStatus === 'error' && (
          <div className="state-block state-error state-compact" role="alert">
            <strong>Could not load students.</strong>
            <p>{messageFor(listError, 'Please try again.')}</p>
            <button
              type="button"
              className="button button-small button-secondary"
              onClick={loadStudents}
            >
              Retry
            </button>
          </div>
        )}

        {listStatus === 'success' && students.length === 0 && (
          <p className="form-hint">No student accounts found.</p>
        )}

        {students.length > 0 && (
          <div className="student-select-row">
            <div className="field">
              <label htmlFor="teacher-student-select">Choose a student</label>
              <select
                id="teacher-student-select"
                value={selectedId ?? ''}
                onChange={(event) => setSelectedId(Number(event.target.value))}
              >
                {students.map((student) => (
                  <option key={student.studentId} value={student.studentId}>
                    {student.username} — {student.displayName}
                    {student.courseName
                      ? ` · ${student.courseName}`
                      : ' · No course'}
                  </option>
                ))}
              </select>
            </div>
            {selectedStudent && (
              <div className="student-select-summary">
                <span className="count-chip">
                  {selectedStudent.totalAttempts} attempts
                </span>
                <span className="count-chip">
                  {selectedStudent.accuracyPercent}% accuracy
                </span>
                <span className="count-chip">
                  {selectedStudent.masteredMisconceptionCount} mastered
                </span>
              </div>
            )}
          </div>
        )}
      </section>

      {selectedStudent && (
        <section className="card" aria-labelledby="student-detail-title">
          <div className="card-heading">
            <div>
              <p className="eyebrow">Performance dashboard</p>
              <h2 id="student-detail-title">
                {selectedStudent.displayName} ({selectedStudent.username})
              </h2>
            </div>
            <button
              type="button"
              className="button button-small button-secondary"
              onClick={handleRefresh}
              disabled={
                detailStatus === 'loading' || listStatus === 'loading'
              }
            >
              {detailStatus === 'loading' || listStatus === 'loading'
                ? 'Refreshing…'
                : 'Refresh'}
            </button>
          </div>

          {detailStatus === 'loading' && !detail && (
            <div className="state-block state-loading state-compact" role="status">
              <span className="spinner" aria-hidden="true" />
              Loading performance…
            </div>
          )}

          {detailStatus === 'error' && (
            <div className="state-block state-error state-compact" role="alert">
              <strong>Could not load student performance.</strong>
              <p>{messageFor(detailError, 'Please try again.')}</p>
              <button
                type="button"
                className="button button-small button-secondary"
                onClick={() => loadDetail(selectedId)}
              >
                Retry
              </button>
            </div>
          )}

          {detail && detailStatus !== 'error' && (
            <StudentDetail performance={detail} />
          )}
        </section>
      )}
    </div>
  )
}

export default TeacherStudents
