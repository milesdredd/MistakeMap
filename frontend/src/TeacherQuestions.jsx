import { useCallback, useEffect, useRef, useState } from 'react'
import { createTeacherQuestion, listTeacherQuestions } from './api/client'

const EMPTY_FORM = {
  prompt: '',
  exam: '',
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

function FieldErrors({ fieldErrors }) {
  const entries = fieldErrors ? Object.entries(fieldErrors) : []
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

function TeacherQuestions({ onUnauthorized }) {
  const [questions, setQuestions] = useState([])
  const [listStatus, setListStatus] = useState('loading')
  const [listError, setListError] = useState(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState(null)
  const [notice, setNotice] = useState('')
  const activeRef = useRef(true)

  const loadQuestions = useCallback(async () => {
    setListStatus('loading')
    setListError(null)
    try {
      const result = await listTeacherQuestions()
      if (!activeRef.current) {
        return
      }
      setQuestions(Array.isArray(result) ? result : [])
      setListStatus('success')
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
      const created = await createTeacherQuestion(form)
      if (!activeRef.current) {
        return
      }
      setQuestions((previous) => [
        created,
        ...previous.filter((item) => item.id !== created.id),
      ])
      setForm((previous) => ({
        ...EMPTY_FORM,
        exam: previous.exam,
        topic: previous.topic,
      }))
      setNotice(
        `Question #${created.id} created. Students can now be examined on it.`,
      )
      setSubmitting(false)
    } catch (error) {
      if (!activeRef.current) {
        return
      }
      if (error?.status === 401) {
        onUnauthorized()
        return
      }
      setSubmitError(error)
      setSubmitting(false)
    }
  }

  return (
    <div className="teacher-questions">
      <section className="card" aria-labelledby="create-question-title">
        <div className="card-heading">
          <div>
            <p className="eyebrow">Question bank</p>
            <h2 id="create-question-title">Create a question</h2>
          </div>
        </div>
        <p className="card-note">
          Enter the question, its correct answer, and how to grade it. Students
          will answer it in their adaptive practice and be graded against the
          correct answer you set.
        </p>

        {notice && (
          <div className="banner banner-info" role="status">
            {notice}
          </div>
        )}

        <form className="question-form" onSubmit={handleSubmit}>
          <div className="field">
            <label htmlFor="q-prompt">Question prompt</label>
            <textarea
              id="q-prompt"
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
              <label htmlFor="q-exam">Exam</label>
              <input
                id="q-exam"
                type="text"
                value={form.exam}
                onChange={(event) => setField('exam', event.target.value)}
                maxLength={40}
                required
                disabled={submitting}
                placeholder="e.g. JEE_ADVANCED"
              />
            </div>
            <div className="field">
              <label htmlFor="q-topic">Topic</label>
              <input
                id="q-topic"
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
              <label htmlFor="q-subtopic">Subtopic</label>
              <input
                id="q-subtopic"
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
              <label htmlFor="q-difficulty">Difficulty</label>
              <select
                id="q-difficulty"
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
              <label htmlFor="q-answer-type">Answer type</label>
              <input
                id="q-answer-type"
                type="text"
                value={form.answerType}
                onChange={(event) => setField('answerType', event.target.value)}
                maxLength={20}
                disabled={submitting}
              />
            </div>
            <div className="field">
              <label htmlFor="q-correct-answer">Correct answer</label>
              <input
                id="q-correct-answer"
                type="text"
                value={form.correctAnswer}
                onChange={(event) => setField('correctAnswer', event.target.value)}
                maxLength={1000}
                required
                disabled={submitting}
                placeholder="e.g. 5/6"
              />
            </div>
          </div>

          <div className="field">
            <label htmlFor="q-explanation">Explanation</label>
            <textarea
              id="q-explanation"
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
            <label htmlFor="q-misconception">
              Misconception key (optional)
            </label>
            <input
              id="q-misconception"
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
              <FieldErrors fieldErrors={submitError.fieldErrors} />
            </div>
          )}

          <div className="question-form-actions">
            <button
              className="button button-primary"
              type="submit"
              disabled={submitting}
            >
              {submitting ? 'Creating…' : 'Create question'}
            </button>
          </div>
        </form>
      </section>

      <section className="card" aria-labelledby="question-bank-title">
        <div className="card-heading">
          <div>
            <p className="eyebrow">Saved questions</p>
            <h2 id="question-bank-title">Question bank</h2>
          </div>
          <span className="count-chip">{questions.length} total</span>
        </div>

        {listStatus === 'loading' && questions.length === 0 && (
          <div className="state-block state-loading state-compact" role="status">
            <span className="spinner" aria-hidden="true" />
            Loading questions…
          </div>
        )}

        {listStatus === 'error' && (
          <div className="state-block state-error state-compact" role="alert">
            <strong>Could not load questions.</strong>
            <p>{messageFor(listError, 'Please try again.')}</p>
            <button
              type="button"
              className="button button-small button-secondary"
              onClick={loadQuestions}
            >
              Retry
            </button>
          </div>
        )}

        {listStatus === 'success' && questions.length === 0 && (
          <p className="form-hint">No questions have been created yet.</p>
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
                      <span className="meta-tag">{question.exam}</span>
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

export default TeacherQuestions
