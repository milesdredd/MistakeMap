import { useCallback, useEffect, useRef, useState } from 'react'
import Markdown from './Markdown'
import {
  createTeacherCourseQuestion,
  generateAiQuestionVariant,
  getTeacherStudents,
  listTeacherCourseQuestions,
} from './api/client'

const OPTION_LABELS = ['A', 'B', 'C', 'D']

const EMPTY_FORM = {
  prompt: '',
  topic: '',
  subtopic: '',
  difficulty: 'EASY',
  explanation: '',
  primaryMisconceptionKey: '',
  options: ['', '', '', ''],
  correctOptionIndex: 0,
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

function TeacherCourseDetail({
  course,
  onBack,
  onUnauthorized,
  backLabel = 'Back to courses',
}) {
  const [questions, setQuestions] = useState([])
  const [status, setStatus] = useState('loading')
  const [error, setError] = useState(null)
  const [showForm, setShowForm] = useState(false)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState(null)
  const [notice, setNotice] = useState('')
  const [students, setStudents] = useState([])
  const [studentsError, setStudentsError] = useState('')
  const [aiQuestionId, setAiQuestionId] = useState(null)
  const [aiStudentId, setAiStudentId] = useState('')
  const [aiSubmitting, setAiSubmitting] = useState(false)
  const [aiError, setAiError] = useState(null)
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

  useEffect(() => {
    let cancelled = false
    setStudentsError('')
    getTeacherStudents(course.id)
      .then((result) => {
        if (cancelled) {
          return
        }
        setStudents(Array.isArray(result) ? result : [])
      })
      .catch((requestError) => {
        if (cancelled || requestError?.status === 401) {
          return
        }
        setStudentsError(
          messageFor(requestError, 'Could not load students for this course.'),
        )
      })
    return () => {
      cancelled = true
    }
  }, [course.id])

  useEffect(() => {
    if (!showForm) {
      return undefined
    }
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    function handleKeyDown(event) {
      if (event.key === 'Escape' && !submitting) {
        setShowForm(false)
        setSubmitError(null)
      }
    }
    window.addEventListener('keydown', handleKeyDown)
    return () => {
      document.body.style.overflow = previousOverflow
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [showForm, submitting])

  function closeQuestionModal() {
    if (submitting) {
      return
    }
    setShowForm(false)
    setSubmitError(null)
  }

  function setField(field, value) {
    setForm((previous) => ({ ...previous, [field]: value }))
  }

  function setOption(index, value) {
    setForm((previous) => ({
      ...previous,
      options: previous.options.map((option, optionIndex) =>
        optionIndex === index ? value : option,
      ),
    }))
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
        prompt: form.prompt,
        exam: course.exam,
        topic: form.topic,
        subtopic: form.subtopic,
        difficulty: form.difficulty,
        options: form.options.map((option) => option.trim()),
        correctOptionIndex: form.correctOptionIndex,
        explanation: form.explanation,
        primaryMisconceptionKey: form.primaryMisconceptionKey,
      })
      if (!activeRef.current) {
        return
      }
      setQuestions((previous) => [created, ...previous])
      setForm(EMPTY_FORM)
      setShowForm(false)
      setNotice(
        `Question #${created.id} added to ${course.name}. Students can now answer it.`,
      )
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

  const courseTopics = Array.isArray(course.topics) ? course.topics : []

  function studentLabel(student) {
    return student.displayName || student.username || `Student #${student.studentId}`
  }

  function studentForId(studentId) {
    return students.find((student) => student.studentId === studentId)
  }

  function toggleAiPanel(questionId) {
    setAiError(null)
    setAiQuestionId((current) => (current === questionId ? null : questionId))
    if (!aiStudentId && students.length > 0) {
      setAiStudentId(String(students[0].studentId))
    }
  }

  async function handleGenerateAi(question) {
    if (aiSubmitting || !aiStudentId) {
      return
    }
    setAiSubmitting(true)
    setAiError(null)
    setNotice('')
    try {
      const created = await generateAiQuestionVariant(
        course.id,
        question.id,
        Number(aiStudentId),
      )
      if (!activeRef.current) {
        return
      }
      setQuestions((previous) => [...previous, created])
      const target = studentForId(created.targetStudentId)
      setNotice(
        `AI created question #${created.id} for ${
          target ? studentLabel(target) : `student #${created.targetStudentId}`
        }. Only that student will see it.`,
      )
      setAiQuestionId(null)
      setAiSubmitting(false)
    } catch (requestError) {
      if (!activeRef.current) {
        return
      }
      if (requestError?.status === 401) {
        onUnauthorized()
        return
      }
      setAiError(requestError)
      setAiSubmitting(false)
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
          ← {backLabel}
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
            className="button button-primary"
            onClick={() => {
              setShowForm(true)
              setSubmitError(null)
            }}
            aria-haspopup="dialog"
            aria-expanded={showForm}
          >
            New question
          </button>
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

        {course.detailsMarkdown && <Markdown source={course.detailsMarkdown} />}

        {notice && (
          <div className="banner banner-info" role="status">
            {notice}
          </div>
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
            {questions.map((question) => {
              const options = Array.isArray(question.options)
                ? question.options
                : []
              return (
                <li className="question-bank-item" key={question.id}>
                  <div className="question-bank-heading">
                    <div>
                      <strong>
                        Q#{question.id} · {question.topic}
                      </strong>
                      <div className="meta-tags">
                        <span className="meta-tag">{question.subtopic}</span>
                        <span className="meta-tag">{question.difficulty}</span>
                        {question.generatedByAi && (
                          <span className="meta-tag meta-tag-ai">
                            AI ·{' '}
                            {studentForId(question.targetStudentId)
                              ? studentLabel(studentForId(question.targetStudentId))
                              : `student #${question.targetStudentId}`}
                          </span>
                        )}
                        {question.parentQuestionId != null && (
                          <span className="meta-tag">
                            Adapted from Q#{question.parentQuestionId}
                          </span>
                        )}
                        {question.createdBy != null && !question.generatedByAi && (
                          <span className="meta-tag meta-tag-accent">
                            Teacher-created
                          </span>
                        )}
                      </div>
                    </div>
                    <div className="question-bank-actions">
                      {options.length === 0 && (
                        <span className="status-badge badge-confirmed">
                          Answer: {question.correctAnswer}
                        </span>
                      )}
                      <button
                        type="button"
                        className={`button button-small ${
                          aiQuestionId === question.id
                            ? 'button-secondary'
                            : 'button-ai'
                        }`}
                        onClick={() => toggleAiPanel(question.id)}
                      >
                        {aiQuestionId === question.id
                          ? 'Close AI'
                          : 'AI variant'}
                      </button>
                    </div>
                  </div>
                  <p className="question-bank-prompt">{question.prompt}</p>
                  {options.length > 0 && (
                    <ol className="mcq-options-readonly">
                      {options.map((option, index) => {
                        const isCorrect = option === question.correctAnswer
                        return (
                          <li
                            key={`${question.id}-${index}`}
                            className={isCorrect ? 'mcq-option-correct' : ''}
                          >
                            <span className="mcq-option-letter">
                              {OPTION_LABELS[index]}
                            </span>
                            <span>{option}</span>
                            {isCorrect && (
                              <span className="status-badge badge-confirmed">
                                Correct
                              </span>
                            )}
                          </li>
                        )
                      })}
                    </ol>
                  )}
                  <p className="form-hint">
                    Misconception: {question.primaryMisconceptionKey}
                    {question.explanation ? ` · ${question.explanation}` : ''}
                  </p>
                  {question.aiRationale && (
                    <p className="ai-rationale">
                      <strong>AI focus:</strong> {question.aiRationale}
                    </p>
                  )}

                  {aiQuestionId === question.id && (
                    <div className="ai-variant-panel">
                      <div className="ai-variant-heading">
                        <strong>Create an AI-adapted variant</strong>
                        <span className="meta-tag meta-tag-ai">Personalized</span>
                      </div>
                      <p className="form-hint">
                        Pick a student in this course. AI creates a similar
                        question using their wrong answers, reasoning,
                        confidence and confirmed misconceptions. Only that
                        student will see the variant.
                      </p>

                      {studentsError && (
                        <p className="form-error" role="alert">
                          {studentsError}
                        </p>
                      )}

                      {students.length === 0 ? (
                        <p className="form-hint">
                          No students are subscribed to this course yet. A
                          student must join the course before AI can adapt a
                          question for them.
                        </p>
                      ) : (
                        <div className="ai-variant-controls">
                          <div className="field">
                            <label htmlFor={`ai-student-${question.id}`}>
                              Target student
                            </label>
                            <select
                              id={`ai-student-${question.id}`}
                              value={aiStudentId}
                              onChange={(event) =>
                                setAiStudentId(event.target.value)
                              }
                              disabled={aiSubmitting}
                            >
                              <option value="">Choose a student</option>
                              {students.map((student) => (
                                <option
                                  key={student.studentId}
                                  value={String(student.studentId)}
                                >
                                  {studentLabel(student)} ·{' '}
                                  {student.accuracyPercent}% accuracy
                                </option>
                              ))}
                            </select>
                          </div>
                          <button
                            type="button"
                            className="button button-ai"
                            onClick={() => handleGenerateAi(question)}
                            disabled={aiSubmitting || !aiStudentId}
                          >
                            {aiSubmitting
                              ? 'AI is writing…'
                              : 'Generate AI variant'}
                          </button>
                        </div>
                      )}

                      {aiError && (
                        <div className="form-error" role="alert">
                          <p>
                            {messageFor(
                              aiError,
                              'Could not generate the AI variant.',
                            )}
                          </p>
                          {aiError.status === 503 && (
                            <p className="form-hint">
                              Add AI_API_KEY to .env, then restart the backend.
                            </p>
                          )}
                        </div>
                      )}
                    </div>
                  )}
                </li>
              )
            })}
          </ul>
        )}
      </section>
      {showForm && (
        <div
          className="modal-backdrop"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) {
              closeQuestionModal()
            }
          }}
        >
          <div
            className="modal-panel question-modal"
            role="dialog"
            aria-modal="true"
            aria-labelledby="question-modal-title"
          >
            <div className="modal-header">
              <div>
                <p className="eyebrow">New question</p>
                <h2 id="question-modal-title">{course.name}</h2>
              </div>
              <button
                type="button"
                className="modal-close"
                onClick={closeQuestionModal}
                disabled={submitting}
                aria-label="Close question form"
              >
                ×
              </button>
            </div>
          <form className="question-form" onSubmit={handleSubmit}>
            <datalist id="teacher-course-topic-options">
              {courseTopics.map((topic) => (
                <option key={topic} value={topic} />
              ))}
            </datalist>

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
                placeholder="Which of these is equal to 1/2 + 1/3?"
              />
            </div>

            <div className="question-form-row">
              <div className="field">
                <label htmlFor="course-q-topic">Topic</label>
                <input
                  id="course-q-topic"
                  type="text"
                  list="teacher-course-topic-options"
                  value={form.topic}
                  onChange={(event) => setField('topic', event.target.value)}
                  maxLength={80}
                  required
                  disabled={submitting}
                  placeholder="Pick a course topic or type one"
                />
                <span className="form-hint">
                  Choose from the course topics or enter a new topic.
                </span>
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

            <fieldset className="mcq-options-fieldset">
              <legend>Options (choose one correct answer)</legend>
              <div className="mcq-option-editor-list">
                {form.options.map((option, index) => (
                  <div className="mcq-option-editor" key={OPTION_LABELS[index]}>
                    <label className="mcq-correct-radio">
                      <input
                        type="radio"
                        name="course-correct-option"
                        checked={form.correctOptionIndex === index}
                        onChange={() => setField('correctOptionIndex', index)}
                        disabled={submitting}
                      />
                      <span>Correct</span>
                    </label>
                    <label
                      className="mcq-option-input-label"
                      htmlFor={`course-q-option-${index}`}
                    >
                      Option {OPTION_LABELS[index]}
                    </label>
                    <input
                      id={`course-q-option-${index}`}
                      type="text"
                      value={option}
                      onChange={(event) => setOption(index, event.target.value)}
                      maxLength={1000}
                      required
                      disabled={submitting}
                      placeholder={`Enter option ${OPTION_LABELS[index]}`}
                    />
                  </div>
                ))}
              </div>
              <span className="form-hint">
                Four different options are required. Select the radio button next
                to the one correct answer.
              </span>
            </fieldset>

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
                type="button"
                className="button button-secondary"
                onClick={closeQuestionModal}
                disabled={submitting}
              >
                Cancel
              </button>
              <button
                type="submit"
                className="button button-primary"
                disabled={submitting}
              >
                {submitting ? 'Creating…' : 'Add question to course'}
              </button>
            </div>
          </form>
          </div>
        </div>
      )}
    </div>
  )
}

export default TeacherCourseDetail
