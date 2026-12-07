<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { api } from '../api'
import { statusLabels, timeText, type Movement, type Page } from '../types'

const query = ref('')
const operation = ref('')
const state = ref('')
const from = ref('')
const to = ref('')
const busy = ref(false)
const detail = ref(false)
const selected = ref<Movement>()
const result = ref<Page<Movement>>({ items: [], total: 0, page: 1, size: 20 })
const states: Movement['status'][] = ['OUTSTANDING', 'OVERDUE', 'RETURNED', 'RETURNED_LATE']
const detailFields = computed(() => {
  const row = selected.value
  if (!row) return []
  return [
    ['本次操作', row.operation === 'RETURN' ? '归还' : '借出'],
    ['操作时间', timeText(row.operatedAt)],
    ['操作员工', row.operator],
    ['当前状态', statusLabels[row.status]],
    ['设备', row.equipmentName],
    ['设备编号 / 数量', `${row.equipmentId} / ${row.quantity}`],
    ['借用人', `${row.borrower.name}（${row.borrower.studentId}）`],
    ['联系电话', row.borrower.phone],
    ['借用部门', row.borrower.department],
    ['借用时间', timeText(row.borrowedAt)],
    ['预计归还日期', row.expectedOn],
    ['借出操作时间', timeText(row.checkedOutAt)],
    ['借出员工', row.checkedOutBy],
    ['实际归还时间', timeText(row.returnedAt)],
    ['归还员工', row.returnedBy],
  ].map(([label, value]) => ({ label: label!, value }))
})

async function load(page = 1) {
  if (from.value && to.value && from.value > to.value) {
    ElMessage.warning('开始日期不能晚于结束日期')
    return
  }
  busy.value = true
  try {
    const params = new URLSearchParams({
      query: query.value,
      operation: operation.value || '',
      state: state.value || '',
      page: String(page),
      size: '20',
    })
    if (from.value) params.set('from', from.value)
    if (to.value) params.set('to', to.value)
    result.value = await api(`/history?${params}`)
  } finally {
    busy.value = false
  }
}
function reset() {
  query.value = operation.value = state.value = from.value = to.value = ''
  void load()
}
function showDetails(row: Movement) {
  selected.value = row
  detail.value = true
}
function statusType(value: Movement['status']) {
  if (value === 'OVERDUE') return 'danger'
  if (value === 'RETURNED_LATE') return 'warning'
  return value === 'RETURNED' ? 'success' : 'info'
}
onMounted(() => load())
</script>

<template>
  <div>
    <div class="page-heading">
      <div>
        <p class="eyebrow">ACTIVITY LOG</p>
        <h1>借还流水</h1>
      </div>
    </div>
    <section class="panel">
      <div class="filters history-filters">
        <el-input
          v-model="query"
          clearable
          placeholder="搜索设备、借用人、员工或借用单号"
          aria-label="搜索流水"
          @keyup.enter="load()"
          @clear="load()"
        />
        <el-select
          v-model="operation"
          clearable
          placeholder="全部操作"
          aria-label="筛选操作类型"
          @change="load()"
        >
          <el-option label="借出" value="CHECKOUT" /><el-option label="归还" value="RETURN" />
        </el-select>
        <el-select
          v-model="state"
          clearable
          placeholder="全部归还状态"
          aria-label="筛选当前归还状态"
          @change="load()"
        >
          <el-option
            v-for="value in states"
            :key="value"
            :label="statusLabels[value]"
            :value="value"
          />
        </el-select>
        <el-date-picker
          v-model="from"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="操作开始日期"
          aria-label="操作开始日期"
          @change="load()"
        />
        <el-date-picker
          v-model="to"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="操作结束日期"
          aria-label="操作结束日期"
          @change="load()"
        />
        <el-button @click="load()">查询</el-button><el-button @click="reset">重置</el-button>
      </div>
      <el-table
        v-loading="busy"
        class="desktop-table"
        :data="result.items"
        row-key="id"
        empty-text="暂无借还流水"
        :row-class-name="
          ({ row }: { row: Movement }) => (row.status === 'OVERDUE' ? 'overdue-row' : '')
        "
      >
        <el-table-column label="操作时间" min-width="170"
          ><template #default="{ row }">{{ timeText(row.operatedAt) }}</template></el-table-column
        >
        <el-table-column label="操作" width="80"
          ><template #default="{ row }"
            ><el-tag :type="row.operation === 'RETURN' ? 'success' : 'info'">{{
              row.operation === 'RETURN' ? '归还' : '借出'
            }}</el-tag></template
          ></el-table-column
        >
        <el-table-column label="设备" min-width="230"
          ><template #default="{ row }"
            ><span class="code">{{ row.equipmentId }}</span
            ><small class="cell-secondary">{{ row.equipmentName }}</small></template
          ></el-table-column
        >
        <el-table-column label="数量" prop="quantity" width="65" />
        <el-table-column label="借用人" min-width="150"
          ><template #default="{ row }"
            >{{ row.borrower.name
            }}<small class="cell-secondary">{{ row.borrower.studentId }}</small></template
          ></el-table-column
        >
        <el-table-column label="部门" prop="borrower.department" min-width="160" />
        <el-table-column label="当前状态" width="125"
          ><template #default="{ row }"
            ><el-tag :type="statusType(row.status)">{{
              statusLabels[row.status as Movement['status']]
            }}</el-tag></template
          ></el-table-column
        >
        <el-table-column label="操作员工" prop="operator" min-width="180" />
        <el-table-column label="记录详情" width="145" fixed="right"
          ><template #default="{ row }"
            ><el-button link type="primary" @click="showDetails(row)">详情</el-button
            ><RouterLink :to="`/loans/${row.orderId}`"
              >借用单 #{{ row.orderId }}</RouterLink
            ></template
          ></el-table-column
        >
      </el-table>
      <div v-loading="busy" class="mobile-cards">
        <el-empty v-if="!result.items.length" description="暂无借还流水" />
        <article
          v-for="row in result.items"
          :key="row.id"
          class="record-card"
          :class="{ 'record-overdue': row.status === 'OVERDUE' }"
        >
          <div class="record-card-top">
            <el-tag :type="row.operation === 'RETURN' ? 'success' : 'info'">{{
              row.operation === 'RETURN' ? '归还' : '借出'
            }}</el-tag><span class="movement-time">{{ timeText(row.operatedAt) }}</span>
          </div>
          <h3>{{ row.equipmentName }}</h3>
          <p>
            <span class="code">{{ row.equipmentId }}</span> · 数量 {{ row.quantity }}
          </p>
          <p>{{ row.borrower.name }}（{{ row.borrower.studentId }}）</p>
          <p>{{ row.borrower.department }}</p>
          <p>操作员工：{{ row.operator }}</p>
          <el-tag :type="statusType(row.status)">{{ statusLabels[row.status] }}</el-tag>
          <div class="actions">
            <el-button link type="primary" @click="showDetails(row)">详情</el-button
            ><RouterLink :to="`/loans/${row.orderId}`">查看借用单 #{{ row.orderId }}</RouterLink>
          </div>
        </article>
      </div>
      <div class="pagination">
        <span>共 {{ result.total }} 条流水</span
        ><el-pagination
          :current-page="result.page"
          :total="result.total"
          :page-size="20"
          layout="prev, pager, next"
          @current-change="load"
        />
      </div>
    </section>
    <el-dialog v-model="detail" title="流水详情" width="760px" class="responsive-dialog">
      <template v-if="selected">
        <div class="details-grid">
          <div v-for="field in detailFields" :key="field.label">
            <small>{{ field.label }}</small><strong>{{ field.value }}</strong>
          </div>
        </div>
        <RouterLink :to="`/loans/${selected.orderId}`"
          >查看借用单 #{{ selected.orderId }} →</RouterLink
        >
      </template>
    </el-dialog>
  </div>
</template>
