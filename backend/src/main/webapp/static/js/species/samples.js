/**
 * 样本库：图像与声音样本（游客可浏览）。登录用户可上传样本，
 * 仅上传者和管理员可修改、删除；同一份媒体只计一条样本。
 */
(function () {
  'use strict';
  const me = SZ.me();
  const admin = SZ.isAdmin();
  const speciesFilter = { key: 'speciesId', label: '物种', type: 'select', url: '/api/species/options' };
  const mediaCol = {
    key: 'media_type', title: '样本', width: '180px',
    render: (v, row) => (v === 'AUDIO'
      ? '<audio controls preload="none" src="' + SZ.esc(row.url) + '" style="width:170px;vertical-align:middle"></audio>'
      : '<a href="' + SZ.esc(row.url) + '" target="_blank"><img src="' + SZ.esc(row.url) + '" class="sz-thumb" alt="样本图片"></a>'),
  };
  const columns = [
    mediaCol,
    { key: 'sample_no', title: '样本编号' },
    { key: 'species_name', title: '物种', render: (v, row) => (v
      ? '<a href="' + SZ.ctx + '/pages/species/detail?id=' + row.species_id + '">' + SZ.esc(v) + '</a>'
      : '<span class="text-muted">待鉴定</span>') },
    { key: 'media_type', title: '类型', render: (v) => SZ.status(v) },
    { key: 'source', title: '来源', render: (v) => SZ.status(v) },
    { key: 'creator_name', title: '上传人' },
    { key: 'collected_at', title: '采集时间', render: (v) => SZ.fmtTime(v) },
  ];

  SZ.list('#sz-page', {
    api: '/api/species/samples',
    title: '样本库',
    typeLabel: '样本',
    nameKey: 'sample_no',
    pageSize: 12,
    fixedParams: { speciesId: SZ.qs('speciesId') || undefined, mediaType: SZ.qs('mediaType') || undefined },
    keyword: { placeholder: '物种名称 / 样本编号' },
    columns,
    filters: [speciesFilter, { key: 'mediaType', label: '类型', type: 'select', options: [['IMAGE', '图像'], ['AUDIO', '音频']] },
      { key: 'source', label: '来源', type: 'select', options: [['MANUAL', '手工录入'], ['OBSERVE', '观察记录'], ['IDENTIFY', '识图知音'], ['TASK', '调查任务']] }],
    canDelete: (row) => {
      if (!me) return '游客无删除权限，请先登录';
      return admin || row.creator_id === me.id ? true : '仅上传者或管理员可删除';
    },
    form: me ? {
      addTitle: '上传样本',
      fields: [
        { key: 'attachmentId', label: '媒体文件', type: 'upload', required: true, cols: 12,
          help: '图片 JPG/JPEG/PNG 不超过 10MB；音频 WAV/MP3 不超过 30MB。一份文件只登记一条样本。' },
        { key: 'speciesId', label: '物种', type: 'select', url: '/api/species/options', cols: 12, help: '暂不能确定物种可不选，样本进入待鉴定。' },
        { key: 'description', label: '说明', type: 'textarea', maxlength: 500, cols: 12 },
      ],
      beforeSubmit: (values) => ({
        attachmentId: values.attachmentId,
        speciesId: values.speciesId || null,
        description: values.description || null,
      }),
    } : undefined,
  });
})();
