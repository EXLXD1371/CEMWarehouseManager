<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api } from '../api'
import { useSession } from '../stores/session'
import { statusLabels, type Loan, type Page } from '../types'
const session = useSession()
const stats = ref<Record<string, number>>({})
const recent = ref<Loan[]>([])
const loading = ref(true)
const cards = [
  { key: 'assets', label: '设备总数', mark: '▦' },
  { key: 'available', label: '在库可用', mark: '✓' },
  { key: 'outstanding', label: '借出未还', mark: '↗' },
  { key: 'overdue', label: '逾期待还', mark: '◷' },
]
onMounted(async () => {
  try {
    ;[stats.value, recent.value] = await Promise.all([
      api<Record<string, number>>('/dashboard'),
      api<Page<Loan>>('/loans?size=5').then((p) => p.items),
    ])
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div v-loading="loading">
    <div class="page-heading">
      <div>
        <p class="eyebrow">WORKSPACE OVERVIEW</p>
        <h1>你好，{{ session.user?.name }}</h1>
      </div>
      <RouterLink v-if="session.user?.canOperate" to="/loans?create=1"
        ><el-button type="primary" size="large">＋ 登记借用</el-button></RouterLink
      >
    </div>
    <section class="stats-grid">
      <article
        v-for="card in cards"
        :key="card.key"
        class="stat-card"
        :class="{ warning: card.key === 'overdue' }"
      >
        <div>
          <span>{{ card.label }}</span><span class="stat-mark">{{ card.mark }}</span>
        </div>
        <strong>{{ stats[card.key] ?? '—' }}</strong>
      </article>
    </section>
    <section class="panel">
      <div class="section-heading">
        <div>
          <h2>最近借用</h2>
        </div>
        <RouterLink to="/loans">查看全部 →</RouterLink>
      </div>
      <el-empty
        v-if="!recent.length && !loading"
        description="还没有借用记录，登记第一笔设备借用吧"
      />
      <div v-for="loan in recent" :key="loan.id" class="recent-row">
        <div class="item-icon">⇄</div>
        <div class="grow">
          <RouterLink :to="`/loans/${loan.id}`"
            ><strong>{{ loan.borrower.name }} · 借用单 #{{ loan.id }}</strong></RouterLink
          >
          <p>
            {{ loan.borrower.department }}
            <span class="muted">· {{ loan.borrowedAt.replace('T', ' ') }}</span>
          </p>
        </div>
        <div class="recent-count">
          <strong>{{ loan.outstanding }} 件未还</strong
          ><small>{{ loan.returned }} 件已还 · {{ loan.pending }} 件待借出</small>
        </div>
        <el-tag v-if="loan.items.some((i) => i.status === 'OVERDUE')" type="danger">{{
          statusLabels.OVERDUE
        }}</el-tag>
      </div>
    </section>
    <div class="tip-card">
      <span class="tip-icon">↳</span>
      <div>
        <strong>一次借用，可以分次归还</strong>
        <p>打开借用单，勾选本次交回的设备即可。其余设备继续保留未归还状态。</p>
      </div>
    </div>
  </div>
</template>
