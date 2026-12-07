<template>
  <view class="sz-page">
    <view v-if="!admin" class="sz-tip">知识维护仅系统管理员可用。</view>
    <sz-list v-else ref="list" :config="config" @detail="openDetail" />
  </view>
</template>

<script>
/**
 * 知识维护（管理员）：物种档案的新增、编辑、删除。
 * 分类树、知识条目与关系的完整维护在桌面端完成；移动端以档案维护为主。
 */
import { isAdmin } from '../../utils/auth.js'

export default {
  data() {
    return {
      admin: isAdmin(),
      config: {
        api: '/api/species',
        fixedParams: { status: 'ALL' },
        titleKey: 'name',
        typeLabel: '物种',
        badgeKey: 'status',
        keywordPlaceholder: '名称 / 学名 / 物种编号',
        filters: [{ key: 'category', label: '类别', type: 'select',
          options: [{ value: 'ANIMAL', label: '动物' }, { value: 'PLANT', label: '植物' }] }],
        columns: [
          { key: 'scientific_name', title: '学名' },
          { key: 'category', title: '类别', type: 'badge' },
          { key: 'taxon_name', title: '分类节点' },
          { key: 'protection_level', title: '保护等级' },
        ],
        canDelete: () => true,
        deleteNote: '仍被样本、观察记录引用的物种不能删除。',
        form: {
          fields: [
            { key: 'name', label: '中文名', required: true },
            { key: 'scientificName', label: '学名', required: true },
            { key: 'category', label: '类别', type: 'select', required: true,
              options: [{ value: 'ANIMAL', label: '动物' }, { value: 'PLANT', label: '植物' }] },
            { key: 'taxonId', label: '所属分类节点编号', type: 'number', required: true,
              help: '在图鉴分类树中查看节点编号（须选择到属或种级）' },
            { key: 'habitat', label: '生境' },
            { key: 'protectionLevel', label: '保护等级', help: '不确定不要填写' },
            { key: 'protectionSource', label: '保护等级来源', help: '录入保护等级时必填' },
            { key: 'source', label: '资料来源' },
            { key: 'status', label: '状态', type: 'select',
              options: [{ value: 'PUBLISHED', label: '已发布' }, { value: 'DRAFT', label: '草稿' }] },
            { key: 'features', label: '形态特征', type: 'textarea' },
            { key: 'description', label: '简介', type: 'textarea' },
            { key: 'imageAttachmentId', label: '物种图片', type: 'upload', visibility: 'PUBLIC' },
          ],
          // 列表行使用下划线列名，提交前转换成接口需要的驼峰字段
          beforeSubmit: (v, editing) => ({
            name: v.name, scientificName: v.scientificName, category: v.category, taxonId: Number(v.taxonId),
            habitat: v.habitat, protectionLevel: v.protectionLevel, protectionSource: v.protectionSource,
            source: v.source, status: v.status, features: v.features, description: v.description,
            imageAttachmentId: v.imageAttachmentId || (editing ? editing.image_attachment_id : null),
          }),
        },
      },
    }
  },
  onLoad() {
    if (!isAdmin()) {
      uni.showToast({ title: '请先登录系统管理员账号', icon: 'none' })
    }
  },
  methods: {
    /** 点击记录进入编辑：列表行是下划线列名，转成表单的驼峰字段后打开表单 */
    openDetail(row) {
      this.$refs.list.openForm(row, {
        scientificName: row.scientific_name, taxonId: row.taxon_id,
        protectionLevel: row.protection_level, protectionSource: row.protection_source,
        status: row.status, imageAttachmentId: row.image_attachment_id,
      })
    },
  },
}
</script>
