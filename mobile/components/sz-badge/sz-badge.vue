<template>
  <text class="sz-badge" :class="'sz-badge-' + computedType">{{ computedText }}</text>
</template>

<script>
/**
 * 状态标签：传入状态编码或自定义文字。
 */
import { statusName, statusType } from '../../utils/format.js'

export default {
  name: 'sz-badge',
  props: {
    value: { type: [String, Number], default: '' },
    text: { type: String, default: '' },
    type: { type: String, default: '' },
  },
  computed: {
    computedText() {
      return this.text || statusName(this.value)
    },
    computedType() {
      return this.type || statusType(this.value)
    },
  },
}
</script>

<style scoped>
.sz-badge {
  display: inline-block;
  padding: 2rpx 14rpx;
  border-radius: 999rpx;
  font-size: 22rpx;
  line-height: 34rpx;
  white-space: nowrap;
}
.sz-badge-success { background: #dcfce7; color: #166534; }
.sz-badge-warn { background: #fef3c7; color: #92400e; }
.sz-badge-danger { background: #fee2e2; color: #991b1b; }
.sz-badge-info { background: #dbeafe; color: #1e40af; }
.sz-badge-primary { background: #dcfce7; color: #14532d; }
.sz-badge-muted { background: #f3f4f6; color: #4b5563; }
</style>
