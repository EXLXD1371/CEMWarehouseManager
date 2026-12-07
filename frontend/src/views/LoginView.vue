<script setup lang="ts">
import { ref } from 'vue'
import BrandLogos from '../components/BrandLogos.vue'
import { useRoute, useRouter } from 'vue-router'
import { useSession } from '../stores/session'
const username = ref('')
const password = ref('')
const busy = ref(false)
const error = ref('')
const session = useSession()
const route = useRoute()
const router = useRouter()
async function login() {
  if (!username.value.trim() || !password.value) {
    error.value = '请输入账号和密码'
    return
  }
  busy.value = true
  error.value = ''
  try {
    await session.login(username.value.trim(), password.value)
    const redirect = String(route.query.redirect || '/dashboard')
    await router.push(
      redirect.startsWith('/') && !redirect.startsWith('//') ? redirect : '/dashboard',
    )
  } catch (e) {
    error.value = e instanceof Error ? e.message : '登录失败'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <section class="login-story">
      <div class="brand">
        <BrandLogos />
      </div>
      <div>
        <h1>严谨专业<br />追求卓越</h1>
        <div class="camera-art" aria-hidden="true">
          <div class="camera-top"></div>
          <div class="camera-body">
            <div class="lens"><div></div></div>
            <span>MEDIA / 01</span>
          </div>
          <div class="art-line"></div>
        </div>
      </div>
      <small>化工学院传媒中心 · 设备管理系统</small>
    </section>
    <section class="login-panel">
      <div class="login-box">
        <p class="eyebrow">欢迎回来</p>
        <h2>登录工作空间</h2>
        <p class="muted">使用员工账号，开始今天的设备管理。</p>
        <el-alert
          v-if="error || route.query.unavailable"
          :title="error || '后端服务暂时不可用，请检查启动状态与数据库连接。'"
          type="error"
          :closable="false"
          show-icon
        />
        <el-form label-position="top" @submit.prevent="login"
          ><el-form-item label="学号 / 联系电话"
            ><el-input
              v-model="username"
              size="large"
              placeholder="请输入学号或联系电话"
              autocomplete="username" /></el-form-item
          ><el-form-item label="密码"
            ><el-input
              v-model="password"
              type="password"
              show-password
              size="large"
              placeholder="请输入密码"
              autocomplete="current-password" /></el-form-item
          ><el-button
            class="full-width"
            type="primary"
            size="large"
            :loading="busy"
            native-type="submit"
            >登录</el-button
          ></el-form
        >
        <p class="login-help">账号由管理员创建。忘记密码请联系管理员。</p>
      </div>
    </section>
  </div>
</template>
