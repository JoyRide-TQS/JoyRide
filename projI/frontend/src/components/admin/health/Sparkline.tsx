import { percentile95 } from '../../../utils/healthFormat'

const WIDTH = 160
const HEIGHT = 32
const PAD = 3
/** The scale never stops below this: at a few milliseconds, a jitter of 1 ms would look like a crisis. */
const MIN_TOP_MS = 10

/**
 * How one component's response time went over the window (SCRUM-46): one 2px line on its own scale, so a fast
 * component is as readable as a slow one. The scale stops just above the 95th percentile, so one spike (e.g. while the
 * containers start) does not flatten the rest; points above it are drawn at the top with a mark. The scale is at least
 * 10 ms, so a component that is always fast draws a calm line. The line breaks where the component did not answer.
 * Only seen: the numbers beside it say the same (the parent shows them).
 */
export function Sparkline({ values }: { values: (number | null)[] }) {
  const known = values.filter((value): value is number => value !== null)
  if (known.length === 0) {
    return <svg width={WIDTH} height={HEIGHT} aria-hidden="true" className="shrink-0" />
  }
  const top = Math.max(MIN_TOP_MS, percentile95(known) * 1.25)
  const x = (index: number) => PAD + (index / Math.max(1, values.length - 1)) * (WIDTH - 2 * PAD)
  const y = (value: number) => PAD + (1 - Math.min(value, top) / top) * (HEIGHT - 2 * PAD)

  let path = ''
  let drawing = false
  values.forEach((value, index) => {
    if (value === null) {
      drawing = false
      return
    }
    path += `${drawing ? 'L' : 'M'}${x(index).toFixed(1)},${y(value).toFixed(1)}`
    drawing = true
  })
  const lone = values.flatMap((value, index) =>
    value !== null && values[index - 1] == null && values[index + 1] == null ? [index] : [],
  )
  const clipped = values.flatMap((value, index) => (value !== null && value > top ? [index] : []))

  return (
    <svg width={WIDTH} height={HEIGHT} aria-hidden="true" className="shrink-0 overflow-visible">
      <line x1={PAD} x2={WIDTH - PAD} y1={HEIGHT - PAD} y2={HEIGHT - PAD} stroke="#e5e7eb" />
      <path d={path} fill="none" stroke="#16243f" strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
      {/* A point with no neighbour would be invisible as a line */}
      {lone.map((index) => (
        <circle key={`p${index}`} cx={x(index)} cy={y(values[index]!)} r={2} fill="#16243f" />
      ))}
      {/* Above the scale: cut at the top, marked */}
      {clipped.map((index) => (
        <path key={`c${index}`} d={`M${x(index) - 3},${PAD + 3}L${x(index)},${PAD - 1}L${x(index) + 3},${PAD + 3}Z`} fill="#f59e1b" />
      ))}
    </svg>
  )
}
