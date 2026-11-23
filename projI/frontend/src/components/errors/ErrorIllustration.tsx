import type { ReactNode } from 'react'

/** What went wrong, as a picture: a road whose end shows it. */
export type ErrorScene = 'lost' | 'blocked' | 'broken' | 'offline'

/**
 * A small vehicle on a road with a yellow centre line, drawn in the logo's colours. At the end of the road: a map pin
 * with a question mark (lost, 404), a barrier (blocked, 403), a warning sign (broken, 500) or a signal that can't
 * get through (offline). Only the 404 pin stays still. Decorative only: the page's text says the same.
 */
export function ErrorIllustration({ scene }: { scene: ErrorScene }) {
  return (
    <svg viewBox="0 0 320 200" className="h-auto w-full max-w-md" aria-hidden="true">
      {/* Ground and road */}
      <ellipse cx="160" cy="168" rx="150" ry="18" className="fill-brand-yellow/20" />
      <path d="M10 160 C 90 160, 120 120, 200 120 S 290 110, 300 110" className="stroke-brand-navy" strokeWidth="22" fill="none" strokeLinecap="round" />
      <path d="M10 160 C 90 160, 120 120, 200 120 S 290 110, 300 110" className="stroke-brand-yellow" strokeWidth="3" fill="none" strokeDasharray="12 10" strokeLinecap="round" />

      {/* The vehicle (the VehicleIcon shape), stopped on the road */}
      <g transform="translate(46 112) scale(2.4)" className="stroke-brand-navy" fill="none" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round">
        <path d="M4 16V9.5L6.5 6h11L20 9.5V16H4Z" className="fill-brand-orange" />
        <path d="M4 11h16" />
        <circle cx="7.5" cy="17.5" r="1.8" className="fill-white" />
        <circle cx="16.5" cy="17.5" r="1.8" className="fill-white" />
      </g>

      {/* The 404 pin stays still; the other scenes float gently */}
      <g className={scene === 'lost' ? undefined : 'motion-safe:animate-[error-float_3s_ease-in-out_infinite]'}>
        {SCENES[scene]}
      </g>
    </svg>
  )
}

const SCENES: Record<ErrorScene, ReactNode> = {
  lost: (
    <g transform="translate(250 30)">
      <path d="M24 72s-22-20-22-38a22 22 0 0 1 44 0c0 18-22 38-22 38Z" className="fill-brand-orange stroke-brand-navy" strokeWidth="3" />
      <text x="24" y="44" textAnchor="middle" className="fill-brand-navy text-[26px] font-bold">?</text>
    </g>
  ),
  blocked: (
    <g transform="translate(232 58)" strokeWidth="3" className="stroke-brand-navy">
      <path d="M8 10v52M70 10v52" />
      <rect x="0" y="14" width="78" height="16" className="fill-white" />
      <path d="M10 14l-8 16M30 14l-8 16M50 14l-8 16M70 14l-8 16" className="stroke-brand-orange" strokeWidth="6" />
      <rect x="0" y="14" width="78" height="16" fill="none" />
    </g>
  ),
  broken: (
    <g transform="translate(240 28)" className="stroke-brand-navy" strokeWidth="3" strokeLinejoin="round">
      <path d="M30 58v20" />
      <path d="M30 2 58 54H2Z" className="fill-brand-yellow" />
      <path d="M30 20v18" strokeLinecap="round" strokeWidth="4" />
      <circle cx="30" cy="46" r="2.5" className="fill-brand-navy" />
    </g>
  ),
  offline: (
    <g transform="translate(244 8)" className="stroke-brand-navy" fill="none" strokeWidth="4" strokeLinecap="round">
      <path d="M6 30a44 44 0 0 1 60 0" className="stroke-brand-navy/30" />
      <path d="M16 42a30 30 0 0 1 40 0" className="stroke-brand-navy/30" />
      <path d="M26 54a15 15 0 0 1 20 0" />
      <circle cx="36" cy="64" r="3" className="fill-brand-navy" />
      <path d="M8 8l56 64" className="stroke-brand-orange" strokeWidth="5" />
    </g>
  ),
}
