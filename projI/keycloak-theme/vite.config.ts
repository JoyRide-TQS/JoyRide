import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { keycloakify } from 'keycloakify/vite-plugin'

// https://docs.keycloakify.dev
export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    keycloakify({
      themeName: 'joyride',
      accountThemeImplementation: 'none',
      // Keycloak 26 only: one jar, mounted into the Keycloak image (see Dockerfile)
      keycloakVersionTargets: {
        '22-to-25': false,
        'all-other-versions': 'joyride-keycloak-theme.jar',
      },
    }),
  ],
})
