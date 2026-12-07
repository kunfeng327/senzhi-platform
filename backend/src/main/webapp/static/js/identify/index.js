/**
 * 识图知音：选择任务类型与文件 → 上传 → 提交识别 → 查看历史与任务详情。
 * 识别调用为模拟模式（SIMULATED），页面中所有模拟结果都带醒目的“模拟结果”标注。
 */
(function () {
  'use strict';
  const SZ = window.SZ;
  const esc = SZ.esc;

  const TYPES = [
    ['ANIMAL', '动物识别', 'image'],
    ['PLANT', '植物识别', 'image'],
    ['INDIVIDUAL', '个体比对', 'image'],
    ['COUNT', '无人机计数', 'image'],
    ['AUDIO', '声音辨识', 'audio'],
  ];
  const TYPE_NAME = Object.fromEntries(TYPES.map((t) => [t[0], t[1]]));
  const ACCEPT = { image: '.jpg,.jpeg,.png,image/*', audio: '.wav,.mp3,audio/*' };
  const SIM_TIP = '课程设计未接入真实模型：以下结果由模拟接口按附件编号返回，仅用于演示，不能作为鉴定依据。';
  /** 所有模拟结果处的统一标注 */
  const SIM = '<span class="badge text-bg-warning" title="' + esc(SIM_TIP) + '">模拟结果</span>';
  const CONCLUSIONS = [['CONFIRMED', '确认'], ['NEED_MATERIAL', '需补充材料'], ['UNCERTAIN', '暂不能确定']];
  const SOURCES = [['MAP', '地图选点'], ['MANUAL', '手工输入'], ['SIMULATED', '测试模拟']];
  const SCOPES = [['FUZZY', '模糊位置'], ['PRECISE', '精确位置'], ['PRIVATE', '私有']];

  const page = document.querySelector('#sz-page');
  const state = { taskType: 'ANIMAL', file: null, submitting: false };
  /** 已创建的地图，重绘弹窗前销毁，避免残留 */
  let maps = [];
  let list = null;
  let openedFromUrl = false;

  injectStyle();
  page.innerHTML =
    '<div class="row g-3">'
    + '<div class="col-xl-4"><div class="card mb-3"><div class="card-body">'
    + '<h5 class="card-title mb-3">新建识别任务</h5>'
    + '<div class="small text-muted mb-1">任务类型</div><div class="d-flex flex-wrap gap-2 mb-3" data-role="types"></div>'
    + '<input type="file" class="form-control mb-2" data-role="file">'
    + '<div class="small text-muted mb-1">支持 JPG/JPEG/PNG 图片（≤10MB）、WAV/MP3 音频（≤30MB）</div>'
    + '<div class="idv-preview mb-2" data-role="preview"></div>'
    + '<div class="form-check form-switch mb-3"><input class="form-check-input" type="checkbox" data-role="fail">'
    + '<label class="form-check-label" for="idv-fail">模拟失败（演示接口超时与重新提交）</label></div>'
    + '<button type="button" class="btn btn-success w-100" data-role="submit">提交识别</button>'
    + '<div class="alert alert-warning small mt-3 mb-0 py-2">' + SIM + ' ' + esc(SIM_TIP) + '</div>'
    + '</div></div></div>'
    + '<div class="col-xl-8"><div class="card"><div class="card-body" data-role="history"></div></div></div>'
    + '</div>';
  page.querySelector('[data-role="fail"]').id = 'idv-fail';

  const fileInput = page.querySelector('[data-role="file"]');
  const preview = page.querySelector('[data-role="preview"]');
  const submitBtn = page.querySelector('[data-role="submit"]');

  // ---------------- 新建任务 ----------------

  function renderTypes() {
    const box = page.querySelector('[data-role="types"]');
    box.innerHTML = TYPES.map((t) =>
      '<button type="button" class="btn btn-sm ' + (t[0] === state.taskType ? 'btn-success' : 'btn-outline-success')
      + '" data-type="' + t[0] + '">' + esc(t[1]) + '</button>').join('');
    box.querySelectorAll('button').forEach((b) => b.addEventListener('click', () => setTaskType(b.dataset.type)));
  }

  function setTaskType(type) {
    if (!TYPE_NAME[type]) return;
    const mediaChanged = mediaOf(state.taskType) !== mediaOf(type);
    state.taskType = type;
    if (mediaChanged) resetFile();
    renderTypes();
    fileInput.accept = ACCEPT[mediaOf(type)];
  }

  function mediaOf(type) {
    return type === 'AUDIO' ? 'audio' : 'image';
  }

  function resetFile() {
    state.file = null;
    fileInput.value = '';
    preview.innerHTML = '';
  }

  fileInput.addEventListener('change', () => {
    const file = fileInput.files[0];
    if (!file) return;
    const ext = (file.name.split('.').pop() || '').toLowerCase();
    const isImage = ['jpg', 'jpeg', 'png'].includes(ext);
    const isAudio = ['wav', 'mp3'].includes(ext);
    const needAudio = mediaOf(state.taskType) === 'audio';
    if ((needAudio && !isAudio) || (!needAudio && !isImage)) {
      SZ.toast(needAudio ? '声音辨识请选择 WAV、MP3 音频' : '请选择 JPG、JPEG、PNG 图片', 'warning');
      resetFile();
      return;
    }
    if (file.size > (isAudio ? 30 : 10) * 1024 * 1024) {
      SZ.toast((isAudio ? '音频' : '图片') + '不能超过 ' + (isAudio ? 30 : 10) + 'MB', 'warning');
      resetFile();
      return;
    }
    // 重新选择文件后，上一次上传得到的附件不再使用
    state.file = file;
    preview.innerHTML = isAudio
      ? '<audio controls src="' + URL.createObjectURL(file) + '" class="w-100"></audio><div class="small text-muted">' + esc(file.name) + '</div>'
      : '<img src="' + URL.createObjectURL(file) + '" class="sz-thumb" alt="预览"><div class="small text-muted">' + esc(file.name) + '</div>';
  });

  submitBtn.addEventListener('click', async () => {
    if (state.submitting) return;
    if (!state.file) {
      SZ.toast('请先选择要识别的文件', 'warning');
      return;
    }
    state.submitting = true;
    submitBtn.disabled = true;
    submitBtn.textContent = '上传并识别中…';
    try {
      // 附件以公开范围上传：专家复核与样本库需要能看到识别所用的图片或声音
      const att = await SZ.upload(state.file, 'PUBLIC');
      const result = await SZ.api.post('/api/identify/tasks', {
        taskType: state.taskType,
        attachmentId: att.id,
        simulateFail: page.querySelector('[data-role="fail"]').checked,
      });
      SZ.toast(state.taskType === 'AUDIO' ? '声音辨识完成' : '识别完成', 'success');
      list.reload();
      openDetail(result.id);
    } catch (err) {
      SZ.toast(err.message, 'danger');
    }
    state.submitting = false;
    submitBtn.disabled = false;
    submitBtn.textContent = '提交识别';
  });

  // ---------------- 识别历史 ----------------

  list = SZ.list(page.querySelector('[data-role="history"]'), {
    api: '/api/identify/tasks',
    title: '识别历史',
    typeLabel: '识别任务',
    nameKey: 'task_no',
    keyword: { placeholder: '任务编号 / 失败原因' },
    filters: [
      { key: 'taskType', label: '类型', type: 'select', options: TYPES.map((t) => [t[0], t[1]]) },
      { key: 'status', label: '状态', type: 'select', options: [['PENDING', '待处理'], ['RUNNING', '处理中'], ['SUCCESS', '成功'], ['FAILED', '失败']] },
    ],
    columns: [
      { key: 'task_no', title: '任务编号' },
      { key: 'task_type', title: '类型', render: (v) => esc(TYPE_NAME[v] || v) },
      { key: 'status', title: '状态', render: (v) => SZ.status(v) },
      { key: 'request_time', title: '提交时间', render: (v) => SZ.fmtTime(v) },
      { key: 'summary', title: '候选结果（示例）', render: (v) => (v ? esc(v) + ' ' + SIM : '<span class="text-muted">—</span>') },
    ],
    canDelete: (row) => (SZ.me() && (SZ.isAdmin() || row.user_id === SZ.me().id)) ? true : '只能删除本人提交的识别任务',
    rowActions: [{ title: '查看详情', onClick: (row) => openDetail(row.id) }],
    onLoaded: (rows, inst) => {
      // 从观察记录详情跳转而来时直接打开对应任务
      const taskId = SZ.qs('task');
      if (!openedFromUrl && taskId) {
        openedFromUrl = true;
        openDetail(Number(taskId));
      }
      // 点击行打开任务详情；按钮、复选框、链接上的点击不触发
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

  // ---------------- 任务详情弹窗 ----------------

  function getModal() {
    let el = document.getElementById('idv-modal');
    if (!el) {
      el = document.createElement('div');
      el.id = 'idv-modal';
      el.innerHTML = '<div class="modal fade" tabindex="-1"><div class="modal-dialog modal-lg modal-dialog-scrollable"><div class="modal-content">'
        + '<div class="modal-header"><h5 class="modal-title"></h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>'
        + '<div class="modal-body"></div></div></div></div>';
      document.body.appendChild(el);
      // 关闭弹窗时销毁其中的地图
      el.firstChild.addEventListener('hidden.bs.modal', destroyMaps);
    }
    return {
      body: el.querySelector('.modal-body'),
      show(title, html, afterShow) {
        destroyMaps();
        el.querySelector('.modal-title').textContent = title;
        this.body.innerHTML = html;
        window.bootstrap.Modal.getOrCreateInstance(el.firstChild).show();
        afterShow();
      },
    };
  }

  function destroyMaps() {
    maps.forEach((m) => m.map.remove());
    maps = [];
  }

  async function openDetail(id) {
    let task;
    try {
      task = await SZ.api.get('/api/identify/tasks/' + id);
    } catch (err) {
      SZ.toast(err.message, 'danger');
      return;
    }
    const modal = getModal();
    modal.show(TYPE_NAME[task.taskType] + ' · ' + task.taskNo, renderTask(task), () => bindTask(modal.body, task));
  }

  function renderTask(task) {
    const att = task.attachment;
    const file = att.mediaType === 'AUDIO'
      ? '<audio controls src="' + esc(att.url) + '" class="w-100"></audio>'
      : '<div class="idv-box-wrap"><img src="' + esc(att.url) + '" class="img-fluid" alt="识别文件">'
        + (task.results[0] && task.results[0].boxes ? task.results[0].boxes.map(() => '<div class="idv-box"></div>').join('') : '')
        + '</div>';
    const rows = task.results.map((r) => {
      let target;
      if (r.species_id) {
        target = '<a href="' + SZ.ctx + '/pages/species/detail?id=' + r.species_id + '">' + esc(r.species_name) + '</a>'
          + '<div class="small text-muted">' + esc(r.scientific_name || '') + ' · ' + esc(r.species_no || '') + '</div>';
      } else if (r.individual_no) {
        target = '个体编号 <b>' + esc(r.individual_no) + '</b>';
      } else {
        target = '目标数量 <b>' + esc(r.target_count) + '</b>';
      }
      const score = Number(r.score) * 100;
      return '<tr><td>' + r.rank_no + '</td><td>' + target + '</td>'
        + '<td style="min-width:140px"><div class="progress" style="height:18px" title="示例置信度，非真实推理结果">'
        + '<div class="progress-bar" style="width:' + score.toFixed(1) + '%">' + score.toFixed(1) + '%</div></div></td>'
        + '<td class="small">' + esc(r.result_source) + '</td></tr>';
    }).join('');

    const a = task.actions;
    const btn = (show, reason, label, action, cls) => '<button type="button" class="btn btn-sm ' + (cls || 'btn-outline-primary')
      + '" data-action="' + action + '"' + (show ? '' : ' disabled title="' + esc(reason || '') + '"') + '>' + esc(label) + '</button>';
    const verifications = task.verifications.map((v) => '<tr><td>' + esc(SZ.fmtTime(v.created_at)) + '</td><td>' + esc(v.expert_name || '')
      + '</td><td>' + SZ.status(v.conclusion) + '</td><td>' + esc(v.species_name || '—') + '</td><td>' + esc(v.opinion || '') + '</td></tr>').join('');

    return '<div class="alert alert-warning small py-2">' + SIM + ' ' + esc(SIM_TIP) + '</div>'
      + '<dl class="row idv-dl">'
      + kv('任务编号', esc(task.taskNo)) + kv('任务类型', esc(task.taskTypeName))
      + kv('调用模式', esc(task.mode) + (task.simulated ? ' ' + SIM : ''))
      + kv('状态', SZ.status(task.status)) + kv('提交时间', SZ.fmtTime(task.requestTime))
      + kv('完成时间', SZ.fmtTime(task.finishTime)) + kv('复核状态', SZ.status(task.reviewStatus))
      + (task.error_msg ? '<div class="col-12"><div class="alert alert-danger small mb-2 py-2">失败原因：' + esc(task.error_msg) + '</div></div>' : '')
      + '</dl>'
      + '<h6 class="mt-2">识别文件</h6>' + file
      + (task.status === 'SUCCESS'
        ? '<h6 class="mt-3">候选结果 <span class="small text-muted">（示例置信度）</span> ' + SIM + '</h6>'
          + '<div class="table-responsive"><table class="table table-sm align-middle"><thead><tr><th>名次</th><th>结果</th><th>示例置信度</th><th>结果来源</th></tr></thead>'
          + '<tbody>' + (rows || '') + '</tbody></table></div>'
        : '')
      + '<div class="d-flex flex-wrap gap-2 mt-3">'
      + btn(a.canResubmit, a.resubmitReason, '重新提交', 'resubmit')
      + btn(a.canRequestReview, a.requestReviewReason, '请专家确认', 'request-review')
      + btn(a.canSaveObservation, a.saveObservationReason, '保存为观察记录', 'save')
      + btn(a.canReview, '仅专家或管理员可复核待确认的任务', '专家复核', 'review', 'btn-outline-warning')
      + '</div>'
      + '<div class="idv-panel mt-3" data-role="panel"></div>'
      + '<h6 class="mt-3">复核结论</h6>'
      + (verifications
        ? '<div class="table-responsive"><table class="table table-sm"><thead><tr><th>时间</th><th>专家</th><th>结论</th><th>结论物种</th><th>意见</th></tr></thead><tbody>' + verifications + '</tbody></table></div>'
        : '<div class="text-muted small">暂无复核记录</div>');
  }

  function kv(label, html) {
    return '<dt class="col-sm-3">' + label + '</dt><dd class="col-sm-9">' + html + '</dd>';
  }

  function bindTask(body, task) {
    // 无人机计数：在原图上按比例坐标画出模拟矩形框
    const wrap = body.querySelector('.idv-box-wrap');
    if (wrap) {
      const first = task.results[0];
      wrap.querySelectorAll('.idv-box').forEach((div, i) => {
        const b = first.boxes[i];
        div.style.left = (b.x * 100) + '%';
        div.style.top = (b.y * 100) + '%';
        div.style.width = (b.w * 100) + '%';
        div.style.height = (b.h * 100) + '%';
        div.title = '模拟矩形框 ' + (i + 1);
      });
    }
    body.querySelectorAll('[data-action]').forEach((b) => b.addEventListener('click', () => doAction(b.dataset.action, task, b)));
  }

  async function doAction(action, task, btn) {
    const panel = getModal().body.querySelector('[data-role="panel"]');
    if (action === 'resubmit') {
      if (!SZ.confirm('将使用原文件重新提交识别，是否继续？')) return;
      btn.disabled = true;
      try {
        const result = await SZ.api.post('/api/identify/tasks/' + task.id + '/resubmit');
        SZ.toast('已重新提交', 'success');
        list.reload();
        openDetail(result.id);
      } catch (err) {
        SZ.toast(err.message, 'danger');
        btn.disabled = false;
      }
    } else if (action === 'request-review') {
      panel.innerHTML = '<div class="border rounded p-3">'
        + '<label class="form-label">观察背景 <span class="text-danger">*</span></label>'
        + '<textarea class="form-control" data-role="background" rows="3" maxlength="500" placeholder="拍摄 / 录音的时间、地点、生境与观察到的现象"></textarea>'
        + '<div class="mt-2"><button type="button" class="btn btn-sm btn-primary" data-role="send">提交专家确认</button></div></div>';
      panel.querySelector('[data-role="send"]').onclick = async (e) => {
        const background = panel.querySelector('[data-role="background"]').value.trim();
        if (!background) {
          SZ.toast('请填写观察背景', 'warning');
          return;
        }
        e.target.disabled = true;
        try {
          await SZ.api.post('/api/identify/tasks/' + task.id + '/request-review', { background });
          SZ.toast('已提交专家确认', 'success');
          openDetail(task.id);
        } catch (err) {
          SZ.toast(err.message, 'danger');
          e.target.disabled = false;
        }
      };
    } else if (action === 'save') {
      panel.innerHTML = '<div class="border rounded p-3">'
        + '<div class="small text-muted mb-2">识别结果将保存为一条已提交的观察记录，识别文件同时作为样本；机器识别结果原样保留。</div>'
        + '<div class="row g-3">'
        + field('<label class="form-label">采用的结果</label><select class="form-select" data-role="resultId">'
          + task.results.map((r) => '<option value="' + r.id + '">' + esc(r.species_name || r.individual_no || ('目标数 ' + r.target_count)) + '</option>').join('') + '</select>')
        + field('<label class="form-label">观察日期 <span class="text-danger">*</span></label><input type="date" class="form-control" data-role="observeDate" value="' + today() + '">')
        + field('<label class="form-label">生境</label><input type="text" class="form-control" data-role="habitat" maxlength="64" placeholder="如 城市林地">')
        + field('<label class="form-label">数量</label><input type="number" class="form-control" data-role="quantity" min="1" value="1">')
        + field('<label class="form-label">公开范围</label><select class="form-select" data-role="publicScope">'
          + SCOPES.map((s) => '<option value="' + s[0] + '">' + s[1] + '</option>').join('') + '</select>')
        + field('<label class="form-label">位置来源</label><select class="form-select" data-role="locationSource">'
          + SOURCES.map((s) => '<option value="' + s[0] + '">' + s[1] + '</option>').join('') + '</select>')
        + '<div class="col-12"><label class="form-label">观察位置 <span class="text-danger">*</span></label><div class="idv-point"></div>'
        + '<input type="text" class="form-control mt-2 d-none" data-role="manualReason" maxlength="255" placeholder="人工补位原因（位置来源为手工输入时必填）"></div>'
        + '<div class="col-12"><label class="form-label">说明</label><textarea class="form-control" data-role="description" rows="2" maxlength="1000"></textarea></div>'
        + '</div><div class="mt-3"><button type="button" class="btn btn-sm btn-primary" data-role="save">保存为观察记录</button></div></div>';
      const point = mountPoint(panel.querySelector('.idv-point'));
      const sourceSelect = panel.querySelector('[data-role="locationSource"]');
      const reasonInput = panel.querySelector('[data-role="manualReason"]');
      const syncReason = () => reasonInput.classList.toggle('d-none', sourceSelect.value !== 'MANUAL');
      sourceSelect.onchange = syncReason;
      syncReason();
      panel.querySelector('[data-role="save"]').onclick = async (e) => {
        const val = (role) => panel.querySelector('[data-role="' + role + '"]').value.trim();
        const coords = point.get();
        if (!val('observeDate')) return SZ.toast('请选择观察日期', 'warning');
        if (!coords) return SZ.toast('请在地图上取点或输入经纬度', 'warning');
        if (sourceSelect.value === 'MANUAL' && !val('manualReason')) return SZ.toast('手工输入位置时必须填写人工补位原因', 'warning');
        e.target.disabled = true;
        try {
          const saved = await SZ.api.post('/api/observations/from-identify', {
            taskId: task.id,
            resultId: Number(val('resultId')),
            observeDate: val('observeDate'),
            habitat: val('habitat'),
            quantity: Number(val('quantity')) || 1,
            description: val('description'),
            longitude: coords[0],
            latitude: coords[1],
            locationSource: sourceSelect.value,
            manualReason: sourceSelect.value === 'MANUAL' ? val('manualReason') : '',
            publicScope: val('publicScope'),
          });
          SZ.toast('已保存为观察记录', 'success');
          panel.innerHTML = '<div class="alert alert-success py-2">已保存为观察记录。<a href="' + SZ.ctx
            + '/pages/identify/observations?id=' + saved.id + '">查看记录</a></div>';
        } catch (err) {
          SZ.toast(err.message, 'danger');
          e.target.disabled = false;
        }
      };
    } else if (action === 'review') {
      panel.innerHTML = '<div class="border rounded p-3">'
        + '<div class="row g-3">'
        + field('<label class="form-label">复核结论</label><select class="form-select" data-role="conclusion">'
          + CONCLUSIONS.map((c) => '<option value="' + c[0] + '">' + c[1] + '</option>').join('') + '</select>')
        + field('<label class="form-label">结论物种</label><select class="form-select" data-role="speciesId"><option value="">不指定</option></select>')
        + '<div class="col-12"><label class="form-label">复核意见</label><textarea class="form-control" data-role="opinion" rows="3" maxlength="1000"></textarea>'
        + '<div class="mt-2"><button type="button" class="btn btn-sm btn-warning" data-role="send">提交复核结论</button></div></div></div></div>';
      SZ.api.get('/api/species/options').then((options) => {
        const select = panel.querySelector('[data-role="speciesId"]');
        options.forEach((o) => select.insertAdjacentHTML('beforeend', '<option value="' + o.id + '">' + esc(o.name + ' · ' + o.scientific_name) + '</option>'));
      }).catch((err) => SZ.toast(err.message, 'danger'));
      panel.querySelector('[data-role="send"]').onclick = async (e) => {
        const conclusion = panel.querySelector('[data-role="conclusion"]').value;
        const opinion = panel.querySelector('[data-role="opinion"]').value.trim();
        if (conclusion !== 'CONFIRMED' && !opinion) return SZ.toast('请填写复核意见', 'warning');
        e.target.disabled = true;
        try {
          await SZ.api.post('/api/observations/review', {
            targetType: 'IDENTIFY', targetId: task.id, conclusion,
            speciesId: panel.querySelector('[data-role="speciesId"]').value || null,
            opinion,
          });
          SZ.toast('复核完成', 'success');
          openDetail(task.id);
        } catch (err) {
          SZ.toast(err.message, 'danger');
          e.target.disabled = false;
        }
      };
    }
  }

  function field(html) {
    return '<div class="col-md-6">' + html + '</div>';
  }

  function today() {
    const d = new Date();
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  }

  /**
   * 经纬度取点：手填与地图双向同步。get() 返回 [经度, 纬度] 或 null。
   * 地图须在容器可见后创建。
   */
  function mountPoint(holder) {
    holder.innerHTML = '<div class="row g-2"><div class="col-6"><input type="number" step="0.000001" class="form-control form-control-sm" data-role="lng" placeholder="经度 longitude" min="-180" max="180"></div>'
      + '<div class="col-6"><input type="number" step="0.000001" class="form-control form-control-sm" data-role="lat" placeholder="纬度 latitude" min="-90" max="90"></div></div>'
      + '<div class="sz-map-holder mt-2"></div>';
    const lngInput = holder.querySelector('[data-role="lng"]');
    const latInput = holder.querySelector('[data-role="lat"]');
    let map = null;
    setTimeout(() => {
      // 弹窗已关闭时容器已不在页面中，不再创建地图
      if (!document.body.contains(holder)) return;
      map = SZ.map(holder.querySelector('.sz-map-holder'), {
        zoom: 14, draw: 'point',
        onChange: (boundary, point) => {
          if (point) {
            lngInput.value = Number(point[0]).toFixed(6);
            latInput.value = Number(point[1]).toFixed(6);
          }
        },
      });
      map.redraw();
      maps.push(map);
    }, 320);
    const sync = () => {
      const lng = parseFloat(lngInput.value);
      const lat = parseFloat(latInput.value);
      if (map && isFinite(lng) && isFinite(lat)) map.setPoint([lng, lat]);
    };
    lngInput.addEventListener('change', sync);
    latInput.addEventListener('change', sync);
    return {
      get() {
        const lng = parseFloat(lngInput.value);
        const lat = parseFloat(latInput.value);
        if (lngInput.value === '' || latInput.value === '' || !isFinite(lng) || !isFinite(lat)) return null;
        if (lng < -180 || lng > 180 || lat < -90 || lat > 90) {
          SZ.toast('经度须在 -180 至 180 之间，纬度须在 -90 至 90 之间', 'warning');
          return null;
        }
        return [lng, lat];
      },
    };
  }

  function injectStyle() {
    const style = document.createElement('style');
    style.textContent =
      '.idv-preview img{max-height:220px;object-fit:contain}\n'
      + '.idv-dl dt{font-weight:600}.idv-dl dd{margin-bottom:.4rem}\n'
      + '.idv-box-wrap{position:relative;display:inline-block;max-width:100%}\n'
      + '.idv-box{position:absolute;border:2px solid #dc2626;background:rgba(220,38,38,.15);pointer-events:none}\n'
      + '.idv-panel .sz-map-holder .sz-map{height:260px}';
    document.head.appendChild(style);
  }

  setTaskType('ANIMAL');
})();
