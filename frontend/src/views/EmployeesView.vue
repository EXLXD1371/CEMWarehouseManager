<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api, send } from '../api'
import { roleLabels, type Employee } from '../types'
import { useSession } from '../stores/session'
const session = useSession()
const employees = ref<Employee[]>([]),
  loading = ref(false),
  saving = ref(false),
  dialog = ref(false),
  editing = ref(false)
const form = reactive({
  id: '',
  name: '',
  phone: '',
  password: '',
  role: 'USER',
  canOperate: false,
  enabled: true,
})
async function load() {
  loading.value = true
  try {
    employees.value = await api('/employees')
  } finally {
    loading.value = false
  }
}
function open(employee?: Employee) {
  editing.value = !!employee
  Object.assign(form, {
    id: employee?.id || '',
    name: employee?.name || '',
    phone: employee?.phone || '',
    password: '',
    role: employee?.role || 'USER',
    canOperate: employee?.canOperate || false,
    enabled: employee?.enabled ?? true,
  })
  dialog.value = true
}
async function save() {
  if (!form.id.trim() || !form.name.trim() || (!editing.value && form.password.length < 10)) {
    ElMessage.warning('请填写学号、姓名以及至少 10 位的初始密码')
    return
  }
  saving.value = true
  try {
    await send(
      `/employees${editing.value ? '/' + encodeURIComponent(form.id) : ''}`,
      { ...form, password: form.password || null },
      editing.value ? 'PUT' : 'POST',
    )
    dialog.value = false
    ElMessage.success('员工信息已保存')
    await load()
  } finally {
    saving.value = false
  }
}
onMounted(load)
</script>

<template>
  <div>
    <div class="page-heading">
      <div>
        <p class="eyebrow">TEAM & PERMISSIONS</p>
        <h1>员工管理</h1>
      </div>
      <el-button type="primary" @click="open()">＋ 新增员工</el-button>
    </div>
    <section class="panel">
      <el-table v-loading="loading" :data="employees" empty-text="暂无可管理的员工"
        ><el-table-column label="学号 / 账号" prop="id" min-width="150" /><el-table-column
          label="姓名"
          prop="name"
          min-width="130"
        /><el-table-column label="联系电话" prop="phone" min-width="150" /><el-table-column
          label="角色"
          min-width="120"
          ><template #default="{ row }">{{
            roleLabels[row.role as keyof typeof roleLabels]
          }}</template></el-table-column
        ><el-table-column label="借还权限" width="120"
          ><template #default="{ row }"
            ><el-tag :type="row.canOperate ? 'success' : 'info'">{{
              row.canOperate ? '已开启' : '未开启'
            }}</el-tag></template
          ></el-table-column
        ><el-table-column label="账号状态" width="110"
          ><template #default="{ row }">{{
            row.enabled ? '正常' : '已停用'
          }}</template></el-table-column
        ><el-table-column label="操作" width="100" fixed="right"
          ><template #default="{ row }"
            ><el-button v-if="row.role !== 'SUPER_ADMIN'" link type="primary" @click="open(row)"
              >编辑权限</el-button
            ><RouterLink v-else to="/profile">个人资料</RouterLink></template
          ></el-table-column
        ></el-table
      >
    </section>
    <p class="field-help">停用账号会阻止后续业务操作，历史交接记录继续保留。</p>
    <el-dialog
      v-model="dialog"
      :title="editing ? '编辑员工' : '新增员工'"
      width="520px"
      class="responsive-dialog"
      ><el-form label-position="top"
        ><div class="form-grid">
          <el-form-item label="学号" required
            ><el-input v-model="form.id" :disabled="editing" maxlength="32" /></el-form-item
          ><el-form-item label="姓名" required
            ><el-input v-model="form.name" maxlength="80"
          /></el-form-item>
        </div>
        <el-form-item label="联系电话"
          ><el-input v-model="form.phone" maxlength="32" /></el-form-item
        ><el-form-item :label="editing ? '重设密码（留空不修改）' : '初始密码（至少 10 个字符）'"
          ><el-input
            v-model="form.password"
            type="password"
            show-password
            autocomplete="new-password"
            maxlength="72" /></el-form-item
        ><el-form-item label="角色"
          ><el-select v-model="form.role"
            ><el-option label="普通员工" value="USER" /><el-option
              v-if="session.user?.role === 'SUPER_ADMIN'"
              label="管理员"
              value="ADMIN" /></el-select></el-form-item
        ><el-form-item label="允许操作借出和归还"
          ><el-switch v-model="form.canOperate" :disabled="form.role === 'ADMIN'" /><span
            v-if="form.role === 'ADMIN'"
            class="field-help"
            >管理员默认拥有借还权限</span
          ></el-form-item
        ><el-form-item label="账号启用"><el-switch v-model="form.enabled" /></el-form-item></el-form
      ><template #footer
        ><el-button @click="dialog = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="save">保存员工</el-button></template
      ></el-dialog
    >
  </div>
</template>
