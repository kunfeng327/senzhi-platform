/**
 * 文件管理：登录用户管理本人上传的文件，管理员可管理全部文件。
 * 已关联业务数据的文件不能删除；支持上传图片、音频，删除由服务端逐项校验。
 */
(function () {
  'use strict';
  const esc = SZ.esc;
  const me = SZ.me();
  const admin = SZ.isAdmin();

  const list = SZ.list('#sz-page', {
    api: '/api/files',
    title: '文件管理',
    typeLabel: '文件',
    nameKey: 'original_name',
    keyword: { placeholder: '文件名' },
    filters: [{ key: 'mediaType', label: '类型', type: 'select', options: [['IMAGE', '图片'], ['AUDIO', '音频']] },
      { key: 'visibility', label: '可见性', type: 'select', options: [['PUBLIC', '公开'], ['PRIVATE', '私有']] }],
    columns: [
      { key: 'url', title: '文件', width: '190px', render: (v, row) => {
        if (row.media_type === 'AUDIO') {
          return '<audio controls preload="none" src="' + esc(v) + '" style="width:180px;vertical-align:middle"></audio>';
        }
        return row.media_type === 'IMAGE'
          ? '<a href="' + esc(v) + '" target="_blank"><img src="' + esc(v) + '" class="sz-thumb" alt="' + esc(row.original_name) + '"></a>'
          : '<a href="' + esc(v) + '?download=1" target="_blank">下载</a>';
      } },
      { key: 'original_name', title: '文件名', render: (v, row) =>
        '<a href="' + esc(row.url) + '" target="_blank">' + esc(v) + '</a>' },
      { key: 'media_type', title: '类型', render: (v) => SZ.status(v) },
      { key: 'visibility', title: '可见性', render: (v) => SZ.status(v) },
      { key: 'size', title: '大小', render: (v) => (Number(v) / 1024).toFixed(1) + ' KB' },
      { key: 'uploader_name', title: '上传人' },
      { key: 'relation_count', title: '关联业务数' },
      { key: 'created_at', title: '上传时间', render: (v) => SZ.fmtTime(v) },
    ],
    canDelete: (row) => {
      if (row.relation_count > 0) return '文件已关联业务数据，不能删除';
      return admin || row.uploader_id === me.id ? true : '只能删除本人上传的文件';
    },
    toolbar: [{
      title: '上传文件', onClick: () => upload(list),
    }],
  });

  function upload(l) {
    const body = document.createElement('div');
    body.innerHTML =
      '<div class="mb-3"><label class="form-label required">文件</label><input class="form-control" type="file" name="file">'
      + '<div class="form-text">图片 JPG/JPEG/PNG 不超过 10MB；音频 WAV/MP3 不超过 30MB。</div>'
      + '<div class="progress d-none mt-2"><div class="progress-bar"></div></div></div>'
      + '<div class="mb-3"><label class="form-label">可见性</label><select class="form-select" name="visibility">'
      + '<option value="PRIVATE">私有：仅本人及有权限的用户可见</option>'
      + '<option value="PUBLIC">公开：可用于图鉴、帖子等公开内容</option></select>'
      + '<div class="form-text">私有文件地址不能被未授权用户直接访问。</div></div>';
    const file = body.querySelector('[name=file]');
    file.addEventListener('change', () => {
      const limit = /\.wav$|\.mp3$/i.test(file.files[0] ? file.files[0].name : '') ? 30 : 10;
      if (file.files[0] && file.files[0].size > limit * 1024 * 1024) {
        SZ.toast('文件不能超过 ' + limit + 'MB', 'danger');
        file.value = '';
      }
    });
    SZ.modal({
      title: '上传文件', body, size: 'md', submitText: '开始上传',
      onSubmit: async () => {
        if (!file.files[0]) throw new Error('请选择文件');
        const bar = body.querySelector('.progress');
        bar.classList.remove('d-none');
        const att = await SZ.upload(file.files[0], body.querySelector('[name=visibility]').value,
          (p) => { bar.querySelector('.progress-bar').style.width = p + '%'; });
        SZ.toast('上传成功：' + att.originalName, 'success');
        l.reload();
      },
    });
  }
})();
