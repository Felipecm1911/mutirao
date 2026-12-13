import { createBrowserRouter } from 'react-router'
import { AuthPage } from '@/features/auth/AuthPage'
import { ForgotPasswordPage, ResetPasswordPage } from '@/features/auth/PasswordPages'
import { BoardPage } from '@/features/board/BoardPage'
import { DashboardPage } from '@/features/dashboard/DashboardPage'
import { InvitePage } from '@/features/orgs/InvitePage'
import { TeamsPage } from '@/features/orgs/TeamsPage'
import { ProfilePage } from '@/features/profile/ProfilePage'
import { ActivityPage } from '@/features/projects/ActivityPage'
import { ProjectLayout } from '@/features/projects/ProjectLayout'
import { ProjectSettingsPage } from '@/features/projects/ProjectSettingsPage'
import { ProjectsPage } from '@/features/projects/ProjectsPage'
import { ReportsPage } from '@/features/reports/ReportsPage'
import { ListPage } from '@/features/tasks/ListPage'
import { AppLayout } from './AppLayout'

export const router = createBrowserRouter([
  { path: '/entrar', element: <AuthPage mode="login" /> },
  { path: '/cadastro', element: <AuthPage mode="signup" /> },
  { path: '/esqueci-senha', element: <ForgotPasswordPage /> },
  { path: '/redefinir-senha', element: <ResetPasswordPage /> },
  { path: '/convite', element: <InvitePage /> },
  {
    element: <AppLayout />,
    children: [
      { path: '/', element: <DashboardPage /> },
      { path: '/projetos', element: <ProjectsPage /> },
      { path: '/equipe', element: <TeamsPage /> },
      { path: '/perfil', element: <ProfilePage /> },
      {
        path: '/p/:projectId',
        element: <ProjectLayout />,
        children: [
          { index: true, element: <BoardPage /> },
          { path: 'lista', element: <ListPage /> },
          { path: 'atividade', element: <ActivityPage /> },
          { path: 'relatorios', element: <ReportsPage /> },
          { path: 'ajustes', element: <ProjectSettingsPage /> },
        ],
      },
      { path: '*', element: <p className="py-10 text-ink-soft">Página não encontrada.</p> },
    ],
  },
])
