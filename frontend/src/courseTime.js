export function parseDurationDays(value) {
  if (!value) {
    return null
  }
  const text = String(value).trim()
  const match = text.match(
    /(\d+(?:\.\d+)?)\s*(hours?|hrs?|h|days?|d|weeks?|w|months?|mo|years?|y)\b/i,
  )
  if (!match) {
    const numeric = Number(text)
    return Number.isFinite(numeric) && numeric > 0 ? numeric : null
  }
  const amount = Number(match[1])
  if (!Number.isFinite(amount) || amount <= 0) {
    return null
  }
  const unit = match[2].toLowerCase()
  if (unit.startsWith('h')) {
    return amount / 24
  }
  if (unit.startsWith('d')) {
    return amount
  }
  if (unit.startsWith('w')) {
    return amount * 7
  }
  if (unit === 'mo' || unit.startsWith('month')) {
    return amount * 30
  }
  if (unit.startsWith('m')) {
    return amount * 30
  }
  if (unit.startsWith('y')) {
    return amount * 365
  }
  return null
}

export function formatDurationMs(ms) {
  if (!Number.isFinite(ms) || ms <= 0) {
    return '0 days'
  }
  const hours = ms / 3600000
  if (hours < 24) {
    return `${hours.toFixed(1)} hours`
  }
  const days = ms / 86400000
  if (days >= 14) {
    return `${(days / 7).toFixed(1)} weeks`
  }
  return `${days.toFixed(1)} days`
}

export function formatCourseDateTime(value) {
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

export function getCourseProgress(course) {
  const durationDays = course ? parseDurationDays(course.duration) : null
  const startDate = course?.startTiming ? new Date(course.startTiming) : null
  const hasValidStart = startDate && !Number.isNaN(startDate.getTime())
  const hasSchedule = Boolean(course && hasValidStart && durationDays)

  let completedPercent = 0
  let remainingPercent = 0
  let completedMs = 0
  let remainingMs = 0
  let totalMs = 0
  let state = 'unscheduled'

  if (hasSchedule) {
    totalMs = durationDays * 86400000
    const now = Date.now()
    const startMs = startDate.getTime()
    const endMs = startMs + totalMs
    completedMs = Math.min(Math.max(now - startMs, 0), totalMs)
    remainingMs = Math.max(endMs - now, 0)
    completedPercent = (completedMs / totalMs) * 100
    remainingPercent = (remainingMs / totalMs) * 100
    state = 'in-progress'
    if (now < startMs) {
      state = 'upcoming'
    } else if (now >= endMs) {
      state = 'completed'
    }
  }

  return {
    hasSchedule,
    durationDays,
    startDate,
    completedPercent,
    remainingPercent,
    completedMs,
    remainingMs,
    totalMs,
    state,
  }
}
