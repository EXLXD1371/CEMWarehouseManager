<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox, type TableInstance } from 'element-plus'
import { api, send } from '../api'
import { statusLabels, timeText, type Loan, type LoanItem } from '../types'
import { useSession } from '../stores/session'
const route = useRoute(),
  session = useSession()
const loan = ref<Loan>(),
  selected = ref<LoanItem[]>([]),
  busy = ref(false)
const table = ref<TableInstance>()
async function load() {
  loan.value = await api(`/loans/${route.params.id}`)
  selected.value = []
}
function toggleItem(item: LoanItem) {
  if (item.returnedAt) return
  table.value?.toggleRowSelection(item, !selected.value.some((i) => i.id === item.id))
}
async function operate(returning: boolean) {
  const valid = selected.value.filter((i) =>
    returning ? i.checkedOutAt && !i.returnedAt : !i.checkedOutAt,
  )
  if (!valid.length || valid.length !== selected.value.length) {
    ElMessage.warning(returning ? '请仅选择已借出且尚未归还的设备' : '请仅选择待借出的设备')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认${returning ? '归还' : '借出'}选中的 ${valid.length} 件设备？`,
      '确认设备交接',
      { confirmButtonText: '确认', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  busy.value = true
  try {
    await send(`/loans/${loan.value!.id}/${returning ? 'return' : 'checkout'}`, {
      itemIds: valid.map((i) => i.id),
    })
    ElMessage.success('交接已记录')
    await load()
  } finally {
    busy.value = false
  }
}
onMounted(load)
</script>

<template>
  <div v-if="loan">
    <RouterLink to="/loans" class="back-link">← 返回借用列表</RouterLink>
    <div class="page-heading">
      <div>
        <p class="eyebrow">LOAN DETAILS</p>
        <h1>借用单 #{{ loan.id }}</h1>
        <p>
          {{ loan.returned }} 件已归还 · {{ loan.outstanding }} 件未归还 ·
          {{ loan.pending }} 件待借出
        </p>
      </div>
      <el-tag v-if="loan.items.some((i) => i.status === 'OVERDUE')" type="danger" size="large"
        >有设备超时未归还</el-tag
      >
    </div>
    <section class="panel details-grid">
      <div>
        <small>借用人</small
        ><strong>{{ loan.borrower.name }}（{{ loan.borrower.studentId }}）</strong>
      </div>
      <div>
        <small>联系电话</small><strong>{{ loan.borrower.phone }}</strong>
      </div>
      <div>
        <small>借用部门</small><strong>{{ loan.borrower.department }}</strong>
      </div>
      <div>
        <small>借用时间</small><strong>{{ timeText(loan.borrowedAt) }}</strong>
      </div>
      <div>
        <small>预计归还日期</small><strong>{{ loan.expectedOn }}</strong>
      </div>
      <div>
        <small>登记员工</small><strong>{{ loan.createdBy }}</strong>
      </div>
    </section>
    <section class="panel">
      <div class="section-heading">
        <div>
          <h2>设备交接明细</h2>
          <p>勾选本次交接的设备，其他明细保持原有状态。</p>
        </div>
        <div v-if="session.user?.canOperate" class="actions">
          <el-button :loading="busy" :disabled="!selected.length" @click="operate(false)"
            >借出所选</el-button
          ><el-button
            type="primary"
            :loading="busy"
            :disabled="!selected.length"
            @click="operate(true)"
            >归还所选（{{ selected.length }}）</el-button
          >
        </div>
      </div>
      <el-table
        ref="table"
        :key="loan.items.map((i) => i.status).join(',')"
        class="desktop-table"
        :data="loan.items"
        :row-class-name="
          ({ row }: { row: LoanItem }) => (row.status === 'OVERDUE' ? 'overdue-row' : '')
        "
        @selection-change="(rows: LoanItem[]) => (selected = rows)"
        ><el-table-column
          v-if="session.user?.canOperate"
          type="selection"
          width="48"
          :selectable="(item: LoanItem) => !item.returnedAt"
        /><el-table-column prop="equipmentId" label="设备编号" width="120" /><el-table-column
          prop="equipmentName"
          label="设备名称"
          min-width="200"
        /><el-table-column label="状态" width="130"
          ><template #default="{ row }"
            ><el-tag
              :type="row.status === 'OVERDUE' ? 'danger' : row.returnedAt ? 'success' : 'info'"
              >{{ statusLabels[row.status as keyof typeof statusLabels] }}</el-tag
            ></template
          ></el-table-column
        ><el-table-column label="借出操作" min-width="190"
          ><template #default="{ row }"
            >{{ timeText(row.checkedOutAt)
            }}<small class="cell-secondary">{{ row.checkedOutBy }}</small></template
          ></el-table-column
        ><el-table-column label="实际归还" min-width="190"
          ><template #default="{ row }"
            >{{ timeText(row.returnedAt)
            }}<small class="cell-secondary">{{ row.returnedBy }}</small></template
          ></el-table-column
        ></el-table
      >
      <div class="mobile-cards">
        <article
          v-for="item in loan.items"
          :key="item.id"
          :data-testid="`loan-card-${item.equipmentId}`"
          class="record-card"
          :class="{ 'record-overdue': item.status === 'OVERDUE' }"
        >
          <div class="record-card-top">
            <el-checkbox
              v-if="session.user?.canOperate"
              :model-value="selected.some((i) => i.id === item.id)"
              :disabled="!!item.returnedAt"
              @change="toggleItem(item)"
              >{{ item.equipmentId }}</el-checkbox><span v-else class="code">{{
              item.equipmentId
            }}</span
            ><el-tag
              :type="item.status === 'OVERDUE' ? 'danger' : item.returnedAt ? 'success' : 'info'"
              >{{ statusLabels[item.status] }}</el-tag
            >
          </div>
          <h3>{{ item.equipmentName }}</h3>
          <dl>
            <dt>借出操作</dt>
            <dd>
              {{ timeText(item.checkedOutAt) }}<small>{{ item.checkedOutBy }}</small>
            </dd>
            <dt>实际归还</dt>
            <dd>
              {{ timeText(item.returnedAt) }}<small>{{ item.returnedBy }}</small>
            </dd>
          </dl>
        </article>
      </div>
    </section>
  </div>
</template>
