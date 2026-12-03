import { lazy, Suspense, type ReactNode } from 'react'
import { createBrowserRouter, Navigate, Outlet, useRouteError } from 'react-router-dom'
import { AppLayout } from '@/components/layout/AppLayout'
import { PublicLayout } from '@/components/layout/PublicLayout'
import { ButtonLink } from '@/components/ui/Button'
import { EmptyState, Spinner } from '@/components/ui/Card'
import { RequireAuth } from '@/features/auth/session'
import { LandingPage } from '@/features/landing/LandingPage'
import { CookieNotice } from '@/features/legal/CookieNotice'

// Áreas maiores carregadas sob demanda (bundle inicial menor no celular).
const auth = () => import('@/features/auth/AuthPages')
const LoginPage = lazy(() => auth().then((m) => ({ default: m.LoginPage })))
const RegisterPage = lazy(() => auth().then((m) => ({ default: m.RegisterPage })))
const VerifyEmailPage = lazy(() => auth().then((m) => ({ default: m.VerifyEmailPage })))
const ForgotPasswordPage = lazy(() => auth().then((m) => ({ default: m.ForgotPasswordPage })))
const ResetPasswordPage = lazy(() => auth().then((m) => ({ default: m.ResetPasswordPage })))
const InvitePage = lazy(() => auth().then((m) => ({ default: m.InvitePage })))
const ExplorePage = lazy(() => import('@/features/explore/ExplorePage').then((m) => ({ default: m.ExplorePage })))
const BusinessPage = lazy(() => import('@/features/explore/BusinessPage').then((m) => ({ default: m.BusinessPage })))
const MyAppointmentsPage = lazy(() => import('@/features/appointments/MyAppointmentsPage').then((m) => ({ default: m.MyAppointmentsPage })))
const ProfilePage = lazy(() => import('@/features/account/ProfilePage').then((m) => ({ default: m.ProfilePage })))
const biz = () => import('@/features/business/BusinessPages')
const BusinessesPage = lazy(() => biz().then((m) => ({ default: m.BusinessesPage })))
const CreateBusinessPage = lazy(() => biz().then((m) => ({ default: m.CreateBusinessPage })))
const BusinessShell = lazy(() => biz().then((m) => ({ default: m.BusinessShell })))
const BusinessHome = lazy(() => biz().then((m) => ({ default: m.BusinessHome })))
const DashboardPage = lazy(() => import('@/features/business/DashboardPage').then((m) => ({ default: m.DashboardPage })))
const AgendaPage = lazy(() => import('@/features/business/AgendaPage').then((m) => ({ default: m.AgendaPage })))
const catalog = () => import('@/features/business/CatalogPages')
const ServicesPage = lazy(() => catalog().then((m) => ({ default: m.ServicesPage })))
const ProfessionalsPage = lazy(() => catalog().then((m) => ({ default: m.ProfessionalsPage })))
const admin = () => import('@/features/business/AdminPages')
const TeamPage = lazy(() => admin().then((m) => ({ default: m.TeamPage })))
const SettingsPage = lazy(() => admin().then((m) => ({ default: m.SettingsPage })))
const PrivacyCenterPage = lazy(() => import('@/features/account/PrivacyCenterPage').then((m) => ({ default: m.PrivacyCenterPage })))
const PrivacyPolicyPage = lazy(() => import('@/features/legal/PrivacyPolicyPage').then((m) => ({ default: m.PrivacyPolicyPage })))
const TermsPage = lazy(() => import('@/features/legal/TermsPage').then((m) => ({ default: m.TermsPage })))
const CookiesPage = lazy(() => import('@/features/legal/CookiesPage').then((m) => ({ default: m.CookiesPage })))
const AccessibilityPage = lazy(() => import('@/features/legal/AccessibilityPage').then((m) => ({ default: m.AccessibilityPage })))
const ContactPage = lazy(() => import('@/features/legal/ContactPage').then((m) => ({ default: m.ContactPage })))
const AnalyticsAssistantPage = lazy(() => import('@/features/assistant/AnalyticsAssistantPage').then((m) => ({ default: m.AnalyticsAssistantPage })))

const page = (node: ReactNode) => <Suspense fallback={<Spinner className="min-h-[50dvh]" />}>{node}</Suspense>

function NotFound() {
  return (
    <div className="mx-auto max-w-lg px-4 py-24">
      <EmptyState title="Página não encontrada" description="O endereço pode estar incorreto ou a página foi removida." action={<ButtonLink to="/">Voltar ao início</ButtonLink>} />
    </div>
  )
}

function RouteError() {
  const error = useRouteError() as Error | undefined
  // Falha ao baixar um pedaço do app (ex.: nova versão publicada): recarregar resolve.
  const chunk = error?.message?.includes('dynamically imported module')
  return (
    <div className="mx-auto max-w-lg px-4 py-24">
      <EmptyState
        title={chunk ? 'Uma nova versão está disponível' : 'Algo deu errado'}
        description={chunk ? 'Recarregue a página para continuar.' : 'Tente recarregar a página.'}
        action={<button type="button" className="font-medium text-primary underline" onClick={() => window.location.reload()}>Recarregar</button>}
      />
    </div>
  )
}

/** Raiz: elementos presentes em todas as páginas (aviso de cookies). */
function RootShell() {
  return (
    <>
      <Outlet />
      <CookieNotice />
    </>
  )
}

export const router = createBrowserRouter([
  {
    element: <RootShell />,
    errorElement: <RouteError />,
    children: [
      {
        element: <PublicLayout />,
        children: [
          { index: true, element: <LandingPage /> },
          { path: 'explorar', element: page(<ExplorePage />) },
          { path: 'n/:slug', element: page(<BusinessPage />) },
          { path: 'privacidade', element: page(<PrivacyPolicyPage />) },
          { path: 'termos', element: page(<TermsPage />) },
          { path: 'cookies', element: page(<CookiesPage />) },
          { path: 'acessibilidade', element: page(<AccessibilityPage />) },
          { path: 'contato', element: page(<ContactPage />) },
          { path: '*', element: <NotFound /> },
        ],
      },
      { path: 'entrar', element: page(<LoginPage />) },
      { path: 'cadastro', element: page(<RegisterPage />) },
      { path: 'verificar-email', element: page(<VerifyEmailPage />) },
      { path: 'esqueci-senha', element: page(<ForgotPasswordPage />) },
      { path: 'redefinir-senha', element: page(<ResetPasswordPage />) },
      { path: 'convite', element: <RequireAuth>{page(<InvitePage />)}</RequireAuth> },
      {
        path: 'app',
        element: <RequireAuth><AppLayout /></RequireAuth>,
        children: [
          { index: true, element: <Navigate to="agendamentos" replace /> },
          { path: 'agendamentos', element: page(<MyAppointmentsPage />) },
          { path: 'perfil', element: page(<ProfilePage />) },
          { path: 'privacidade', element: page(<PrivacyCenterPage />) },
          { path: 'negocios', element: page(<BusinessesPage />) },
          { path: 'negocios/novo', element: page(<CreateBusinessPage />) },
          {
            path: 'negocios/:businessId',
            element: page(<BusinessShell />),
            children: [
              { index: true, element: page(<BusinessHome />) },
              { path: 'painel', element: page(<DashboardPage />) },
              { path: 'agenda', element: page(<AgendaPage />) },
              { path: 'servicos', element: page(<ServicesPage />) },
              { path: 'profissionais', element: page(<ProfessionalsPage />) },
              { path: 'equipe', element: page(<TeamPage />) },
              { path: 'configuracoes', element: page(<SettingsPage />) },
              { path: 'analise', element: page(<AnalyticsAssistantPage />) },
            ],
          },
        ],
      },
    ],
  },
])
