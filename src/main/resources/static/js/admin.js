(function () {
  'use strict';

  var cachedCsrf = null;
  var comboChartInstance = null;
  var statusChartInstance = null;

  function escapeHtml(value) {
    return String(value == null ? '' : value)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function formatVnd(amount) {
    var num = Number(amount || 0);
    return new Intl.NumberFormat('vi-VN').format(Math.round(num)) + ' đ';
  }

  function formatNumber(val, maxFrac) {
    var num = Number(val || 0);
    return new Intl.NumberFormat('vi-VN', {
      maximumFractionDigits: maxFrac == null ? 0 : maxFrac
    }).format(num);
  }

  function formatPercent(val) {
    return formatNumber(val, 1) + '%';
  }

  function showToast(message) {
    var toast = document.getElementById('admin-toast');
    if (!toast || !message) return;
    toast.textContent = message;
    toast.hidden = false;
    window.clearTimeout(toast._hideTimer);
    toast._hideTimer = window.setTimeout(function () {
      toast.hidden = true;
    }, 3600);
  }

  // Lazy CSRF helper for mutating JS fetch calls (Spring Security 7 deferred CSRF)
  async function getCsrfToken() {
    if (cachedCsrf) return cachedCsrf;
    var res = await fetch('/api/csrf', { credentials: 'same-origin' });
    if (!res.ok) {
      throw new Error('Không thể lấy mã CSRF');
    }
    cachedCsrf = await res.json();
    return cachedCsrf;
  }

  async function apiFetchJson(url, options) {
    var opts = Object.assign({ credentials: 'same-origin', headers: {} }, options || {});
    var method = (opts.method || 'GET').toUpperCase();
    if (method !== 'GET' && method !== 'HEAD') {
      var csrf = await getCsrfToken();
      opts.headers[csrf.headerName] = csrf.token;
    }
    var res = await fetch(url, opts);
    var body = null;
    try {
      body = await res.json();
    } catch (ignore) {
      body = null;
    }
    if (!res.ok || (body && body.success === false)) {
      var msg = (body && body.message) ? body.message : ('Yêu cầu thất bại (' + res.status + ')');
      throw new Error(msg);
    }
    return body && Object.prototype.hasOwnProperty.call(body, 'data') ? body.data : body;
  }

  // ==================== SIDEBAR DRAWER ====================
  function initDrawer() {
    var sidebar = document.getElementById('admin-sidebar');
    var overlay = document.getElementById('admin-drawer-overlay');
    var openBtn = document.getElementById('open-admin-drawer');
    var closeBtn = document.getElementById('close-admin-drawer');

    function close() {
      if (sidebar) sidebar.classList.remove('open');
      if (overlay) overlay.classList.remove('open');
    }
    function open() {
      if (sidebar) sidebar.classList.add('open');
      if (overlay) overlay.classList.add('open');
    }

    if (openBtn) openBtn.addEventListener('click', open);
    if (closeBtn) closeBtn.addEventListener('click', close);
    if (overlay) overlay.addEventListener('click', close);
  }

  // ==================== GENERIC MODAL HANDLERS ====================
  function initModals() {
    document.querySelectorAll('[data-open-modal]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var modalId = btn.getAttribute('data-open-modal');
        var modal = document.getElementById(modalId);
        if (!modal) return;

        // Safe data-fill-* attribute bindings (avoids JSON string concatenation in templates)
        Array.prototype.forEach.call(btn.attributes, function (attr) {
          if (attr.name.indexOf('data-fill-') !== 0) return;
          var key = attr.name.substring('data-fill-'.length);
          var targets = modal.querySelectorAll('[data-bind="' + key + '"]');
          targets.forEach(function (el) {
            if (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.tagName === 'SELECT') {
              el.value = attr.value;
            } else {
              el.textContent = attr.value;
            }
          });
        });

        // Dynamic form action override
        var actionUrl = btn.getAttribute('data-form-action');
        if (actionUrl) {
          var form = modal.querySelector('form[data-dynamic-action]');
          if (form) form.setAttribute('action', actionUrl);
        }

        if (typeof modal.showModal === 'function') {
          modal.showModal();
        } else {
          modal.setAttribute('open', 'open');
        }
      });
    });

    document.querySelectorAll('[data-close-modal]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var modal = btn.closest('dialog');
        if (!modal) return;
        if (typeof modal.close === 'function') {
          modal.close();
        } else {
          modal.removeAttribute('open');
        }
      });
    });

    document.querySelectorAll('dialog.admin-modal').forEach(function (dialog) {
      dialog.addEventListener('click', function (evt) {
        if (evt.target === dialog && typeof dialog.close === 'function') {
          dialog.close();
        }
      });
    });
  }

  // ==================== PRINT QR BUTTONS ====================
  function initPrintButtons() {
    document.querySelectorAll('[data-print-page]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        window.print();
      });
    });
  }

  // ==================== CERTIFICATION SCOPE TOGGLE ====================
  function initCertScopeToggle() {
    var scopeSelect = document.getElementById('cert-scope-type');
    var catGroup = document.getElementById('cert-scope-categories');
    var prodGroup = document.getElementById('cert-scope-products');
    if (!scopeSelect) return;

    function sync() {
      var val = scopeSelect.value;
      if (catGroup) catGroup.hidden = val !== 'CATEGORY';
      if (prodGroup) prodGroup.hidden = val !== 'PRODUCT';
    }
    scopeSelect.addEventListener('change', sync);
    sync();
  }

  // ==================== DASHBOARD ASYNC LOADER ====================
  function setText(id, value) {
    var el = document.getElementById(id);
    if (el) el.textContent = value;
  }

  function renderSummary(data) {
    setText('kpi-001-value', formatVnd(data.kpi001NetRevenueVnd));
    setText('kpi-002-value', formatNumber(data.kpi002TotalOrders));
    setText('kpi-002-meta',
      'Hoàn thành: ' + formatNumber(data.kpi002CompletedOrders) +
      ' · Tỷ lệ hủy: ' + formatPercent(data.kpi002CancelRatePercent));

    if (data.kpi003AovVnd == null) {
      setText('kpi-003-value', data.kpi003Label || 'Không đủ dữ liệu');
    } else {
      setText('kpi-003-value', formatVnd(data.kpi003AovVnd));
    }
    setText('kpi-003-meta', 'Trung bình đơn hoàn thành trong kỳ');

    setText('kpi-004-value', formatNumber(data.kpi004FreeQty) + ' / ' + formatNumber(data.kpi004OnHandQty));
    setText('kpi-004-meta',
      'Còn khả dụng: ' + formatNumber(data.kpi004FreeQty) +
      ' · Tổng: ' + formatNumber(data.kpi004OnHandQty));

    setText('kpi-005-value', formatPercent(data.kpi005FlashSaleSellThroughPercent));
    setText('kpi-005-meta', 'Đã bán Flash Sale: ' + formatNumber(data.kpi005FlashSaleSoldKg, 2) + ' kg');

    setText('kpi-006-value', formatPercent(data.kpi006LossRatePercent));
    setText('kpi-006-meta',
      'Hao hụt: ' + formatNumber(data.kpi006LossQty) + ' đv (' + formatNumber(data.kpi006LossKg, 2) + ' kg)');
  }

  var BATCH_STATUS_META = [
    { key: 'SAFE', label: 'An toàn', icon: '●', color: '#166534' },
    { key: 'NEAR_EXPIRY', label: 'Cận hạn', icon: '▲', color: '#D97706' },
    { key: 'EXPIRED', label: 'Hết hạn', icon: '✖', color: '#B91C1C' },
    { key: 'DISPOSED', label: 'Đã tiêu hủy', icon: '■', color: '#6B7280' }
  ];

  function renderStatusLegend(counts) {
    var box = document.getElementById('batch-status-legend');
    if (!box) return;
    box.innerHTML = BATCH_STATUS_META.map(function (meta) {
      var count = Number((counts && counts[meta.key]) || 0);
      return '<div class="status-legend-item">' +
        '<span class="row-wrap" style="gap:6px">' +
          '<span style="color:' + escapeHtml(meta.color) + ';font-size:11px" aria-hidden="true">' + escapeHtml(meta.icon) + '</span>' +
          '<span>' + escapeHtml(meta.label) + '</span>' +
        '</span>' +
        '<strong class="font-mono">' + formatNumber(count) + '</strong>' +
      '</div>';
    }).join('');
  }

  function renderComboFallback(labels, revenues, orders) {
    var box = document.getElementById('combo-chart-fallback');
    var canvas = document.getElementById('dashboard-combo-chart');
    if (canvas) canvas.hidden = true;
    if (!box) return;
    box.hidden = false;

    if (!labels || labels.length === 0) {
      box.innerHTML = '<div class="empty-box">Chưa có dữ liệu doanh thu trong khoảng thời gian đã chọn.</div>';
      return;
    }
    var maxRev = Math.max.apply(null, revenues.concat([1]));
    var sliceStart = Math.max(0, labels.length - 10);
    var rows = [];
    for (var i = sliceStart; i < labels.length; i++) {
      var rev = Number(revenues[i] || 0);
      var ord = Number(orders[i] || 0);
      var pct = Math.round((rev / maxRev) * 100);
      rows.push(
        '<div class="fallback-bar-row">' +
          '<span class="font-mono text-muted">' + escapeHtml(labels[i]) + '</span>' +
          '<div class="fallback-bar-track"><div class="fallback-bar-fill" style="width:' + pct + '%"></div></div>' +
          '<span class="font-mono" style="text-align:right">' + escapeHtml(formatNumber(rev)) + 'đ · ' + formatNumber(ord) + ' đơn</span>' +
        '</div>'
      );
    }
    box.innerHTML = '<div class="fallback-bars">' + rows.join('') + '</div>';
  }

  function renderCharts(data) {
    var labels = data.labels || [];
    var revenues = data.netRevenueSeries || [];
    var orders = data.orderCountSeries || [];
    var counts = data.batchStatusCounts || {};

    renderStatusLegend(counts);

    var comboCanvas = document.getElementById('dashboard-combo-chart');
    var statusCanvas = document.getElementById('dashboard-batch-status-chart');
    var comboFallback = document.getElementById('combo-chart-fallback');
    var statusFallback = document.getElementById('status-chart-fallback');

    if (typeof window.Chart === 'undefined') {
      renderComboFallback(labels, revenues, orders);
      if (statusCanvas) statusCanvas.hidden = true;
      if (statusFallback) {
        statusFallback.hidden = false;
        var total = BATCH_STATUS_META.reduce(function (acc, m) {
          return acc + Number(counts[m.key] || 0);
        }, 0);
        statusFallback.innerHTML = '<div class="fallback-bars">' +
          BATCH_STATUS_META.map(function (m) {
            var val = Number(counts[m.key] || 0);
            var pct = total > 0 ? Math.round((val / total) * 100) : 0;
            return '<div class="fallback-bar-row">' +
              '<span>' + escapeHtml(m.icon + ' ' + m.label) + '</span>' +
              '<div class="fallback-bar-track"><div class="fallback-bar-fill" style="width:' + pct + '%;background:' + escapeHtml(m.color) + '"></div></div>' +
              '<span class="font-mono" style="text-align:right">' + formatNumber(val) + ' lô (' + pct + '%)</span>' +
            '</div>';
          }).join('') +
        '</div>';
      }
      return;
    }

    if (comboFallback) comboFallback.hidden = true;
    if (statusFallback) statusFallback.hidden = true;
    if (comboCanvas) {
      comboCanvas.hidden = false;
      if (comboChartInstance) comboChartInstance.destroy();
      comboChartInstance = new window.Chart(comboCanvas.getContext('2d'), {
        type: 'bar',
        data: {
          labels: labels,
          datasets: [
            {
              type: 'bar',
              label: 'Doanh thu thuần (đ)',
              data: revenues,
              backgroundColor: 'rgba(22, 101, 52, 0.78)',
              borderRadius: 6,
              yAxisID: 'y'
            },
            {
              type: 'line',
              label: 'Số đơn hàng',
              data: orders,
              borderColor: '#D97706',
              backgroundColor: '#D97706',
              borderWidth: 2,
              tension: 0.3,
              pointRadius: 3,
              yAxisID: 'y1'
            }
          ]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          interaction: { mode: 'index', intersect: false },
          scales: {
            y: {
              type: 'linear',
              position: 'left',
              beginAtZero: true,
              ticks: {
                callback: function (value) { return formatNumber(value) + 'đ'; }
              }
            },
            y1: {
              type: 'linear',
              position: 'right',
              beginAtZero: true,
              grid: { drawOnChartArea: false },
              ticks: { precision: 0 }
            }
          },
          plugins: {
            legend: { position: 'bottom' }
          }
        }
      });
    }

    if (statusCanvas) {
      statusCanvas.hidden = false;
      if (statusChartInstance) statusChartInstance.destroy();
      statusChartInstance = new window.Chart(statusCanvas.getContext('2d'), {
        type: 'doughnut',
        data: {
          labels: BATCH_STATUS_META.map(function (m) { return m.icon + ' ' + m.label; }),
          datasets: [{
            data: BATCH_STATUS_META.map(function (m) { return Number(counts[m.key] || 0); }),
            backgroundColor: BATCH_STATUS_META.map(function (m) { return m.color; }),
            borderWidth: 2,
            borderColor: '#FFFFFF'
          }]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          cutout: '62%',
          plugins: {
            legend: { display: false }
          }
        }
      });
    }
  }

  var MAX_ALERT_ITEMS_PER_TAB = 5;

  function renderBatchAlerts(containerId, items, emptyText, isExpired) {
    var box = document.getElementById(containerId);
    if (!box) return;
    if (!items || items.length === 0) {
      box.innerHTML = '<div class="empty-box">' + escapeHtml(emptyText) + '</div>';
      return;
    }
    var visibleItems = items.slice(0, MAX_ALERT_ITEMS_PER_TAB);
    box.innerHTML = visibleItems.map(function (b) {
      var daysLabel = isExpired
        ? 'Quá hạn ' + Math.abs(Number(b.daysRemaining || 0)) + ' ngày'
        : 'Còn ' + Number(b.daysRemaining || 0) + ' ngày';
      var actionHref = isExpired
        ? '/admin/lo-hang?tab=adjustments&batchId=' + encodeURIComponent(b.batchId)
        : '/admin/flash-sale';
      var actionText = isExpired ? 'Lập phiếu hủy' : 'Tạo Flash Sale';
      return '<div class="alert-item">' +
        '<div>' +
          '<div class="alert-item-title">' +
            '<span class="font-mono">' + escapeHtml(b.batchCode) + '</span> · ' + escapeHtml(b.productName) +
          '</div>' +
          '<div class="alert-item-sub">' +
            '<strong>' + escapeHtml(daysLabel) + '</strong> · HSD: ' + escapeHtml(b.expiryDate) +
          '</div>' +
        '</div>' +
        '<a href="' + escapeHtml(actionHref) + '" class="btn ' + (isExpired ? 'btn-danger-outline' : 'btn-warn') + ' btn-xs">' +
          escapeHtml(actionText) +
        '</a>' +
      '</div>';
    }).join('');
  }

  function renderPaymentAlerts(containerId, items, emptyText) {
    var box = document.getElementById(containerId);
    if (!box) return;
    if (!items || items.length === 0) {
      box.innerHTML = '<div class="empty-box">' + escapeHtml(emptyText) + '</div>';
      return;
    }
    var visibleItems = items.slice(0, MAX_ALERT_ITEMS_PER_TAB);
    box.innerHTML = visibleItems.map(function (p) {
      return '<div class="alert-item">' +
        '<div>' +
          '<div class="alert-item-title">' +
            '<span class="font-mono">' + escapeHtml(p.txnRef) + '</span> · Đơn ' + escapeHtml(p.orderCode) +
          '</div>' +
          '<div class="alert-item-sub">' +
            'Số tiền: <strong class="font-mono">' + escapeHtml(formatVnd(p.amountVnd)) + '</strong>' +
            ' · Lần QueryDR: ' + formatNumber(p.querydrAttempts) +
          '</div>' +
        '</div>' +
        '<a href="/admin/doi-soat" class="btn btn-outline btn-xs">Xử lý</a>' +
      '</div>';
    }).join('');
  }

  function renderAlerts(data) {
    var nearList = data.nearExpiryWithoutFlashSale || [];
    var expiredList = data.expiredUndisposed || [];
    var vnpayList = data.vnpayNeedsReconciliation || [];
    var refundList = data.refundPending || [];

    renderBatchAlerts(
      'alert-near-expiry',
      nearList,
      'Không có lô cận hạn nào thiếu chiến dịch Flash Sale.',
      false
    );
    renderBatchAlerts(
      'alert-expired',
      expiredList,
      'Không có lô hết hạn chưa tiêu hủy.',
      true
    );
    renderPaymentAlerts(
      'alert-vnpay-reconcile',
      vnpayList,
      'Không có giao dịch VNPay cần đối soát.'
    );
    renderPaymentAlerts(
      'alert-refund-pending',
      refundList,
      'Không có yêu cầu hoàn tiền đang chờ.'
    );

    var expiredTotal = typeof data.expiredUndisposedTotal === 'number' ? data.expiredUndisposedTotal : expiredList.length;
    var nearTotal = typeof data.nearExpiryWithoutFlashSaleTotal === 'number' ? data.nearExpiryWithoutFlashSaleTotal : nearList.length;
    var vnpayTotal = typeof data.vnpayNeedsReconciliationTotal === 'number' ? data.vnpayNeedsReconciliationTotal : vnpayList.length;
    var refundTotal = typeof data.refundPendingTotal === 'number' ? data.refundPendingTotal : refundList.length;

    setText('alert-expired-count', formatNumber(expiredTotal));
    setText('alert-near-count', formatNumber(nearTotal));
    setText('alert-vnpay-count', formatNumber(vnpayTotal));
    setText('alert-refund-count', formatNumber(refundTotal));
  }

  // ---- Geo-map Heatmap & Cross-filtering ----
  var geoMapInstance = null;
  var geoLayerGroup = null;
  var geoHeatLayer = null;
  var lastGeographyData = null;
  var selectedGeoProvince = '';

  var VIETNAM_PROVINCE_COORDS = {
    'TP. Hồ Chí Minh': [10.7769, 106.7009],
    'Hồ Chí Minh': [10.7769, 106.7009],
    'Hà Nội': [21.0285, 105.8542],
    'Đà Nẵng': [16.0544, 108.2022],
    'Bà Rịa - Vũng Tàu': [10.4114, 107.1362],
    'Lâm Đồng': [11.9404, 108.4583],
    'Đà Lạt': [11.9404, 108.4583],
    'Đắk Lắk': [12.6667, 108.0500],
    'Cần Thơ': [10.0452, 105.7469],
    'Đồng Nai': [10.9574, 106.8427],
    'Bình Dương': [11.1604, 106.6524],
    'Bình Thuận': [10.9289, 108.1021],
    'Đồng Tháp': [10.4938, 105.6882],
    'Thái Nguyên': [21.5672, 105.8252],
    'Sóc Trăng': [9.6025, 105.9739],
    'Long An': [10.5330, 106.4050],
    'Tiền Giang': [10.3600, 106.3600],
    'Kiên Giang': [10.0125, 105.0809],
    'Bến Tre': [10.2433, 106.3756],
    'An Giang': [10.5216, 105.1259],
    'Khánh Hòa': [12.2388, 109.1967],
    'Hải Phòng': [20.8449, 106.6881],
    'Thừa Thiên Huế': [16.4637, 107.5909],
    'Quảng Nam': [15.5394, 108.0191],
    'Nghệ An': [18.6796, 105.6813],
    'Bắc Ninh': [21.1861, 106.0763],
    'Gia Lai': [13.9833, 108.0000]
  };

  function resolveProvinceCoords(name) {
    if (!name) return null;
    if (VIETNAM_PROVINCE_COORDS[name]) return VIETNAM_PROVINCE_COORDS[name];
    var keys = Object.keys(VIETNAM_PROVINCE_COORDS);
    for (var i = 0; i < keys.length; i++) {
      if (name.indexOf(keys[i]) !== -1 || keys[i].indexOf(name) !== -1) {
        return VIETNAM_PROVINCE_COORDS[keys[i]];
      }
    }
    return null;
  }

  function updateGeoFilterPill() {
    var pill = document.getElementById('geo-active-filter');
    var label = document.getElementById('geo-active-province');
    if (!pill || !label) return;
    if (selectedGeoProvince) {
      label.textContent = selectedGeoProvince;
      pill.hidden = false;
      pill.style.display = 'inline-flex';
    } else {
      pill.hidden = true;
      pill.style.display = 'none';
    }
  }

  function toggleProvinceCrossFilter(provinceName) {
    selectedGeoProvince = (selectedGeoProvince === provinceName) ? '' : provinceName;
    updateGeoFilterPill();
    loadDashboard();
  }

  function renderGeography(data) {
    lastGeographyData = data || {};
    var metricEl = document.getElementById('geo-metric-select');
    var metric = metricEl ? metricEl.value : 'revenue';
    var demand = data && data.demandByProvince ? data.demandByProvince : [];
    var supply = data && data.supplyByFarmProvince ? data.supplyByFarmProvince : [];

    // Update table headers for Demand vs Supply
    setText('geo-col-1', metric === 'supply' ? 'Lô đang mở' : 'Đơn hàng');
    setText('geo-col-2', metric === 'supply' ? 'Tồn khả dụng' : 'Doanh thu thuần');

    // Render province table
    var tbody = document.getElementById('geo-province-tbody');
    if (tbody) {
      if (metric === 'supply') {
        if (!supply.length) {
          tbody.innerHTML = '<tr><td colspan="3" class="empty-box">Không có dữ liệu vùng cung ứng.</td></tr>';
        } else {
          var maxBatches = Math.max.apply(null, supply.map(function (s) { return Number(s.activeBatchCount || 0); }).concat([1]));
          tbody.innerHTML = supply.map(function (s) {
            var pct = Math.round((Number(s.activeBatchCount || 0) / maxBatches) * 100);
            return '<tr>' +
              '<td><strong>' + escapeHtml(s.province || 'Khác') + '</strong>' +
              '<div class="geo-bar-track"><div class="geo-bar-fill" style="width:' + pct + '%"></div></div></td>' +
              '<td class="text-right">' + formatNumber(s.activeBatchCount || 0) + ' lô</td>' +
              '<td class="text-right">' + formatNumber(s.freeQty || 0) + ' đv</td>' +
              '</tr>';
          }).join('');
        }
      } else {
        if (!demand.length) {
          tbody.innerHTML = '<tr><td colspan="3" class="empty-box">Chưa có đơn hàng theo khu vực trong kỳ.</td></tr>';
        } else {
          var maxRev = Math.max.apply(null, demand.map(function (d) {
            return metric === 'orders' ? Number(d.totalOrders || 0) : Number(d.netRevenueVnd || 0);
          }).concat([1]));
          tbody.innerHTML = demand.map(function (d) {
            var val = metric === 'orders' ? Number(d.totalOrders || 0) : Number(d.netRevenueVnd || 0);
            var pct = Math.round((val / maxRev) * 100);
            var isSel = selectedGeoProvince === d.provinceName;
            return '<tr class="geo-row' + (isSel ? ' is-selected' : '') + '" data-province="' + escapeHtml(d.provinceName) + '">' +
              '<td><strong>' + escapeHtml(d.provinceName) + '</strong>' +
              '<div class="text-xs text-soft">' + formatNumber(d.completedOrders || 0) + ' hoàn thành · ' + (d.revenueSharePercent || 0) + '%</div>' +
              '<div class="geo-bar-track"><div class="geo-bar-fill" style="width:' + pct + '%"></div></div></td>' +
              '<td class="text-right">' + formatNumber(d.totalOrders || 0) + '</td>' +
              '<td class="text-right">' + formatVnd(d.netRevenueVnd || 0) + '</td>' +
              '</tr>';
          }).join('');
          tbody.querySelectorAll('.geo-row').forEach(function (tr) {
            tr.addEventListener('click', function () {
              toggleProvinceCrossFilter(tr.getAttribute('data-province'));
            });
          });
        }
      }
    }

    // Render Leaflet Heatmap + Interactive Markers (Esri World Street Map — free, no API key)
    var mapEl = document.getElementById('dashboard-geo-map');
    if (!mapEl || !window.L) return;
    if (!geoMapInstance) {
      geoMapInstance = window.L.map(mapEl, { scrollWheelZoom: false }).setView([15.8, 106.8], 5);
      var primaryLayer = window.L.tileLayer(
        'https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}',
        {
          maxZoom: 18,
          attribution: '&copy; Esri &mdash; OpenStreetMap contributors'
        }
      );
      var fallbackUsed = false;
      primaryLayer.on('tileerror', function () {
        if (fallbackUsed) return;
        fallbackUsed = true;
        geoMapInstance.removeLayer(primaryLayer);
        window.L.tileLayer(
          'https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/{z}/{y}/{x}',
          {
            maxZoom: 18,
            attribution: '&copy; Esri'
          }
        ).addTo(geoMapInstance);
      });
      primaryLayer.addTo(geoMapInstance);
      geoLayerGroup = window.L.layerGroup().addTo(geoMapInstance);
    }

    geoLayerGroup.clearLayers();
    if (geoHeatLayer) {
      geoMapInstance.removeLayer(geoHeatLayer);
      geoHeatLayer = null;
    }

    var heatPoints = [];
    if (metric === 'supply') {
      var maxS = Math.max.apply(null, supply.map(function (s) { return Number(s.activeBatchCount || 0); }).concat([1]));
      supply.forEach(function (s) {
        var coords = resolveProvinceCoords(s.province);
        if (!coords) return;
        var batchVal = Number(s.activeBatchCount || 0);
        var hasValue = batchVal > 0;
        var intensity = hasValue ? Math.max(0.25, batchVal / maxS) : 0;
        if (hasValue) {
          heatPoints.push([coords[0], coords[1], intensity]);
        }
        window.L.circleMarker(coords, {
          radius: hasValue ? (7 + intensity * 12) : 6,
          color: hasValue ? '#15803d' : '#94a3b8',
          fillColor: hasValue ? '#22c55e' : '#cbd5e1',
          fillOpacity: hasValue ? 0.65 : 0.45,
          weight: 2
        }).addTo(geoLayerGroup).bindTooltip(
          '<strong>' + escapeHtml(s.province) + '</strong><br/>' +
          'Lô hàng: ' + formatNumber(s.activeBatchCount) + '<br/>' +
          'Tồn khả dụng: ' + formatNumber(s.freeQty) + ' đv'
        );
      });
    } else {
      var maxD = Math.max.apply(null, demand.map(function (d) {
        return metric === 'orders' ? Number(d.totalOrders || 0) : Number(d.netRevenueVnd || 0);
      }).concat([1]));
      demand.forEach(function (d) {
        var coords = resolveProvinceCoords(d.provinceName);
        if (!coords) return;
        var rawVal = metric === 'orders' ? Number(d.totalOrders || 0) : Number(d.netRevenueVnd || 0);
        var hasValue = rawVal > 0;
        var intensity = hasValue ? Math.max(0.25, rawVal / maxD) : 0;
        if (hasValue) {
          heatPoints.push([coords[0], coords[1], intensity]);
        }
        var isSel = selectedGeoProvince === d.provinceName;
        var marker = window.L.circleMarker(coords, {
          radius: hasValue ? (8 + intensity * 14) : 6,
          color: isSel ? '#b91c1c' : (hasValue ? '#174b3b' : '#94a3b8'),
          fillColor: isSel ? '#ef4444' : (hasValue ? '#16a34a' : '#cbd5e1'),
          fillOpacity: hasValue ? 0.7 : 0.45,
          weight: isSel ? 3 : 2
        }).addTo(geoLayerGroup);
        marker.bindTooltip(
          '<strong>' + escapeHtml(d.provinceName) + '</strong><br/>' +
          'Tổng đơn: ' + formatNumber(d.totalOrders) + ' (Hoàn thành: ' + formatNumber(d.completedOrders) + ')<br/>' +
          'Doanh thu thuần: ' + formatVnd(d.netRevenueVnd) + ' (' + (d.revenueSharePercent || 0) + '%)'
        );
        marker.on('click', function () {
          toggleProvinceCrossFilter(d.provinceName);
        });
      });
    }

    if (window.L.heatLayer && heatPoints.length) {
      geoHeatLayer = window.L.heatLayer(heatPoints, {
        radius: 32,
        blur: 22,
        maxZoom: 10
      }).addTo(geoMapInstance);
    }
    setTimeout(function () { geoMapInstance && geoMapInstance.invalidateSize(); }, 60);
  }

  async function loadDashboard() {
    var root = document.getElementById('dashboard-app');
    if (!root) return;

    var fromEl = document.getElementById('dash-from');
    var toEl = document.getElementById('dash-to');
    var granEl = document.getElementById('dash-granularity');
    var catEl = document.getElementById('dash-category');

    var params = new URLSearchParams();
    if (fromEl && fromEl.value) params.set('from', fromEl.value);
    if (toEl && toEl.value) params.set('to', toEl.value);
    if (catEl && catEl.value) params.set('categoryId', catEl.value);

    var filteredParams = new URLSearchParams(params.toString());
    if (selectedGeoProvince) {
      filteredParams.set('provinceName', selectedGeoProvince);
    }

    var chartParams = new URLSearchParams(filteredParams.toString());
    chartParams.set('granularity', (granEl && granEl.value) ? granEl.value : 'DAY');

    try {
      var results = await Promise.all([
        apiFetchJson('/api/admin/dashboard/summary?' + filteredParams.toString()),
        apiFetchJson('/api/admin/dashboard/charts?' + chartParams.toString()),
        apiFetchJson('/api/admin/dashboard/alerts'),
        apiFetchJson('/api/admin/dashboard/geography?' + params.toString())
      ]);
      renderSummary(results[0] || {});
      renderCharts(results[1] || {});
      renderAlerts(results[2] || {});
      renderGeography(results[3] || {});
    } catch (err) {
      showToast(err.message || 'Không thể tải dữ liệu Dashboard');
      renderComboFallback([], [], []);
    }
  }

  function initDashboard() {
    var form = document.getElementById('dashboard-filter-form');
    if (!form) return;
    form.addEventListener('submit', function (evt) {
      evt.preventDefault();
      loadDashboard();
    });
    var refreshBtn = document.getElementById('dash-refresh-btn');
    if (refreshBtn) {
      refreshBtn.addEventListener('click', loadDashboard);
    }
    var geoMetric = document.getElementById('geo-metric-select');
    if (geoMetric) {
      geoMetric.addEventListener('change', function () {
        if (lastGeographyData) renderGeography(lastGeographyData);
      });
    }
    var geoClear = document.getElementById('geo-clear-filter');
    if (geoClear) {
      geoClear.addEventListener('click', function () {
        selectedGeoProvince = '';
        updateGeoFilterPill();
        loadDashboard();
      });
    }
    document.querySelectorAll('[data-alert-tab], [data-alert-group]').forEach(function (btn) {
      if (!btn.hasAttribute('data-alert-target')) return;
      btn.addEventListener('click', function () {
        var group = btn.getAttribute('data-alert-group');
        var targetId = btn.getAttribute('data-alert-target');
        document.querySelectorAll('[data-alert-group="' + group + '"]').forEach(function (b) {
          var active = b === btn;
          b.classList.toggle('is-active', active);
          b.setAttribute('aria-selected', String(active));
        });
        document.querySelectorAll('[data-alert-panel="' + group + '"]').forEach(function (panel) {
          panel.hidden = panel.id !== targetId;
        });
      });
    });
    loadDashboard();
  }

  // Expose helper globally for optional inline hooks
  window.AgriTraceAdmin = {
    getCsrfToken: getCsrfToken,
    apiFetchJson: apiFetchJson,
    escapeHtml: escapeHtml,
    showToast: showToast,
    reloadDashboard: loadDashboard
  };

  document.addEventListener('DOMContentLoaded', function () {
    initDrawer();
    initModals();
    initPrintButtons();
    initCertScopeToggle();
    initDashboard();
  });
})();
