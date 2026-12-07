import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { api, refreshCsrf } from '../api'
import type { Employee } from '../types'

export const useSession = defineStore('session', () => {
  const user = ref<Employee | null>(null)
  const manager = computed(() => !!user.value && user.value.role !== 'USER')
  async function load() {
    user.value = await api<Employee>('/auth/me')
  }
  async function login(username: string, password: string) {
    await refreshCsrf()
    await api('/auth/login', { method: 'POST', body: new URLSearchParams({ username, password }) })
    await refreshCsrf()
    await load()
  }
  async function logout() {
    await api('/auth/logout', { method: 'POST' })
    user.value = null
    await refreshCsrf()
  }
  return { user, manager, load, login, logout }
})
