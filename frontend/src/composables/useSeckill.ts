/**
 * Copyright (c) 2026 Rain的Java大神之路
 * 更多项目，请关注公众号：Rain的Java大神之路
 */
import { computed, ref, type Ref } from 'vue'

/** 秒杀状态机：收口所有按钮状态，天然防连点 */
export type Phase =
  | 'loading'   // 引导接口加载中
  | 'countdown' // 活动未开始，倒计时
  | 'idle'      // 可抢购
  | 'pending'   // 提交中
  | 'queued'    // 已受理，排队等待结果
  | 'success'   // 抢购成功
  | 'soldout'   // 已售罄
  | 'failed'    // 失败（重复 / 下单失败）
  | 'ended'     // 活动结束或不可用

export interface Boot {
  serverNow: number
  startAt: number
  endAt: number
  path: string
  name: string
}

export function useSeckill(activityId: Ref<string>, userId: Ref<string>) {
  const phase = ref<Phase>('loading')
  const tip = ref('')
  const orderNo = ref('')
  const activityName = ref('')
  const remainMs = ref(0)
  const offset = ref(0)   // 服务端时间 - 本地时间

  let boot: Boot | null = null
  let disposed = false
  let generation = 0      // 切换活动/用户时让旧的异步回调失效
  let clockTimer: number | undefined

  const requestKey = computed(
    () => `seckill:${activityId.value}:${userId.value}:request`
  )
  const correctedNow = () => Date.now() + offset.value

  /** 引导：服务端校时 + 拉取活动信息与提交路径 */
  async function bootstrap() {
    const gen = ++generation
    phase.value = 'loading'
    try {
      // 亮点①：performance.now() 测 RTT，不受用户改系统时间影响；半 RTT 补偿网络耗时
      const t0 = performance.now()
      const res = await fetch(`/api/seckill/bootstrap?activityId=${activityId.value}`)
      if (gen !== generation || disposed) return
      if (!res.ok) {
        phase.value = 'ended'
        tip.value = '活动不存在或未就绪'
        return
      }
      const b: Boot = await res.json()
      offset.value = b.serverNow + (performance.now() - t0) / 2 - Date.now()
      boot = b
      activityName.value = b.name
      startClock(gen)

      const now = correctedNow()
      if (now < b.startAt) {
        phase.value = 'countdown'
        tip.value = '活动尚未开始'
      } else if (now > b.endAt) {
        phase.value = 'ended'
        tip.value = '活动已经结束'
      } else {
        phase.value = 'idle'
        tip.value = '活动进行中，可以下单'
      }
    } catch {
      if (gen !== generation) return
      phase.value = 'ended'
      tip.value = '后端服务不可用，请先启动 backend'
    }
  }

  function startClock(gen: number) {
    window.clearInterval(clockTimer)
    clockTimer = window.setInterval(() => {
      if (!boot || disposed || gen !== generation) return
      const now = correctedNow()
      remainMs.value = Math.max(0, boot.startAt - now)
      if (now >= boot.startAt && phase.value === 'countdown') {
        bootstrap()   // 到点重新引导
      } else if (now > boot.endAt && (phase.value === 'idle' || phase.value === 'countdown')) {
        phase.value = 'ended'
        tip.value = '活动已经结束'
      }
    }, 200)
  }

  /** 亮点②：同一次抢购的重试必须复用同一个 RequestId，避免重复下单 */
  function getRequestId(): string {
    let id = sessionStorage.getItem(requestKey.value)
    if (!id) {
      id = crypto.randomUUID()
      sessionStorage.setItem(requestKey.value, id)
    }
    return id
  }

  /** 亮点③：状态机 + 单飞锁，不用 debounce 合并提交 */
  async function buy() {
    if (phase.value !== 'idle' || !boot) return
    const gen = generation
    phase.value = 'pending'
    tip.value = '正在提交…'
    const requestId = getRequestId()
    try {
      const r = await fetch(boot.path, {
        method: 'POST',
        headers: {
          'X-Request-Id': requestId,
          'X-User-Id': userId.value
        }
      })
      if (gen !== generation || disposed) return
      if (!r.ok) throw new Error(`HTTP ${r.status}`)
      const data = await r.json()

      if (data.code === 'PROCESSING') {
        phase.value = 'queued'          // 乐观 UI：立刻显示“排队中”
        tip.value = data.message
        pollResult(requestId, gen)
      } else if (data.code === 'SOLD_OUT') {
        phase.value = 'soldout'
        tip.value = data.message
        sessionStorage.removeItem(requestKey.value)
      } else {
        phase.value = 'failed'
        tip.value = data.message
      }
    } catch {
      if (gen !== generation) return
      // 网络抖动：不生成新 requestId，用原请求重试
      phase.value = 'idle'
      tip.value = '网络抖动，请重试（复用原请求，不会重复下单）'
    }
  }

  /** 亮点④：指数退避 + 随机抖动，大量用户轮询也不会打挂查询接口 */
  async function pollResult(requestId: string, gen: number, attempt = 0) {
    if (disposed || gen !== generation) return
    if (attempt > 12) {
      tip.value = '仍在排队，请稍后查询'
      return
    }
    try {
      const r = await fetch(
        `/api/seckill/${activityId.value}/result/${requestId}`,
        { headers: { 'X-User-Id': userId.value } }
      )
      if (gen !== generation) return
      if (r.ok) {
        const data = await r.json()
        if (data.status === 'SUCCESS') {
          phase.value = 'success'
          orderNo.value = data.orderNo
          tip.value = '抢购成功！'
          return
        }
        if (data.status === 'FAILED') {
          phase.value = 'failed'
          tip.value = '下单失败，预占库存已释放，可重新参与'
          sessionStorage.removeItem(requestKey.value)
          return
        }
      }
      // 404：结果还没写入，继续轮询
    } catch {
      // 忽略单次错误，继续退避重试
    }
    const delay = Math.min(500 * 2 ** attempt, 3000) + Math.random() * 200
    window.setTimeout(() => pollResult(requestId, gen, attempt + 1), delay)
  }

  /**
   * 重置演示状态（仅清前端；一人一单仍由后端兜底）。
   * 任何状态都可点：清掉本地 RequestId 后重新引导，倒计时、已结束等状态也会同步刷新。
   */
  async function reset() {
    sessionStorage.removeItem(requestKey.value)
    orderNo.value = ''
    await bootstrap()
  }

  /**
   * 教学专用：重置后端演示数据（库存 / 订单 / 去重资格）。
   * 倒计时演示专场会额外把开抢时间重新拨到 3 分钟后，让倒计时可以反复演示。
   */
  async function resetDemo() {
    try {
      const r = await fetch(`/api/demo/reset/${activityId.value}`, { method: 'POST' })
      if (!r.ok) throw new Error(`HTTP ${r.status}`)
      sessionStorage.removeItem(requestKey.value)
      orderNo.value = ''
      await bootstrap()
    } catch {
      tip.value = '重置演示数据失败，请确认后端已启动'
    }
  }

  function dispose() {
    disposed = true
    window.clearInterval(clockTimer)
  }

  return { phase, tip, orderNo, activityName, remainMs, bootstrap, buy, reset, resetDemo, dispose }
}
