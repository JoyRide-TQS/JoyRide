import { CONTACT_EMAIL } from '../utils/contact'
import type { LegalText } from './legal/legalTexts'

/** Page for a legal text (terms and conditions, privacy policy): its sections, then how to reach the team. */
export function LegalPage({ text }: { text: LegalText }) {
  return (
    <article className="mx-auto max-w-3xl px-6 py-16">
      <p className="font-semibold text-brand-orange-dark">Legal</p>
      <h1 className="mt-2 text-4xl leading-tight font-bold text-brand-navy">{text.title}</h1>
      <p className="mt-2 text-sm text-gray-500">Last updated on {text.updated}</p>
      <p className="mt-6 text-gray-600">{text.intro}</p>

      {text.sections.map((section) => (
        <section key={section.heading} className="mt-10">
          <h2 className="text-2xl font-bold text-brand-navy">{section.heading}</h2>
          {section.paragraphs?.map((paragraph) => (
            <p key={paragraph} className="mt-3 text-gray-600">
              {paragraph}
            </p>
          ))}
          {section.items && (
            <ul className="mt-3 list-disc space-y-2 pl-5 text-gray-600 marker:text-brand-orange">
              {section.items.map((item) => (
                <li key={item}>{item}</li>
              ))}
            </ul>
          )}
        </section>
      ))}

      <section className="mt-10">
        <h2 className="text-2xl font-bold text-brand-navy">Contact</h2>
        <p className="mt-3 text-gray-600">
          Questions about this page or about your data? Write to the JoyRide team at{' '}
          <a href={`mailto:${CONTACT_EMAIL}`} className="font-medium text-brand-navy underline">
            {CONTACT_EMAIL}
          </a>
          .
        </p>
      </section>
    </article>
  )
}
