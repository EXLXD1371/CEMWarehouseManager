<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'
import mediaCenterLogo from './assets/media-center-logo.png'
import { useSession } from './stores/session'
import { roleLabels } from './types'
const route = useRoute()
const router = useRouter()
const session = useSession()
const links = [
  { path: '/dashboard', label: '工作台', mark: '◫' },
  { path: '/equipment', label: '设备资产', mark: '▦' },
  { path: '/loans', label: '借出与归还', mark: '⇄' },
  { path: '/tasks', label: '任务领用', mark: '☑' },
  { path: '/employees', label: '员工管理', mark: '♙', manager: true },
  { path: '/history', label: '借还流水', mark: '◷', manager: true },
]
async function logout() {
  await session.logout()
  await router.push('/login')
}
</script>

<template>
  <RouterView v-if="route.path === '/login'" />
  <div v-else class="app-shell">
    <aside class="sidebar">
      <RouterLink to="/dashboard" class="brand sidebar-brand" aria-label="返回工作台">
        <span class="brand-icon" aria-hidden="true"><img :src="mediaCenterLogo" alt="" /></span>
        <span>化工传媒<small>设备管理中心</small></span>
      </RouterLink>
      <div class="nav-label">工作空间</div>
      <nav aria-label="主导航">
        <template v-for="link in links" :key="link.path">
          <RouterLink
            v-if="!link.manager || session.manager"
            :to="link.path"
            :class="{ 'router-link-active': route.path.startsWith(link.path + '/') }"
            ><span aria-hidden="true">{{ link.mark }}</span
            >{{ link.label }}</RouterLink
          >
        </template>
      </nav>
    </aside>
    <div class="main-shell">
      <header class="topbar">
        <div class="studio-name">
          <span>化工学院传媒中心</span>
          <small lang="en">Chemical Engineering Media Studio</small>
        </div>
        <div class="account">
          <RouterLink to="/profile"
            ><el-avatar :size="30" :src="session.user?.avatar || undefined">{{
              session.user?.name.slice(0, 1)
            }}</el-avatar
            ><span
              >{{ session.user?.name
              }}<small>{{ session.user && roleLabels[session.user.role] }}</small></span
            ></RouterLink
          ><el-button text @click="logout">退出</el-button>
        </div>
      </header>
      <main class="workspace"><RouterView /></main>
      <footer class="footer">化工学院传媒中心 · 设备管理系统</footer>
    </div>
  </div>
</template>
