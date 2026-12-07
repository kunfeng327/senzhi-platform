<script>
/**
 * 移动端入口：启动时从服务端确认登录状态。
 */
import { refreshMe } from './utils/auth.js'

export default {
  onLaunch() {
    refreshMe()
  },
}
</script>

<style>
/* 全局公共样式：自然生态主题 */
page {
  background: #f5f7f5;
  color: #1f2937;
  font-size: 28rpx;
}
.sz-page {
  padding: 24rpx;
}
.sz-card-box {
  background: #fff;
  border-radius: 18rpx;
  padding: 24rpx;
  margin-bottom: 20rpx;
}
.sz-section-title {
  font-size: 30rpx;
  font-weight: 600;
  color: #14532d;
  margin: 20rpx 0 14rpx;
  padding-left: 16rpx;
  border-left: 6rpx solid #166534;
}
.sz-row {
  display: flex;
  align-items: center;
}
.sz-btn-primary {
  background: #166534;
  color: #fff;
  border-radius: 999rpx;
  font-size: 28rpx;
  text-align: center;
  padding: 0 32rpx;
  height: 76rpx;
  line-height: 76rpx;
}
.sz-btn-primary.disabled {
  background: #c7d6c9;
}
.sz-btn-outline {
  border: 1rpx solid #166534;
  color: #166534;
  border-radius: 999rpx;
  font-size: 26rpx;
  text-align: center;
  padding: 0 28rpx;
  height: 68rpx;
  line-height: 66rpx;
}
.sz-btn-danger {
  border: 1rpx solid #fecaca;
  color: #dc2626;
  background: #fff;
}
.sz-muted {
  color: #6b7280;
  font-size: 24rpx;
}
.sz-title {
  font-size: 34rpx;
  font-weight: 600;
  color: #14532d;
}
.sz-kv {
  display: flex;
  font-size: 26rpx;
  line-height: 46rpx;
}
.sz-kv-label {
  width: 180rpx;
  color: #6b7280;
  flex-shrink: 0;
}
.sz-kv-value {
  flex: 1;
  word-break: break-all;
}
.sz-textarea {
  width: 100%;
  min-height: 160rpx;
  background: #f5f7f5;
  border-radius: 12rpx;
  padding: 16rpx 20rpx;
  font-size: 28rpx;
  box-sizing: border-box;
}
.sz-input {
  min-height: 72rpx;
  background: #f5f7f5;
  border-radius: 12rpx;
  padding: 16rpx 20rpx;
  font-size: 28rpx;
  box-sizing: border-box;
}
.sz-tip {
  background: #fef3c7;
  color: #92400e;
  font-size: 24rpx;
  padding: 12rpx 20rpx;
  border-radius: 12rpx;
  margin: 12rpx 0;
}
.sz-empty {
  text-align: center;
  color: #9ca3af;
  padding: 100rpx 0;
  font-size: 26rpx;
}
</style>
