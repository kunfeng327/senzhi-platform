/**
 * 森知平台 专家模块（桌面端）公共脚本：弹窗表单、物种选择、附件上传、通用提示。
 * 由页面骨架在 static/js/expert/*.js 之前加载，挂载为 SZ_EXPERT。
 */
(function (global) {
  'use strict';
  const SZ = global.SZ;
  const esc = SZ.esc;

  const style = document.createElement('style');
  style.textContent = [
    '.sx-modal .form-label.required::after { content:" *"; color:#dc2626; }',
    '.sx-tip { background:#fef3c7; color:#92400e; border-radius:8px; padding:8px 12px; font-size:13px; }',
    '.sx-spec-list { position:absolute; z-index:1060; }',
    '.sx-att { display:flex; align-items:center; gap:8px; font-size:13px; padding:4px 0; }',
    '.sx-att a { text-decoration:none; }',
    '.sx-timeline { border-left:3px solid #d1d5db; margin-left:8px; padding-left:18px; }',
    '.sx-tl-item { position:relative; padding:0 0 18px 0; }',
    '.sx-tl-item::before { content:""; position:absolute; left:-26px; top:5px; width:12px; height:12px; border-radius:50%; background:#9ca3af; border:2px solid #fff; }',
    '.sx-tl-REPLY::before { background:#166534; }',
    '.sx-tl-REQUEST::before { background:#d97706; }',
    '.sx-tl-SUPPLEMENT::before { background:#2563eb; }',
    '.sx-kv dt { width:110px; color:#6b7280; font-weight:400; }',
    '.sx-kv dd { margin-left:0; }',
  ].join('\n');
  document.head.appendChild(style);

  function el(tag, cls, html) {
    const node = document.createElement(tag);
    if (cls) node.className = cls;
    if (html !== undefined) node.innerHTML = html;
    return node;
  }

  /** 右上角提示；失败时统一走 SZ.toast */
  async function run(promise, okMessage) {
    try {
      const data = await promise;
      if (okMessage) SZ.toast(okMessage, 'success');
      return data;
    } catch (err) {
      SZ.toast(err.message, 'danger');
      throw err;
    }
  }

  function modal(title, size) {
    const holder = el('div', 'sx-modal');
    holder.innerHTML =
      '<div class="modal fade" tabindex="-1"><div class="modal-dialog ' + (size || '') + '"><div class="modal-content">' +
      '<div class="modal-header"><h5 class="modal-title"></h5><button type="button" class="btn-close" data-bs-dismiss="modal"></button></div>' +
      '<div class="modal-body"></div></div></div></div>';
    document.body.appendChild(holder);
    holder.querySelector('.modal-title').textContent = title;
    const inst = new global.bootstrap.Modal(holder.firstChild);
    const close = () => {
      inst.hide();
      holder.firstChild.addEventListener('hidden.bs.modal', () => holder.remove(), { once: true });
    };
    return { body: holder.querySelector('.modal-body'), close, holder, show: () => inst.show() };
  }

  // ---------------------------------------------------------------- 物种选择

  /** 关联物种：按关键词检索已发布物种，选中后显示为可移除的标签 */
  function speciesPicker(holder) {
    let selected = null;
    holder.innerHTML =
      '<div class="position-relative"><input class="form-control" placeholder="输入名称或学名检索物种（可不选）" autocomplete="off">' +
      '<div class="sx-spec-list"></div><div class="sx-spec-picked mt-1"></div></div>';
    const input = holder.querySelector('input');
    const list = holder.querySelector('.sx-spec-list');
    const picked = holder.querySelector('.sx-spec-picked');
    const renderPicked = () => {
      picked.innerHTML = selected
        ? '<span class="badge text-bg-success">已关联：' + esc(selected.label) + '</span> <button type="button" class="btn btn-sm btn-link">移除</button>' : '';
      const btn = picked.querySelector('button');
      if (btn) btn.addEventListener('click', () => { selected = null; input.value = ''; renderPicked(); });
    };
    input.addEventListener('input', SZ.debounce(async () => {
      const kw = input.value.trim();
      if (!kw || (selected && selected.label === input.value)) { list.innerHTML = ''; return; }
      try {
        const rows = await SZ.api.get('/api/species/options', { kw });
        list.innerHTML = '<div class="list-group shadow-sm">' + rows.slice(0, 8).map((r) =>
          '<button type="button" class="list-group-item list-group-item-action" data-id="' + esc(r.id) + '">' +
          esc(r.name) + ' <span class="text-muted small">' + esc(r.scientific_name || '') + '</span></button>').join('') +
          '</div>';
        list.querySelectorAll('button').forEach((b) => b.addEventListener('click', () => {
          const id = Number(b.getAttribute('data-id'));
          const row = rows.find((x) => Number(x.id) === id);
          selected = { id, label: row.name };
          input.value = row.name;
          list.innerHTML = '';
          renderPicked();
        }));
      } catch (err) {
        list.innerHTML = '';
      }
    }, 250));
    document.addEventListener('click', (e) => { if (!holder.contains(e.target)) list.innerHTML = ''; });
    return { get: () => (selected ? selected.id : null) };
  }

  // ---------------------------------------------------------------- 附件上传

  /** 附件（可多选）：图片与音频，上传后返回附件 id 列表 */
  function attachmentPicker(holder, accepted) {
    let items = [];
    holder.innerHTML =
      '<input class="form-control" type="file" accept="' + (accepted || '.jpg,.jpeg,.png,.wav,.mp3') + '" ' + (accepted ? '' : 'multiple') + '>' +
      '<div class="sx-att-list mt-1"></div>';
    const input = holder.querySelector('input');
    const listBox = holder.querySelector('.sx-att-list');
    const render = () => {
      listBox.innerHTML = items.map((a, i) =>
        '<div class="sx-att">' + (a.mediaType === 'AUDIO'
          ? '<audio controls preload="none" src="' + esc(a.url) + '" style="height:32px"></audio>'
          : '<img src="' + esc(a.url) + '" alt="" style="width:48px;height:48px;object-fit:cover;border-radius:6px">') +
        '<span class="flex-grow-1 text-truncate">' + esc(a.originalName) + '</span>' +
        '<button type="button" class="btn btn-sm btn-outline-danger" data-i="' + i + '">移除</button></div>').join('');
      listBox.querySelectorAll('button').forEach((b) => b.addEventListener('click', () => {
        items.splice(Number(b.getAttribute('data-i')), 1);
        render();
      }));
    };
    input.addEventListener('change', async () => {
      for (const file of Array.from(input.files || [])) {
        try {
          const att = await SZ.upload(file, 'PRIVATE');
          items.push(att);
        } catch (err) {
          SZ.toast(err.message, 'danger');
        }
      }
      input.value = '';
      render();
    });
    return { get: () => items.map((a) => a.id) };
  }

  // ---------------------------------------------------------------- 通用弹窗表单

  /**
   * 打开表单弹窗。fields: [{ key, label, type, required, maxlength, rows, options, url, help, value }]
   * type: text / textarea / select / switch / upload / species / static
   * 返回 Promise；点“确定”时 resolve(values)，点“取消”或关闭时 resolve(null)。
   */
  function form(title, fields, opts) {
    opts = opts || {};
    return new Promise((resolve) => {
      const m = modal(title, opts.size || '');
      const error = el('div', 'alert alert-danger d-none');
      const grid = el('div', 'row g-3');
      const controls = [];
      const footer = el('div', 'd-flex justify-content-end gap-2 mt-3');
      const cancel = el('button', 'btn btn-secondary', '取消');
      const ok = el('button', 'btn btn-success', opts.okText || '确定');
      cancel.type = ok.type = 'button';
      footer.append(cancel, ok);
      m.body.append(grid, error, footer);
      let settled = false;
      const finish = (values) => {
        if (settled) return;
        settled = true;
        m.holder.firstChild.removeEventListener('hidden.bs.modal', onHidden);
        m.close();
        resolve(values);
      };
      const onHidden = () => finish(null);
      m.holder.firstChild.addEventListener('hidden.bs.modal', onHidden);
      cancel.addEventListener('click', () => finish(null));

      (fields || []).forEach((f) => {
        const col = el('div', 'col-12');
        const showLabel = f.type !== 'switch' && f.type !== 'hidden';
        if (showLabel) col.appendChild(el('label', 'form-label' + (f.required ? ' required' : ''), esc(f.label)));
        const holder = el('div');
        col.appendChild(holder);
        if (f.help) col.appendChild(el('div', 'form-text', esc(f.help)));
        let control;
        const value = f.value === undefined || f.value === null ? '' : f.value;
        if (f.type === 'textarea') {
          const ta = el('textarea', 'form-control');
          ta.rows = f.rows || 4;
          if (f.maxlength) ta.maxLength = f.maxlength;
          ta.value = value;
          control = { get: () => ta.value, focus: () => ta.focus() };
        } else if (f.type === 'select') {
          const select = el('select', 'form-select');
          const fill = (options) => {
            SZ.options(options).forEach((o) => {
              const opt = el('option', '', esc(o.label));
              opt.value = o.value;
              select.appendChild(opt);
            });
            select.value = String(value);
          };
          select.appendChild(el('option', '', f.required ? '请选择' : '（不选择）')).value = '';
          if (f.url) SZ.api.get(f.url).then(fill).catch((err) => SZ.toast(err.message, 'danger'));
            else fill(f.options || []);
          control = { get: () => select.value };
        } else if (f.type === 'switch') {
          const box = el('div', 'form-check');
          const input = el('input', 'form-check-input');
          input.type = 'checkbox';
          input.checked = value === 1 || value === true || value === '1';
          const label = el('label', 'form-check-label', esc(f.text || '是'));
          label.setAttribute('for', 'sx_sw_' + f.key);
          input.id = 'sx_sw_' + f.key;
          box.append(input, label);
          holder.appendChild(box);
          control = { get: () => (input.checked ? 1 : 0) };
        } else if (f.type === 'upload') {
          control = attachmentPicker(holder, f.accept);
        } else if (f.type === 'species') {
          control = speciesPicker(holder);
        } else if (f.type === 'static') {
          holder.appendChild(el('div', 'form-control-plaintext', String(value)));
          control = { get: () => value };
        } else {
          const input = el('input', 'form-control');
          input.type = 'text';
          if (f.maxlength) input.maxLength = f.maxlength;
          input.value = value;
          holder.appendChild(input);
          if (f.datalist) {
            const list = el('datalist');
            list.id = 'sx_dl_' + f.key;
            f.datalist.forEach((x) => list.appendChild(el('option', '', '')).setAttribute('value', x.label || x));
            document.body.appendChild(list);
            input.setAttribute('list', list.id);
          }
          control = { get: () => input.value, focus: () => input.focus() };
        }
        controls.push({ f, control });
        grid.appendChild(col);
      });

      ok.addEventListener('click', async () => {
        const values = {};
        let message = null;
        controls.forEach(({ f, control }) => {
          const v = control.get();
          values[f.key] = v;
          if (f.required && (v === '' || v === null || v === undefined)) message = message || ('请填写' + f.label);
        });
        if (message) {
          error.textContent = message;
          error.classList.remove('d-none');
          return;
        }
        if (opts.submit) {
          ok.disabled = true;
          try {
            await opts.submit(values);
          } catch (err) {
            error.textContent = err.message;
            error.classList.remove('d-none');
            ok.disabled = false;
            return;
          }
        }
        finish(values);
      });
      m.holder.firstChild.addEventListener('shown.bs.modal', () => {
        const first = controls.find((c) => c.control.focus);
        if (first) first.control.focus();
      });
      m.holder.querySelector('.modal-dialog').classList.add('modal-dialog-scrollable');
      m.show();
    });
  }

  /** 只有一段文字的输入框 */
  function promptText(title, label, opts) {
    opts = opts || {};
    return form(title, [{ key: 'content', label, type: 'textarea', required: opts.required !== false, rows: opts.rows || 4, maxlength: opts.maxlength || 1000, help: opts.help }], { okText: opts.okText });
  }

  // ---------------------------------------------------------------- 提问表单

  /** 打开“我要提问”表单；resolve 新建问题的 id，取消时 resolve(null) */
  async function openAskForm(prefill) {
    prefill = prefill || {};
    let directions = [];
    try {
      directions = await SZ.api.get('/api/expert/directions');
    } catch (err) {
      /* 方向下拉加载失败不影响提问，可手动填写 */
    }
    return form('向专家提问', [
      { key: 'title', label: '问题标题', required: true, maxlength: 128, value: prefill.title || '' },
      { key: 'direction', label: '专业方向', maxlength: 64, value: prefill.direction || '', datalist: directions, help: '可从已认证专家的方向中选择，也可自行填写' },
      { key: 'background', label: '问题背景', type: 'textarea', rows: 5, maxlength: 5000, value: prefill.background || '', help: '说明发现的时间、地点、生境与观察到的特征，便于专家判断' },
      { key: 'speciesId', label: '关联物种（可选）', type: 'species' },
      { key: 'attachmentIds', label: '附件（可选，图片或录音）', type: 'upload', help: '照片请尽量包含整体与局部特写；录音为 WAV、MP3' },
      { key: 'isPublic', label: '是否公开', type: 'switch', text: '专家答复后公开到“公开问答”，供其他用户参考', value: prefill.isPublic === undefined ? 0 : prefill.isPublic },
    ], {
      size: 'modal-lg',
      okText: '提交问题',
      submit: async (values) => {
        const body = Object.assign({}, values, { chatMessageId: prefill.chatMessageId || null });
        if (!body.attachmentIds || !body.attachmentIds.length) delete body.attachmentIds;
        const result = await SZ.api.post('/api/expert/questions', body);
        SZ.toast('提问成功，请等待管理员分派专家', 'success');
        values.__id = result.id;
      },
    }).then((values) => (values ? values.__id : null));
  }

  const EXP = global.SZ_EXPERT = {
    esc, el, run, modal, form, promptText, speciesPicker, attachmentPicker, openAskForm,
    goQuestion: (id) => SZ.go('/pages/expert/question?id=' + id),
  };
})(window);
