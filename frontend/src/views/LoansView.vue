<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { api, send } from '../api'
import {
  statusLabels,
  timeText,
  type Borrower,
  type Equipment,
  type Loan,
  type Page,
} from '../types'
import { useSession } from '../stores/session'
const session = useSession(),
  route = useRoute(),
  router = useRouter()
const query = ref(''),
  state = ref(''),
  loading = ref(false),
  saving = ref(false),
  dialog = ref(false)
const result = ref<Page<Loan>>({ items: [], page: 1, size: 20, total: 0 })
const departments = ref<string[]>([]),
  available = ref<Equipment[]>([]),
  assetQuery = ref('')
const form = reactive({
  borrower: { name: '', studentId: '', phone: '', department: '' },
  borrowedAt: '',
  expectedOn: null as string | null,
  equipmentIds: [] as string[],
})
async function load(page = 1) {
  loading.value = true
  try {
    result.value = await api(
      `/loans?${new URLSearchParams({ query: query.value, state: state.value, page: String(page) })}`,
    )
  } finally {
    loading.value = false
  }
}
async function searchAssets(query = '') {
  available.value = (
    await api<Page<Equipment>>(
      `/equipment?state=AVAILABLE&size=100&query=${encodeURIComponent(query)}`,
    )
  ).items
}
async function open() {
  Object.assign(form, {
    borrower: { name: '', studentId: '', phone: '', department: '' },
    borrowedAt: '',
    expectedOn: null,
    equipmentIds: [],
  })
  await Promise.all([
    api<string[]>('/departments').then((v) => (departments.value = v)),
    searchAssets(),
  ])
  dialog.value = true
}
async function suggestions(value: string, callback: (items: Record<string, unknown>[]) => void) {
  try {
    const people = await api<Borrower[]>(`/borrowers?query=${encodeURIComponent(value)}`)
    callback(people.map((p) => ({ value: `${p.name}（${p.studentId}）`, person: p })))
  } catch {
    callback([])
  }
}
function selectPerson(item: Record<string, unknown>) {
  Object.assign(form.borrower, item.person)
}
async function save(checkout: boolean) {
  if (
    !form.borrower.name.trim() ||
    !form.borrower.studentId.trim() ||
    !form.borrower.phone.trim() ||
    !form.borrower.department.trim() ||
    !form.borrowedAt ||
    !form.equipmentIds.length
  ) {
    ElMessage.warning('请填写借用人信息、借用时间并选择设备')
    return
  }
  saving.value = true
  try {
    const loan = await send<Loan>('/loans', { ...form, checkout })
    dialog.value = false
    ElMessage.success(checkout ? '借出成功' : '已登记，可在借用单中选择部分设备借出')
    await router.push(`/loans/${loan.id}`)
  } finally {
    saving.value = false
  }
}
onMounted(async () => {
  await load()
  if (route.query.create && session.user?.canOperate) await open()
})
</script>

<template>
  <div>
    <div class="page-heading">
      <div>
        <p class="eyebrow">LOANS & RETURNS</p>
        <h1>借出与归还</h1>
      </div>
      <el-button v-if="session.user?.canOperate" type="primary" @click="open"
        >＋ 登记借用</el-button
      >
    </div>
    <el-alert
      v-if="!session.user?.canOperate"
      class="permission-note"
      title="你的借还操作权限尚未开启，请联系管理员。"
      type="info"
      :closable="false"
      show-icon
    />
    <section class="panel">
      <div class="filters">
        <el-input
          v-model="query"
          clearable
          placeholder="搜索借用单号、姓名、学号或部门"
          @keyup.enter="load()"
          @clear="load()"
        /><el-select v-model="state" clearable placeholder="全部归还状态" @change="load()"
          ><el-option
            v-for="(label, key) in statusLabels"
            :key="key"
            :value="key"
            :label="label" /></el-select
        ><el-button @click="load()">查询</el-button>
      </div>
      <el-table v-loading="loading" :data="result.items" empty-text="还没有借用记录"
        ><el-table-column label="借用单" width="100"
          ><template #default="{ row }"
            ><RouterLink :to="`/loans/${row.id}`">#{{ row.id }}</RouterLink></template
          ></el-table-column
        ><el-table-column label="借用人" min-width="150"
          ><template #default="{ row }"
            ><strong>{{ row.borrower.name }}</strong
            ><small class="cell-secondary">{{ row.borrower.studentId }}</small></template
          ></el-table-column
        ><el-table-column label="部门" prop="borrower.department" min-width="160" /><el-table-column
          label="借用时间"
          min-width="170"
          ><template #default="{ row }">{{ timeText(row.borrowedAt) }}</template></el-table-column
        ><el-table-column label="预计归还" prop="expectedOn" width="120" /><el-table-column
          label="明细进度"
          min-width="200"
          ><template #default="{ row }"
            ><span
              >{{ row.returned }} 已还 / {{ row.outstanding }} 未还 / {{ row.pending }} 待借</span
            ><el-tag
              v-if="row.items.some((i: { status: string }) => i.status === 'OVERDUE')"
              type="danger"
              class="inline-tag"
              >有逾期</el-tag
            ></template
          ></el-table-column
        ><el-table-column label="操作" width="100" fixed="right"
          ><template #default="{ row }"
            ><RouterLink :to="`/loans/${row.id}`">查看详情 →</RouterLink></template
          ></el-table-column
        ></el-table
      >
      <div class="pagination">
        <span>共 {{ result.total }} 笔借用</span
        ><el-pagination
          :current-page="result.page"
          :total="result.total"
          :page-size="20"
          layout="prev, pager, next"
          @current-change="load"
        />
      </div>
    </section>
    <el-dialog v-model="dialog" title="登记设备借用" width="680px" class="responsive-dialog"
      ><el-form label-position="top"
        ><p class="form-section-title">借用人信息</p>
        <div class="form-grid">
          <el-form-item label="姓名（支持检索）" required
            ><el-autocomplete
              v-model="form.borrower.name"
              :fetch-suggestions="suggestions"
              placeholder="输入姓名、学号或电话检索"
              @select="selectPerson" /></el-form-item
          ><el-form-item label="学号" required
            ><el-input v-model="form.borrower.studentId" maxlength="32" /></el-form-item
          ><el-form-item label="联系电话" required
            ><el-input v-model="form.borrower.phone" maxlength="32" /></el-form-item
          ><el-form-item label="部门" required
            ><el-select
              v-model="form.borrower.department"
              filterable
              allow-create
              default-first-option
              placeholder="选择或输入部门"
              ><el-option v-for="d in departments" :key="d" :label="d" :value="d" /></el-select
          ></el-form-item>
        </div>
        <p class="form-section-title">借用安排</p>
        <div class="form-grid">
          <el-form-item label="借用时间" required
            ><el-date-picker
              v-model="form.borrowedAt"
              type="datetime"
              value-format="YYYY-MM-DDTHH:mm:ss"
              placeholder="选择借用日期和时间" /></el-form-item
          ><el-form-item label="预计归还日期"
            ><el-date-picker
              v-model="form.expectedOn"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="可留空"
          /></el-form-item>
        </div>
        <p class="field-help">预计归还日期当日结束后计为逾期；未填写时不判断逾期。</p>
        <el-form-item label="借用设备" required
          ><el-input
            v-model="assetQuery"
            placeholder="输入设备名称或编号，按回车检索"
            @keyup.enter="searchAssets(assetQuery)"
          /><el-select
            v-model="form.equipmentIds"
            multiple
            filterable
            placeholder="选择本单设备，可多选"
            class="asset-picker"
            ><el-option
              v-for="e in available"
              :key="e.id"
              :label="`${e.id} · ${e.name}${e.remark ? ' [' + e.remark + ']' : ''}`"
              :value="e.id"
          /></el-select>
          <p class="field-help">每件数量固定为 1。请核对设备备注与实物状态。</p></el-form-item
        >
        <p class="field-help">
          操作员工：{{ session.user?.name }}（{{ session.user?.id }}）
        </p></el-form
      ><template #footer
        ><el-button @click="dialog = false">取消</el-button
        ><el-button :loading="saving" @click="save(false)">仅登记，稍后借出</el-button
        ><el-button type="primary" :loading="saving" @click="save(true)"
          >登记并借出 {{ form.equipmentIds.length }} 件</el-button
        ></template
      ></el-dialog
    >
  </div>
</template>
