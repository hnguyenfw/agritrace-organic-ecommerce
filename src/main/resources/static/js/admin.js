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

  // ---- Task 06: Marketing Analytics (Funnel SVG, Traffic Bar, Detail Table) ----
  var mktSourceChart = null;
  var lastMarketingData = null;
  var mktBarMetric = 'orders';
  var mktRequestSeq = 0;

  var MKT_STAGE_LABELS = {
    PAGE_VIEW: 'Truy cập website',
    PRODUCT_VIEW: 'Xem sản phẩm',
    ADD_TO_CART: 'Thêm vào giỏ hàng',
    BEGIN_CHECKOUT: 'Bắt đầu thanh toán',
    PURCHASE: 'Mua hàng thành công'
  };

  var MKT_FUNNEL_COLORS = ['#114B33', '#1B6545', '#2D7A57', '#4B946F', '#76B38F'];

  function formatSourceLabel(src) {
    if (!src) return 'Direct';
    var lower = String(src).toLowerCase();
    var known = {
      google: 'Google',
      facebook: 'Facebook',
      direct: 'Direct',
      zalo: 'Zalo',
      blog: 'Blog',
      tiktok: 'TikTok'
    };
    if (known[lower]) return known[lower];
    return lower.charAt(0).toUpperCase() + lower.slice(1);
  }

  function formatPercentVn(val) {
    var num = Number(val || 0);
    return num.toFixed(1).replace('.', ',') + '%';
  }

  function formatDateShortVn(iso) {
    if (!iso) return '';
    var parts = String(iso).split('-');
    if (parts.length !== 3) return iso;
    return parts[2] + '/' + parts[1] + '/' + parts[0];
  }

  function updateMarketingSubtitle() {
    var subEl = document.getElementById('mkt-period-subtitle');
    if (!subEl) return;
    var fromEl = document.getElementById('dash-from');
    var toEl = document.getElementById('dash-to');
    var fromVal = fromEl && fromEl.value ? formatDateShortVn(fromEl.value) : '';
    var toVal = toEl && toEl.value ? formatDateShortVn(toEl.value) : '';
    if (fromVal && toVal) {
      subEl.textContent = fromVal + ' – ' + toVal + ' · Phân tích theo thời gian và nguồn truy cập';
    } else {
      subEl.textContent = 'Phân tích theo thời gian và nguồn truy cập';
    }
  }

  function renderMarketingFunnel(data) {
    var body = document.getElementById('mkt-funnel-body');
    var crEl = document.getElementById('mkt-overall-cr');
    if (!body) return;

    var stages = (data && data.funnelStages) ? data.funnelStages : [];
    var topCount = stages.length ? Number(stages[0].count || 0) : 0;

    if (crEl) {
      crEl.textContent = topCount > 0 ? formatPercentVn(data.overallConversionRatePercent) : '0,0%';
    }

    if (!stages.length || topCount === 0) {
      body.innerHTML = '<div class="empty-box" style="width:100%">Chưa có dữ liệu phễu chuyển đổi cho bộ lọc đã chọn.</div>';
      return;
    }

    var svgW = 240;
    var rowH = 45;
    var gap = 2;
    var maxW = 224;
    var minW = 26;
    var cx = svgW / 2;

    var widths = stages.map(function (st) {
      var c = Number(st.count || 0);
      if (c <= 0) return minW * 0.6;
      return Math.max(minW, (c / topCount) * maxW);
    });

    var polygons = stages.map(function (st, i) {
      var y1 = i * rowH + (i > 0 ? gap : 0);
      var y2 = (i + 1) * rowH;
      var wTop = widths[i];
      var wBot = i < stages.length - 1 ? widths[i + 1] : Math.max(minW * 0.85, wTop * 0.82);
      var x1L = (cx - wTop / 2).toFixed(1);
      var x1R = (cx + wTop / 2).toFixed(1);
      var x2R = (cx + wBot / 2).toFixed(1);
      var x2L = (cx - wBot / 2).toFixed(1);
      return '<polygon class="dash-v2-mkt-funnel-seg" data-stage-idx="' + i + '"' +
        ' points="' + x1L + ',' + y1 + ' ' + x1R + ',' + y1 + ' ' + x2R + ',' + y2 + ' ' + x2L + ',' + y2 + '"' +
        ' fill="' + (MKT_FUNNEL_COLORS[i] || '#4B946F') + '" />';
    }).join('');

    var rowsHtml = stages.map(function (st, i) {
      var label = MKT_STAGE_LABELS[st.stage] || st.label || st.stage;
      return '<div class="dash-v2-mkt-funnel-row" data-stage-idx="' + i + '">' +
        '<span class="dash-v2-mkt-funnel-label">' + escapeHtml(label) + '</span>' +
        '<span class="dash-v2-mkt-funnel-val">' + formatNumber(st.count || 0) + '</span>' +
        '<span class="dash-v2-mkt-funnel-pct">' + formatPercentVn(st.conversionFromTopPercent) + '</span>' +
      '</div>';
    }).join('');

    body.innerHTML =
      '<div class="dash-v2-mkt-funnel-layout">' +
        '<svg class="dash-v2-mkt-funnel-svg" viewBox="0 0 ' + svgW + ' ' + (rowH * stages.length) + '" role="img" aria-label="Phễu chuyển đổi 5 bước">' +
          polygons +
        '</svg>' +
        '<div class="dash-v2-mkt-funnel-rows">' + rowsHtml + '</div>' +
      '</div>' +
      '<div class="dash-v2-mkt-tooltip" id="mkt-funnel-tooltip" hidden></div>';

    var tooltip = document.getElementById('mkt-funnel-tooltip');
    body.querySelectorAll('[data-stage-idx]').forEach(function (el) {
      el.addEventListener('mousemove', function (evt) {
        if (!tooltip) return;
        var idx = Number(el.getAttribute('data-stage-idx'));
        var st = stages[idx];
        if (!st) return;
        var label = MKT_STAGE_LABELS[st.stage] || st.label || st.stage;
        tooltip.innerHTML =
          '<strong>' + escapeHtml(label) + '</strong><br/>' +
          'Số phiên duy nhất: <strong>' + formatNumber(st.count || 0) + '</strong><br/>' +
          'So với bước đầu: ' + formatPercentVn(st.conversionFromTopPercent) +
          (idx > 0 ? '<br/>So với bước trước: ' + formatPercentVn(st.conversionFromPreviousPercent) : '');
        var rect = body.getBoundingClientRect();
        tooltip.style.left = Math.min(rect.width - 180, Math.max(8, evt.clientX - rect.left + 12)) + 'px';
        tooltip.style.top = Math.max(4, evt.clientY - rect.top - 48) + 'px';
        tooltip.hidden = false;
      });
      el.addEventListener('mouseleave', function () {
        if (tooltip) tooltip.hidden = true;
      });
    });
  }

  var mktBarValueLabelPlugin = {
    id: 'mktBarValueLabel',
    afterDatasetsDraw: function (chart) {
      var ctx = chart.ctx;
      var meta = chart.getDatasetMeta(0);
      var data = chart.data.datasets[0].data || [];
      ctx.save();
      ctx.font = '700 12px system-ui, -apple-system, sans-serif';
      ctx.fillStyle = '#1A241E';
      ctx.textBaseline = 'middle';
      meta.data.forEach(function (bar, i) {
        var val = Number(data[i] || 0);
        var label = mktBarMetric === 'revenue'
          ? (val >= 1000000 ? (val / 1000000).toFixed(1).replace('.', ',') + ' tr' : formatNumber(val) + ' đ')
          : formatNumber(val);
        ctx.fillText(label, bar.x + 8, bar.y);
      });
      ctx.restore();
    }
  };

  function renderMarketingSourceBar(data) {
    var canvas = document.getElementById('dashboard-mkt-source-chart');
    var emptyEl = document.getElementById('mkt-bar-empty');
    var subEl = document.getElementById('mkt-bar-subtitle');
    if (!canvas) return;

    if (subEl) {
      subEl.textContent = mktBarMetric === 'revenue'
        ? 'Doanh thu thuần (không gồm phí vận chuyển)'
        : 'Số đơn hàng đã hoàn thành';
    }

    var rawSources = (data && data.trafficSources) ? data.trafficSources.slice() : [];
    rawSources.sort(function (a, b) {
      return mktBarMetric === 'revenue'
        ? Number(b.netRevenueVnd || 0) - Number(a.netRevenueVnd || 0)
        : Number(b.completedOrders || 0) - Number(a.completedOrders || 0);
    });

    if (mktSourceChart) {
      mktSourceChart.destroy();
      mktSourceChart = null;
    }

    if (!rawSources.length || typeof window.Chart === 'undefined') {
      canvas.hidden = true;
      if (emptyEl) emptyEl.hidden = false;
      return;
    }

    canvas.hidden = false;
    if (emptyEl) emptyEl.hidden = true;

    var labels = rawSources.map(function (s) { return formatSourceLabel(s.utmSource); });
    var values = rawSources.map(function (s) {
      return mktBarMetric === 'revenue' ? Number(s.netRevenueVnd || 0) : Number(s.completedOrders || 0);
    });
    var maxVal = Math.max.apply(null, values.concat([1]));

    mktSourceChart = new window.Chart(canvas.getContext('2d'), {
      type: 'bar',
      data: {
        labels: labels,
        datasets: [{
          label: mktBarMetric === 'revenue' ? 'Doanh thu thuần (đ)' : 'Đơn hoàn thành',
          data: values,
          backgroundColor: '#3D835B',
          borderRadius: 4,
          barThickness: 22
        }]
      },
      options: {
        indexAxis: 'y',
        responsive: true,
        maintainAspectRatio: false,
        layout: { padding: { right: 56 } },
        plugins: {
          legend: { display: false },
          tooltip: {
            callbacks: {
              label: function (ctx) {
                var s = rawSources[ctx.dataIndex];
                if (!s) return '';
                return [
                  'Đơn hoàn thành: ' + formatNumber(s.completedOrders || 0),
                  'Doanh thu thuần: ' + formatVnd(s.netRevenueVnd || 0),
                  'Số phiên: ' + formatNumber(s.sessions || 0) + ' (' + formatPercentVn(s.conversionRatePercent) + ')'
                ];
              }
            }
          }
        },
        scales: {
          x: {
            beginAtZero: true,
            suggestedMax: maxVal * 1.15,
            grid: { color: '#EDF1ED' },
            title: {
              display: true,
              text: mktBarMetric === 'revenue' ? 'Doanh thu thuần (đ)' : 'Số đơn hàng',
              color: '#6B7A6F',
              font: { size: 11.5 }
            },
            ticks: {
              callback: function (v) {
                return mktBarMetric === 'revenue'
                  ? (v >= 1000000 ? (v / 1000000) + 'tr' : formatNumber(v))
                  : formatNumber(v);
              }
            }
          },
          y: {
            grid: { display: false },
            ticks: { color: '#1A241E', font: { size: 12.5, weight: '600' } }
          }
        }
      },
      plugins: [mktBarValueLabelPlugin]
    });
  }

  function renderMarketingTable(data) {
    var tbody = document.getElementById('mkt-source-tbody');
    var tfoot = document.getElementById('mkt-source-tfoot');
    if (!tbody) return;

    var sources = (data && data.trafficSources) ? data.trafficSources : [];
    if (!sources.length) {
      tbody.innerHTML = '<tr><td colspan="6" class="empty-box">Chưa có dữ liệu nguồn truy cập cho bộ lọc đã chọn.</td></tr>';
      if (tfoot) {
        tfoot.innerHTML = '';
        tfoot.hidden = true;
      }
      return;
    }

    var totalPurchaseSessions = 0;
    tbody.innerHTML = sources.map(function (s) {
      totalPurchaseSessions += Number(s.purchaseSessions || 0);
      return '<tr>' +
        '<td><strong>' + escapeHtml(formatSourceLabel(s.utmSource)) + '</strong></td>' +
        '<td class="text-right">' + formatNumber(s.sessions || 0) + '</td>' +
        '<td class="text-right">' + formatNumber(s.purchaseSessions || 0) + '</td>' +
        '<td class="text-right">' + formatNumber(s.completedOrders || 0) + '</td>' +
        '<td class="text-right">' + formatPercentVn(s.conversionRatePercent) + '</td>' +
        '<td class="text-right"><strong>' + formatVnd(s.netRevenueVnd || 0) + '</strong></td>' +
      '</tr>';
    }).join('');

    if (tfoot) {
      var totalSessions = Number(data.totalSessions || 0);
      var tableTotalCr = totalSessions > 0 ? (totalPurchaseSessions * 100.0) / totalSessions : 0;
      tfoot.innerHTML = '<tr>' +
        '<td>Tổng cộng</td>' +
        '<td class="text-right">' + formatNumber(totalSessions) + '</td>' +
        '<td class="text-right">' + formatNumber(totalPurchaseSessions) + '</td>' +
        '<td class="text-right">' + formatNumber(data.completedOrders || 0) + '</td>' +
        '<td class="text-right">' + formatPercentVn(tableTotalCr) + '</td>' +
        '<td class="text-right">' + formatVnd(data.netRevenueVnd || 0) + '</td>' +
      '</tr>';
      tfoot.hidden = false;
    }
  }

  function syncMarketingSourceOptions(availableSources) {
    var selectEl = document.getElementById('mkt-utm-source');
    if (!selectEl || !Array.isArray(availableSources)) return;
    var currentVal = selectEl.value || '';
    var opts = ['<option value="">Tất cả nguồn</option>'];
    availableSources.forEach(function (src) {
      var val = String(src || '');
      var sel = currentVal === val ? ' selected' : '';
      opts.push('<option value="' + escapeHtml(val) + '"' + sel + '>' + escapeHtml(formatSourceLabel(val)) + '</option>');
    });
    selectEl.innerHTML = opts.join('');
  }

  async function loadMarketingAnalytics() {
    var section = document.getElementById('dashboard-marketing-section');
    if (!section) return;

    updateMarketingSubtitle();
    var fromEl = document.getElementById('dash-from');
    var toEl = document.getElementById('dash-to');
    var srcEl = document.getElementById('mkt-utm-source');
    var scopeEl = document.getElementById('mkt-data-scope');

    var params = new URLSearchParams();
    if (fromEl && fromEl.value) params.set('from', fromEl.value);
    if (toEl && toEl.value) params.set('to', toEl.value);
    if (srcEl && srcEl.value) params.set('utmSource', srcEl.value);
    params.set('dataScope', (scopeEl && scopeEl.value) ? scopeEl.value : 'ALL');

    var reqSeq = ++mktRequestSeq;
    try {
      var data = await apiFetchJson('/api/admin/dashboard/marketing?' + params.toString());
      if (reqSeq !== mktRequestSeq) return;
      lastMarketingData = data || {};
      syncMarketingSourceOptions(lastMarketingData.availableSources);
      renderMarketingFunnel(lastMarketingData);
      renderMarketingSourceBar(lastMarketingData);
      renderMarketingTable(lastMarketingData);
    } catch (err) {
      showToast(err.message || 'Không thể tải dữ liệu phân tích Marketing');
    }
  }

  var lifecycleGaugeChart = null;
  var monitoringBarChart = null;

  function renderLifecycle(data) {
    var d = data || {};
    var batches = d.batchLifecycle || [];
    var safeQty = 0;
    var nearQty = 0;
    var expQty = 0;
    batches.forEach(function (b) {
      if (b.status === 'SAFE') safeQty += Number(b.onHandQty || 0);
      else if (b.status === 'NEAR_EXPIRY') nearQty += Number(b.onHandQty || 0);
      else if (b.status === 'EXPIRED') expQty += Number(b.onHandQty || 0);
    });
    var totalQty = safeQty + nearQty + expQty;
    var safePct = totalQty > 0 ? Math.round((safeQty / totalQty) * 100) : 0;

    setText('lifecycle-gauge-pct', totalQty > 0 ? (safePct + '%') : '—');
    setText('lifecycle-safe-badge', totalQty > 0 ? (safePct + '% SAFE') : 'Không đủ dữ liệu');
    setText(
      'lifecycle-gauge-meta',
      'SAFE: ' + formatNumber(safeQty) + ' gói · Cận hạn: ' + formatNumber(nearQty) +
      ' gói · Hết hạn: ' + formatNumber(expQty) + ' gói'
    );

    var gaugeCanvas = document.getElementById('dashboard-lifecycle-gauge');
    if (gaugeCanvas && window.Chart) {
      if (lifecycleGaugeChart) lifecycleGaugeChart.destroy();
      lifecycleGaugeChart = new window.Chart(gaugeCanvas.getContext('2d'), {
        type: 'doughnut',
        data: {
          labels: ['An toàn (SAFE)', 'Cận hạn (NEAR_EXPIRY)', 'Hết hạn (EXPIRED)'],
          datasets: [{
            data: totalQty > 0 ? [safeQty, nearQty, expQty] : [1, 0, 0],
            backgroundColor: totalQty > 0 ? ['#16a34a', '#f59e0b', '#dc2626'] : ['#e2e8f0', '#e2e8f0', '#e2e8f0'],
            borderWidth: 0
          }]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          rotation: -90,
          circumference: 180,
          cutout: '74%',
          plugins: {
            legend: { display: false },
            tooltip: { enabled: totalQty > 0 }
          }
        }
      });
    }

    var aging = d.expiryAgingBuckets || {};
    var bulletList = document.getElementById('lifecycle-bullet-list');
    if (bulletList) {
      var rows = [
        { key: 'EXPIRED', label: 'Đã hết hạn (< 0 ngày)', color: '#dc2626', targetPct: 5 },
        { key: '0_2_DAYS', label: '0–2 ngày (Cận hạn khẩn)', color: '#ea580c', targetPct: 10 },
        { key: '3_7_DAYS', label: '3–7 ngày (Cận hạn theo dõi)', color: '#f59e0b', targetPct: 20 },
        { key: '8_30_DAYS', label: '8–30 ngày (Ổn định)', color: '#2563eb', targetPct: 30 },
        { key: 'OVER_30_DAYS', label: '> 30 ngày (An toàn dài hạn)', color: '#16a34a', targetPct: 60 }
      ];
      var totalBatches = rows.reduce(function (acc, r) { return acc + Number(aging[r.key] || 0); }, 0);
      if (totalBatches <= 0) {
        bulletList.innerHTML = '<div class="empty-box">Chưa có lô hàng đang tồn kho.</div>';
      } else {
        bulletList.innerHTML = rows.map(function (r) {
          var val = Number(aging[r.key] || 0);
          var pct = Math.round((val / totalBatches) * 100);
          return '<div class="dash-v2-bullet-item">' +
            '<div class="dash-v2-bullet-head"><span>' + escapeHtml(r.label) + '</span><span>' +
            formatNumber(val) + ' lô (' + pct + '%)</span></div>' +
            '<div class="dash-v2-bullet-track" title="Mục tiêu ngưỡng: ' + r.targetPct + '%">' +
            '<div class="dash-v2-bullet-range" style="width:100%"></div>' +
            '<div class="dash-v2-bullet-bar" style="width:' + pct + '%;background:' + r.color + '"></div>' +
            '<div class="dash-v2-bullet-target" style="left:' + r.targetPct + '%"></div>' +
            '</div>' +
            '</div>';
        }).join('');
      }
    }
  }

  function renderBlogAnalytics(data) {
    var d = data || {};
    setText('blog-kpi-posts', formatNumber(d.publishedPosts || 0) + '/' + formatNumber(d.totalPosts || 0));
    setText('blog-kpi-views', formatNumber(d.totalViews || 0));
    setText('blog-kpi-orders', formatNumber(d.attributedOrders || 0));
    setText('blog-kpi-rev', formatVnd(d.attributedRevenueVnd || 0));

    var tbody = document.getElementById('blog-top-posts-tbody');
    if (!tbody) return;
    var posts = d.topPosts || [];
    if (!posts.length) {
      tbody.innerHTML = '<tr><td colspan="5" class="empty-box">Chưa có dữ liệu bài viết Blog SEO trong kỳ.</td></tr>';
      return;
    }
    tbody.innerHTML = posts.map(function (p) {
      var views = Number(p.views || 0);
      var orders = Number(p.attributedOrders || 0);
      var cr = views > 0 ? ((orders / views) * 100).toFixed(1) + '%' : '0.0%';
      return '<tr>' +
        '<td><a href="/blog/' + escapeHtml(p.slug || '') + '" target="_blank" style="font-weight:700;color:#174b3b;text-decoration:none">' +
        escapeHtml(p.title || 'Bài viết') + '</a></td>' +
        '<td class="text-right">' + formatNumber(views) + '</td>' +
        '<td class="text-right">' + formatNumber(orders) + '</td>' +
        '<td class="text-right">' + cr + '</td>' +
        '<td class="text-right"><strong>' + formatVnd(p.attributedRevenueVnd || 0) + '</strong></td>' +
        '</tr>';
    }).join('');
  }

  function renderMonitoring(data) {
    var d = data || {};
    setText('mon-total-events', formatNumber(d.totalAuditEvents || 0));
    setText('mon-critical-count', formatNumber(d.criticalCount || 0));
    setText('mon-warn-count', formatNumber(d.warnCount || 0));
    var queues = Number(d.reconciliationQueueCount || 0) + Number(d.refundPendingCount || 0) + Number(d.recalledBatchCount || 0);
    setText('mon-queue-count', formatNumber(queues));

    var canvas = document.getElementById('dashboard-monitoring-chart');
    var modMap = d.eventsByModule || {};
    var modLabels = Object.keys(modMap);
    var modValues = modLabels.map(function (k) { return Number(modMap[k] || 0); });

    if (canvas && window.Chart) {
      if (monitoringBarChart) monitoringBarChart.destroy();
      monitoringBarChart = new window.Chart(canvas.getContext('2d'), {
        type: 'bar',
        data: {
          labels: modLabels.length ? modLabels : ['Chưa có dữ liệu'],
          datasets: [{
            label: 'Số sự kiện',
            data: modValues.length ? modValues : [0],
            backgroundColor: '#1f6f54',
            borderRadius: 6
          }]
        },
        options: {
          responsive: true,
          maintainAspectRatio: false,
          plugins: { legend: { display: false } },
          scales: { y: { beginAtZero: true, ticks: { precision: 0 } } }
        }
      });
    }

    var tbody = document.getElementById('mon-logs-tbody');
    if (!tbody) return;
    var logs = d.recentLogs || [];
    if (!logs.length) {
      tbody.innerHTML = '<tr><td colspan="4" class="empty-box">Không có sự kiện bảo mật phù hợp bộ lọc.</td></tr>';
      return;
    }
    tbody.innerHTML = logs.slice(0, 12).map(function (log) {
      var sevClass = log.severity === 'CRITICAL'
        ? 'badge-danger'
        : (log.severity === 'WARNING' ? 'badge-warn' : 'badge-neutral');
      var timeStr = (log.createdAt || '').replace('T', ' ').slice(5, 16);
      return '<tr>' +
        '<td class="font-mono text-xs">' + escapeHtml(timeStr) + '</td>' +
        '<td><span class="badge ' + sevClass + '">' + escapeHtml(log.severity || 'INFO') + '</span></td>' +
        '<td class="text-xs"><strong>' + escapeHtml(log.module || '') + '</strong> · ' + escapeHtml(log.action || '') + '</td>' +
        '<td class="text-xs text-soft">' + escapeHtml(log.details || log.targetRef || '—') + '</td>' +
        '</tr>';
    }).join('');
  }

  async function loadMonitoring() {
    var root = document.getElementById('dashboard-app');
    if (!root) return;
    var fromEl = document.getElementById('dash-from');
    var toEl = document.getElementById('dash-to');
    var sevEl = document.getElementById('mon-severity-filter');
    var params = new URLSearchParams();
    if (fromEl && fromEl.value) params.set('from', fromEl.value);
    if (toEl && toEl.value) params.set('to', toEl.value);
    if (sevEl && sevEl.value) params.set('severity', sevEl.value);
    params.set('limit', '12');
    try {
      var data = await apiFetchJson('/api/admin/dashboard/monitoring?' + params.toString());
      renderMonitoring(data || {});
    } catch (err) {
      console.warn('Monitoring load failed:', err);
    }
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
        apiFetchJson('/api/admin/dashboard/geography?' + params.toString()),
        apiFetchJson('/api/admin/dashboard/lifecycle?' + params.toString()),
        apiFetchJson('/api/admin/dashboard/blog?' + params.toString())
      ]);
      renderSummary(results[0] || {});
      renderCharts(results[1] || {});
      renderAlerts(results[2] || {});
      renderGeography(results[3] || {});
      renderLifecycle(results[4] || {});
      renderBlogAnalytics(results[5] || {});
    } catch (err) {
      showToast(err.message || 'Không thể tải dữ liệu Dashboard');
      renderComboFallback([], [], []);
    }
    loadMarketingAnalytics();
    loadMonitoring();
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
    var mktSourceSelect = document.getElementById('mkt-utm-source');
    if (mktSourceSelect) {
      mktSourceSelect.addEventListener('change', loadMarketingAnalytics);
    }
    var mktScopeSelect = document.getElementById('mkt-data-scope');
    if (mktScopeSelect) {
      mktScopeSelect.addEventListener('change', loadMarketingAnalytics);
    }
    var monSevSelect = document.getElementById('mon-severity-filter');
    if (monSevSelect) {
      monSevSelect.addEventListener('change', loadMonitoring);
    }
    document.querySelectorAll('[data-mkt-metric]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        mktBarMetric = btn.getAttribute('data-mkt-metric') || 'orders';
        document.querySelectorAll('[data-mkt-metric]').forEach(function (b) {
          b.classList.toggle('is-active', b === btn);
        });
        if (lastMarketingData) {
          renderMarketingSourceBar(lastMarketingData);
        }
      });
    });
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
