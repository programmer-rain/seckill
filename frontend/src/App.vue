<!-- Copyright (c) 2026 Rain的Java大神之路 / 更多项目，请关注公众号：Rain的Java大神之路 -->
<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useSeckill, type Phase } from './composables/useSeckill'

const activityId = ref('1')
const userId = ref('10001')
const userIdDraft = ref('10001')

const {
  phase, tip, orderNo, activityName, remainMs,
  bootstrap, buy, reset, resetDemo, dispose
} = useSeckill(activityId, userId)

const countdownText = computed(() => {
  const total = Math.floor(remainMs.value / 1000)
  const h = String(Math.floor(total / 3600)).padStart(2, '0')
  const m = String(Math.floor((total % 3600) / 60)).padStart(2, '0')
  const s = String(total % 60).padStart(2, '0')
  return `${h}:${m}:${s}`
})

const buttonText = computed(() => {
  const map: Record<Phase, string> = {
    loading: '加载中…',
    countdown: '未开始',
    idle: '立即抢购',
    pending: '提交中…',
    queued: '排队中，请勿刷新',
    success: '抢到了！',
    soldout: '已抢完',
    failed: '未抢到',
    ended: '活动已结束'
  }
  return map[phase.value]
})

const canBuy = computed(() => phase.value === 'idle')

// 用户 ID 输入框：失焦/回车时校验并提交
function applyUser() {
  const v = userIdDraft.value.trim()
  if (/^\d+$/.test(v)) {
    userId.value = v
  } else {
    userIdDraft.value = userId.value
  }
}

// 切换到倒计时专场时，重置按钮的语义变成“重新倒计时”
const demoResetText = computed(() =>
  activityId.value === '2' ? '重置倒计时演示' : '重置演示数据'
)

// 切换活动或用户时，重新引导（reset 内部会重新 bootstrap）
watch([activityId, userId], () => reset())

onMounted(() => bootstrap())
onUnmounted(() => dispose())
</script>

<template>
  <main class="page">
    <header class="hero">
      <p class="tag">秒杀系统教学演示</p>
      <h1>{{ activityName || '秒杀活动' }}</h1>
      <p class="sub">Vue3 + TS · Spring Boot 3 · JDK 17 · Redis Lua · Redis Stream · MySQL</p>
    </header>

    <section class="card">
      <div class="row">
        <label>
          <span>活动</span>
          <select v-model="activityId">
            <option value="1">1 · 进行中专场</option>
            <option value="2">2 · 倒计时演示专场</option>
          </select>
        </label>
        <label>
          <span>用户 ID（演示用，生产必须走登录态）</span>
          <input v-model="userIdDraft" @change="applyUser" placeholder="如 10001" />
        </label>
      </div>

      <div v-if="phase === 'countdown'" class="countdown">
        距开抢 <strong>{{ countdownText }}</strong>
      </div>

      <button class="buy" :disabled="!canBuy" @click="buy">{{ buttonText }}</button>

      <div class="status" :class="phase">
        <p class="tip">{{ tip }}</p>
        <p v-if="orderNo" class="order">订单号：{{ orderNo }}</p>
      </div>

      <div class="actions">
        <button class="ghost" @click="reset">重置演示状态（仅前端）</button>
        <button class="ghost strong" @click="resetDemo">{{ demoResetText }}</button>
      </div>
    </section>

    <section class="card">
      <h2>教学实验清单</h2>
      <ol>
        <li>点击「立即抢购」，观察 <b>排队中 → 轮询 → 成功</b> 的完整异步闭环</li>
        <li>成功后点「重置演示状态」再抢一次，观察一人一单 <b>REPEAT</b> 拦截（后端 Set + 唯一索引兜底）</li>
        <li>换一个用户 ID 再抢，验证不同用户互不影响</li>
        <li>切到「倒计时演示专场」观察倒计时，点「重置倒计时演示」可把开抢时间重新拨回 3 分钟后，反复演示</li>
        <li>排队中刷新页面再点一次，验证 <b>RequestId 复用</b>，不会产生重复订单</li>
        <li>运行后端 <code>SeckillOverSellTest</code>，300 并发验证不超卖</li>
      </ol>
    </section>

    <footer>
      <p>仅供教学演示 · 前端防重只是体验优化，幂等的最终依据是数据库唯一索引</p>
      <p class="follow">更多项目，请关注公众号：<strong>Rain的Java大神之路</strong></p>
    </footer>
  </main>
</template>

<style scoped>
.page {
  max-width: 720px;
  margin: 0 auto;
  padding: 32px 16px 64px;
}

.hero {
  text-align: center;
  margin-bottom: 24px;
}

.tag {
  display: inline-block;
  background: #eef2ff;
  color: #4f46e5;
  border-radius: 999px;
  padding: 4px 12px;
  font-size: 13px;
}

h1 {
  margin: 12px 0 8px;
  font-size: 28px;
}

.sub {
  color: #6b7280;
  font-size: 13px;
}

.card {
  background: #fff;
  border-radius: 14px;
  padding: 24px;
  margin-bottom: 20px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
}

.row {
  display: flex;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 20px;
}

label {
  flex: 1;
  min-width: 220px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 14px;
  color: #374151;
}

input,
select {
  padding: 10px 12px;
  border: 1px solid #d1d5db;
  border-radius: 8px;
  font-size: 15px;
}

.countdown {
  text-align: center;
  margin-bottom: 16px;
  font-size: 16px;
  color: #b45309;
}

.countdown strong {
  font-size: 24px;
  font-variant-numeric: tabular-nums;
}

.buy {
  width: 100%;
  padding: 16px;
  font-size: 18px;
  color: #fff;
  background: #f43f5e;
  border: 0;
  border-radius: 12px;
  cursor: pointer;
}

.buy:disabled {
  background: #fda4af;
  cursor: not-allowed;
}

.status {
  margin-top: 16px;
  padding: 14px;
  border-radius: 10px;
  background: #f9fafb;
  font-size: 14px;
}

.status.success {
  background: #ecfdf5;
  color: #047857;
}

.status.soldout,
.status.failed {
  background: #fef2f2;
  color: #b91c1c;
}

.status.queued,
.status.pending {
  background: #eff6ff;
  color: #1d4ed8;
}

.order {
  margin-top: 6px;
  font-family: monospace;
}

.actions {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 14px;
}

.ghost {
  background: none;
  border: 1px dashed #9ca3af;
  color: #6b7280;
  padding: 8px 16px;
  border-radius: 8px;
  cursor: pointer;
}

.ghost.strong {
  border-style: solid;
  border-color: #4f46e5;
  color: #4f46e5;
  background: #eef2ff;
}

h2 {
  font-size: 18px;
  margin-bottom: 12px;
}

ol {
  padding-left: 20px;
  line-height: 2;
  font-size: 14px;
  color: #374151;
}

footer {
  text-align: center;
  color: #9ca3af;
  font-size: 12px;
}

.follow {
  margin-top: 10px;
  font-size: 14px;
  color: #4f46e5;
}

.follow strong {
  font-weight: 600;
}
</style>
