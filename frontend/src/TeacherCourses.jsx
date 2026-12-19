import { useCallback, useEffect, useRef, useState } from 'react'
import Markdown from './Markdown'
import TeacherCourseDetail from './TeacherCourseDetail'
import {
  createTeacherCourse,
  listTeacherCourses,
  updateTeacherCourse,
} from './api/client'

const EMPTY_FORM = {
  name: '',
  exam: '',
  description: '',
  duration: '',
  startTiming: '',
  classTiming: '',
  examDetails: '',
  detailsMarkdown: '',
  topics: '',
}

function messageFor(error, fallback) {
  return error && typeof error.message === 'string' && error.message.trim()
    ? error.message
    : fallback
}

function formatDateTime(value) {
  if (!value) {
    return '—'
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
  })
}

function toDateTimeLocalValue(value) {
  if (!value) {
    return ''
  }
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) {
    return ''
  }
  const pad = (part) => String(part).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(
    date.getDate(),
  )}T${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function TeacherCourses({ onUnauthorized }) {
  const [courses, setCourses] = useState([])
  const [status, setStatus] = useState('loading')
  const [error, setError] = useState(null)
  const [showForm, setShowForm] = useState(false)
  const [editingId, setEditingId] = useState(null)
  const [openCourse, setOpenCourse] = useState(null)
  const [form, setForm] = useState(EMPTY_FORM)
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState(null)
  const [notice, setNotice] = useState('')
  const activeRef = useRef(true)

  const loadCourses = useCallback(async () => {
    setStatus('loading')
    setError(null)
    try {
      const result = await listTeacherCourses()
      if (!activeRef.current) {
        return
      }
      setCourses(Array.isArray(result) ? result : [])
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
    loadCourses()
    return () => {
      activeRef.current = false
    }
  }, [loadCourses])

  function setField(field, value) {
    setForm((previous) => ({ ...previous, [field]: value }))
  }

  function openCreateForm() {
    if (showForm && editingId == null) {
      setShowForm(false)
      return
    }
    setEditingId(null)
    setForm(EMPTY_FORM)
    setSubmitError(null)
    setNotice('')
    setShowForm(true)
  }

  function openEditForm(course) {
    setEditingId(course.id)
    setForm({
      name: course.name || '',
      exam: course.exam || '',
      description: course.description || '',
      duration: course.duration || '',
      startTiming: toDateTimeLocalValue(course.startTiming),
      classTiming: course.classTiming || '',
      examDetails: course.examDetails || '',
      detailsMarkdown: course.detailsMarkdown || '',
      topics: Array.isArray(course.topics) ? course.topics.join('\n') : '',
    })
    setSubmitError(null)
    setNotice('')
    setShowForm(true)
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
      const payload = {
        ...form,
        topics: form.topics
          .split(/[\n,]+/)
          .map((topic) => topic.trim())
          .filter(Boolean),
        startTiming: form.startTiming
          ? new Date(form.startTiming).toISOString()
          : null,
      }
      const saved =
        editingId != null
          ? await updateTeacherCourse(editingId, payload)
          : await createTeacherCourse(payload)
      if (!activeRef.current) {
        return
      }
      setCourses((previous) => [
        saved,
        ...previous.filter((item) => item.id !== saved.id),
      ])
      setForm(EMPTY_FORM)
      setEditingId(null)
      setShowForm(false)
      setNotice(
        editingId != null
          ? `Course “${saved.name}” updated.`
          : `Course “${saved.name}” created. Students can now choose it from their profile.`,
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

  if (openCourse) {
    return (
      <TeacherCourseDetail
        course={openCourse}
        onBack={() => setOpenCourse(null)}
        onUnauthorized={onUnauthorized}
      />
    )
  }

  return (
    <div className="teacher-courses">
      <section className="card" aria-labelledby="create-course-title">
        <div className="card-heading">
          <div>
            <p className="eyebrow">Courses</p>
            <h2 id="create-course-title">Manage courses</h2>
          </div>
          <button
            type="button"
            className={`button ${showForm ? 'button-secondary' : 'button-primary'}`}
            onClick={openCreateForm}
            aria-expanded={showForm}
          >
            {showForm ? 'Close form' : 'New course'}
          </button>
        </div>
        <p className="card-note">
          Create a course with schedule, exam details and markdown notes.
          Students choose one course from their profile, and adaptive practice
          is scoped to that course exam.
        </p>

        {notice && (
          <div className="banner banner-info" role="status">
            {notice}
          </div>
        )}

        {showForm && (
          <form className="question-form" onSubmit={handleSubmit}>
            <div className="question-form-row">
              <div className="field">
                <label htmlFor="course-name">Course name</label>
                <input
                  id="course-name"
                  type="text"
                  value={form.name}
                  onChange={(event) => setField('name', event.target.value)}
                  maxLength={120}
                  required
                  disabled={submitting}
                  placeholder="e.g. JEE Advanced Foundation"
                />
              </div>
              <div className="field field-narrow">
                <label htmlFor="course-exam">Exam</label>
                <input
                  id="course-exam"
                  type="text"
                  value={form.exam}
                  onChange={(event) => setField('exam', event.target.value)}
                  maxLength={40}
                  required
                  disabled={submitting}
                  placeholder="e.g. JEE_ADVANCED"
                />
              </div>
            </div>

            <div className="field">
              <label htmlFor="course-description">Short description (optional)</label>
              <input
                id="course-description"
                type="text"
                value={form.description}
                onChange={(event) => setField('description', event.target.value)}
                maxLength={2000}
                disabled={submitting}
                placeholder="One-line summary shown to students."
              />
            </div>

            <div className="field">
              <label htmlFor="course-topics">Topics (optional)</label>
              <textarea
                id="course-topics"
                rows="3"
                value={form.topics}
                onChange={(event) => setField('topics', event.target.value)}
                disabled={submitting}
                placeholder={'Fractions\nProbability\nGeometry'}
              />
              <span className="form-hint">
                Add multiple topics, one per line or separated by commas.
                Students and teachers can see these topics, and teachers can
                pick them when creating questions.
              </span>
            </div>

            <div className="question-form-row">
              <div className="field">
                <label htmlFor="course-duration">Duration (optional)</label>
                <input
                  id="course-duration"
                  type="text"
                  value={form.duration}
                  onChange={(event) => setField('duration', event.target.value)}
                  maxLength={120}
                  disabled={submitting}
                  placeholder="e.g. 12 weeks or 90 days"
                />
                <span className="form-hint">
                  Used with start timing to calculate progress.
                </span>
              </div>
              <div className="field">
                <label htmlFor="course-start-timing">
                  Course start timing (optional)
                </label>
                <input
                  id="course-start-timing"
                  type="datetime-local"
                  value={form.startTiming}
                  onChange={(event) => setField('startTiming', event.target.value)}
                  disabled={submitting}
                />
                <span className="form-hint">
                  Student progress is calculated from this date/time.
                </span>
              </div>
              <div className="field">
                <label htmlFor="course-timing">Class timing (optional)</label>
                <input
                  id="course-timing"
                  type="text"
                  value={form.classTiming}
                  onChange={(event) => setField('classTiming', event.target.value)}
                  maxLength={200}
                  disabled={submitting}
                  placeholder="e.g. Mon/Wed 6:00 PM – 7:30 PM"
                />
              </div>
            </div>

            <div className="field">
              <label htmlFor="course-exam-details">Exam details (optional)</label>
              <textarea
                id="course-exam-details"
                rows="2"
                value={form.examDetails}
                onChange={(event) => setField('examDetails', event.target.value)}
                maxLength={4000}
                disabled={submitting}
                placeholder="e.g. Weekly quizzes and a final mock test."
              />
            </div>

            <div className="field">
              <label htmlFor="course-details-markdown">
                More details (Markdown)
              </label>
              <textarea
                id="course-details-markdown"
                rows="6"
                value={form.detailsMarkdown}
                onChange={(event) =>
                  setField('detailsMarkdown', event.target.value)
                }
                maxLength={20000}
                disabled={submitting}
                placeholder={'## Course plan\n\n- Weekly practice sets\n- **Mock tests** every Sunday'}
              />
              <span className="form-hint">
                Supports Markdown headings, lists, bold/italic, links and code.
                Rendered for students and teachers.
              </span>
            </div>

            {submitError && (
              <div className="form-error" role="alert">
                <p>{messageFor(submitError, 'Could not create the course.')}</p>
              </div>
            )}

            <div className="question-form-actions">
              <button
                type="submit"
                className="button button-primary"
                disabled={submitting}
              >
                {submitting
                  ? 'Saving…'
                  : editingId != null
                    ? 'Save changes'
                    : 'Create course'}
              </button>
            </div>
          </form>
        )}
      </section>

      <section className="card" aria-labelledby="course-list-title">
        <div className="card-heading">
          <div>
            <p className="eyebrow">Saved courses</p>
            <h2 id="course-list-title">Courses</h2>
          </div>
          <span className="count-chip">{courses.length} courses</span>
        </div>

        {status === 'loading' && courses.length === 0 && (
          <div className="state-block state-loading state-compact" role="status">
            <span className="spinner" aria-hidden="true" />
            Loading courses…
          </div>
        )}

        {status === 'error' && (
          <div className="state-block state-error state-compact" role="alert">
            <strong>Could not load courses.</strong>
            <p>{messageFor(error, 'Please try again.')}</p>
            <button
              type="button"
              className="button button-small button-secondary"
              onClick={loadCourses}
            >
              Retry
            </button>
          </div>
        )}

        {status === 'success' && courses.length === 0 && (
          <p className="form-hint">
            No courses created yet. Use the New course button above.
          </p>
        )}

        {courses.length > 0 && (
          <ul className="course-list">
            {courses.map((course) => (
              <li className="course-item" key={course.id}>
                <div className="course-item-heading">
                  <div>
                    <button
                      type="button"
                      className="course-link"
                      onClick={() => setOpenCourse(course)}
                    >
                      <strong>{course.name}</strong>
                    </button>
                    <div className="meta-tags">
                      <span className="meta-tag">{course.exam}</span>
                      <span className="meta-tag">
                        {course.subscribedStudentCount} subscribed
                      </span>
                      {course.duration && (
                        <span className="meta-tag">{course.duration}</span>
                      )}
                      {course.startTiming && (
                        <span className="meta-tag">
                          Starts {formatDateTime(course.startTiming)}
                        </span>
                      )}
                      {course.classTiming && (
                        <span className="meta-tag">{course.classTiming}</span>
                      )}
                    </div>
                  </div>
                  <div className="course-item-actions">
                    <span className="form-hint">
                      Created {formatDateTime(course.createdAt)}
                    </span>
                    <button
                      type="button"
                      className="button button-small button-primary"
                      onClick={() => setOpenCourse(course)}
                    >
                      Open course
                    </button>
                    <button
                      type="button"
                      className="button button-small button-secondary"
                      onClick={() => openEditForm(course)}
                    >
                      Edit course
                    </button>
                  </div>
                </div>
                {course.description && (
                  <p className="form-hint">{course.description}</p>
                )}
                {Array.isArray(course.topics) && course.topics.length > 0 && (
                  <div className="topic-chip-list">
                    {course.topics.map((topic) => (
                      <span className="meta-tag meta-tag-accent" key={topic}>
                        {topic}
                      </span>
                    ))}
                  </div>
                )}
                {course.examDetails && (
                  <p className="form-hint">
                    <strong>Exam details:</strong> {course.examDetails}
                  </p>
                )}
                {course.detailsMarkdown && (
                  <Markdown source={course.detailsMarkdown} />
                )}
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}

export default TeacherCourses
