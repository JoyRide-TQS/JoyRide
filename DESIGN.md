# JoyRide Design System

## Overview

JoyRide is a light-mobility fleet-as-a-service platform: tourists find and book trips, operators run their fleet, and admins manage companies and accounts. All of them share one visual language, taken from the logo.

The interface is **angular, white and navy, with warm accents**. Navy carries text and actions, orange draws the eye, yellow tints and highlights. Surfaces are flat, with thin grey borders and square corners.

**Key characteristics**
- **Square corners.** Buttons, inputs, cards, dialogs and badges have no radius.
- **Cut corners on action.** On hover and keyboard focus, buttons lose their top-left and bottom-right corners (`clip-corners`).
- **Slanted stripes.** The three stripes of the logo return in placeholders, empty states, bars and the carousel.
- **One font.** Poppins everywhere; only the logo differs.
- **Borders before shadows.** Shadows are reserved for things that float or invite a click.

The UI is built with Tailwind CSS 4, so token names below are Tailwind classes.

---

## 01 - Colour Palette

### Brand

| Token               | Hex       | Use                                                                                              |
|---------------------|-----------|--------------------------------------------------------------------------------------------------|
| `brand-navy`        | `#16243F` | Headlines, primary text, primary buttons, focus rings, dark sections                             |
| `brand-orange`      | `#F59E1B` | Highlight: bars, counts, unread dots, badges, icons, and text on navy                            |
| `brand-orange-dark` | `#B45309` | Orange text on a light background (contrast 5.0:1; `brand-orange` has only 2.1:1): eyebrows, accent words, hovered links |
| `brand-yellow`      | `#FFC83A` | Secondary accent: tints, selected and hover states, accents on navy                              |
| `white`             | `#FFFFFF` | Page and card background, text on navy                                                           |

### Brand tints

| Class                | Use                                                         |
|----------------------|-------------------------------------------------------------|
| `bg-brand-navy/85`   | Hover of the primary button                                 |
| `bg-brand-navy/40`   | Backdrop behind dialogs                                     |
| `ring-brand-navy/20` | Focus ring of inputs                                        |
| `bg-brand-navy/5`    | Admin table header                                          |
| `bg-brand-yellow/10` | Hover of admin table rows                                   |
| `bg-brand-yellow/15` | Highlighted table row                                       |
| `bg-brand-yellow/25` | Icon tiles                                                  |
| `bg-brand-yellow/30` | Selected option, "Upcoming" badge                           |
| `#2C3F66`            | Lighter navy, only for the tourist train's trip placeholder |

### Surface

| Class           | Use                                                                             |
|-----------------|---------------------------------------------------------------------------------|
| `bg-white`      | Background of the app, cards, dialogs, header and footer                        |
| `bg-gray-50`    | Hover, open filter, read-only fields, neutral notices; Keycloak page background |
| `bg-gray-100`   | Tab track, message bubble, neutral badges                                       |
| `bg-gray-200`   | Loading placeholders                                                            |
| `bg-brand-navy` | Companies section of the landing page, toasts                                   |

### Text

| Role                             | Class                                                                                 |
|----------------------------------|---------------------------------------------------------------------------------------|
| Headlines and primary text       | `text-brand-navy`                                                                     |
| Sub-headings and card titles     | `text-brand-navy`, semibold                                                           |
| Default running text             | `text-gray-600`                                                                       |
| Navigation links and form labels | `text-gray-700`                                                                       |
| Secondary text, hints, metadata  | `text-gray-500`, also for missing values ("No vehicle")                               |
| Idle icons                       | `text-gray-400`                                                                       |
| Eyebrows and accent words        | `text-brand-orange-dark`                                                              |
| On navy                          | `text-white`, `text-white/75` or `/70` for body, `text-brand-yellow` for accent words |

### Borders

| Class               | Use                                            |
|---------------------|------------------------------------------------|
| `border-gray-200`   | Cards, header, footer, section dividers        |
| `border-gray-300`   | Inputs, secondary buttons, dashed empty states |
| `border-gray-100`   | Dividers inside a card                         |
| `border-brand-navy` | Active filters, strong outlines                |

### Semantic

| Meaning                       | Background   | Border                          | Text                      |
|-------------------------------|--------------|---------------------------------|---------------------------|
| Error                         | `red-50`     | `red-300` (`red-400` on inputs) | `red-700` / `red-800`     |
| Success                       | `emerald-50` | `emerald-300`                   | `emerald-800`             |
| Confirmed (paid, check marks) | none         | none                            | `green-700` / `green-600` |
| Neutral                       | `gray-50`    | `gray-300`                      | `gray-700`                |

---

## 02 - Typography

### Font families

| Role                 | Font                           | Notes                                                                   |
|----------------------|--------------------------------|-------------------------------------------------------------------------|
| Logo                 | Lobster, regular               | Text in the logo; never typed as text                                   |
| All text on the site | Poppins                        | Weights 400, 500, 600, 700, from Google Fonts; falls back to sans-serif |
| Codes                | System monospace (`font-mono`) | Booking codes and licence numbers                                       |

### Hierarchy

| Role                              | Classes                                                              | Size       |
|-----------------------------------|----------------------------------------------------------------------|------------|
| Error code                        | `text-8xl sm:text-9xl font-bold leading-none`                        | 96 → 128px |
| Hero headline                     | `text-4xl sm:text-5xl font-bold leading-tight`                       | 36 → 48px  |
| Page title (h1)                   | `text-3xl sm:text-4xl font-bold leading-tight`                       | 30 → 36px  |
| Price, total                      | `text-3xl font-bold`                                                 | 30px       |
| Dialog title                      | `text-xl font-semibold`                                              | 20px       |
| Card title                        | `text-lg font-semibold leading-snug`                                 | 18px       |
| Body                              | `text-base`                                                          | 16px       |
| Compact body, buttons, tables     | `text-sm`                                                            | 14px       |
| Badge, hint, metadata             | `text-xs`                                                            | 12px       |
| Overline (field and group labels) | `text-xs font-semibold uppercase tracking-widest` or `tracking-wide` | 12px       |

### Principles
- **Weights:** 400 for body, 500 for buttons and links, 600 for titles, labels and badges, 700 for page titles and prices.
- **Headlines** are navy; one phrase may be orange (yellow on navy), as in "Plan your whole trip *in one ride*".
- **Page headers** pair an orange semibold eyebrow with a navy title.
- **Uppercase** only for overlines, table headers, footer links and the vehicle name on trip placeholders.
- **Sentence case** everywhere else.

---

## 03 - Button Variants

Buttons are rectangular and use `clip-corners`: an 8px cut on the top-left and bottom-right corners, animated in 150ms on hover and keyboard focus.

| Variant               | Design                                                       | Use                                         |
|-----------------------|--------------------------------------------------------------|---------------------------------------------|
| Primary               | `bg-navy / text-white / hover-navy`                          | The main action: Create, Save, Book, Log in |
| Secondary             | `border-gray-300 / bg-white / text-navy / hover-gray-50`     | Cancel, Edit, Sign up, Log out              |
| Accent                | `bg-orange / text-navy / hover-bg-yellow`                    | Call to action on navy                      |
| Outline strong        | `border-navy / uppercase / hover-bg-navy / hover-text-white` | Footer "Contact us"                         |
| Destructive (small)   | `secondary with text-red / hover-bg-red-50`                  | Deactivate, cancel booking                  |
| Filter chip, selected | `border-navy / bg-navy / text-white`                         | State filters (unselected: secondary)       |

| Size                                   | Classes                                         | In `components/shared/ui.ts`                  |
|----------------------------------------|-------------------------------------------------|-----------------------------------------------|
| Small (rows, cards)                    | `px-3 py-1.5`, `text-xs` or `text-sm`           |                                               |
| Default                                | `px-4 py-2 text-sm font-medium`                 | `primaryButton`, `secondaryButton`, `dangerButton` |
| Large (landing page, tourist pages)    | `px-5 py-2.5 font-medium`                       | `largePrimaryButton`, `largeSecondaryButton`  |
| Booking                                | `px-6 py-3.5 text-lg font-semibold`, full width | `wideButton`                                  |

- **Disabled:** lower opacity (`disabled:opacity-60`) with `cursor-not-allowed`, or `cursor-wait` while sending.
- **Pending:** the label changes, e.g. "Booking…".
- **Without the cut:** icon buttons (`p-1.5`, grey, `hover:bg-gray-100`), square steppers (44×44px) and text links.

---

## 04 - Cards and Containers

### Page containers

| Container                | Classes                                      |
|--------------------------|----------------------------------------------|
| Wide page                | `mx-auto max-w-[100rem] px-6 py-10 lg:px-16` |
| Error page               | `max-w-6xl`                                  |
| Reading and narrow pages | `max-w-3xl` or `max-w-4xl`                   |

### Header and footer
- **Header:** three columns (logo, the area's pages centred, account), bottom border `gray-200`. The logo is 40px high. The current page is semibold navy; others are grey and turn orange on hover.
- **Footer:** white, top border, logo and "Contact us", then link columns with orange overline headings and navy uppercase links.

### Cards

| Card                     | Treatment                                                                 |
|--------------------------|---------------------------------------------------------------------------|
| Base                     | `border border-gray-200 bg-white p-5`                                     |
| Clickable (trips, hubs)  | base + `hover:shadow-lg`; the title's link covers the whole card          |
| Panel (summary, booking) | base + `shadow-sm`, `p-6 sm:p-8`                                          |
| Admin table              | `border-t-4 border-t-brand-navy`, tinted header, yellow row hover         |
| Keycloak form            | `border-t-4 border-t-brand-orange p-8 shadow-md`                          |
| On navy                  | `border border-white/10 bg-white/5 p-6`, with a slanted orange bar on top |

- **Trip card:** image (4:3), departure overline, title, date and time, duration and vehicle with icons, company, then seats and price under a divider. A full trip is dimmed and greyscale.
- **Trip placeholder:** a block coloured by vehicle type with three slanted white stripes, the vehicle's icon and name. Moliceiro is navy, tuk-tuk orange, kart yellow, tourist train `#2C3F66`.
- **Tables:** bordered white box with horizontal scroll, `gray-50` header in navy uppercase, rows divided by `gray-100`, cells `px-5 py-4`.
- **Dialog:** native `<dialog>`, `max-w-md` or `max-w-2xl`, `p-6 sm:p-8`, `shadow-2xl`, navy backdrop at 40%.
- **Message card:** used for notifications, see [07 - Notifications](#07---notifications).

### Page states

| State   | Look                                                               |
|---------|--------------------------------------------------------------------|
| Loading | Grey blocks with a pulse                                           |
| Empty   | Dashed border, the three logo stripes, message and optional action |
| Error   | Red box with the reason and "Try again"                            |
| Notice  | Red or emerald bar with "Dismiss"                                  |
| Toast   | Navy, 4px orange left border, top right, closes after 5s           |

---

## 05 - Form Elements

| Element         | Treatment                                                                             |
|-----------------|---------------------------------------------------------------------------------------|
| Label           | Above the field, `text-sm font-medium text-gray-700`                                  |
| Input, select   | Full width, square, `border-gray-300 bg-white px-3 py-2`                              |
| Focus           | `border-brand-navy` + 2px `ring-brand-navy/20` (Keycloak uses `ring-brand-orange/40`) |
| Error           | `border-red-400`, message below in `text-sm text-red-700`                             |
| Hint            | `text-xs text-gray-500`, replaced by the error                                        |
| Form error      | Red box (`role="alert"`) above the buttons                                            |
| Checkbox, radio | Native, `accent-brand-navy`; choices with a description sit in bordered rows          |

### Special controls
- **Search bar:** one bordered bar of four segments with icon, overline label and value. The open segment has a slanted orange underline; its choices open in a floating panel.
- **Option list:** 48px icon tile (yellow tint; navy when selected), title and subtitle.
- **Date picker:** square days; selected is navy, hover yellow, today underlined in orange, past days grey.
- **Seat stepper:** 44px square − and + buttons around a large number.
- **Tabs:** a grey track with the selected tab raised in white; its count turns yellow.
- **Stripe card form:** navy, Poppins, `borderRadius: 0`.

### Icons
Custom line icons on a 24×24 grid, 1.8 stroke, round caps and joins, `currentColor`, usually 16 or 20px.

---

## 06 - Badges

Rectangular, `text-xs font-semibold`, `px-2.5 py-1` (`px-2 py-0.5` when compact).

### Trip availability

| Badge               | When             | Classes                           |
|---------------------|------------------|-----------------------------------|
| "Only N seats left" | 3 seats or fewer | `bg-brand-orange text-brand-navy` |
| "Full"              | No seats         | `bg-gray-800 text-white`          |

On trip cards they sit at the top left of the image (12px inset). The seats line below also turns orange.

### Vehicle state

| State          | Classes                              |
|----------------|--------------------------------------|
| Available      | `bg-emerald-100 text-emerald-800`    |
| Reserved       | `bg-brand-yellow/40 text-brand-navy` |
| In use         | `bg-brand-navy text-white`           |
| In maintenance | `bg-brand-orange text-brand-navy`    |
| Inactive       | `bg-gray-200 text-gray-700`          |
| Retired        | `bg-gray-800 text-white`             |

### Vehicle fault

Under the vehicle's state on the operator's Vehicles page, compact (`px-2 py-0.5`), with "Reported … ago" below in `text-xs text-gray-500`. The fault is only shown: the vehicle keeps its state badge.

| Severity                   | Text                       | Classes                                       |
|----------------------------|----------------------------|-----------------------------------------------|
| Critical                   | "Critical fault: <name>"   | `border border-red-300 bg-red-50 text-red-800` |
| Warning, or not known yet  | "Fault: <name>"            | `border border-brand-orange text-brand-navy`  |
| Info                       | "Fault: <name>"            | `border border-gray-300 bg-gray-50 text-gray-700` |

### Other statuses

| Badge                     | Classes                              |
|---------------------------|--------------------------------------|
| Active (company, account) | `bg-emerald-50 text-emerald-800`     |
| Deactivated               | `bg-gray-100 text-gray-600`          |
| Upcoming booking          | `bg-brand-yellow/30 text-brand-navy` |
| Under way                 | `bg-brand-orange/20 text-brand-navy` |
| Completed                 | `bg-gray-100 text-gray-700`          |
| SLA met                   | `bg-emerald-100 text-emerald-800`    |
| Overdue, SLA breached     | `bg-red-100 text-red-800`            |

### Count badge
The only pill: a 20px orange circle with a navy number over the cart and message icons (`99+` at most). It pops and the icon wiggles when the count grows.

---

## 07 - Notifications

Notifications look like **text messages**. They are the one soft, rounded part of the interface.

### Header button

| Part       | Treatment                                                                                       |
|------------|-------------------------------------------------------------------------------------------------|
| Icon       | Message icon, 24px, `text-brand-navy`, `hover:text-brand-orange-dark`                           |
| Count      | 20px circle at the top right, `bg-brand-orange text-brand-navy text-xs font-semibold`           |
| Limit      | Hidden at zero; `99+` above 99                                                                  |
| New item   | The icon wiggles (650ms) and the number pops (450ms), only when the count grows                 |
| Label      | "Notifications, N left to read"                                                                 |

### Message card

| Part    | Treatment                                                                                    |
|---------|----------------------------------------------------------------------------------------------|
| Avatar  | 40px navy circle with a white 20px icon                                                      |
| Bubble  | `bg-gray-100 rounded-2xl rounded-tl-none px-5 py-4`, with a tail pointing at the avatar      |
| Width   | At most `max-w-2xl`                                                                          |
| Title   | Navy; `font-bold` when unread, `font-medium` when read                                       |
| Unread  | 10px orange dot before the title, and "(unread)" for screen readers                          |
| Context | Optional line under the title, `text-xs text-gray-500` (trip and booking code)               |
| Message | `text-gray-800`, keeps line breaks                                                           |
| Footer  | Under the bubble: date and time on the left (`text-xs text-gray-500`), actions on the right  |
| Actions | Small buttons: "Mark as read" (secondary, only when unread), then the link (primary)         |

### Notifications page
Newest first, 32px between messages (`space-y-8`).

### Behaviour
- Opening the page marks nothing as read.
- A message is read after "Mark as read" or after following its link.
- If marking fails, a dismissible error notice appears above the list.

---

## 08 - Spacing Scale

Tailwind's 4px base unit.

| Step  | Value | Typical use                                          |
|-------|-------|------------------------------------------------------|
| `0.5` | 2px   | Between a title and its subtitle                     |
| `1`   | 4px   | Eyebrow to title (`mt-1`)                            |
| `1.5` | 6px   | Icon to short text                                   |
| `2`   | 8px   | Button groups, chips                                 |
| `3`   | 12px  | Icon to label, list items                            |
| `4`   | 16px  | Between fields and header items                      |
| `5`   | 20px  | Card padding, table cells                            |
| `6`   | 24px  | Page side padding, grid gaps, sections inside a page |
| `8`   | 32px  | Panel padding, larger blocks                         |
| `10`  | 40px  | Page top and bottom padding                          |
| `12`  | 48px  | Hero and footer gaps                                 |
| `16`  | 64px  | Wide-screen side padding, error and legal pages      |
| `20`  | 80px  | Landing page sections                                |

---

## 09 - Border Radius Scale

| Radius         | Value  | Use                                                                       |
|----------------|--------|---------------------------------------------------------------------------|
| None           | 0      | Default: buttons, inputs, cards, dialogs, badges, tables                  |
| `rounded-2xl`  | 16px   | Message bubble only (top-left corner square)                              |
| `rounded-full` | circle | Count badge, message avatar, unread dot, route stops and markers, spinner |

### Other shapes

| Shape       | Value             | Use                                           |
|-------------|-------------------|-----------------------------------------------|
| Cut corners | 8px               | Buttons on hover and focus                    |
| Slant 12°   | `-skew-x-12`      | Carousel streaks, "Back to home" ribbon       |
| Slant 20°   | `-skew-x-[20deg]` | Logo stripes in placeholders and empty states |
| Slant 30°   | `-skew-x-[30deg]` | Short accent bars                             |

---

## 10 - Elevation and Depth

| Level      | Treatment                    | Use                             |
|------------|------------------------------|---------------------------------|
| Flat       | Border only                  | Cards, tables, header, footer   |
| Subtle     | `shadow-sm`                  | Side panels, selected tab       |
| Raised     | `shadow-md`                  | Search bar, Keycloak card       |
| Hover      | `shadow-lg`                  | Clickable cards, toast          |
| Floating   | `shadow-xl`                  | Filter panels, carousel streaks |
| Modal      | `shadow-2xl` + navy backdrop | Dialogs                         |
| Bottom bar | Soft upward shadow           | Mobile booking bar              |

### Layers
`z-10` buttons above a clickable card, `z-20` floating panels and bottom bar, `z-30` toast.

### Motion

| Motion                                | Timing          |
|---------------------------------------|-----------------|
| Cut corners                           | 150ms ease-out  |
| Trip image zoom on card hover (105%)  | 500ms ease-out  |
| Carousel streak width; autoplay       | 500ms; every 5s |
| Count icon wiggle and number pop      | 650ms; 450ms    |
| Error illustration float              | 3s, looping     |
| Home to login split-screen transition | 600ms           |

All motion should respect `prefers-reduced-motion`.

---

## 11 - Responsive Behaviour

### Breakpoints

| Name | Width    | Key changes                                                                                        |
|------|----------|----------------------------------------------------------------------------------------------------|
| Base | < 640px  | One column                                                                                         |
| `sm` | ≥ 640px  | Larger titles, two-column grids, search bar in 2×2, more panel padding                             |
| `md` | ≥ 768px  | Footer in three columns; booking button moves from the bottom bar into the panel                   |
| `lg` | ≥ 1024px | Side padding 64px, side-by-side hero and error pages, search bar in one row, Keycloak split screen |
| `xl` | ≥ 1280px | Three-column card grids, taller carousel                                                           |

### Collapsing strategy
- Card grids go from 3 to 2 to 1 column.
- Wide tables keep their columns and scroll horizontally.
- Page headers wrap, moving the main action under the title.
- Dialogs keep a 16px margin on each side.
- On touch screens, effects that depend on hover stay visible (e.g. the "Back to home" ribbon).

### Accessibility
- Every interactive element has a visible keyboard focus.
- Icon-only buttons have an `aria-label`.
- Colour is never the only signal: badges and states carry text.
- Text has a contrast of at least 4.5:1 with its background (3:1 for large text).
- A button's `aria-label` contains its visible text ("Open ticket for BUS-01").
- The end-to-end tests check the main pages with axe-core (see [TESTING.md](docs/TESTING.md#accessibility-checks)).

---

## Do's and Don'ts

### Do
- Use the `brand-*` tokens instead of hex values.
- Reuse the shared buttons (`components/shared/ui.ts`), the form parts (`inputClass`, `FormActions`, `ConfirmDialog`) and the page state components (`LoadError`, `EmptyState`).
- Keep corners square.
- Use navy text on orange and yellow.
- Use orange sparingly, to point at one thing.
- Update DESIGN.md when the tokens change

### Don't
- Don't use `text-brand-orange` on a light background: use `text-brand-orange-dark`.
- Don't round buttons, cards or inputs.
- Don't add a second text font.
- Don't add inline scripts or load fonts or assets from new origins: the Content Security Policy blocks them.

---

## Known Gaps
- Trips have no photos yet; coloured placeholders stand in.
