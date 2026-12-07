/**
 * 森知平台 地图组件（基于 Leaflet）。
 * 坐标系 WGS84，十进制度，经度在前：[lng, lat]。
 * 边界 JSON：
 *   矩形  [[lng,lat] 左下, [lng,lat] 右上]
 *   圆形  {"center":[lng,lat],"radius":米}
 *   多边形 [[lng,lat], ...]
 */
(function (global) {
  'use strict';
  const L = global.L;
  const ctx = global.SZ ? global.SZ.ctx : '';

  function toLatLng(p) {
    return [p[1], p[0]];
  }

  function round6(n) {
    return Math.round(n * 1e6) / 1e6;
  }

  class SzMap {
    constructor(el, opts) {
      this.opts = Object.assign({ zoom: 13, readonly: false, draw: null, fit: true }, opts || {});
      const container = typeof el === 'string' ? document.querySelector(el) : el;
      container.classList.add('sz-map');
      if (L.Icon.Default) {
        L.Icon.Default.prototype.options.imagePath = ctx + '/static/vendor/leaflet/images/';
      }
      const center = this.opts.center && this.opts.center.length === 2
        ? toLatLng(this.opts.center) : [40.0, 116.35];
      this.map = L.map(container, { center, zoom: this.opts.zoom, preferCanvas: false });
      let tilesBroken = false;
      L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
        maxZoom: 19,
        attribution: '&copy; OpenStreetMap 贡献者 · WGS84',
        errorTileUrl: 'data:image/gif;base64,R0lGODlhAQABAAAAACw=',
      }).on('tileerror', () => {
        if (tilesBroken) return;
        tilesBroken = true;
        this.note('底图加载失败（可能离线），坐标拾取与边界绘制仍可正常使用');
      }).addTo(this.map);
      L.control.scale({ imperial: false }).addTo(this.map);

      // 右上角：模式按钮；左下角：坐标读数
      this.bar = L.DomUtil.create('div', 'sz-map-bar leaflet-control');
      container.appendChild(this.bar);
      this.readout = L.DomUtil.create('div', 'sz-map-readout');
      this.readout.textContent = '经度 —，纬度 —';
      container.appendChild(this.readout);
      this.noticeEl = null;

      this.shape = null;      // 当前边界图形
      this.handles = [];      // 顶点/圆心手柄
      this.preview = null;    // 绘制预览
      this.draft = [];        // 正在绘制的顶点
      this.point = null;      // 单点标记
      this.aux = L.layerGroup().addTo(this.map);  // 点位、样线等叠加层
      this.onClick = this.opts.onClick || null;

      this.map.on('mousemove', (e) => {
        this.readout.textContent = '经度 ' + round6(e.latlng.lng).toFixed(6)
          + '，纬度 ' + round6(e.latlng.lat).toFixed(6);
        this.onMove(e.latlng);
      });
      this.map.on('click', (e) => this.onMapClick(e.latlng));
      this.map.on('dblclick', (e) => {
        if (this.opts.draw === 'polygon' && this.draft.length) {
          L.DomEvent.stop(e);
          this.finishDraft();
        }
      });

      if (this.opts.center && this.opts.center.length === 2) {
        this.setPoint(this.opts.center);
      }
      if (this.opts.boundary) {
        this.setBoundary(this.opts.boundary);
      }
      if (this.opts.draw) {
        this.setMode(this.opts.draw);
      }
    }

    note(text) {
      if (this.noticeEl) return;
      this.noticeEl = L.DomUtil.create('div', 'sz-map-note', this.map.getContainer());
      this.noticeEl.textContent = text;
    }

    emit() {
      if (this.opts.onChange) {
        this.opts.onChange(this.getBoundary(), this.getPoint());
      }
    }

    /** 设置绘制模式：point / rect / circle / polygon，null 表示不绘制 */
    setMode(mode) {
      this.opts.draw = mode;
      this.clearDraft();
      this.renderBar();
    }

    renderBar() {
      this.bar.innerHTML = '';
      if (!this.opts.draw || this.opts.readonly) return;
      const hint = { point: '在地图上点击取点', rect: '点击两个角点绘制矩形', circle: '点击圆心，再点击确定半径', polygon: '依次点击顶点，双击或点“完成”结束' }[this.opts.draw];
      if (this.draft.length) {
        this.button('完成绘制', () => this.finishDraft());
        this.button('重画', () => this.clearDraft());
      }
      const span = document.createElement('span');
      span.className = 'sz-map-hint';
      span.textContent = hint;
      this.bar.appendChild(span);
    }

    button(label, fn) {
      const b = document.createElement('button');
      b.type = 'button';
      b.className = 'btn btn-sm btn-success sz-map-btn';
      b.textContent = label;
      b.addEventListener('click', (e) => {
        L.DomEvent.stopPropagation(e);
        fn();
      });
      this.bar.appendChild(b);
    }

    onMapClick(latlng) {
      const p = [round6(latlng.lng), round6(latlng.lat)];
      if (this.onClick) this.onClick(p);
      const mode = this.opts.draw;
      if (!mode || this.opts.readonly) return;
      if (mode === 'point') {
        this.setPoint(p);
        this.emit();
      } else if (mode === 'rect' || mode === 'circle') {
        this.draft.push(p);
        if (this.draft.length === 2) this.finishDraft();
        else this.readout.textContent = '已选第 1 点，请点击第 2 点';
        this.renderBar();
      } else if (mode === 'polygon') {
        this.draft.push(p);
        this.drawPreview(this.draft, this.draft[this.draft.length - 1]);
        this.renderBar();
      }
    }

    onMove(latlng) {
      if (!this.draft.length || this.opts.readonly) return;
      const current = [latlng.lng, latlng.lat];
      if (this.opts.draw === 'polygon') {
        this.drawPreview(this.draft, current);
      } else if (this.opts.draw === 'rect') {
        this.preview = this.preview || L.rectangle([[0, 0], [0, 0]], { dashArray: '4' });
        this.preview.setBounds(L.latLngBounds([toLatLng(this.draft[0]), latlng]));
        this.preview.addTo(this.map);
      } else if (this.opts.draw === 'circle') {
        const radius = this.map.distance(toLatLng(this.draft[0]), latlng);
        this.preview = this.preview || L.circle([0, 0], { dashArray: '4' });
        this.preview.setLatLng(toLatLng(this.draft[0]));
        this.preview.setRadius(radius);
        this.preview.addTo(this.map);
      }
    }

    drawPreview(points, cursor) {
      const list = points.concat([cursor]);
      if (this.preview) this.preview.remove();
      this.preview = L.polygon(list.map(toLatLng), { color: '#d97706', dashArray: '4', fillOpacity: 0.1 });
      this.preview.addTo(this.map);
    }

    finishDraft() {
      if (this.draft.length < 2) return;
      let boundary = null;
      if (this.opts.draw === 'rect') {
        boundary = JSON.stringify([this.draft[0], this.draft[1]]);
      } else if (this.opts.draw === 'circle') {
        const radius = this.map.distance(toLatLng(this.draft[0]), toLatLng(this.draft[1]));
        if (radius <= 0) return;
        boundary = JSON.stringify({ center: this.draft[0], radius: Math.round(radius * 10) / 10 });
      } else if (this.opts.draw === 'polygon') {
        if (this.draft.length < 3) {
          global.SZ.toast('多边形至少需要 3 个顶点', 'warning');
          return;
        }
        boundary = JSON.stringify(this.draft);
      }
      this.clearDraft();
      if (boundary) {
        this.setBoundary(boundary);
        this.emit();
      }
    }

    clearDraft() {
      this.draft = [];
      if (this.preview) {
        this.preview.remove();
        this.preview = null;
      }
      this.renderBar();
    }

    clearShape() {
      if (this.shape) {
        this.shape.remove();
        this.shape = null;
      }
      this.handles.forEach((h) => h.remove());
      this.handles = [];
    }

    /** 解析并显示边界；非只读时显示可拖动的顶点手柄 */
    setBoundary(boundary) {
      this.clearShape();
      this.boundary = boundary || null;
      if (!boundary) {
        this.fitAll();
        return;
      }
      const b = typeof boundary === 'string' ? JSON.parse(boundary) : boundary;
      const style = { color: '#166534', weight: 2, fillOpacity: 0.15 };
      if (Array.isArray(b)) {
        if (b.length === 2) {
          this.type = 'RECT';
          const bounds = L.latLngBounds([toLatLng(b[0]), toLatLng(b[1])]);
          this.shape = L.rectangle(bounds, style).addTo(this.map);
          if (!this.opts.readonly) {
            this.cornerHandle(bounds.getSouthWest(), bounds.getNorthEast());
            this.cornerHandle(bounds.getNorthEast(), bounds.getSouthWest());
            this.cornerHandle(bounds.getNorthWest(), bounds.getSouthEast());
            this.cornerHandle(bounds.getSouthEast(), bounds.getNorthWest());
          }
        } else {
          this.type = 'POLYGON';
          this.shape = L.polygon(b.map(toLatLng), style).addTo(this.map);
          if (!this.opts.readonly) {
            b.forEach((pt, i) => this.vertexHandle(pt, i));
          }
        }
      } else if (b && b.center) {
        this.type = 'CIRCLE';
        this.shape = L.circle(toLatLng(b.center), Object.assign({ radius: b.radius }, style)).addTo(this.map);
        if (!this.opts.readonly) {
          const center = L.marker(toLatLng(b.center), { draggable: true }).addTo(this.map);
          const north = [b.center[0], b.center[1] + b.radius / 111320];
          const edge = L.marker(toLatLng(north), { draggable: true }).addTo(this.map);
          const redraw = () => {
            const r = this.map.distance(center.getLatLng(), edge.getLatLng());
            this.shape.setLatLng(center.getLatLng());
            this.shape.setRadius(r);
            this.boundary = JSON.stringify({ center: [round6(center.getLatLng().lng), round6(center.getLatLng().lat)], radius: Math.round(r * 10) / 10 });
            this.emit();
          };
          center.on('drag', redraw);
          edge.on('drag', redraw);
          this.handles.push(center, edge);
        }
      }
      this.fitAll();
    }

    cornerHandle(corner, opposite) {
      const h = L.circleMarker(corner, this.handleStyle()).addTo(this.map);
      h.on('drag', () => {
        const c = h.getLatLng();
        this.shape.setBounds(L.latLngBounds([c, opposite]));
        const pts = [[round6(Math.min(c.lng, opposite.lng)), round6(Math.min(c.lat, opposite.lat))],
          [round6(Math.max(c.lng, opposite.lng)), round6(Math.max(c.lat, opposite.lat))]];
        this.boundary = JSON.stringify(pts);
        this.emit();
      });
      this.handles.push(h);
    }

    vertexHandle(point, index) {
      const h = L.circleMarker(toLatLng(point), this.handleStyle()).addTo(this.map);
      h.on('drag', () => {
        const latlngs = this.shape.getLatLngs()[0];
        latlngs[index] = h.getLatLng();
        this.shape.setLatLngs(latlngs);
        this.boundary = JSON.stringify(latlngs.map((p) => [round6(p.lng), round6(p.lat)]));
        this.emit();
      });
      this.handles.push(h);
    }

    handleStyle() {
      return { radius: 6, color: '#fff', weight: 2, fillColor: '#166534', fillOpacity: 1, draggable: true };
    }

    getBoundary() {
      return this.boundary || null;
    }

    getPoint() {
      return this.point ? this.pointData : null;
    }

    /** 单点标记（中心点、起降点、现场位置等） */
    setPoint(point, label) {
      if (this.point) this.point.remove();
      this.point = null;
      this.pointData = point || null;
      if (!point) return;
      this.point = L.marker(toLatLng(point), { draggable: !this.opts.readonly }).addTo(this.map);
      if (label) this.point.bindTooltip(label, { permanent: false });
      this.point.on('dragend', () => {
        const c = this.point.getLatLng();
        this.pointData = [round6(c.lng), round6(c.lat)];
        this.emit();
      });
      this.map.setView(toLatLng(point), Math.max(this.map.getZoom(), this.opts.zoom));
    }

    /** 叠加点位（计划点、分区中心等） */
    showPoints(points, opts) {
      points.forEach((pt) => {
        if (pt.longitude === undefined || pt.longitude === null || pt.latitude === undefined || pt.latitude === null) return;
        const color = pt.color || (pt.status === 'done' ? '#16a34a' : pt.status === 'exception' ? '#dc2626' : '#2563eb');
        const m = L.circleMarker([pt.latitude, pt.longitude], { radius: 7, color: '#fff', weight: 2, fillColor: color, fillOpacity: 1 });
        m.bindTooltip(SZ.esc(pt.label || pt.name || ''), { direction: 'top' });
        m.addTo(this.aux);
      });
      if (opts && opts.fit !== false && points.length) this.fitAll();
    }

    /** 叠加样线 */
    showLines(lines) {
      (lines || []).forEach((line) => {
        L.polyline(line.map(toLatLng), { color: '#7c3aed', weight: 3, dashArray: '6' }).addTo(this.aux);
      });
    }

    clearAux() {
      this.aux.clearLayers();
    }

    /** 定位到当前全部图形 */
    fitAll() {
      const group = L.featureGroup();
      if (this.shape) group.addLayer(this.shape);
      if (this.point) group.addLayer(this.point);
      this.aux.eachLayer((l) => group.addLayer(l));
      if (group.getLayers().length) {
        try {
          this.map.fitBounds(group.getBounds().pad(0.25));
        } catch (err) {
          /* 图形退化时忽略 */
        }
      }
    }

    /** 手工输入坐标后同步定位 */
    panTo(point, zoom) {
      this.map.setView(toLatLng(point), zoom || Math.max(this.map.getZoom(), 15));
    }

    redraw() {
      setTimeout(() => this.map.invalidateSize(), 50);
    }
  }

  global.SZ.map = (el, opts) => new SzMap(el, opts);
})(window);
