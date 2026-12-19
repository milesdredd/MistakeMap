import { useEffect, useState } from 'react'

const REQUIRED_QUALIFYING_ATTEMPTS = 2
const DONUT_RADIUS = 54
const DONUT_STROKE = 16

function prefersReducedMotion() {
  return (
    typeof window !== 'undefined' &&
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  )
}

function useAnimationFraction(duration, resetKey) {
  const [progress, setProgress] = useState(0)

  useEffect(() => {
    if (prefersReducedMotion()) {
      setProgress(1)
      return undefined
    }
    let frame = null
    let startTime = null
    setProgress(0)
    const step = (timestamp) => {
      if (startTime == null) {
        startTime = timestamp
      }
      const raw = Math.min(1, (timestamp - startTime) / duration)
      const eased = 1 - Math.pow(1 - raw, 3)
      setProgress(eased)
      if (raw < 1) {
        frame = window.requestAnimationFrame(step)
      }
    }
    frame = window.requestAnimationFrame(step)
    return () => {
      if (frame != null) {
        window.cancelAnimationFrame(frame)
      }
    }
  }, [duration, resetKey])

  return progress
}

function DonutChart({ correct, incorrect, accuracyPercent, progress }) {
  const total = correct + incorrect
  const correctPct = total === 0 ? 0 : (correct / total) * 100
  const incorrectPct = total === 0 ? 0 : 100 - correctPct
  const currentCorrect = correctPct * progress
  const currentIncorrect = incorrectPct * progress
  const displayPercent = Math.round((accuracyPercent || 0) * progress)

  return (
    <div className="donut-wrap">
      <svg
        className="donut-chart"
        viewBox="0 0 140 140"
        role="img"
        aria-label={`${correct} correct and ${incorrect} incorrect attempts`}
      >
        <circle
          className="donut-track"
          cx="70"
          cy="70"
          r={DONUT_RADIUS}
          fill="none"
          strokeWidth={DONUT_STROKE}
        />
        {total > 0 && currentCorrect > 0 && (
          <circle
            className="donut-segment donut-correct"
            cx="70"
            cy="70"
            r={DONUT_RADIUS}
            fill="none"
            strokeWidth={DONUT_STROKE}
            pathLength="100"
            strokeDasharray={`${currentCorrect} 100`}
            transform="rotate(-90 70 70)"
          />
        )}
        {total > 0 && currentIncorrect > 0 && (
          <circle
            className="donut-segment donut-incorrect"
            cx="70"
            cy="70"
            r={DONUT_RADIUS}
            fill="none"
            strokeWidth={DONUT_STROKE}
            pathLength="100"
            strokeDasharray={`${currentIncorrect} 100`}
            transform={`rotate(${-90 + currentCorrect * 3.6} 70 70)`}
          />
        )}
        <text x="70" y="66" textAnchor="middle" className="donut-value">
          {displayPercent}%
        </text>
        <text x="70" y="84" textAnchor="middle" className="donut-caption">
          accuracy
        </text>
      </svg>
      <ul className="chart-legend">
        <li>
          <span className="legend-dot legend-dot-correct" aria-hidden="true" />
          Correct <strong>{correct}</strong>
        </li>
        <li>
          <span className="legend-dot legend-dot-incorrect" aria-hidden="true" />
          Incorrect <strong>{incorrect}</strong>
        </li>
      </ul>
    </div>
  )
}

function HorizontalBars({ items, maxValue, progress, emptyMessage }) {
  if (!items || items.length === 0) {
    return <p className="form-hint">{emptyMessage}</p>
  }
  const safeMax = Math.max(1, maxValue)
  return (
    <ul className="bar-list">
      {items.map((item) => {
        const width = Math.min(100, (item.value / safeMax) * 100) * progress
        return (
          <li className="bar-row" key={item.key}>
            <div className="bar-row-heading">
              <span className="bar-label">{item.label}</span>
              <strong className="bar-value">
                {item.value}
                {item.suffix ? ` ${item.suffix}` : ''}
              </strong>
            </div>
            <div
              className="bar-track"
              role="img"
              aria-label={`${item.label}: ${item.value}`}
            >
              <span
                className={`bar-fill ${item.tone ? `bar-fill-${item.tone}` : ''}`}
                style={{ width: `${width}%` }}
              />
            </div>
            {item.hint && <span className="form-hint">{item.hint}</span>}
          </li>
        )
      })}
    </ul>
  )
}

function PerformanceCharts({ performance, resetKey }) {
  const progress = useAnimationFraction(800, resetKey)
  const misconceptions = performance?.misconceptions || []
  const correct = performance?.correctAttempts || 0
  const incorrect = performance?.incorrectAttempts || 0

  const confirmedBars = misconceptions.map((item) => ({
    key: `confirmed-${item.misconceptionKey}`,
    label: item.label,
    value: item.confirmedCount,
    tone: 'accent',
    suffix: item.confirmedCount === 1 ? 'time' : 'times',
  }))

  const masteryBars = misconceptions.map((item) => ({
    key: `mastery-${item.misconceptionKey}`,
    label: item.label,
    value: Math.min(
      item.qualifyingAttemptCount || 0,
      REQUIRED_QUALIFYING_ATTEMPTS,
    ),
    tone: 'green',
    suffix: `/ ${REQUIRED_QUALIFYING_ATTEMPTS}`,
    hint:
      item.masteryStatus === 'MASTERED'
        ? 'Mastered'
        : 'Goal: 2 qualifying correct attempts after confirmation.',
  }))

  const maxConfirmed = misconceptions.reduce(
    (maximum, item) => Math.max(maximum, item.confirmedCount || 0),
    1,
  )

  return (
    <div className="chart-grid">
      <section className="chart-card" aria-label="Accuracy pie chart">
        <div className="chart-heading">
          <p className="eyebrow">Pie chart</p>
          <h3>Accuracy breakdown</h3>
        </div>
        {correct + incorrect === 0 ? (
          <p className="form-hint">
            No attempts yet — the accuracy chart appears after the first
            submission.
          </p>
        ) : (
          <DonutChart
            correct={correct}
            incorrect={incorrect}
            accuracyPercent={performance?.accuracyPercent || 0}
            progress={progress}
          />
        )}
      </section>

      <section className="chart-card" aria-label="Confirmed misconceptions bar chart">
        <div className="chart-heading">
          <p className="eyebrow">Bar chart</p>
          <h3>Confirmed misconceptions</h3>
        </div>
        <HorizontalBars
          items={confirmedBars}
          maxValue={maxConfirmed}
          progress={progress}
          emptyMessage="No confirmed misconceptions yet."
        />
      </section>

      <section className="chart-card" aria-label="Mastery progress bar chart">
        <div className="chart-heading">
          <p className="eyebrow">Bar chart</p>
          <h3>Mastery progress</h3>
        </div>
        <HorizontalBars
          items={masteryBars}
          maxValue={REQUIRED_QUALIFYING_ATTEMPTS}
          progress={progress}
          emptyMessage="Mastery progress appears once a misconception is confirmed."
        />
      </section>
    </div>
  )
}

export default PerformanceCharts
