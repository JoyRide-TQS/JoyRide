import { Link } from '@tanstack/react-router'
import logo from '../../assets/JoyRide-logo.svg'

const columnClass = 'space-y-4'
const linkClass = 'text-sm font-medium tracking-wide text-brand-navy uppercase hover:text-brand-orange-dark'
const headingClass = 'text-xs font-semibold tracking-widest text-brand-orange-dark uppercase'

/**
 * Footer of every page: the logo, links, legal pages and the copyright, on white. On the home page, the wave at the
 * bottom of the companies section leads into it (and covers its top line).
 */
export function Footer() {
  return (
    <footer className="mt-auto border-t border-gray-200 bg-white">
      <div className="mx-auto grid max-w-[100rem] gap-12 px-6 pt-12 pb-12 md:grid-cols-[2fr_1fr_1fr] lg:px-16">
        <div className="space-y-8">
          <Link to="/" className="inline-block">
            <img src={logo} alt="JoyRide" className="h-10 w-auto" />
          </Link>
          <div>
            <Link
              to="/contact"
              className="clip-corners inline-block border-2 border-brand-navy px-10 py-3 text-sm font-semibold tracking-wide text-brand-navy uppercase hover:bg-brand-navy hover:text-white"
            >
              Contact us
            </Link>
          </div>
        </div>

        <nav aria-label="Footer" className={columnClass}>
          <p className={headingClass}>JoyRide</p>
          <ul className="space-y-4">
            <li>
              <Link to="/" className={linkClass}>
                Home
              </Link>
            </li>
            <li>
              <Link to="/" hash="companies" className={linkClass}>
                For companies
              </Link>
            </li>
            <li>
              <Link to="/contact" className={linkClass}>
                Contact
              </Link>
            </li>
          </ul>
        </nav>

        <nav aria-label="Legal" className={columnClass}>
          <p className={headingClass}>Legal</p>
          <ul className="space-y-4">
            <li>
              <Link to="/terms" className={linkClass}>
                Terms and conditions
              </Link>
            </li>
            <li>
              <Link to="/privacy" className={linkClass}>
                Privacy policy
              </Link>
            </li>
          </ul>
        </nav>
      </div>

      <div className="border-t border-gray-200">
        <p className="mx-auto max-w-[100rem] px-6 py-5 text-xs text-gray-500 lg:px-16">
          © {new Date().getFullYear()} JoyRide
        </p>
      </div>
    </footer>
  )
}
