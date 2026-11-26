// Matchers such as toBeInTheDocument and toHaveAttribute, and a clean page and storage after every test
import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

afterEach(() => {
  cleanup()
  localStorage.clear()
})
