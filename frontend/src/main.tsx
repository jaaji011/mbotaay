import React from 'react'
import ReactDOM from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import 'bootstrap/dist/css/bootstrap.min.css'
import 'bootstrap-icons/font/bootstrap-icons.css'
import 'bootstrap/dist/js/bootstrap.bundle.min.js'
import App from './App'
import { AuthProvider } from './lib/auth'
import './index.css'
import { applyTheme, readTheme } from './lib/theme'
import { LanguageProvider } from './lib/i18n'

const media = window.matchMedia('(prefers-color-scheme: dark)')
applyTheme(readTheme())
media.addEventListener('change', () => {
  if (!localStorage.getItem('mbotaay-theme')) applyTheme(readTheme())
})

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <BrowserRouter future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>
      <AuthProvider>
        <LanguageProvider>
          <App />
        </LanguageProvider>
      </AuthProvider>
    </BrowserRouter>
  </React.StrictMode>,
)
