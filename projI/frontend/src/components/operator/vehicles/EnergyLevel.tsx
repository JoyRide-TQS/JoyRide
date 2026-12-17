/** The telemetry's last energy level, as a bar; orange below a quarter. */
export function EnergyLevel({ level }: { level: number | null }) {
  if (level === null) return <span className="text-gray-500">No data</span>
  const percent = Math.max(0, Math.min(100, Math.round(level)))
  const low = percent < 25
  return (
    <div className="flex items-center gap-2">
      <div
        role="meter"
        aria-label="Energy level"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        className="h-1.5 w-20 bg-gray-100"
      >
        <div className={`h-full ${low ? 'bg-brand-orange' : 'bg-brand-navy'}`} style={{ width: `${percent}%` }} />
      </div>
      <span className={low ? 'font-medium text-brand-orange-dark' : 'text-gray-600'}>{percent}%</span>
    </div>
  )
}
