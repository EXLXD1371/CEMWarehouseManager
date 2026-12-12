import { createRouter, createWebHistory } from 'vue-router'
import { useSession } from './stores/session'
import { ApiError } from './api'

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/dashboard' },
    { path: '/login', component: () => import('./views/LoginView.vue') },
    { path: '/dashboard', component: () => import('./views/DashboardView.vue') },
    { path: '/equipment', component: () => import('./views/EquipmentView.vue') },
    { path: '/loans', component: () => import('./views/LoansView.vue') },
    { path: '/loans/:id', component: () => import('./views/LoanDetailView.vue') },
    { path: '/tasks', component: () => import('./views/TasksView.vue') },
    { path: '/tasks/:id(new|\\d+)', component: () => import('./views/TaskDetailView.vue') },
    {
      path: '/employees',
      component: () => import('./views/EmployeesView.vue'),
      meta: { manager: true },
    },
    {
      path: '/history',
      component: () => import('./views/HistoryView.vue'),
      meta: { manager: true },
    },
    { path: '/profile', component: () => import('./views/ProfileView.vue') },
    { path: '/:pathMatch(.*)*', redirect: '/dashboard' },
  ],
})
router.beforeEach(async (to) => {
  if (to.path === '/login') return true
  const session = useSession()
  try {
    await session.load()
  } catch (error) {
    return {
      path: '/login',
      query: {
        redirect: to.fullPath,
        unavailable: error instanceof ApiError && error.status === 401 ? undefined : '1',
      },
    }
  }
  if (to.meta.manager && !session.manager) return '/dashboard'
})
