import { useCallback, useEffect, useRef, useState } from 'react'
import Markdown from './Markdown'
import { confirmAnalysis, getMyCourseQuestions, submitAttempt } from './api/client'

const OPTION_LABELS = ['A', 'B', 'C', 'D']
const CONFIDENCE_LEVELS = [1, 2, 3, 4, 5]

function createAttemptKey() {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `attempt-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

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

function chosenAnswerLabel(answer, options) {
  if (answer == null) {
    return ''
  }
  const index = options.findIndex((option) => option === answer)
  if (index >= 0) {
    return `${OPTION_LABELS[index]}) ${options[index]}`
  }
  return answer
}

function QuestionAttemptCard({ question, onUnauthorized }) {
  const options = Array.isArray(question.options) ? question.options : []
  const isMcq = options.length === 4
  const [selectedIndex, setSelectedIndex] = useState(null)
  const [confidence, setConfidence] = useState(null)
  const [reasoning, setReasoning] = useState('')
  const [textAnswer, setTextAnswer] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [confirming, setConfirming] = useState(false)
  const [confirmError, setConfirmError] = useState('')
  const [attempt, setAttempt] = useState(() =>
    question.attempted
      ? {
          id: question.attemptId,
          correct: question.correct,
          submittedAnswer: question.submittedAnswer,
          submittedAt: question.submittedAt,
          correctAnswer: question.correctAnswer,
          explanation: question.explanation,
          aiFeedback: question.aiFeedback,
          aiSolution: question.aiSolution,
          analysis: question.analysis || null,
          previouslySolved: true,
        }
      : null,
  )
  const openedAtRef = useRef(Date.now())
  const idempotencyKeyRef = useRef(createAttemptKey())

  async function handleSubmit(event) {
    event.preventDefault()
    if (submitting || attempt) {
      return
    }
    if (confidence == null) {
      setError('Choose how confident you are (1 to 5).')
      return
    }
    if (!reasoning.trim()) {
      setError('Write a short reason for your answer.')
      return
    }
    let answer
    if (isMcq) {
      if (selectedIndex == null) {
        setError('Choose one of the four options.')
        return
      }
      answer = options[selectedIndex]
    } else {
      if (!textAnswer.trim()) {
        setError('Enter your answer.')
        return
      }
      answer = textAnswer.trim()
    }

    setSubmitting(true)
    setError('')
    try {
      const result = await submitAttempt(
        {
          questionId: question.id,
          answer,
          reasoning: reasoning.trim(),
          confidence: Number(confidence),
          timeTakenSeconds: Math.max(
            0,
            Math.floor((Date.now() - openedAtRef.current) / 1000),
          ),
        },
        idempotencyKeyRef.current,
      )
      setAttempt(result)
    } catch (requestError) {
      if (requestError?.status === 401) {
        onUnauthorized()
        return
      }
      setError(
        messageFor(requestError, 'Could not submit your answer. Please try again.'),
      )
      idempotencyKeyRef.current = createAttemptKey()
    } finally {
      setSubmitting(false)
    }
  }

  async function handleAcceptMisconception() {
    if (confirming || !attempt || !attempt.analysis) {
      return
    }
    const proposedKey = attempt.analysis.proposed?.key
    const attemptId = attempt.id ?? question.attemptId
    if (!proposedKey || attemptId == null) {
      setConfirmError('No proposed misconception is available to accept.')
      return
    }
    setConfirming(true)
    setConfirmError('')
    try {
      const updated = await confirmAnalysis(attemptId, proposedKey)
      setAttempt((previous) => ({ ...previous, ...updated }))
    } catch (requestError) {
      if (requestError?.status === 401) {
        onUnauthorized()
        return
      }
      setConfirmError(
        messageFor(
          requestError,
          'Could not save this misconception. Please try again.',
        ),
      )
    } finally {
      setConfirming(false)
    }
  }

  return (
    <li className="question-bank-item student-question-item">
      <div className="question-bank-heading">
        <div>
          <strong>
            Q#{question.id} · {question.topic}
          </strong>
          <div className="meta-tags">
            <span className="meta-tag">{question.subtopic}</span>
            <span className="meta-tag">{question.difficulty}</span>
            <span className="meta-tag">
              {isMcq ? 'Multiple choice' : question.answerType}
            </span>
            {question.generatedByAi ? (
              <span className="meta-tag meta-tag-ai">Personalized for you</span>
            ) : (
              <span className="meta-tag meta-tag-accent">Teacher-created</span>
            )}
          </div>
        </div>
        {attempt && (
          <span className="meta-tag">
            Solved by you
          </span>
        )}
        {attempt && (
          <span
            className={`status-badge ${
              attempt.correct ? 'badge-correct' : 'badge-wrong'
            }`}
          >
            {attempt.correct ? 'Correct' : 'Incorrect'}
          </span>
        )}
      </div>
      <p className="question-bank-prompt">{question.prompt}</p>

      {attempt ? (
        <div className="attempt-result-summary">
          <p className="form-hint">
            <strong>Solved by you</strong> —{' '}
            {attempt.correct ? 'Correct' : 'Incorrect'}
          </p>
          <p className="form-hint">
            Chosen option:{' '}
            <strong>
              {chosenAnswerLabel(attempt.submittedAnswer, options)}
            </strong>
          </p>
          {!attempt.correct && attempt.correctAnswer && (
            <p className="form-hint">
              Correct answer:{' '}
              <strong>
                {chosenAnswerLabel(attempt.correctAnswer, options)}
              </strong>
            </p>
          )}
          {attempt.aiFeedback && (
            <p className="form-hint">
              <strong>AI evaluation:</strong> {attempt.aiFeedback}
            </p>
          )}
          {(attempt.aiSolution || attempt.explanation) && (
            <p className="form-hint">
              <strong>Solution:</strong>{' '}
              {attempt.aiSolution || attempt.explanation}
            </p>
          )}
          {attempt.analysis && (
            <div className="analysis-box">
              <div className="analysis-heading">
                <span
                  className={`status-badge ${
                    attempt.analysis.status === 'CONFIRMED'
                      ? 'badge-confirmed'
                      : 'badge-proposed'
                  }`}
                >
                  {attempt.analysis.status === 'CONFIRMED'
                    ? 'Misconception accepted'
                    : 'Gemini-proposed misconception'}
                </span>
              </div>
              <p className="analysis-label">
                {attempt.analysis.proposed?.label || 'Weakness topic'}
              </p>
              {attempt.analysis.proposed?.description && (
                <p className="analysis-description">
                  {attempt.analysis.proposed.description}
                </p>
              )}
              {attempt.analysis.proposed?.key && (
                <span className="teacher-key">
                  {attempt.analysis.proposed.key}
                </span>
              )}
              {attempt.analysis.status === 'PROPOSED' ? (
                <div className="analysis-action">
                  <p className="form-hint">
                    Accept this misconception to add it to your weakness profile
                    and save it to your learning memory.
                  </p>
                  <button
                    type="button"
                    className="button button-primary button-small"
                    onClick={handleAcceptMisconception}
                    disabled={confirming}
                  >
                    {confirming
                      ? 'Saving misconception…'
                      : 'Accept misconception'}
                  </button>
                  {confirmError && (
                    <p className="form-error" role="alert">
                      {confirmError}
                    </p>
                  )}
                </div>
              ) : (
                <div className="confirmed-summary">
                  <p>
                    <strong>Accepted.</strong> This misconception is now part of
                    your performance profile and has been queued for memory sync.
                  </p>
                  {attempt.analysis.confirmed?.label &&
                    attempt.analysis.confirmed.label !==
                      attempt.analysis.proposed?.label && (
                      <p className="analysis-description">
                        Confirmed as: {attempt.analysis.confirmed.label}
                      </p>
                    )}
                  {attempt.analysis.confirmedAt && (
                    <p className="form-hint">
                      Accepted {formatDateTime(attempt.analysis.confirmedAt)}
                    </p>
                  )}
                </div>
              )}
            </div>
          )}
        </div>
      ) : (
        <form className="attempt-form student-attempt-form" onSubmit={handleSubmit}>
          <div className="field">
            <label>Confidence (1 = low, 5 = high)</label>
            <div
              className="confidence-scale"
              role="group"
              aria-label="Choose your confidence level"
            >
              {CONFIDENCE_LEVELS.map((level) => (
                <button
                  key={level}
                  type="button"
                  className={`confidence-button ${
                    confidence === level ? 'confidence-button-active' : ''
                  }`}
                  onClick={() => setConfidence(level)}
                  disabled={submitting}
                  aria-pressed={confidence === level}
                >
                  {level}
                </button>
              ))}
            </div>
          </div>

          <div className="field">
            <label htmlFor={`attempt-reason-${question.id}`}>Reason</label>
            <textarea
              id={`attempt-reason-${question.id}`}
              rows="2"
              value={reasoning}
              onChange={(event) => setReasoning(event.target.value)}
              maxLength={4000}
              required
              disabled={submitting}
              placeholder="Explain why you chose your answer."
            />
          </div>

          {isMcq ? (
            <fieldset className="student-options-fieldset">
              <legend>Choose the correct option</legend>
              <div className="student-option-list">
                {options.map((option, index) => (
                  <label
                    key={`${question.id}-option-${index}`}
                    className={`student-option ${
                      selectedIndex === index ? 'student-option-selected' : ''
                    }`}
                  >
                    <input
                      type="radio"
                      name={`question-option-${question.id}`}
                      checked={selectedIndex === index}
                      onChange={() => setSelectedIndex(index)}
                      disabled={submitting}
                    />
                    <span className="mcq-option-letter">
                      {OPTION_LABELS[index]}
                    </span>
                    <span>{option}</span>
                  </label>
                ))}
              </div>
            </fieldset>
          ) : (
            <div className="field">
              <label htmlFor={`attempt-answer-${question.id}`}>Answer</label>
              <input
                id={`attempt-answer-${question.id}`}
                type="text"
                value={textAnswer}
                onChange={(event) => setTextAnswer(event.target.value)}
                maxLength={1000}
                required
                disabled={submitting}
                placeholder="Enter your answer"
              />
            </div>
          )}

          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}

          <div className="question-form-actions">
            <button
              type="submit"
              className="button button-primary"
              disabled={submitting}
            >
              {submitting ? 'Submitting…' : 'Submit answer'}
            </button>
          </div>
        </form>
      )}
    </li>
  )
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

  const courseTopics = Array.isArray(course.topics) ? course.topics : []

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

        {courseTopics.length > 0 && (
          <div className="topic-chip-list">
            {courseTopics.map((topic) => (
              <span className="meta-tag meta-tag-accent" key={topic}>
                {topic}
              </span>
            ))}
          </div>
        )}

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
          Answer each question by choosing your confidence, writing your reason,
          then selecting one option. Correct answers stay hidden; your attempt is
          graded when you submit. Once solved, the question shows your chosen
          option and result and cannot be answered again.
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
              <QuestionAttemptCard
                key={question.id}
                question={question}
                onUnauthorized={onUnauthorized}
              />
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}

export default StudentCourseDetail
