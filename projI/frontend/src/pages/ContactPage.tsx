import { useState, type FormEvent } from 'react'
import { CONTACT_EMAIL } from '../utils/contact'
import { largePrimaryButton } from '../components/shared/ui'

/** How a company joins JoyRide (Product Specification, scenario 5). */
const STEPS = [
  'Send us your company details with this form.',
  'The JoyRide team registers your company and its operators.',
  'Your operators log in and set up the hubs and the fleet.',
]

const inputClass =
  'mt-1 block w-full border border-gray-300 bg-white px-3 py-2 ' +
  'focus:border-brand-navy focus:ring-2 focus:ring-brand-navy/20 focus:outline-none'
const labelClass = 'block text-sm font-medium text-gray-700'

/**
 * Contact form for companies that want to join. There is no backend for it yet: sending opens the user's email
 * app with a message to the JoyRide team, already filled in with the form's answers. Nothing is stored.
 */
export function ContactPage() {
  const [sent, setSent] = useState(false)

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = new FormData(event.currentTarget)
    const field = (name: string) => String(form.get(name) ?? '').trim()

    const subject = `Joining JoyRide: ${field('company')}`
    const body = [
      `Company: ${field('company')}`,
      `Contact person: ${field('name')}`,
      `Email: ${field('email')}`,
      `Phone: ${field('phone') || '-'}`,
      '',
      field('message'),
    ].join('\n')

    window.location.href =
      `mailto:${CONTACT_EMAIL}?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}`
    setSent(true)
  }

  return (
    <section className="mx-auto grid max-w-[100rem] gap-12 px-6 py-16 lg:grid-cols-[2fr_3fr] lg:px-16">
      <div>
        <p className="font-semibold text-brand-orange-dark">For companies</p>
        <h1 className="mt-2 text-4xl leading-tight font-bold text-brand-navy">Join JoyRide</h1>
        <p className="mt-5 max-w-lg text-gray-600">
          Companies do not sign up by themselves: the JoyRide team creates your company's accounts first.
        </p>
        <ol className="mt-8 space-y-4">
          {STEPS.map((step, index) => (
            <li key={step} className="flex gap-4">
              <span
                aria-hidden="true"
                className="flex h-8 w-8 shrink-0 -skew-x-12 items-center justify-center bg-brand-orange font-semibold text-brand-navy"
              >
                <span className="skew-x-12">{index + 1}</span>
              </span>
              <span className="pt-1 text-gray-700">{step}</span>
            </li>
          ))}
        </ol>
        <p className="mt-8 text-sm text-gray-500">
          You can also write to us at{' '}
          <a href={`mailto:${CONTACT_EMAIL}`} className="font-medium text-brand-navy underline">
            {CONTACT_EMAIL}
          </a>
          .
        </p>
      </div>

      <form onSubmit={handleSubmit} className="space-y-5 border border-gray-200 bg-white p-6 shadow-sm sm:p-8">
        <div className="grid gap-5 sm:grid-cols-2">
          <div>
            <label htmlFor="company" className={labelClass}>
              Company name
            </label>
            <input id="company" name="company" required autoComplete="organization" className={inputClass} />
          </div>
          <div>
            <label htmlFor="name" className={labelClass}>
              Your name
            </label>
            <input id="name" name="name" required autoComplete="name" className={inputClass} />
          </div>
          <div>
            <label htmlFor="email" className={labelClass}>
              Email
            </label>
            <input id="email" name="email" type="email" required autoComplete="email" className={inputClass} />
          </div>
          <div>
            <label htmlFor="phone" className={labelClass}>
              Phone <span className="font-normal text-gray-500">(optional)</span>
            </label>
            <input id="phone" name="phone" type="tel" autoComplete="tel" className={inputClass} />
          </div>
        </div>
        <div>
          <label htmlFor="message" className={labelClass}>
            Tell us about your company
          </label>
          <textarea
            id="message"
            name="message"
            required
            rows={6}
            placeholder="Which tourist services you offer, your vehicles and hubs, and how many operators need access."
            className={inputClass}
          />
        </div>

        <button
          type="submit"
          className={largePrimaryButton}
        >
          Send message
        </button>

        {sent && (
          <p role="status" className="text-sm text-gray-600">
            Your email app should open with the message ready to send. If it did not, write to{' '}
            <a href={`mailto:${CONTACT_EMAIL}`} className="font-medium text-brand-navy underline">
              {CONTACT_EMAIL}
            </a>
            .
          </p>
        )}
      </form>
    </section>
  )
}
