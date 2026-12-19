import { useCallback, useEffect, useRef, useState } from 'react'
import Markdown from './Markdown'
import {
  createTeacherCourseQuestion,
  listTeacherCourseQuestions,
} from './api/client'

const EMPTY_FORM = {
  prompt: '',
  topic: '',
  subtopic: '',
  difficulty: 'EASY',
  answerType: 'EXACT',
  correctAnswer: '',
  explanation: '',
  primaryMisconceptionKey: '',
}

function messageFor(error, fallback) {
  return error && typeof error.message === 'string' && error.message.trim()
    ? error.message
    : fallback
}

function fieldErrorsFor(error) {
  return error && error.fieldErrors && typeof error.fieldErrors === 'object'
    ? error.fieldErrors
    : {}
}

function FieldErrors({ fieldErrors }) {
  const entries = Object.entries(fieldErrors || {})
  if (entries.length === 0) {
    return null
  }
  return (
    <ul className="field-errors">
      {entries.map(([field, message]) => (
        <li key={field}>
          <strong>{field}:</strong> {message}
        </li>
      ))}
    </ul>
  )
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

function TeacherCourseDetail({ course, onBack, onUnauthorized }) {
  const [questions, setQuestions] = useState([])
  const [status, setStatus] = useState('loading')
  const [error, setError] = useState(null)
  const [showForm, setShowForm] = useState(false)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState(null)
  const [notice, setNotice] = useState('')
  const activeRef = useRef(true)

  const loadQuestions = useCallback(async () => {
    setStatus('loading')
    setError(null)
    try {
      const result = await listTeacherCourseQuestions(course.id)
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
  }, [course.id, onUnauthorized])

  useEffect(() => {
    activeRef.current = true
    loadQuestions()
    return () => {
      activeRef.current = false
    }
  }, [loadQuestions])

  function setField(field, value) {
    setForm((previous) => ({ ...previous, [field]: value }))
  }

  async function handleSubmit(event) {
    event.preventDefault()
    if (submitting) {
      return
    }
    setSubmitting(true)
    setSubmitError(null)
    setNotice('')
    try {
      const created = await createTeacherCourseQuestion(course.id, {
        ...form,
        exam: course.exam,
      })
      if (!activeRef.current) {
        return
      }
      setQuestions((previous) => [created, ...previous])
      setForm(EMPTY_FORM)
      setShowForm(false)
      setNotice(`Question #${created.id} added to ${course.name}.`)
      setSubmitting(false)
    } catch (requestError) {
      if (!activeRef.current) {
        return
      }
      if (requestError?.status === 401) {
        onUnauthorized()
        return
      }
      setSubmitError(requestError)
      setSubmitting(false)
    }
  }

  return (
    <div className="course-detail-page">
      <div className="course-detail-toolbar">
        <button
          type="button"
          className="button button-small button-secondary"
          onClick={onBack}
        >
          ← Back to courses
        </button>
        <span className="count-chip">{course.exam}</span>
      </div>

      <section className="card" aria-labelledby="teacher-course-title">
        <div className="card-heading">
          <div>
            <p className="eyebrow">Course</p>
            <h2 id="teacher-course-title">{course.name}</h2>
          </div>
          <button
            type="button"
            className={`button ${showForm ? 'button-secondary' : 'button-primary'}`}
            onClick={() => {
              setShowForm((open) => !open)
              setSubmitError(null)
            }}
            aria-expanded={showForm}
          >
            {showForm ? 'Close form' : 'New question'}
          </button>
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

        {course.detailsMarkdown && <Markdown source={course.detailsMarkdown} />}

        {notice && (
          <div className="banner banner-info" role="status">
            {notice}
          </div>
        )}

        {showForm && (
          <form className="question-form" onSubmit={handleSubmit}>
            <div className="field">
              <label htmlFor="course-q-prompt">Question prompt</label>
              <textarea
                id="course-q-prompt"
                rows="3"
                value={form.prompt}
                onChange={(event) => setField('prompt', event.target.value)}
                maxLength={2000}
                required
                disabled={submitting}
                placeholder="What is 1/2 + 1/3? Give the answer as a fraction."
              />
            </div>

            <div className="question-form-row">
              <div className="field">
                <label htmlFor="course-q-topic">Topic</label>
                <input
                  id="course-q-topic"
                  type="text"
                  value={form.topic}
                  onChange={(event) => setField('topic', event.target.value)}
                  maxLength={80}
                  required
                  disabled={submitting}
                  placeholder="e.g. Arithmetic"
                />
              </div>
              <div className="field">
                <label htmlFor="course-q-subtopic">Subtopic</label>
                <input
                  id="course-q-subtopic"
                  type="text"
                  value={form.subtopic}
                  onChange={(event) => setField('subtopic', event.target.value)}
                  maxLength={80}
                  required
                  disabled={submitting}
                  placeholder="e.g. Fractions"
                />
              </div>
            </div>

            <div className="question-form-row">
              <div className="field field-narrow">
                <label htmlFor="course-q-difficulty">Difficulty</label>
                <select
                  id="course-q-difficulty"
                  value={form.difficulty}
                  onChange={(event) => setField('difficulty', event.target.value)}
                  disabled={submitting}
                >
                  <option value="EASY">EASY</option>
                  <option value="MEDIUM">MEDIUM</option>
                  <option value="HARD">HARD</option>
                </select>
              </div>
              <div className="field field-narrow">
                <label htmlFor="course-q-answer-type">Answer type</label>
                <input
                  id="course-q-answer-type"
                  type="text"
                  value={form.answerType}
                  onChange={(event) => setField('answerType', event.target.value)}
                  maxLength={20}
                  disabled={submitting}
                />
              </div>
              <div className="field">
                <label htmlFor="course-q-answer">Correct answer</label>
                <input
                  id="course-q-answer"
                  type="text"
                  value={form.correctAnswer}
                  onChange={(event) =>
                    setField('correctAnswer', event.target.value)
                  }
                  maxLength={1000}
                  required
                  disabled={submitting}
                  placeholder="e.g. 5/6"
                />
              </div>
            </div>

            <div className="field">
              <label htmlFor="course-q-explanation">Explanation</label>
              <textarea
                id="course-q-explanation"
                rows="2"
                value={form.explanation}
                onChange={(event) => setField('explanation', event.target.value)}
                maxLength={4000}
                required
                disabled={submitting}
                placeholder="Show the worked reasoning for the correct answer."
              />
            </div>

            <div className="field">
              <label htmlFor="course-q-misconception">
                Misconception key (optional)
              </label>
              <input
                id="course-q-misconception"
                type="text"
                value={form.primaryMisconceptionKey}
                onChange={(event) =>
                  setField('primaryMisconceptionKey', event.target.value)
                }
                maxLength={100}
                disabled={submitting}
                placeholder="Defaults to general.unclassified_error"
              />
            </div>

            {submitError && (
              <div className="form-error" role="alert">
                <p>{messageFor(submitError, 'Could not create the question.')}</p>
                <FieldErrors fieldErrors={fieldErrorsFor(submitError)} />
              </div>
            )}

            <div className="question-form-actions">
              <button
                type="submit"
                className="button button-primary"
                disabled={submitting}
              >
                {submitting ? 'Creating…' : 'Add question to course'}
              </button>
            </div>
          </form>
        )}
      </section>

      <section className="card" aria-labelledby="teacher-course-questions-title">
        <div className="card-heading">
          <div>
            <p className="eyebrow">Question bank</p>
            <h2 id="teacher-course-questions-title">Course questions</h2>
          </div>
          <span className="count-chip">{questions.length} total</span>
        </div>

        {status === 'loading' && questions.length === 0 && (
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
          <p className="form-hint">
            No questions in this course yet. Use the New question button above.
          </p>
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
                      {question.createdBy != null && (
                        <span className="meta-tag meta-tag-accent">
                          Teacher-created
                        </span>
                      )}
                    </div>
                  </div>
                  <span className="status-badge badge-confirmed">
                    Answer: {question.correctAnswer}
                  </span>
                </div>
                <p className="question-bank-prompt">{question.prompt}</p>
                <p className="form-hint">
                  Misconception: {question.primaryMisconceptionKey}
                  {question.explanation ? ` · ${question.explanation}` : ''}
                </p>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}

export default TeacherCourseDetail
