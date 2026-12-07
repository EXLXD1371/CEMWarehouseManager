<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api, refreshCsrf, send } from '../api'
import { useSession } from '../stores/session'
import { roleLabels } from '../types'
const session = useSession(),
  router = useRouter()
const form = reactive({ name: session.user?.name || '', phone: session.user?.phone || '' })
const password = reactive({ currentPassword: '', newPassword: '' })
const busy = ref(false)
async function save() {
  busy.value = true
  try {
    await send('/profile', form, 'PUT')
    await session.load()
    ElMessage.success('个人资料已保存')
  } finally {
    busy.value = false
  }
}
async function changePassword() {
  busy.value = true
  try {
    await send('/profile/password', password)
    session.user = null
    await refreshCsrf()
    ElMessage.success('密码已更新，请重新登录')
    await router.push('/login')
  } finally {
    busy.value = false
  }
}
async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  if (!input.files?.[0]) return
  const body = new FormData()
  body.append('file', input.files[0])
  try {
    await api('/profile/avatar', { method: 'POST', body })
    await session.load()
    ElMessage.success('头像已更新')
  } finally {
    input.value = ''
  }
}
</script>

<template>
  <div>
    <div class="page-heading">
      <div>
        <p class="eyebrow">MY ACCOUNT</p>
        <h1>个人资料</h1>
        <p>维护联系信息，方便团队协作。</p>
      </div>
    </div>
    <div class="profile-grid">
      <section class="panel">
        <div class="section-heading"><h2>基本信息</h2></div>
        <div class="profile-avatar">
          <el-avatar :size="72" :src="session.user?.avatar || undefined">{{
            session.user?.name.slice(0, 1)
          }}</el-avatar><label class="upload-label"
            >上传头像<input type="file" accept="image/png,image/jpeg" @change="upload" /></label
          ><small>正方形 PNG / JPEG，最大 2 MB</small>
        </div>
        <el-form label-position="top"
          ><el-form-item label="学号 / 账号"
            ><el-input :model-value="session.user?.id" disabled /></el-form-item
          ><el-form-item label="姓名"><el-input v-model="form.name" maxlength="80" /></el-form-item
          ><el-form-item label="联系电话"
            ><el-input v-model="form.phone" maxlength="32" /></el-form-item
          ><el-button type="primary" :loading="busy" @click="save">保存资料</el-button></el-form
        >
      </section>
      <div>
        <section class="panel">
          <div class="section-heading"><h2>修改密码</h2></div>
          <el-form label-position="top"
            ><el-form-item label="当前密码"
              ><el-input
                v-model="password.currentPassword"
                type="password"
                show-password
                autocomplete="current-password" /></el-form-item
            ><el-form-item label="新密码（至少 10 个字符）"
              ><el-input
                v-model="password.newPassword"
                type="password"
                show-password
                autocomplete="new-password"
                maxlength="72" /></el-form-item
            ><el-button :loading="busy" @click="changePassword"
              >更新密码并重新登录</el-button
            ></el-form
          >
        </section>
        <div class="tip-card">
          <div>
            <strong>{{ session.user && roleLabels[session.user.role] }}</strong>
            <p>
              {{
                session.user?.canOperate
                  ? '你拥有设备借出和归还操作权限。'
                  : '借还权限尚未开启，请联系管理员。'
              }}
            </p>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
