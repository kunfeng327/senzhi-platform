<template>
  <view class="qa-page">
    <!-- 页面对游客开放，提问须登录 -->
    <view v-if="!me" class="sz-page">
      <view class="sz-card-box">
        <view class="sz-title">知道智能问答</view>
        <view class="sz-muted" style="margin: 12rpx 0 24rpx">回答由平台知识库关键词匹配生成（模拟模式）。登录后即可提问。</view>
        <view class="sz-btn-primary" style="display: inline-block" @click="goLogin">登录 / 注册</view>
      </view>
    </view>

    <template v-else>
      <!-- 会话：横向滑动的历史会话 -->
      <view class="qa-top">
        <view class="qa-new" @click="newSession">新建</view>
        <scroll-view scroll-x class="qa-sessions">
          <view class="qa-session" :class="{ active: current === Number(s.id) }" v-for="s in sessions" :key="s.id" @click="openSession(s.id)">
            <text class="qa-session-title">{{ s.title }}</text>
            <text class="qa-session-del" @click.stop="removeSession(s)">×</text>
          </view>
        </scroll-view>
      </view>

      <scroll-view scroll-y class="qa-msgs" :scroll-into-view="anchor" scroll-with-animation>
        <view v-if="!messages.length" class="qa-empty">
          <view class="qa-hello">你好，我是森知问答助手</view>
          <view class="sz-muted">模拟模式：可以问我物种认识、影像采集、观察记录、平台操作</view>
          <view class="qa-suggest-box">
            <view v-for="q in suggestions" :key="q" class="qa-suggest" @click="askText(q)">{{ q }}</view>
          </view>
        </view>

        <view v-for="m in messages" :key="m.id !== undefined ? 'm' + m.id : 'local'" class="qa-row" :class="m.role === 'USER' ? 'user' : 'assistant'">
          <view class="qa-bubble">{{ m.content }}</view>
        </view>
        <!-- 助手消息下方的模拟模式标注与引用条目 -->
        <view v-for="(m, i) in assistantMeta" :key="'meta' + i" class="qa-meta">
          <view class="qa-mode">模拟模式 · 关键词匹配生成 · {{ modeName(m.answer_mode) }}</view>
          <view class="qa-refs">
            <view v-for="(ref, j) in m.references || []" :key="j" class="qa-ref" :class="{ primary: ref.targetType === 'LINK_SPECIES' }" @click="openReference(ref, m)">{{ ref.name }}</view>
            <view v-if="m.answer_mode !== 'NO_MATCH'" class="qa-ref" @click="toExpert(m)">请教专家</view>
          </view>
        </view>
        <view id="qa-bottom" style="height: 8rpx"></view>
      </scroll-view>

      <view class="qa-input">
        <input class="qa-draft" v-model="draft" confirm-type="send" :disabled="sending" maxlength="1000"
               placeholder="输入问题" @confirm="send" />
        <view class="qa-send" :class="{ disabled: sending || !draft.trim() }" @click="send">{{ sending ? '…' : '发送' }}</view>
      </view>
    </template>
  </view>
</template>

<script>
/**
 * 知道智能问答（移动端）：会话列表 + 聊天。回答均为模拟模式，引用只指向真实条目。
 */
import { get, post } from '../../utils/request.js'
import { getMe, refreshMe } from '../../utils/auth.js'
import { fmtDate } from '../../utils/format.js'
import { goQuestion } from '../expert/common.js'

const MODE_NAMES = { SPECIES_MATCH: '命中物种档案', RULE_MATCH: '命中问答样例关键词', NO_MATCH: '未找到匹配内容' }

export default {
  data() {
    return {
      me: getMe(),
      sessions: [],
      total: 0,
      current: null,
      messages: [],
      draft: '',
      sending: false,
      anchor: '',
      suggestions: ['麻雀有什么特征？', '如何提交有效的野外观察记录？', '识图支持哪些图片格式？', '如何成为平台专家？'],
    }
  },
  computed: {
    /** 助手消息及其前一条用户消息（用于转专家时带入原问题） */
    assistantMeta() {
      const list = []
      let lastUser = null
      this.messages.forEach((m) => {
        if (m.role === 'USER') lastUser = m
        else list.push(Object.assign({ questionId: lastUser ? lastUser.id : null }, m))
      })
      return list
    },
  },
  onShow() {
    refreshMe().then((user) => {
      const login = !!user
      const wasLogin = !!this.me
      this.me = user
      if (login && !wasLogin) this.loadSessions()
    })
  },
  methods: {
    goLogin() {
      uni.navigateTo({ url: '/pages/home/login?redirect=' + encodeURIComponent('/pages/qa/index') })
    },
    modeName(mode) {
      return MODE_NAMES[mode] || mode || ''
    },
    fmtDate,
    scrollBottom() {
      // 交替使用两个锚点，保证连续提问时也会滚到底部
      this.anchor = this.anchor === 'qa-bottom' ? '' : 'qa-bottom'
    },
    async loadSessions() {
      try {
        const data = await get('/api/chat/sessions', { pageNum: 1, pageSize: 20 })
        this.sessions = data.list || []
        this.total = data.total || 0
        // 未选中会话时默认打开最近的一个
        if (this.current === null && this.sessions.length) await this.openSession(this.sessions[0].id)
        this.scrollBottom()
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    async openSession(id) {
      this.current = Number(id)
      try {
        this.messages = await get('/api/chat/sessions/' + id + '/messages')
        this.scrollBottom()
      } catch (err) {
        this.current = null
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    async removeSession(s) {
      const ok = await this.confirmDelete(s.title)
      if (!ok) return
      try {
        await post('/api/chat/sessions/' + s.id + '/delete')
        uni.showToast({ title: '已删除', icon: 'success' })
        if (this.current === Number(s.id)) {
          this.current = null
          this.messages = []
        }
        await this.loadSessions()
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    confirmDelete(title) {
      return new Promise((resolve) => uni.showModal({
        title: '删除会话', content: '确定删除会话「' + title + '」吗？', success: (res) => resolve(!!res.confirm), fail: () => resolve(false),
      }))
    },
    async newSession() {
      try {
        const s = await post('/api/chat/sessions', {})
        this.current = Number(s.id)
        this.messages = []
        await this.loadSessions()
      } catch (err) {
        uni.showToast({ title: err.message, icon: 'none' })
      }
    },
    askText(text) {
      this.draft = text
      this.send()
    },
    async send() {
      const content = this.draft.trim()
      if (!content || this.sending) return
      this.sending = true
      this.draft = ''
      this.messages.push({ role: 'USER', content })
      this.scrollBottom()
      try {
        const res = await post('/api/chat/ask', { sessionId: this.current, content })
        this.current = Number(res.session_id)
        this.messages.push({ id: res.message_id, role: 'ASSISTANT', content: res.answer, answer_mode: res.mode, references: res.references })
        this.loadSessions()
      } catch (err) {
        // 发送失败：撤回刚显示的消息并放回输入框
        this.messages.pop()
        this.draft = content
        if (!this.messages.length) this.current = null
        uni.showToast({ title: err.message, icon: 'none' })
      }
      this.sending = false
      this.scrollBottom()
    },
    /** 引用条目：物种跳图鉴详情，知识条目弹窗显示简介，未命中时给出两个入口 */
    openReference(ref, m) {
      if (ref.targetType === 'SPECIES') {
        uni.navigateTo({ url: '/pages/species/detail?id=' + ref.targetId })
      } else if (ref.targetType === 'ENTITY') {
        uni.showModal({
          title: '知识条目：' + ref.name,
          content: (ref.note ? ref.note + '\n' : '') + (ref.summary || '平台知识条目'),
          showCancel: false,
          confirmText: '知道了',
        })
      } else if (ref.targetType === 'LINK_SPECIES') {
        uni.switchTab({ url: '/pages/species/index' })
      } else {
        this.toExpert(m)
      }
    },
    toExpert(m) {
      uni.navigateTo({ url: '/pages/expert/index?fromChat=' + (m.questionId || '') })
    },
  },
  // 首次进入且已登录时加载会话
  onLoad() {
    if (getMe()) this.loadSessions()
  },
}
</script>

<style scoped>
.qa-page { display: flex; flex-direction: column; height: 100vh; background: #f5f7f5; }
.qa-top { display: flex; align-items: center; padding: 16rpx 24rpx 8rpx; background: #fff; }
.qa-new { flex-shrink: 0; margin-right: 16rpx; padding: 0 30rpx; height: 68rpx; line-height: 68rpx; border-radius: 34rpx; background: #166534; color: #fff; font-size: 26rpx; }
.qa-sessions { flex: 1; white-space: nowrap; height: 68rpx; }
.qa-session { display: inline-flex; align-items: center; max-width: 380rpx; margin-right: 12rpx; padding: 0 12rpx 0 22rpx; height: 68rpx; line-height: 68rpx; border-radius: 34rpx; background: #f3f6f3; border: 1rpx solid #e3e8e3; }
.qa-session.active { background: #dcfce7; border-color: #86efac; }
.qa-session-title { font-size: 26rpx; overflow: hidden; text-overflow: ellipsis; }
.qa-session-del { margin-left: 10rpx; padding: 0 10rpx; color: #9ca3af; font-size: 32rpx; }
.qa-msgs { flex: 1; padding: 20rpx 24rpx; box-sizing: border-box; }
.qa-empty { text-align: center; padding: 60rpx 0; }
.qa-hello { font-size: 32rpx; font-weight: 600; color: #14532d; margin-bottom: 12rpx; }
.qa-suggest-box { margin-top: 24rpx; }
.qa-suggest { display: inline-block; margin: 8rpx; padding: 0 24rpx; height: 68rpx; line-height: 68rpx; border-radius: 34rpx; background: #fff; border: 1rpx solid #e3e8e3; color: #374151; font-size: 24rpx; }
.qa-row { display: flex; margin-bottom: 12rpx; }
.qa-row.user { justify-content: flex-end; }
.qa-bubble { max-width: 80%; padding: 16rpx 22rpx; border-radius: 18rpx; font-size: 28rpx; line-height: 1.7; word-break: break-all; white-space: pre-wrap; background: #fff; }
.qa-row.assistant .qa-bubble { background: #fff; border-top-left-radius: 4rpx; }
.qa-row.user .qa-bubble { background: #166534; color: #fff; border-top-right-radius: 4rpx; }
.qa-meta { margin: -4rpx 0 20rpx 0; }
.qa-mode { font-size: 22rpx; color: #92400e; background: #fef3c7; display: inline-block; padding: 4rpx 16rpx; border-radius: 999rpx; }
.qa-refs { display: flex; flex-wrap: wrap; margin-top: 10rpx; }
.qa-ref { margin: 0 10rpx 10rpx 0; padding: 0 22rpx; height: 68rpx; line-height: 68rpx; border-radius: 34rpx; background: #fff; border: 1rpx solid #166534; color: #166534; font-size: 24rpx; }
.qa-ref.primary { background: #166534; color: #fff; }
.qa-input { display: flex; align-items: center; padding: 16rpx 24rpx 34rpx; background: #fff; }
.qa-draft { flex: 1; height: 76rpx; background: #f5f7f5; border-radius: 38rpx; padding: 0 28rpx; font-size: 28rpx; }
.qa-send { margin-left: 16rpx; padding: 0 34rpx; height: 76rpx; line-height: 76rpx; border-radius: 38rpx; background: #166534; color: #fff; font-size: 28rpx; }
.qa-send.disabled { background: #c7d6c9; }
</style>
