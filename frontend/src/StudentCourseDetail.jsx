import { useCallback, useEffect, useRef, useState } from 'react'
import Markdown from './Markdown'
import { getMyCourseQuestions } from './api/client'

function messageFor(error, fallback) {
  return error && typeof error.message === 'string' && error.message.trim()
    ? error.message
    : fallback
}

function formatDateTime(value) {
  if (!value) {
    return ''
  }
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return String(value)
  }
  return date.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

function StudentCourseDetail({ course, onBack, onUnauthorized }) {
  const [questions, setQuestions] = useState([])
  const [status, setStatus] = useState('loading')
  const [error, setError] = useState(null)
  const activeRef = useRef(true)

  const loadQuestions = useCallback(async () => {
    setStatus('loading')
    setError(null)
    try {
      const result = await getMyCourseQuestions()
      if (!activeRef.current) {
        return
      }
      setQuestions(Array.isArray(result) ? result : [])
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
    loadQuestions()
    return () => {
      activeRef.current = false
    }
  }, [loadQuestions])

  return (
    <div className="course-detail-page">
      <div className="course-detail-toolbar">
        <button
          type="button"
          className="button button-small button-secondary"
          onClick={onBack}
        >
          ← Back to dashboard
        </button>
        <span className="count-chip">{course.exam}</span>
      </div>

      <section className="card" aria-labelledby="student-course-title">
        <div className="card-heading">
          <div>
            <p className="eyebrow">Your course</p>
            <h2 id="student-course-title">{course.name}</h2>
          </div>
        </div>

        {course.description && <p className="form-hint">{course.description}</p>}

        <div className="course-detail-grid">
          {course.duration && (
            <div className="course-detail">
              <span className="perf-metric-label">Duration</span>
              <strong>{course.duration}</strong>
            </div>
          )}
          {course.startTiming && (
            <div className="course-detail">
              <span className="perf-metric-label">Starts</span>
              <strong>{formatDateTime(course.startTiming)}</strong>
            </div>
          )}
          {course.classTiming && (
            <div className="course-detail">
              <span className="perf-metric-label">Class timing</span>
              <strong>{course.classTiming}</strong>
            </div>
          )}
          {course.examDetails && (
            <div className="course-detail">
              <span className="perf-metric-label">Exam details</span>
              <strong>{course.examDetails}</strong>
            </div>
          )}
        </div>

        {course.detailsMarkdown && (
          <Markdown source={course.detailsMarkdown} />
        )}
      </section>

      <section className="card" aria-labelledby="student-course-questions-title">
        <div className="card-heading">
          <div>
            <p className="eyebrow">From your teachers</p>
            <h2 id="student-course-questions-title">Course questions</h2>
          </div>
          <span className="count-chip">{questions.length} questions</span>
        </div>
        <p className="card-note">
          These are the questions your teachers have added to this course.
          Correct answers stay hidden here; they are graded when you attempt a
          question.
        </p>

        {status === 'loading' && (
          <div className="state-block state-loading state-compact" role="status">
            <span className="spinner" aria-hidden="true" />
            Loading course questions…
          </div>
        )}

        {status === 'error' && (
          <div className="state-block state-error state-compact" role="alert">
            <strong>Could not load course questions.</strong>
            <p>{messageFor(error, 'Please try again.')}</p>
            <button
              type="button"
              className="button button-small button-secondary"
              onClick={loadQuestions}
            >
              Retry
            </button>
          </div>
        )}

        {status === 'success' && questions.length === 0 && (
          <div className="state-block state-empty state-compact">
            <strong>No questions in this course yet.</strong>
            <p>Your teacher will add questions here for this course.</p>
          </div>
        )}

        {questions.length > 0 && (
          <ul className="question-bank-list">
            {questions.map((question) => (
              <li className="question-bank-item" key={question.id}>
                <div className="question-bank-heading">
                  <div>
                    <strong>
                      Q#{question.id} · {question.topic}
                    </strong>
                    <div className="meta-tags">
                      <span className="meta-tag">{question.subtopic}</span>
                      <span className="meta-tag">{question.difficulty}</span>
                      <span className="meta-tag">{question.answerType}</span>
                      <span className="meta-tag meta-tag-accent">
                        Teacher-created
                      </span>
                    </div>
                  </div>
                </div>
                <p className="question-bank-prompt">{question.prompt}</p>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}

export default StudentCourseDetail
