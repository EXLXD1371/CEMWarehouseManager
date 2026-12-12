<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { api, request } from '../api'
import { useSession } from '../stores/session'
import { timeText } from '../types'
import type { Task } from '../task'
import TaskEditor from '../components/TaskEditor.vue'

const session = useSession()
const route = useRoute()
const router = useRouter()
const task = ref<Task>()
const editing = ref(false)
const includeAssets = ref(true)
const exporting = ref(false)
const activity = computed(() => task.value?.details.activity)
const names = computed(() => new Map(task.value?.details.assets.map((a) => [a.id, a.name])))

watch(
  () => route.params.id,
  async (id) => {
    if (!id) return
    editing.value = false
    task.value = undefined
    if (id === 'new') {
      if (session.user?.canOperate) editing.value = true
      else await router.replace('/tasks')
    } else {
      const result = await api<Task>('/tasks/' + id)
      if (id === route.params.id) task.value = result
    }
  },
  { immediate: true },
)

function saved(result: Task) {
  editing.value = false
  if (!task.value) void router.replace('/tasks/' + result.id)
  else task.value = result
  window.scrollTo(0, 0)
}
function cancel() {
  if (!task.value) void router.push('/tasks')
  else editing.value = false
}
function printTask() {
  window.print()
}
async function exportTask() {
  if (!task.value || exporting.value) return
  const { id, revision } = task.value
  exporting.value = true
  try {
    const response = await request(
      '/tasks/' + id + '/export?includeAssets=' + includeAssets.value + '&revision=' + revision,
    )
    const link = document.createElement('a')
    link.href = URL.createObjectURL(await response.blob())
    link.download = '任务领用单-' + id + '.xlsx'
    link.click()
    setTimeout(() => URL.revokeObjectURL(link.href), 10000)
  } finally {
    exporting.value = false
  }
}
</script>

<template>
  <div class="task-detail">
    <RouterLink to="/tasks" class="back-link">← 任务领用记录</RouterLink>
    <template v-if="editing">
      <h1>{{ task ? '编辑任务' : '新建任务' }}</h1>
      <TaskEditor :task="task" @cancel="cancel" @saved="saved" />
    </template>
    <template v-else-if="task && activity">
      <div class="page-heading">
        <div>
          <p class="eyebrow">
            任务领用单 #{{ task.id }} · {{ task.completed ? '已完成' : '未完成' }}
          </p>
          <h1>{{ activity.title }}</h1>
          <p>{{ activity.level }}&emsp;{{ activity.groups.map((g) => g.kind).join(' / ') }}</p>
        </div>
        <div class="actions">
          <el-checkbox v-model="includeAssets">附设备清单</el-checkbox>
          <el-button :loading="exporting" @click="exportTask">导出 Excel</el-button>
          <el-button @click="printTask">A4 打印</el-button>
          <el-button v-if="session.user?.canOperate" type="primary" @click="editing = true"
            >编辑任务</el-button
          >
        </div>
      </div>
      <section class="panel">
        <div class="details-grid">
          <div>
            <small>活动时间</small><strong>{{ timeText(activity.startsAt).slice(0, 16) }}</strong>
          </div>
          <div>
            <small>活动地点</small><strong>{{ activity.location }}</strong>
          </div>
          <div>
            <small>负责人 / 联系方式</small
            ><strong>{{ activity.leader.name }}&emsp;{{ activity.leader.phone }}</strong>
          </div>
          <div v-if="activity.participants.length" class="people">
            <small>参与人员 / 联系方式</small>
            <strong v-for="(p, i) in activity.participants" :key="i"
              >{{ p.name }}&emsp;{{ p.phone }}</strong
            >
          </div>
        </div>
      </section>
      <section v-for="g in activity.groups" :key="g.kind" class="panel">
        <div class="section-heading">
          <h2>{{ g.kind }}机位安排</h2>
          <span v-if="g.live"
            >游机 {{ g.live.roaming }} 台&emsp;固定 {{ g.live.fixed }} 台&emsp;特种摄影
            {{ g.live.special || '无' }}</span
          >
          <span v-else>{{ g.kind }}时效 · {{ g.deadline }}</span>
        </div>
        <table v-if="g.positions.length">
          <thead>
            <tr>
              <th style="width: 9%">序号</th>
              <th>机位名称</th>
              <th>机位任务</th>
              <th style="width: 26%">机位设备</th>
              <th>机位存储</th>
              <th>机位负责人</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(p, i) in g.positions" :key="i">
              <td data-label="机位序号">{{ i + 1 }}</td>
              <td data-label="机位名称">{{ p.name }}</td>
              <td data-label="机位任务">{{ p.duty }}</td>
              <td data-label="机位设备">
                <el-tooltip v-for="id in p.equipmentIds" :key="id" :content="id" placement="top">
                  <span class="device" :title="id" tabindex="0"
                    >{{ names.get(id) }}<small> {{ id }}</small></span
                  >
                </el-tooltip>
              </td>
              <td data-label="机位存储">{{ p.storage }}</td>
              <td data-label="机位负责人">{{ p.owner }}</td>
            </tr>
          </tbody>
        </table>
        <span v-else class="muted">暂无机位安排</span>
      </section>
      <section class="panel checklist" :class="{ 'omit-list': !includeAssets }">
        <h2>设备清单 · {{ task.details.assets.length }} 件</h2>
        <table>
          <thead>
            <tr>
              <th style="width: 22%">设备编号</th>
              <th>设备名称</th>
              <th style="width: 12%">数量</th>
              <th>备注</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="asset in task.details.assets" :key="asset.id">
              <td data-label="设备编号" class="code">{{ asset.id }}</td>
              <td data-label="设备名称">{{ asset.name }}</td>
              <td data-label="数量">1</td>
              <td data-label="备注">{{ asset.remark }}</td>
            </tr>
          </tbody>
        </table>
      </section>
      <p class="field-help">登记人 {{ task.createdBy }}&emsp;{{ timeText(task.createdAt) }}</p>
    </template>
  </div>
</template>

<style scoped>
.task-detail {
  overflow-wrap: anywhere;
  font-size: 13px;
}
.page-heading,
.section-heading {
  flex-wrap: wrap;
}
.section-heading h2 {
  margin: 0;
}
.section-heading span {
  color: #476859;
}
.people {
  grid-column: 1/-1;
}
.people strong {
  display: inline-block;
  margin: 0 22px 5px 0;
}
table {
  width: 100%;
  table-layout: fixed;
  border-collapse: collapse;
  text-align: left;
}
th,
td {
  padding: 13px 10px;
  border-bottom: 1px solid #e4ebe7;
  line-height: 1.6;
  white-space: pre-wrap;
}
th {
  background: #f5f8f6;
  color: #567063;
  font-weight: 500;
}
.device {
  display: block;
  text-decoration: underline dotted #88a499;
  text-underline-offset: 3px;
  cursor: help;
}
.device small {
  display: none;
}
@media screen and (hover: none), screen and (max-width: 960px) {
  .device {
    text-decoration: none;
  }
  .device small {
    display: block;
    color: #567063;
    font-family: Consolas, monospace;
    font-size: 12px;
  }
}
@media screen and (max-width: 960px) {
  table,
  tbody,
  tr {
    display: block;
  }
  thead {
    display: none;
  }
  tr {
    padding: 10px 0;
    border-top: 1px solid #e4ebe7;
  }
  td {
    display: block;
    border: 0;
    padding: 4px 0 4px 88px;
  }
  td::before {
    content: attr(data-label);
    float: left;
    margin-left: -88px;
    color: #677c72;
  }
  td:empty {
    display: none;
  }
  .device {
    display: block;
  }
  .details-grid {
    grid-template-columns: 1fr 1fr;
  }
}
</style>
<style>
@media print {
  @page {
    size: A4 portrait;
    margin: 13mm;
  }
  body:has(.task-detail) {
    background: white;
    color: black;
  }
  .app-shell:has(.task-detail) :is(.sidebar, .topbar, .footer, .back-link, .actions, .omit-list),
  body:has(.task-detail) > .el-popper-container {
    display: none !important;
  }
  .app-shell:has(.task-detail),
  .main-shell:has(.task-detail),
  .workspace:has(.task-detail) {
    display: block;
    width: 100%;
    margin: 0;
    padding: 0;
    min-height: 0;
  }
  .task-detail .panel {
    overflow: visible;
    padding: 0;
    border: 0;
    margin-bottom: 5mm;
  }
  .task-detail .page-heading {
    display: block;
    margin-bottom: 5mm;
  }
  .task-detail .section-heading {
    break-after: avoid;
    margin-bottom: 2mm;
  }
  .task-detail .details-grid {
    gap: 3mm;
    grid-template-columns: repeat(3, 1fr);
  }
  .task-detail h1 {
    font-size: 17pt;
    margin-bottom: 2mm;
  }
  .task-detail h2 {
    font-size: 12pt;
  }
  .task-detail tr,
  .task-detail .people strong {
    break-inside: avoid;
  }
  .task-detail th,
  .task-detail td {
    font-size: 9pt;
    border: 1px solid #777;
    padding: 1.5mm;
    color: black;
  }
  .task-detail .device {
    text-decoration: none;
  }
  .task-detail .device small {
    display: block;
  }
  .task-detail :is(.field-help, .eyebrow, .details-grid small, .page-heading p) {
    color: #333;
  }
}
</style>
