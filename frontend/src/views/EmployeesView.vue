<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ApiError, api, send } from '../api'
import { roleLabels, type Employee } from '../types'
import { useSession } from '../stores/session'
const session = useSession()
const deleting = ref<string | null>(null)
const importDialog = ref(false),
  importing = ref(false),
  initialPassword = ref(''),
  importError = ref('')
const importFile = ref<File | null>(null)
function clearImport() {
  initialPassword.value = ''
  importFile.value = null
}
function openImport() {
  initialPassword.value = ''
  importError.value = ''
  importFile.value = null
  importDialog.value = true
}
function chooseFile(event: Event) {
  importFile.value = (event.target as HTMLInputElement).files?.[0] || null
  importError.value = ''
}
async function importEmployees() {
  if (!importFile.value) {
    importError.value = '请选择员工 Excel 文件'
    return
  }
  if (
    initialPassword.value.length < 10 ||
    new TextEncoder().encode(initialPassword.value).length > 72
  ) {
    importError.value = '初始密码至少 10 个字符，UTF-8 编码不超过 72 字节'
    return
  }
  const body = new FormData()
  body.append('file', importFile.value)
  body.append('initialPassword', initialPassword.value)
  importing.value = true
  importError.value = ''
  try {
    const result = await api<{ inserted: number }>('/employees/import', { method: 'POST', body })
    importDialog.value = false
    initialPassword.value = ''
    ElMessage.success(`已导入 ${result.inserted} 名员工`)
    await load()
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) throw error
    importError.value = error instanceof Error ? error.message : '导入失败，请重试'
  } finally {
    importing.value = false
  }
}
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
function canDelete(employee: Employee) {
  return (
    employee.id !== session.user?.id &&
    employee.id !== 'LinXiudeng' &&
    employee.role !== 'SUPER_ADMIN' &&
    (session.user?.role === 'SUPER_ADMIN' ||
      (session.user?.role === 'ADMIN' && employee.role === 'USER'))
  )
}
async function remove(employee: Employee) {
  try {
    await ElMessageBox.confirm(
      `删除 ${employee.name}（${employee.id}）？删除后无法登录或继续操作，历史借还记录继续保留，账号和联系电话不能重复注册。`,
      '删除员工',
      { type: 'warning', confirmButtonText: '删除员工', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  deleting.value = employee.id
  try {
    await api(`/employees/${encodeURIComponent(employee.id)}`, { method: 'DELETE' })
    ElMessage.success('员工已删除')
    await load()
  } finally {
    deleting.value = null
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
      <div class="actions">
        <a href="/api/employees/template" download="employee-template.xlsx" class="el-button"
          >下载员工模板</a
        >
        <el-button @click="openImport">批量导入员工</el-button>
        <el-button type="primary" @click="open()">＋ 新增员工</el-button>
      </div>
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
        ><el-table-column label="操作" width="160" fixed="right"
          ><template #default="{ row }"
            ><el-button v-if="row.role !== 'SUPER_ADMIN'" link type="primary" @click="open(row)"
              >编辑权限</el-button
            ><RouterLink v-else to="/profile">个人资料</RouterLink>
            <el-button
              v-if="canDelete(row)"
              link
              type="danger"
              :loading="deleting === row.id"
              :disabled="deleting !== null"
              @click="remove(row)"
              >删除</el-button
            ></template
          ></el-table-column
        ></el-table
      >
    </section>
    <p class="field-help">
      停用账号可重新启用；删除后从列表移除，无法登录或继续操作，账号和联系电话保留不复用。历史交接记录继续保留。
    </p>
    <el-dialog
      v-model="importDialog"
      title="批量导入员工"
      width="560px"
      class="responsive-dialog"
      destroy-on-close
      :close-on-click-modal="!importing"
      :close-on-press-escape="!importing"
      :show-close="!importing"
      @closed="clearImport"
    >
      <p>
        按模板填写学号、姓名、联系电话、角色、是否有借出权限，五列均为必填。每批最多 500 名员工。
      </p>
      <p class="field-help">
        学号和电话请按文本填写。仅新增账号；校验失败整批不导入。管理员只能导入普通员工，超管可导入管理员。管理员默认拥有借还权限；普通员工按表格设置借出及归还权限。
      </p>
      <el-form label-position="top" :disabled="importing">
        <el-form-item label="员工 Excel 文件" required>
          <input
            aria-label="员工 Excel 文件"
            type="file"
            accept=".xlsx,.xls"
            :disabled="importing"
            class="employee-file"
            @change="chooseFile"
          />
        </el-form-item>
        <el-form-item label="本批员工初始密码" required>
          <el-input
            v-model="initialPassword"
            type="password"
            show-password
            autocomplete="new-password"
            maxlength="72"
            @input="importError = ''"
          />
        </el-form-item>
      </el-form>
      <p class="field-help">
        本批新增账号共用此初始密码，至少 10 个字符；请通知员工登录后修改密码。密码不写入 Excel。
      </p>
      <p v-if="importError" role="alert" class="employee-import-error">{{ importError }}</p>
      <template #footer>
        <el-button :disabled="importing" @click="importDialog = false">取消</el-button>
        <el-button type="primary" :loading="importing" @click="importEmployees">开始导入</el-button>
      </template>
    </el-dialog>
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

<style scoped>
.employee-file {
  width: 100%;
  min-width: 0;
}
.employee-import-error {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 200px;
  overflow-y: auto;
  color: var(--el-color-danger);
}
</style>
