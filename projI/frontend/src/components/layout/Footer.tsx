import { Link } from '@tanstack/react-router'
import logo from '../../assets/JoyRide-logo.svg'

const columnClass = 'space-y-4'
const linkClass = 'text-sm font-medium tracking-wide text-brand-navy uppercase hover:text-brand-orange'
const headingClass = 'text-xs font-semibold tracking-widest text-brand-orange uppercase'

/**
 * Footer of every page: a navy wave (with a yellow line) that continues the navy companies section of the home
 * page into the white footer, then the logo, links, legal pages and the copyright.
 */
export function Footer() {
  return (
    <footer className="mt-auto bg-white">
      <svg aria-hidden="true" viewBox="0 0 1440 140" preserveAspectRatio="none" className="block h-20 w-full sm:h-28">
        {/* Same wave as the navy one, a little lower, so a yellow line shows along its edge */}
        <path
          className="fill-brand-yellow"
          d="M0,0 H1440 V58 C1300,78 1100,128 880,118 C620,106 420,48 220,58 C120,63 50,78 0,88 Z"
        />
        <path
          className="fill-brand-navy"
          d="M0,0 H1440 V42 C1300,62 1100,112 880,102 C620,90 420,32 220,42 C120,47 50,62 0,72 Z"
        />
      </svg>

      <div className="mx-auto grid max-w-[100rem] gap-12 px-6 pt-8 pb-12 md:grid-cols-[2fr_1fr_1fr] lg:px-16">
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
