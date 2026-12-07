<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api, send } from '../api'
import {
  equipmentStateLabels,
  type EquipmentState,
  type Catalog,
  type Equipment,
  type Page,
} from '../types'
import { useSession } from '../stores/session'
const session = useSession()
const catalog = ref<Catalog>({ warehouses: [], categories: [] })
const result = ref<Page<Equipment>>({ items: [], page: 1, size: 20, total: 0 })
const query = ref(''),
  state = ref(''),
  category = ref<string | null>('')
const loading = ref(false),
  saving = ref(false),
  dialog = ref(false),
  editing = ref(false)
const warehouse = ref(''),
  suffix = ref('')
const fileInput = ref<HTMLInputElement>()
const originalId = ref('')
const activeLoan = ref(false)
const form = reactive({
  id: '',
  name: '',
  categoryId: '',
  purchasedOn: null as string | null,
  remark: '',
  state: 'AVAILABLE' as EquipmentState,
})
const categories = computed(() =>
  catalog.value.categories.filter((c) => c.warehouseId === warehouse.value),
)
const categoryOptions = computed(() =>
  catalog.value.warehouses.map((w) => ({
    value: `warehouse:${w.id}`,
    label: w.name,
    children: [
      { value: w.id, label: '全部分类' },
      ...catalog.value.categories
        .filter((c) => c.warehouseId === w.id)
        .map((c) => ({ value: c.id, label: c.name })),
    ],
  })),
)
const hint = computed(
  () =>
    catalog.value.categories.find((c) => c.id === form.categoryId)?.hint ||
    '先选择仓库和分类，再填写编号后四位。',
)
async function load(page = result.value.page) {
  loading.value = true
  try {
    result.value = await api(
      `/equipment?${new URLSearchParams({ query: query.value, state: state.value, category: category.value || '', page: String(page), size: '20' })}`,
    )
  } finally {
    loading.value = false
  }
}
function open(e?: Equipment) {
  editing.value = !!e
  originalId.value = e?.id || ''
  activeLoan.value = e?.activeLoan || false
  Object.assign(form, {
    id: e?.id || '',
    name: e?.name || '',
    categoryId: e?.categoryId || '',
    purchasedOn: e?.purchasedOn || null,
    remark: e?.remark || '',
    state: e?.state || 'AVAILABLE',
  })
  warehouse.value = e?.categoryId.slice(0, 2) || ''
  suffix.value = e?.id.slice(4) || ''
  dialog.value = true
}
function changeWarehouse() {
  form.categoryId = ''
}
async function save() {
  form.id = form.categoryId + suffix.value
  if (!/^\d{4}$/.test(form.categoryId) || !/^\d{4}$/.test(suffix.value) || !form.name.trim()) {
    ElMessage.warning('请填写完整的八位设备编号与名称')
    return
  }
  saving.value = true
  try {
    await send(
      `/equipment${editing.value ? '/' + originalId.value : ''}`,
      form,
      editing.value ? 'PUT' : 'POST',
    )
    dialog.value = false
    ElMessage.success('设备已保存')
    await load(1)
  } finally {
    saving.value = false
  }
}
async function archive(e: Equipment) {
  try {
    await ElMessageBox.confirm(
      e.archived ? `恢复设备 ${e.id}？` : `归档 ${e.name}？历史借还记录会保留。`,
      '设备归档',
      { type: 'warning' },
    )
  } catch {
    return
  }
  await send(`/equipment/${e.id}/archive?archived=${!e.archived}`, {})
  await load()
}
async function remove(e: Equipment) {
  try {
    await ElMessageBox.confirm(
      `删除 ${e.name}（${e.id}）？设备将从资产列表移除，历史借还流水继续保留。`,
      '删除设备',
      {
        type: 'warning',
        confirmButtonText: '删除设备',
        cancelButtonText: '取消',
      },
    )
  } catch {
    return
  }
  await api(`/equipment/${e.id}`, { method: 'DELETE' })
  ElMessage.success('设备已删除')
  await load(1)
}
function stateType(e: Equipment) {
  if (e.archived) return 'info'
  return e.state === 'AVAILABLE' ? 'success' : e.state === 'DAMAGED' ? 'danger' : 'warning'
}
async function importFile(event: Event) {
  const input = event.target as HTMLInputElement
  if (!input.files?.[0]) return
  const formData = new FormData()
  formData.append('file', input.files[0])
  loading.value = true
  try {
    const data = await api<{ inserted: number }>('/equipment/import', {
      method: 'POST',
      body: formData,
    })
    ElMessage.success(`已导入 ${data.inserted} 件设备`)
    await load(1)
  } finally {
    input.value = ''
    loading.value = false
  }
}
onMounted(async () => {
  await Promise.all([load(), api<Catalog>('/catalog').then((v) => (catalog.value = v))])
})
</script>

<template>
  <div>
    <div class="page-heading">
      <div>
        <p class="eyebrow">EQUIPMENT LIBRARY</p>
        <h1>设备资产</h1>
      </div>
      <div v-if="session.manager" class="actions">
        <el-dropdown
          ><el-button>批量导入 ▾</el-button
          ><template #dropdown
            ><el-dropdown-menu
              ><el-dropdown-item
                ><a href="/api/equipment/template">下载 Excel 模板</a></el-dropdown-item
              ><el-dropdown-item @click="fileInput?.click()"
                >选择 Excel 文件</el-dropdown-item
              ></el-dropdown-menu
            ></template
          ></el-dropdown
        ><input
          ref="fileInput"
          class="hidden"
          type="file"
          accept=".xlsx,.xls"
          @change="importFile"
        /><el-button type="primary" @click="open()">＋ 新增设备</el-button>
      </div>
    </div>
    <section class="panel">
      <div class="filters">
        <el-input
          v-model="query"
          clearable
          placeholder="搜索编号、设备名称或备注"
          aria-label="搜索设备"
          @keyup.enter="load(1)"
          @clear="load(1)"
        /><el-cascader
          v-model="category"
          :options="categoryOptions"
          :props="{ emitPath: false }"
          popper-class="equipment-category-menu"
          clearable
          placeholder="全部仓库 / 分类"
          aria-label="筛选仓库和分类"
          @change="load(1)"
        /><el-select
          v-model="state"
          clearable
          placeholder="全部状态"
          aria-label="筛选状态"
          @change="load(1)"
          ><el-option
            v-for="(label, value) in equipmentStateLabels"
            :key="value"
            :label="label"
            :value="value" />
          <el-option label="已归档" value="ARCHIVED" /></el-select
        ><el-button @click="load(1)">查询</el-button>
      </div>
      <el-table
        v-loading="loading"
        class="desktop-table"
        :data="result.items"
        row-key="id"
        empty-text="暂无设备，请新增设备或使用模板导入"
        ><el-table-column label="设备编号" prop="id" width="125"
          ><template #default="{ row }"
            ><span class="code">{{ row.id }}</span></template
          ></el-table-column
        ><el-table-column label="设备名称" prop="name" min-width="240" /><el-table-column
          label="分类"
          min-width="120"
          ><template #default="{ row }">{{
            catalog.categories.find((c) => c.id === row.categoryId)?.name
          }}</template></el-table-column
        ><el-table-column label="状态" width="110"
          ><template #default="{ row }"
            ><el-tag :type="stateType(row)">{{
              row.archived ? '已归档' : equipmentStateLabels[row.state as EquipmentState]
            }}</el-tag></template
          ></el-table-column
        ><el-table-column label="总数量" prop="quantity" width="80" /><el-table-column
          label="购买时间"
          prop="purchasedOn"
          width="120"
        /><el-table-column label="备注" prop="remark" min-width="180" /><el-table-column
          label="最近借用"
          width="95"
          ><template #default="{ row }"
            ><RouterLink v-if="row.lastLoanId" :to="`/loans/${row.lastLoanId}`"
              >#{{ row.lastLoanId }}</RouterLink
            ></template
          ></el-table-column
        ><el-table-column v-if="session.manager" label="操作" width="185" fixed="right"
          ><template #default="{ row }"
            ><el-button link type="primary" @click="open(row)">编辑</el-button
            ><el-button link :disabled="row.state === 'BORROWED'" @click="archive(row)">{{
              row.archived ? '恢复' : '归档'
            }}</el-button
            ><el-button link type="danger" :disabled="row.state === 'BORROWED'" @click="remove(row)"
              >删除</el-button
            ></template
          ></el-table-column
        ></el-table
      >
      <div v-loading="loading" class="mobile-cards">
        <el-empty v-if="!result.items.length" description="暂无设备，请新增或导入" />
        <article v-for="e in result.items" :key="e.id" class="record-card">
          <div class="record-card-top">
            <span class="code">{{ e.id }}</span><el-tag :type="stateType(e)">{{
              e.archived ? '已归档' : equipmentStateLabels[e.state]
            }}</el-tag>
          </div>
          <h3>{{ e.name }}</h3>
          <p>{{ catalog.categories.find((c) => c.id === e.categoryId)?.name }} · 总数量 1</p>
          <p v-if="e.purchasedOn">购买时间：{{ e.purchasedOn }}</p>
          <p v-if="e.remark" class="record-remark">{{ e.remark }}</p>
          <div class="actions">
            <RouterLink v-if="e.lastLoanId" :to="`/loans/${e.lastLoanId}`"
              >最近借用 #{{ e.lastLoanId }}</RouterLink
            ><template v-if="session.manager"
              ><el-button link type="primary" @click="open(e)">编辑</el-button
              ><el-button link :disabled="e.state === 'BORROWED'" @click="archive(e)">{{
                e.archived ? '恢复' : '归档'
              }}</el-button
              ><el-button link type="danger" :disabled="e.state === 'BORROWED'" @click="remove(e)"
                >删除</el-button
              ></template
            >
          </div>
        </article>
      </div>
      <div class="pagination">
        <span>共 {{ result.total }} 件设备</span
        ><el-pagination
          :current-page="result.page"
          :page-size="20"
          :total="result.total"
          layout="prev, pager, next"
          @current-change="load"
        />
      </div>
    </section>
    <el-dialog
      v-model="dialog"
      :title="editing ? '编辑设备' : '新增设备'"
      width="560px"
      class="responsive-dialog"
      ><el-form label-position="top" @submit.prevent="save"
        ><div class="form-grid">
          <el-form-item label="仓库" required
            ><el-select
              v-model="warehouse"
              placeholder="选择仓库"
              aria-label="设备仓库"
              @change="changeWarehouse"
              ><el-option
                v-for="w in catalog.warehouses"
                :key="w.id"
                :label="w.name"
                :value="w.id" /></el-select></el-form-item
          ><el-form-item label="分类" required
            ><el-select
              v-model="form.categoryId"
              :disabled="!warehouse"
              placeholder="选择分类"
              aria-label="设备分类"
              ><el-option
                v-for="c in categories"
                :key="c.id"
                :label="c.name"
                :value="c.id" /></el-select
          ></el-form-item>
        </div>
        <el-form-item label="设备编号（后四位）" required
          ><el-input
            v-model="suffix"
            :disabled="!form.categoryId"
            maxlength="4"
            aria-label="设备编号后四位"
            placeholder="例如 0101"
            ><template #prepend>{{ form.categoryId || '----' }}</template></el-input
          >
          <p class="field-help equipment-code-hint">{{ hint }}</p>
          <p
            v-if="editing && form.categoryId && form.categoryId + suffix !== originalId"
            class="field-help"
          >
            编号将由 {{ originalId }} 改为 {{ form.categoryId + suffix }}，历史借还记录保留原编号。
          </p></el-form-item
        ><el-form-item label="设备名称" required
          ><el-input v-model="form.name" maxlength="200" /></el-form-item
        ><el-form-item label="设备状态" required>
          <el-select v-model="form.state" aria-label="设备状态">
            <el-option
              v-for="(label, value) in equipmentStateLabels"
              :key="value"
              :label="label"
              :value="value"
              :disabled="activeLoan && value !== 'BORROWED'"
            />
          </el-select>
          <p v-if="activeLoan" class="field-help">
            有关联的未还借用单，请先登记归还，再修改在库状态。
          </p>
          <p v-else-if="form.state === 'BORROWED'" class="field-help">
            手动标记已借出，不生成借用单或借还流水。
          </p> </el-form-item
        ><el-form-item label="购买日期"
          ><el-date-picker
            v-model="form.purchasedOn"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="可留空" /></el-form-item
        ><el-form-item label="备注"
          ><el-input
            v-model="form.remark"
            type="textarea"
            :rows="3"
            maxlength="2000"
            placeholder="如报废、停用、不出库等说明，请如实保留" /></el-form-item></el-form
      ><template #footer
        ><el-button @click="dialog = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="save">保存设备</el-button></template
      ></el-dialog
    >
  </div>
</template>
