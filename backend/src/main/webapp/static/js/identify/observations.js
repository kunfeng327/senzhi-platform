/**
 * 观察记录：列表（按数据范围）、新增 / 编辑（地图取点）、提交、申请复核、
 * 详情（样本与附件管理、复核历史）、受控删除。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;

  const SOURCES = [['GPS', 'GPS/系统定位'], ['MAP', '地图选点'], ['MANUAL', '手工输入'], ['SIMULATED', '测试模拟']];
  const SCOPES = [['FUZZY', '模糊位置'], ['PRECISE', '精确位置'], ['PRIVATE', '私有']];
  const CONCLUSIONS = [['CONFIRMED', '确认'], ['NEED_MATERIAL', '需补充材料'], ['UNCERTAIN', '暂不能确定']];
  const EDITABLE = ['DRAFT', 'NEED_FIX'];

  const page = document.querySelector('#sz-page');
  /** 已创建的地图；表单或弹窗关闭时销毁 */
  let maps = [];
  let list = null;
  let openedFromUrl = false;

  page.innerHTML = '<div data-role="list"></div>';

  const isOwn = (row) => !!SZ.me() && (SZ.isAdmin() || row.user_id === SZ.me().id);
  const isEditable = (row) => EDITABLE.includes(row.status);

  function destroyMaps() {
    maps.forEach((m) => m.map.remove());
    maps = [];
  }

  // ---------------- 列表与表单 ----------------

  list = SZ.list(page.querySelector('[data-role="list"]'), {
    api: '/api/observations',
    title: '观察记录',
    typeLabel: '观察记录',
    nameKey: 'observe_no',
    keyword: { placeholder: '编号 / 物种 / 暂定名' },
    filters: [
      { key: 'status', label: '状态', type: 'select', options: [['DRAFT', '草稿'], ['SUBMITTED', '已提交'], ['NEED_FIX', '需补正'], ['APPROVED', '已通过']] },
      { key: 'locationSource', label: '位置来源', type: 'select', options: SOURCES },
    ],
    columns: [
      { key: 'observe_no', title: '编号' },
      { key: 'species_name', title: '物种 / 暂定名', render: (v, row) => (v
        ? '<a href="' + SZ.ctx + '/pages/species/detail?id=' + row.species_id + '">' + esc(v) + '</a>'
        : (row.tentative_name ? esc(row.tentative_name) + ' <span class="text-muted small">（暂定名）</span>' : '<span class="text-muted">待鉴定</span>')) },
      { key: 'observe_date', title: '日期', render: (v) => SZ.fmtDate(v) },
      { key: 'status', title: '状态', render: (v) => SZ.status(v) },
      { key: 'location_source', title: '位置来源', render: (v) => SZ.status(v) },
      { key: 'identify_no', title: '任务', render: (v, row) => (v ? esc(v) + ' <span class="text-muted small">识别</span>' : (row.task_no ? esc(row.task_no) : '—')) },
      { key: 'area_name', title: '作业区', render: (v) => esc(v || '—') },
    ],
    canDelete: deleteReason,
    rowActions: [
      { title: '查看', onClick: (row) => openDetail(row.id) },
      { title: '编辑', show: (row) => isOwn(row) && isEditable(row), onClick: openEdit },
      { title: '提交', show: (row) => isOwn(row) && isEditable(row), onClick: (row) => submit(row) },
      {
        title: '申请复核',
        show: (row) => isOwn(row) && EDITABLE.concat('SUBMITTED').includes(row.status) && row.review_status !== 'REQUESTED',
        onClick: (row) => openDetail(row.id, 'request-review'),
      },
    ],
    form: {
      size: 'modal-lg',
      addTitle: '新增观察记录',
      editTitle: '编辑观察记录',
      defaults: { observeDate: today(), quantity: 1, locationSource: 'MAP', publicScope: 'FUZZY', status: 'DRAFT' },
      fields: [
        { key: 'speciesId', label: '物种', type: 'select', url: '/api/species/options', help: '不确定时可留空，在下方填写暂定名（如“待鉴定”）' },
        { key: 'tentativeName', label: '暂定名', maxlength: 64, placeholder: '不确定的物种可填“待鉴定”' },
        { key: 'observeDate', label: '观察日期', type: 'date', required: true },
        { key: 'quantity', label: '数量', type: 'number', min: 1, max: 99999, required: true },
        { key: 'habitat', label: '生境', maxlength: 64, placeholder: '如 城市林地、湿地' },
        { key: 'publicScope', label: '公开范围', type: 'select', options: SCOPES, help: '通过复核后，非私有记录的物种、生境与作业区名称对外公开，经纬度不公开' },
        { key: 'locationSource', label: '位置来源', type: 'select', options: SOURCES, required: true, help: '人工补位请选“手工输入”并填写原因，不能当作 GPS 实测' },
        { key: 'point', label: '观察位置', type: 'custom', required: true, cols: 12, render: pointPicker },
        { key: 'accuracyM', label: '定位精度（米）', type: 'number', min: 0, step: 0.1, help: '仅定位来源填写' },
        { key: 'locatedAt', label: '定位时间', type: 'datetime-local' },
        { key: 'manualReason', label: '人工补位原因', maxlength: 255, placeholder: '位置来源为手工输入时必填', cols: 12 },
        { key: 'status', label: '保存为', type: 'select', options: [['DRAFT', '草稿'], ['NEED_FIX', '需补正（暂不重新提交）'], ['SUBMITTED', '已提交']], help: '已提交须有位置，且物种与暂定名至少填一项' },
        { key: 'behavior', label: '行为', maxlength: 255 },
        { key: 'description', label: '说明', type: 'textarea', cols: 12 },
      ],
      beforeSubmit: (values) => {
        // 取点控件返回 [经度, 纬度]，提交时拆成服务端的两个数字字段
        const coords = values.point;
        const body = Object.assign({}, values);
        delete body.point;
        body.longitude = coords ? coords[0] : null;
        body.latitude = coords ? coords[1] : null;
        body.quantity = Number(body.quantity) || 1;
        body.accuracyM = body.accuracyM === '' ? null : Number(body.accuracyM);
        return body;
      },
    },
    onLoaded: (rows, inst) => {
      // 从其他页面（识别任务保存、识别任务详情）跳转而来时直接打开对应记录
      const id = SZ.qs('id');
      if (!openedFromUrl && id && rows.some((r) => String(r.id) === id)) {
        openedFromUrl = true;
        openDetail(Number(id));
      }
      inst.tbody.querySelectorAll('tr').forEach((tr) => {
        tr.style.cursor = 'pointer';
        tr.onclick = (e) => {
          if (e.target.closest('button, input, a')) return;
          const row = rows[tr.rowIndex - 1];
          if (row) openDetail(row.id);
        };
      });
    },
  });

  // 表单每次打开都会重建取点地图：先销毁旧地图，关闭时同样销毁
  const openForm = list.openForm.bind(list);
  list.openForm = (row, overrides) => {
    destroyMaps();
    openForm(row, overrides);
  };
  list.formModalEl.firstChild.addEventListener('hidden.bs.modal', destroyMaps);

  /** 列表行字段是数据库列名，编辑前换成表单使用的提交字段名；先关闭详情弹窗避免两层弹窗叠加 */
  function openEdit(row) {
    const detail = document.getElementById('obs-modal');
    if (detail) window.bootstrap.Modal.getOrCreateInstance(detail.firstChild).hide();
    list.openForm(row, {
      speciesId: row.species_id || '',
      tentativeName: row.tentative_name || '',
      observeDate: row.observe_date,
      habitat: row.habitat,
      quantity: row.quantity,
      behavior: row.behavior,
      locationSource: row.location_source,
      point: row.longitude !== null && row.longitude !== undefined ? [Number(row.longitude), Number(row.latitude)] : null,
      accuracyM: row.accuracy_m === null || row.accuracy_m === undefined ? '' : row.accuracy_m,
      locatedAt: row.located_at,
      manualReason: row.manual_reason,
      publicScope: row.public_scope,
      status: row.status,
      description: row.description,
    });
  }

  /** 与服务端删除规则一致：本人；仅草稿或未关联任务的记录；已通过、待复核的不能删 */
  function deleteReason(row) {
    const me = SZ.me();
    if (!me) return '请先登录';
    if (!SZ.isAdmin() && row.user_id !== me.id) return '只能删除本人的观察记录';
    if (row.status === 'APPROVED') return '已通过专家复核的记录不能删除';
    if (row.review_status === 'REQUESTED') return '正在等待专家复核，不能删除';
    if (row.status !== 'DRAFT' && (row.task_id || row.identify_task_id)) return '仅草稿或未关联任务的记录可删除';
    return true;
  }

  async function submit(row) {
    if (!SZ.confirm('提交后将等待申请专家复核，确定提交观察记录「' + row.observe_no + '」吗？')) return;
    try {
      await SZ.api.post('/api/observations/' + row.id + '/submit');
      SZ.toast('已提交', 'success');
      list.reload();
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
  }

  /**
   * 观察位置取点控件（type:'custom'）：两个数字输入 + 地图，手填与地图双向同步。
   * get() 返回 [经度, 纬度] 或 null，由 beforeSubmit 拆成 longitude / latitude。
   */
  function pointPicker(holder, value) {
    holder.innerHTML = '<label class="form-label required">观察位置</label>'
      + '<div class="row g-2"><div class="col-6"><input type="number" step="0.000001" min="-180" max="180" class="form-control form-control-sm" data-role="lng" placeholder="经度 longitude"></div>'
      + '<div class="col-6"><input type="number" step="0.000001" min="-90" max="90" class="form-control form-control-sm" data-role="lat" placeholder="纬度 latitude"></div></div>'
      + '<div class="form-text">在地图上点击取点，或直接输入经纬度（WGS84，经度在前，6 位小数）。</div>'
      + '<div class="sz-map-holder"></div>';
    const lngInput = holder.querySelector('[data-role="lng"]');
    const latInput = holder.querySelector('[data-role="lat"]');
    const init = typeof value === 'string' ? value.split(',').map(Number) : value;
    if (Array.isArray(init) && init.length === 2) {
      lngInput.value = Number(init[0]).toFixed(6);
      latInput.value = Number(init[1]).toFixed(6);
    }
    let map = null;
    const read = () => {
      if (lngInput.value === '' || latInput.value === '') return null;
      return [parseFloat(lngInput.value), parseFloat(latInput.value)];
    };
    const sync = () => {
      const point = read();
      if (map && point) map.setPoint(point);
    };
    lngInput.addEventListener('change', sync);
    latInput.addEventListener('change', sync);
    return {
      get: read,
      validate() {
        const point = read();
        return point && (point[0] < -180 || point[0] > 180 || point[1] < -90 || point[1] > 90)
          ? '经度须在 -180 至 180 之间，纬度须在 -90 至 90 之间' : null;
      },
      afterShow() {
        const point = read();
        map = SZ.map(holder.querySelector('.sz-map-holder'), {
          center: point || undefined, zoom: 14, draw: 'point',
          onChange: (boundary, picked) => {
            if (picked) {
              lngInput.value = Number(picked[0]).toFixed(6);
              latInput.value = Number(picked[1]).toFixed(6);
            }
          },
        });
        maps.push(map);
        map.redraw();
      },
    };
  }

  function today() {
    const d = new Date();
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  }

  // ---------------- 详情弹窗 ----------------

  function getModal() {
    let el = document.getElementById('obs-modal');
    if (!el) {
      el = document.createElement('div');
      el.id = 'obs-modal';
      el.innerHTML = '<div class="modal fade" tabindex="-1"><div class="modal-dialog modal-lg modal-dialog-scrollable"><div class="modal-content">'
        + '<div class="modal-header"><h5 class="modal-title"></h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>'
        + '<div class="modal-body"></div></div></div></div>';
      document.body.appendChild(el);
    }
    return {
      body: el.querySelector('.modal-body'),
      show(title, html) {
        el.querySelector('.modal-title').textContent = title;
        this.body.innerHTML = html;
        window.bootstrap.Modal.getOrCreateInstance(el.firstChild).show();
      },
    };
  }

  async function openDetail(id, panelName) {
    let o;
    try {
      o = await SZ.api.get('/api/observations/' + id);
    } catch (err) {
      SZ.toast(err.message, 'danger');
      return;
    }
    const modal = getModal();
    modal.show('观察记录 ' + o.observe_no, renderDetail(o));
    bindDetail(modal.body, o, panelName);
  }

  function renderDetail(o) {
    const a = o.actions;
    const located = o.longitude !== null && o.longitude !== undefined;
    const samples = o.samples.map((s) => '<div class="col-md-4"><div class="border rounded p-2 h-100">'
      + (s.media_type === 'AUDIO'
        ? '<audio controls src="' + esc(s.url) + '" class="w-100"></audio>'
        : '<img src="' + esc(s.url) + '" class="img-fluid rounded" alt="' + esc(s.original_name || '') + '">')
      + '<div class="small mt-1">' + SZ.status(s.media_type) + ' ' + esc(s.sample_no) + '<br>'
      + esc(s.species_name || '待鉴定') + '<br><span class="text-muted">' + esc(s.original_name || '') + '</span></div>'
      + '<button type="button" class="btn btn-sm btn-outline-danger mt-1" data-remove="' + s.id + '"'
      + (a.canManageAttachments ? '' : ' disabled title="仅属主或管理员可变更样本，已通过复核的记录不可变更"') + '>解除关联</button>'
      + '</div></div>').join('');
    const verifications = o.verifications.map((v) => '<tr><td>' + esc(SZ.fmtTime(v.created_at)) + '</td><td>' + esc(v.expert_name || '')
      + '</td><td>' + SZ.status(v.conclusion) + '</td><td>' + esc(v.species_name || '—') + '</td><td>' + esc(v.opinion || '') + '</td></tr>').join('');
    const btn = (show, reason, label, action, cls) => '<button type="button" class="btn btn-sm ' + (cls || 'btn-outline-primary')
      + '" data-action="' + action + '"' + (show ? '' : ' disabled title="' + esc(reason || '') + '"') + '>' + esc(label) + '</button>';

    return '<dl class="row obs-dl">'
      + kv('编号', esc(o.observe_no)) + kv('记录人', esc(o.user_name || ''))
      + kv('物种 / 暂定名', o.species_name
        ? '<a href="' + SZ.ctx + '/pages/species/detail?id=' + o.species_id + '">' + esc(o.species_name) + '</a>'
        : esc(o.tentative_name || '待鉴定'))
      + kv('观察日期', SZ.fmtDate(o.observe_date)) + kv('数量', esc(o.quantity))
      + kv('生境', esc(o.habitat || '—')) + kv('行为', esc(o.behavior || '—'))
      + kv('观察位置', located ? Number(o.longitude).toFixed(6) + ', ' + Number(o.latitude).toFixed(6) : '未填写')
      + kv('位置来源', SZ.status(o.location_source)
        + (o.accuracy_m !== null && o.accuracy_m !== undefined ? '<span class="text-muted small">精度 ' + esc(o.accuracy_m) + ' 米</span>' : '')
        + (o.located_at ? '<span class="text-muted small">定位于 ' + SZ.fmtTime(o.located_at) + '</span>' : '')
        + (o.manual_reason ? '<div class="small text-muted">人工补位原因：' + esc(o.manual_reason) + '</div>' : ''))
      + kv('公开范围', SZ.status(o.public_scope)) + kv('作业区', esc(o.area_name || '—'))
      + kv('调查任务', esc(o.task_no || '—'))
      + kv('识别任务', o.identifyTask
        ? '<a href="' + SZ.ctx + '/pages/identify/index?task=' + o.identifyTask.id + '">' + esc(o.identifyTask.taskNo) + '</a>'
          + ' <span class="text-muted small">' + esc(o.identifyTask.taskTypeName) + '</span>' : '—')
      + kv('状态', SZ.status(o.status)) + kv('复核状态', SZ.status(o.review_status))
      + (o.review_comment ? kv('复核意见', esc(o.review_comment)) : '')
      + '<dt class="col-sm-3">说明</dt><dd class="col-sm-9">' + esc(o.description || '—') + '</dd>'
      + '</dl>'
      + '<div class="d-flex flex-wrap gap-2 mb-3">'
      + btn(a.canEdit, '仅草稿或需补正的本人记录可编辑', '编辑', 'edit')
      + btn(a.canSubmit, '仅草稿或需补正的本人记录可提交', '提交', 'submit')
      + btn(a.canRequestReview, '仅已提交、需补正且未在复核队列中的本人记录可申请', '申请复核', 'request-review')
      + btn(a.canReview, '仅专家或管理员可复核待处理的记录', '专家复核', 'review', 'btn-outline-warning')
      + '</div>'
      + '<div class="obs-panel mb-3" data-role="panel"></div>'
      + '<h6>样本与附件</h6>'
      + '<div class="row g-2 mb-2">' + (samples || '<div class="col-12 text-muted small">暂无样本</div>') + '</div>'
      + '<input type="file" class="form-control form-control-sm" multiple accept=".jpg,.jpeg,.png,.wav,.mp3,image/*,audio/*" data-role="upload"'
      + (a.canManageAttachments ? '' : ' disabled title="仅属主或管理员可变更样本，已通过复核的记录不可变更"') + '>'
      + '<div class="form-text">可选择多张图片（JPG/JPEG/PNG ≤10MB）或音频（WAV/MP3 ≤30MB），每份媒体保存为一条样本并关联到本记录。</div>'
      + '<h6 class="mt-3">复核历史</h6>'
      + (verifications
        ? '<div class="table-responsive"><table class="table table-sm"><thead><tr><th>时间</th><th>专家</th><th>结论</th><th>结论物种</th><th>意见</th></tr></thead><tbody>' + verifications + '</tbody></table></div>'
        : '<div class="text-muted small">暂无复核记录</div>');
  }

  function kv(label, html) {
    return '<dt class="col-sm-3">' + label + '</dt><dd class="col-sm-9">' + html + '</dd>';
  }

  function bindDetail(body, o, panelName) {
    body.querySelectorAll('[data-remove]').forEach((b) => b.addEventListener('click', async () => {
      if (!SZ.confirm('解除后样本仍保留在样本库，确定解除关联吗？')) return;
      try {
        await SZ.api.post('/api/observations/' + o.id + '/attachments/' + b.dataset.remove + '/remove');
        SZ.toast('已解除关联', 'success');
        list.reload();
        openDetail(o.id);
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    }));
    const upload = body.querySelector('[data-role="upload"]');
    upload.addEventListener('change', async () => {
      const files = Array.from(upload.files || []);
      if (!files.length) return;
      const ids = [];
      // 逐个上传并汇总失败原因，成功的照常关联；样本需供专家复核查看，按公开范围上传
      for (const file of files) {
        try {
          ids.push((await SZ.upload(file, 'PUBLIC')).id);
        } catch (err) {
          SZ.toast(file.name + '：' + err.message, 'danger');
        }
      }
      upload.value = '';
      if (!ids.length) return;
      try {
        await SZ.api.post('/api/observations/' + o.id + '/attachments', { attachmentIds: ids });
        SZ.toast('已关联 ' + ids.length + ' 份样本', 'success');
        list.reload();
        openDetail(o.id);
      } catch (err) {
        SZ.toast(err.message, 'danger');
      }
    });
    const actions = body.querySelectorAll('[data-action]');
    if (panelName) openPanel(panelName, body, o);
    actions.forEach((b) => b.addEventListener('click', () => {
      const action = b.dataset.action;
      if (action === 'edit') openEdit(o);
      else if (action === 'submit') submit(o);
      else openPanel(action, body, o);
    }));
  }

  /** 弹窗内的操作面板：申请复核（填观察背景）、专家复核 */
  function openPanel(name, body, o) {
    const panel = body.querySelector('[data-role="panel"]');
    if (name === 'request-review') {
      panel.innerHTML = '<div class="border rounded p-3">'
        + '<label class="form-label">观察背景 <span class="text-danger">*</span></label>'
        + '<textarea class="form-control" data-role="background" rows="3" maxlength="500" placeholder="观察到的现象、生境、不确定之处，便于专家判断"></textarea>'
        + '<div class="mt-2"><button type="button" class="btn btn-sm btn-primary" data-role="send">提交专家复核</button></div></div>';
      panel.querySelector('[data-role="send"]').onclick = async (e) => {
        const background = panel.querySelector('[data-role="background"]').value.trim();
        if (!background) return SZ.toast('请填写观察背景', 'warning');
        e.target.disabled = true;
        try {
          await SZ.api.post('/api/observations/' + o.id + '/request-review', { background });
          SZ.toast('已提交专家复核', 'success');
          list.reload();
          openDetail(o.id);
        } catch (err) {
          SZ.toast(err.message, 'danger');
          e.target.disabled = false;
        }
      };
    } else if (name === 'review') {
      panel.innerHTML = '<div class="border rounded p-3">'
        + '<div class="row g-3">'
        + '<div class="col-md-4"><label class="form-label">复核结论</label><select class="form-select" data-role="conclusion">'
        + CONCLUSIONS.map((c) => '<option value="' + c[0] + '">' + c[1] + '</option>').join('') + '</select></div>'
        + '<div class="col-md-8"><label class="form-label">结论物种</label><select class="form-select" data-role="speciesId"><option value="">不指定</option></select></div>'
        + '<div class="col-12"><label class="form-label">复核意见</label><textarea class="form-control" data-role="opinion" rows="3" maxlength="1000"></textarea>'
        + '<div class="mt-2"><button type="button" class="btn btn-sm btn-warning" data-role="send">提交复核结论</button></div></div></div></div>';
      SZ.api.get('/api/species/options').then((options) => {
        const select = panel.querySelector('[data-role="speciesId"]');
        select.insertAdjacentHTML('beforeend', options.map((s) => '<option value="' + s.id + '">' + esc(s.name + ' · ' + s.scientific_name) + '</option>').join(''));
      }).catch((err) => SZ.toast(err.message, 'danger'));
      panel.querySelector('[data-role="send"]').onclick = async (e) => {
        const conclusion = panel.querySelector('[data-role="conclusion"]').value;
        const opinion = panel.querySelector('[data-role="opinion"]').value.trim();
        if (conclusion !== 'CONFIRMED' && !opinion) return SZ.toast('请填写复核意见', 'warning');
        e.target.disabled = true;
        try {
          await SZ.api.post('/api/observations/review', {
            targetType: 'OBSERVATION', targetId: o.id, conclusion,
            speciesId: panel.querySelector('[data-role="speciesId"]').value || null,
            opinion,
          });
          SZ.toast('复核完成', 'success');
          list.reload();
          openDetail(o.id);
        } catch (err) {
          SZ.toast(err.message, 'danger');
          e.target.disabled = false;
        }
      }
    }
  }
})();
