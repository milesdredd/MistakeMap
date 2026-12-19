import { useEffect, useRef, useState } from 'react'
import Markdown from './Markdown'
import { assignMyCourse } from './api/client'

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

function CourseMeta({ course }) {
  if (
    !course.duration &&
    !course.startTiming &&
    !course.classTiming &&
    !course.examDetails
  ) {
    return null
  }
  return (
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
  )
}

function StudentProfile({
  profile,
  status,
  error,
  onRetry,
  onUnauthorized,
  onProfileChange,
  onGoDashboard,
  onOpenCourse,
}) {
  const [chooserOpen, setChooserOpen] = useState(false)
  const [savingCourseId, setSavingCourseId] = useState(null)
  const [saveError, setSaveError] = useState(null)
  const [notice, setNotice] = useState('')
  const activeRef = useRef(true)

  useEffect(() => {
    activeRef.current = true
    return () => {
      activeRef.current = false
    }
  }, [])

  async function handleSelectCourse(courseId) {
    if (savingCourseId != null) {
      return
    }
    setSavingCourseId(courseId)
    setSaveError(null)
    setNotice('')
    try {
      const updated = await assignMyCourse(courseId)
      if (!activeRef.current) {
        return
      }
      setNotice(
        `You are now subscribed to ${updated.currentCourse?.name || 'the selected course'}.`,
      )
      setChooserOpen(false)
      setSavingCourseId(null)
      onProfileChange(updated)
    } catch (requestError) {
      if (!activeRef.current) {
        return
      }
      if (requestError?.status === 401) {
        onUnauthorized()
        return
      }
      setSaveError(requestError)
      setSavingCourseId(null)
    }
  }

  const courses = profile?.availableCourses || []
  const currentCourse = profile?.currentCourse || null

  return (
    <section className="card profile-card" aria-labelledby="student-profile-title">
      <div className="card-heading">
        <div>
          <p className="eyebrow">Student profile</p>
          <h2 id="student-profile-title">
            {profile ? profile.displayName : 'Your profile'}
          </h2>
        </div>
        {profile && <span className="count-chip">@{profile.username}</span>}
      </div>

      {status === 'loading' && !profile && (
        <div className="state-block state-loading state-compact" role="status">
          <span className="spinner" aria-hidden="true" />
          Loading your profile…
        </div>
      )}

      {status === 'error' && (
        <div className="state-block state-error state-compact" role="alert">
          <strong>Could not load your profile.</strong>
          <p>{messageFor(error, 'Please try again.')}</p>
          <button
            type="button"
            className="button button-small button-secondary"
            onClick={onRetry}
          >
            Retry
          </button>
        </div>
      )}

      {profile && (
        <>
          <div className="profile-current-course">
            <div>
              <p className="eyebrow">Subscribed course</p>
              {currentCourse ? (
                <>
                  <button
                    type="button"
                    className="course-link"
                    onClick={onOpenCourse}
                  >
                    <strong>{currentCourse.name}</strong>
                  </button>
                  <p className="form-hint">
                    Exam: {currentCourse.exam}
                    {currentCourse.description
                      ? ` · ${currentCourse.description}`
                      : ''}
                  </p>
                  <CourseMeta course={currentCourse} />
                  {Array.isArray(currentCourse.topics) &&
                    currentCourse.topics.length > 0 && (
                      <div className="topic-chip-list">
                        {currentCourse.topics.map((topic) => (
                          <span
                            className="meta-tag meta-tag-accent"
                            key={topic}
                          >
                            {topic}
                          </span>
                        ))}
                      </div>
                    )}
                  {currentCourse.detailsMarkdown && (
                    <Markdown source={currentCourse.detailsMarkdown} />
                  )}
                </>
              ) : (
                <strong>No course selected yet</strong>
              )}
            </div>
          </div>

          {notice && (
            <div className="banner banner-info" role="status">
              {notice}
              {currentCourse && (
                <button
                  type="button"
                  className="button button-small button-secondary"
                  onClick={onGoDashboard}
                  style={{ marginLeft: '0.75rem' }}
                >
                  Go to dashboard
                </button>
              )}
            </div>
          )}

          {saveError && (
            <div className="form-error" role="alert">
              <p>{messageFor(saveError, 'Could not update your course.')}</p>
            </div>
          )}

          {courses.length === 0 ? (
            <p className="form-hint">
              No courses have been created by teachers yet. Ask your teacher to
              create a course, then choose it here.
            </p>
          ) : !currentCourse ? (
            <div className="profile-chooser">
              <button
                type="button"
                className="button button-primary"
                onClick={() => setChooserOpen((open) => !open)}
                aria-expanded={chooserOpen}
              >
                {chooserOpen ? 'Hide available courses' : 'Choose a course'}
              </button>
            </div>
          ) : (
            <div className="profile-chooser">
              <button
                type="button"
                className="button button-secondary"
                onClick={() => setChooserOpen((open) => !open)}
                aria-expanded={chooserOpen}
              >
                {chooserOpen ? 'Hide available courses' : 'Change course'}
              </button>
            </div>
          )}

          {chooserOpen && courses.length > 0 && (
            <ul className="course-choice-list">
              {courses.map((course) => {
                const isCurrent = currentCourse?.id === course.id
                return (
                  <li className="course-choice" key={course.id}>
                    <div className="course-choice-heading">
                      <div>
                        <strong>{course.name}</strong>
                        <div className="meta-tags">
                          <span className="meta-tag">{course.exam}</span>
                          <span className="meta-tag">
                            {course.subscribedStudentCount} subscribed
                          </span>
                          {isCurrent && (
                            <span className="meta-tag meta-tag-accent">
                              Current course
                            </span>
                          )}
                        </div>
                      </div>
                      <button
                        type="button"
                        className={`button button-small ${
                          isCurrent ? 'button-secondary' : 'button-primary'
                        }`}
                        onClick={() => handleSelectCourse(course.id)}
                        disabled={savingCourseId != null || isCurrent}
                      >
                        {isCurrent
                          ? 'Selected'
                          : savingCourseId === course.id
                            ? 'Selecting…'
                            : 'Select course'}
                      </button>
                    </div>
                    {course.description && (
                      <p className="form-hint">{course.description}</p>
                    )}
                    <CourseMeta course={course} />
                    {Array.isArray(course.topics) &&
                      course.topics.length > 0 && (
                        <div className="topic-chip-list">
                          {course.topics.map((topic) => (
                            <span
                              className="meta-tag meta-tag-accent"
                              key={topic}
                            >
                              {topic}
                            </span>
                          ))}
                        </div>
                      )}
                    {course.detailsMarkdown && (
                      <Markdown source={course.detailsMarkdown} />
                    )}
                  </li>
                )
              })}
            </ul>
          )}

          <p className="form-hint">
            You stay in one course at a time; adaptive practice is scoped to the
            exam of your subscribed course.
          </p>
        </>
      )}
    </section>
  )
}

export default StudentProfile
