import { render, screen, within } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { CONTACT_EMAIL } from '../utils/contact'
import { LegalPage } from './LegalPage'
import { PRIVACY, TERMS } from './legal/legalTexts'

describe('LegalPage', () => {
  it('shows the title, every section and the contact email', () => {
    render(<LegalPage text={TERMS} />)

    expect(screen.getByRole('heading', { level: 1, name: 'Terms and conditions' })).toBeInTheDocument()
    for (const section of TERMS.sections) {
      expect(screen.getByRole('heading', { level: 2, name: section.heading })).toBeInTheDocument()
    }
    expect(screen.getByRole('link', { name: CONTACT_EMAIL })).toHaveAttribute('href', `mailto:${CONTACT_EMAIL}`)
  })

  it('lists the refund tiers of the cancellation rules as items', () => {
    render(<LegalPage text={TERMS} />)

    const cancellations = screen.getByRole('heading', { name: 'Cancellations and refunds' }).closest('section')!
    const items = within(cancellations).getAllByRole('listitem').map((item) => item.textContent)
    expect(items).toEqual(
      expect.arrayContaining([
        '24 hours or more before the trip: full refund.',
        'From 2 hours up to 24 hours before the trip: 50% refund.',
        'Less than 2 hours before the trip: no refund.',
      ]),
    )
  })

  it('renders the privacy policy with its own title', () => {
    render(<LegalPage text={PRIVACY} />)

    expect(screen.getByRole('heading', { level: 1, name: 'Privacy policy' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 2, name: 'The data we keep' })).toBeInTheDocument()
  })
})
