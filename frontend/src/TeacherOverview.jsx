import { useCallback, useEffect, useRef, useState } from 'react'
import { getTeacherStudents, listTeacherCourses } from './api/client'
import {
  formatCourseDateTime,
  formatDurationMs,
  getCourseProgress,
} from './courseTime'

function messageFor(error, fallback) {
  return error && typeof error.message === 'string' && error.message.trim()
    ? error.message
    : fallback
}

function sortStudents(students) {
  return [...students].sort((first, second) => {
    const byPercentage =
      (second.percentage ?? 0) - (first.percentage ?? 0)
    if (byPercentage !== 0) {
      return byPercentage
    }
    const byAccuracy =
      (second.accuracyPercent ?? 0) - (first.accuracyPercent ?? 0)
    if (byAccuracy !== 0) {
      return byAccuracy
    }
    const byMarks = (second.marks ?? 0) - (first.marks ?? 0)
    if (byMarks !== 0) {
      return byMarks
    }
    return String(first.username || '').localeCompare(
      String(second.username || ''),
      undefined,
      { sensitivity: 'base' },
    )
  })
}

function StudentTable({ students, startRank = 1 }) {
  return (
    <div className="course-students-table-wrap">
      <table className="course-students-table">
        <thead>
          <tr>
            <th scope="col">#</th>
            <th scope="col">Student</th>
            <th scope="col">Accuracy</th>
            <th scope="col">Marks</th>
            <th scope="col">Confidence</th>
          </tr>
        </thead>
        <tbody>
          {students.map((student, index) => (
            <tr key={student.studentId}>
              <td className="course-student-rank">{startRank + index}</td>
              <td>
                <strong>{student.displayName || student.username}</strong>
                <span className="form-hint"> @{student.username}</span>
              </td>
              <td>{student.accuracyPercent}%</td>
              <td>{student.marks}</td>
              <td>
                {student.totalAttempts === 0
                  ? '—'
                  : `${student.averageConfidence} / 5`}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function CourseOverviewCard({ course, students, onOpenCourse }) {
  const progress = getCourseProgress(course)
  const ranked = sortStudents(students)
  const topStudents = ranked.slice(0, 3)
  const remainingStudents = ranked.slice(3)
  const topics = Array.isArray(course.topics) ? course.topics : []

  return (
    <article className="card course-overview-card">
      <div className="card-heading">
        <div>
          <p className="eyebrow">Course</p>
          <h2>
            <button
              type="button"
              className="course-link"
              onClick={() => onOpenCourse(course)}
            >
              {course.name}
            </button>
          </h2>
        </div>
        <div className="course-heading-actions">
          <span className="count-chip">{course.exam}</span>
          <span className="meta-tag">
            {course.subscribedStudentCount} subscribed
          </span>
          <button
            type="button"
            className="button button-small button-primary"
            onClick={() => onOpenCourse(course)}
          >
            Open course
          </button>
        </div>
      </div>

      {course.description && <p className="form-hint">{course.description}</p>}

      {topics.length > 0 && (
        <div className="topic-chip-list">
          {topics.map((topic) => (
            <span className="meta-tag meta-tag-accent" key={topic}>
              {topic}
            </span>
          ))}
        </div>
      )}

      <div className="course-overview-progress">
        {progress.hasSchedule ? (
          <>
            <div className="progress-metric-grid">
              <div className="perf-metric">
                <span className="perf-metric-label">Completed</span>
                <strong>{progress.completedPercent.toFixed(1)}%</strong>
                <span className="form-hint">
                  {formatDurationMs(progress.completedMs)} of{' '}
                  {formatDurationMs(progress.totalMs)}
                </span>
              </div>
              <div className="perf-metric">
                <span className="perf-metric-label">Time remaining</span>
                <strong>{formatDurationMs(progress.remainingMs)}</strong>
                <span className="form-hint">
                  {progress.state === 'upcoming'
                    ? `Starts ${formatCourseDateTime(course.startTiming)}`
                    : progress.state === 'completed'
                      ? 'Course window ended'
                      : `${progress.remainingPercent.toFixed(1)}% of course time left`}
                </span>
              </div>
            </div>
            <div
              className="course-progress-track"
              role="img"
              aria-label={`Course ${progress.completedPercent.toFixed(1)}% complete`}
            >
              <span
                className="course-progress-fill"
                style={{ width: `${progress.completedPercent}%` }}
              />
            </div>
            <p className="form-hint">
              Started {formatCourseDateTime(course.startTiming)} · Duration{' '}
              {course.duration}
            </p>
          </>
        ) : (
          <div className="state-block state-warning state-compact">
            <strong>Course schedule is not complete yet.</strong>
            <p>
              Add a start timing and duration in Edit course to calculate
              completed and remaining time.
            </p>
          </div>
        )}
      </div>

      <div className="course-overview-students">
        <div className="course-overview-subheading">
          <h3>Top 3 students</h3>
          <span className="count-chip">{ranked.length} students</span>
        </div>

        {ranked.length === 0 ? (
          <p className="form-hint">
            No students have subscribed to this course yet.
          </p>
        ) : (
          <>
            <StudentTable students={topStudents} />
            {remainingStudents.length > 0 && (
              <>
                <div className="course-students-fade" aria-hidden="true">
                  <StudentTable students={remainingStudents} startRank={4} />
                </div>
                <p className="form-hint">
                  + {remainingStudents.length} more student
                  {remainingStudents.length === 1 ? '' : 's'} subscribed
                </p>
              </>
            )}
          </>
        )}
      </div>
    </article>
  )
}

function TeacherOverview({ teacher, onUnauthorized, onOpenCourse }) {
  const [courses, setCourses] = useState([])
  const [studentsByCourse, setStudentsByCourse] = useState({})
  const [status, setStatus] = useState('loading')
  const [error, setError] = useState(null)
  const activeRef = useRef(true)

  const loadOverview = useCallback(async () => {
    setStatus('loading')
    setError(null)
    try {
      const courseResult = await listTeacherCourses()
      if (!activeRef.current) {
        return
      }
      const courseList = Array.isArray(courseResult) ? courseResult : []
      const entries = await Promise.all(
        courseList.map(async (course) => {
          try {
            const studentResult = await getTeacherStudents(course.id)
            return [
              course.id,
              Array.isArray(studentResult) ? studentResult : [],
            ]
          } catch (studentError) {
            if (studentError?.status === 401) {
              throw studentError
            }
            return [course.id, []]
          }
        }),
      )
      if (!activeRef.current) {
        return
      }
      setCourses(courseList)
      setStudentsByCourse(Object.fromEntries(entries))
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
    loadOverview()
    return () => {
      activeRef.current = false
    }
  }, [loadOverview])

  return (
    <section
      className="teacher-overview"
      aria-labelledby="teacher-overview-title"
    >
      <div className="card-heading">
        <div>
          <p className="eyebrow">Your teaching overview</p>
          <h2 id="teacher-overview-title">Courses you teach</h2>
        </div>
        <div className="course-heading-actions">
          <span className="count-chip">{courses.length} courses</span>
          <button
            type="button"
            className="button button-small button-secondary"
            onClick={loadOverview}
            disabled={status === 'loading'}
          >
            {status === 'loading' ? 'Refreshing…' : 'Refresh'}
          </button>
        </div>
      </div>
      <p className="card-note">
        Welcome, {teacher.displayName}. See each course you teach, how much time
        is completed or remaining, and the top 3 students. The rest of each
        course table fades below them.
      </p>

      {status === 'loading' && courses.length === 0 && (
        <div className="state-block state-loading state-compact" role="status">
          <span className="spinner" aria-hidden="true" />
          Loading your courses…
        </div>
      )}

      {status === 'error' && (
        <div className="state-block state-error state-compact" role="alert">
          <strong>Could not load your teaching overview.</strong>
          <p>{messageFor(error, 'Please try again.')}</p>
          <button
            type="button"
            className="button button-small button-secondary"
            onClick={loadOverview}
          >
            Retry
          </button>
        </div>
      )}

      {status === 'success' && courses.length === 0 && (
        <div className="state-block state-empty state-compact">
          <strong>No courses yet.</strong>
          <p>
            Create a course from the Courses tab. It will appear here with
            progress and top students.
          </p>
        </div>
      )}

      {courses.length > 0 && (
        <div className="teacher-overview-list">
          {courses.map((course) => (
            <CourseOverviewCard
              key={course.id}
              course={course}
              students={studentsByCourse[course.id] || []}
              onOpenCourse={onOpenCourse}
            />
          ))}
        </div>
      )}
    </section>
  )
}

export default TeacherOverview
