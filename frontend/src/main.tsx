import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { RouterProvider } from 'react-router-dom'
import { ApiError, setSessionExpiredHandler } from '@/api/client'
import { router } from '@/app/router'
import { ToastProvider } from '@/components/ui/Toast'
import { ME_KEY } from '@/features/auth/session'
import { ConsentProvider } from '@/lib/consent'
import { ThemeProvider } from '@/lib/theme'
import './index.css'

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 30_000,
      refetchOnWindowFocus: true,
      // Erros 4xx não melhoram com nova tentativa.
      retry: (count, error) => !(error instanceof ApiError && error.status >= 400 && error.status < 500) && count < 2,
    },
  },
})

// Sessão expirada de vez (refresh recusado): a interface volta ao estado de visitante.
setSessionExpiredHandler(() => queryClient.setQueryData(ME_KEY, null))

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ThemeProvider>
      <QueryClientProvider client={queryClient}>
        <ToastProvider>
          <ConsentProvider>
            <RouterProvider router={router} />
          </ConsentProvider>
        </ToastProvider>
      </QueryClientProvider>
    </ThemeProvider>
  </StrictMode>,
)
