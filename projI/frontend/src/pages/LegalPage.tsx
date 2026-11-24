/**
 * Page for a legal text (terms and conditions, privacy policy). The texts are not written yet, so it only says so;
 * the real text must come from the team, not be made up.
 */
export function LegalPage({ title }: { title: string }) {
  return (
    <section className="mx-auto max-w-3xl px-6 py-16">
      <p className="font-semibold text-brand-orange">Legal</p>
      <h1 className="mt-2 text-4xl leading-tight font-bold text-brand-navy">{title}</h1>
      <p className="mt-6 text-gray-600">This page is being written and will be published here soon.</p>
    </section>
  )
}
