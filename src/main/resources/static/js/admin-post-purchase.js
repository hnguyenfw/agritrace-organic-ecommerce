(function () {
  'use strict';

  var FALLBACK_IMG = '/images/products/agri_rice_st25_1797776546878.jpg';

  var CMP_STATUS_LABELS = {
    OPEN: 'Mới gửi',
    IN_REVIEW: 'Đang xử lý',
    RESOLVED: 'Đã giải quyết',
    REJECTED: 'Từ chối'
  };

  var state = {
    tab: 'reviews',
    revStatus: '',
    revProductId: '',
    revPage: 0,
    cmpStatus: '',
    cmpPage: 0,
    selectedComplaintId: null,
    hidingReviewId: null
  };

  var csrfPromise = null;

  function escapeHtml(str) {
    if (str == null) return '';
    return String(str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function formatDateTime(isoStr, includeTime) {
    if (!isoStr) return '';
    var d = new Date(isoStr);
    if (isNaN(d.getTime())) return isoStr;
    var dd = String(d.getDate()).padStart(2, '0');
    var mm = String(d.getMonth() + 1).padStart(2, '0');
    var yyyy = d.getFullYear();
    if (!includeTime) return dd + '/' + mm + '/' + yyyy;
    var hh = String(d.getHours()).padStart(2, '0');
    var min = String(d.getMinutes()).padStart(2, '0');
    return dd + '/' + mm + '/' + yyyy + ' ' + hh + ':' + min;
  }

  function starsHtml(rating) {
    var html = '<span class="admin-pp-stars" aria-label="' + rating + ' sao">';
    for (var i = 1; i <= 5; i++) {
      html += '<span class="' + (i <= rating ? 'is-filled' : '') + '">★</span>';
    }
    html += '</span>';
    return html;
  }

  function showToast(msg) {
    var el = document.getElementById('admin-toast');
    if (!el) return;
    el.textContent = msg;
    el.hidden = false;
    clearTimeout(el._ppTimer);
    el._ppTimer = setTimeout(function () { el.hidden = true; }, 3200);
  }

  function getCsrf() {
    if (!csrfPromise) {
      csrfPromise = fetch('/api/csrf', { credentials: 'same-origin' })
        .then(function (r) { return r.json(); })
        .then(function (json) {
          var d = json && json.data ? json.data : json;
          return { headerName: d.headerName || 'X-CSRF-TOKEN', token: d.token || '' };
        })
        .catch(function () { return { headerName: 'X-CSRF-TOKEN', token: '' }; });
    }
    return csrfPromise;
  }

  function api(url, options) {
    var opts = options || {};
    var method = (opts.method || 'GET').toUpperCase();
    var prep = (method !== 'GET' && method !== 'HEAD') ? getCsrf() : Promise.resolve(null);
    return prep.then(function (csrf) {
      var headers = Object.assign({}, opts.headers || {});
      if (csrf && csrf.token) headers[csrf.headerName] = csrf.token;
      return fetch(url, {
        method: method,
        headers: headers,
        body: opts.body,
        credentials: 'same-origin'
      });
    }).then(function (res) {
      return res.json().catch(function () { return {}; }).then(function (json) {
        if (!res.ok || json.success === false) {
          throw new Error(json.message || 'Thao tác không thành công.');
        }
        return json.data;
      });
    });
  }

  function renderPager(container, page, totalPages, hasPrev, hasNext, onGo) {
    if (totalPages <= 1) {
      container.innerHTML = '';
      return;
    }
    var html = '<button type="button" class="admin-pp-page-btn" data-p="' + (page - 1) + '"' +
      (hasPrev ? '' : ' disabled') + '>&lsaquo;</button>';
    for (var i = 0; i < totalPages; i++) {
      html += '<button type="button" class="admin-pp-page-btn' + (i === page ? ' is-active' : '') +
        '" data-p="' + i + '">' + (i + 1) + '</button>';
    }
    html += '<button type="button" class="admin-pp-page-btn" data-p="' + (page + 1) + '"' +
      (hasNext ? '' : ' disabled') + '>&rsaquo;</button>';
    container.innerHTML = html;
    container.querySelectorAll('button[data-p]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        if (!btn.disabled) onGo(Number(btn.getAttribute('data-p')));
      });
    });
  }

  /* ========================================================================
     Tab 1: Reviews Moderation (06)
     ======================================================================== */
  function loadReviews() {
    var feed = document.getElementById('admin-rev-feed');
    var pager = document.getElementById('admin-rev-pager');
    var qs = '?page=' + state.revPage + '&size=10';
    if (state.revStatus) qs += '&status=' + encodeURIComponent(state.revStatus);
    if (state.revProductId) qs += '&productId=' + encodeURIComponent(state.revProductId);

    feed.innerHTML = '<p class="admin-pp-empty">Đang tải danh sách đánh giá…</p>';
    api('/api/admin/reviews' + qs).then(function (data) {
      var items = data.items || [];
      if (items.length === 0) {
        feed.innerHTML = '<p class="admin-pp-empty">Chưa có đánh giá nào khớp bộ lọc.</p>';
        pager.innerHTML = '';
        return;
      }

      feed.innerHTML = items.map(function (r) {
        var img = r.productImageUrl || FALLBACK_IMG;
        var statusBadge;
        var actionBtn = '';
        if (r.status === 'VISIBLE') {
          statusBadge = '<span class="admin-pp-badge admin-pp-badge--visible">Đang hiển thị</span>';
          actionBtn = '<button type="button" class="btn btn-outline btn-sm" data-hide-rev="' + r.id + '">Ẩn đánh giá</button>';
        } else if (r.status === 'HIDDEN') {
          statusBadge = '<span class="admin-pp-badge admin-pp-badge--hidden">Đã ẩn</span>' +
            (r.hiddenReason ? '<div class="admin-pp-hidden-reason">Lý do: ' + escapeHtml(r.hiddenReason) + '</div>' : '');
          actionBtn = '<button type="button" class="btn btn-outline btn-sm" data-restore-rev="' + r.id + '">Khôi phục</button>';
        } else {
          statusBadge = '<span class="admin-pp-badge admin-pp-badge--deleted">Đã xóa</span>';
        }

        return (
          '<article class="admin-pp-rev-row">' +
            '<img class="admin-pp-thumb" src="' + escapeHtml(img) + '" alt="' + escapeHtml(r.productName) + '" />' +
            '<div class="admin-pp-rev-main">' +
              '<div class="admin-pp-rev-product">' + escapeHtml(r.productName) + '</div>' +
              (r.variantName ? '<div class="admin-pp-rev-variant">' + escapeHtml(r.variantName) + '</div>' : '') +
              '<div class="admin-pp-rev-author">' +
                '<strong>' + escapeHtml(r.customerName) + '</strong>' +
                '<span class="admin-pp-sep">|</span>' +
                starsHtml(r.rating) +
              '</div>' +
              (r.content ? '<p class="admin-pp-rev-content">' + escapeHtml(r.content) + '</p>' : '') +
              '<div class="admin-pp-rev-time">' + formatDateTime(r.createdAt, true) + '</div>' +
            '</div>' +
            '<div class="admin-pp-rev-status">' + statusBadge + '</div>' +
            '<div class="admin-pp-rev-action">' + actionBtn + '</div>' +
          '</article>'
        );
      }).join('');

      feed.querySelectorAll('[data-hide-rev]').forEach(function (btn) {
        btn.addEventListener('click', function () {
          openHideModal(Number(btn.getAttribute('data-hide-rev')));
        });
      });
      feed.querySelectorAll('[data-restore-rev]').forEach(function (btn) {
        btn.addEventListener('click', function () {
          var id = Number(btn.getAttribute('data-restore-rev'));
          btn.disabled = true;
          api('/api/admin/reviews/' + id + '/restore', { method: 'POST' })
            .then(function () {
              showToast('Đã khôi phục đánh giá sang trạng thái Đang hiển thị.');
              loadReviews();
            })
            .catch(function (err) {
              btn.disabled = false;
              showToast(err.message);
            });
        });
      });

      renderPager(pager, data.page, data.totalPages, data.hasPrevious, data.hasNext, function (nextPage) {
        state.revPage = nextPage;
        loadReviews();
      });
    }).catch(function (err) {
      feed.innerHTML = '<p class="admin-pp-empty">' + escapeHtml(err.message) + '</p>';
    });
  }

  function openHideModal(reviewId) {
    state.hidingReviewId = reviewId;
    var modal = document.getElementById('admin-hide-review-modal');
    var textarea = document.getElementById('admin-hide-reason');
    var errEl = document.getElementById('admin-hide-error');
    textarea.value = '';
    errEl.hidden = true;
    modal.hidden = false;
    textarea.focus();
  }

  function closeHideModal() {
    state.hidingReviewId = null;
    document.getElementById('admin-hide-review-modal').hidden = true;
  }

  /* ========================================================================
     Tab 2: Complaints Split Workspace (07)
     ======================================================================== */
  function loadComplaints() {
    var queue = document.getElementById('admin-cmp-queue');
    var pager = document.getElementById('admin-cmp-pager');
    var detail = document.getElementById('admin-cmp-detail');
    var qs = '?page=' + state.cmpPage + '&size=10';
    if (state.cmpStatus) qs += '&status=' + encodeURIComponent(state.cmpStatus);

    queue.innerHTML = '<p class="admin-pp-empty">Đang tải danh sách khiếu nại…</p>';
    api('/api/admin/complaints' + qs).then(function (data) {
      var items = data.items || [];
      if (items.length === 0) {
        queue.innerHTML = '<p class="admin-pp-empty">Chưa có khiếu nại nào khớp bộ lọc.</p>';
        pager.innerHTML = '';
        detail.innerHTML = '<p class="admin-pp-empty">Không có hồ sơ khiếu nại để hiển thị.</p>';
        return;
      }

      var hasSelected = items.some(function (c) { return c.id === state.selectedComplaintId; });
      if (!hasSelected) {
        state.selectedComplaintId = items[0].id;
      }

      queue.innerHTML = items.map(function (c) {
        var active = c.id === state.selectedComplaintId ? ' is-active' : '';
        return (
          '<button type="button" class="admin-pp-queue-item' + active + '" data-select-cmp="' + c.id + '">' +
            '<div class="admin-pp-queue-top">' +
              '<strong>#' + escapeHtml(c.complaintCode) + '</strong>' +
              '<span>' + formatDateTime(c.createdAt, false) + '</span>' +
            '</div>' +
            '<div class="admin-pp-queue-name">' + escapeHtml(c.customerName) + '</div>' +
            '<div class="admin-pp-queue-snippet">' + escapeHtml(c.reason) + '</div>' +
          '</button>'
        );
      }).join('');

      queue.querySelectorAll('[data-select-cmp]').forEach(function (btn) {
        btn.addEventListener('click', function () {
          state.selectedComplaintId = Number(btn.getAttribute('data-select-cmp'));
          queue.querySelectorAll('[data-select-cmp]').forEach(function (b) {
            b.classList.toggle('is-active', Number(b.getAttribute('data-select-cmp')) === state.selectedComplaintId);
          });
          loadComplaintDetail(state.selectedComplaintId);
        });
      });

      renderPager(pager, data.page, data.totalPages, data.hasPrevious, data.hasNext, function (nextPage) {
        state.cmpPage = nextPage;
        loadComplaints();
      });

      loadComplaintDetail(state.selectedComplaintId);
    }).catch(function (err) {
      queue.innerHTML = '<p class="admin-pp-empty">' + escapeHtml(err.message) + '</p>';
    });
  }

  function loadComplaintDetail(id) {
    var detail = document.getElementById('admin-cmp-detail');
    detail.innerHTML = '<p class="admin-pp-empty">Đang tải chi tiết hồ sơ…</p>';

    api('/api/admin/complaints/' + id).then(function (c) {
      var img = c.productImageUrl || FALLBACK_IMG;
      var badgeCls = 'admin-pp-badge--warn';
      if (c.status === 'RESOLVED') {
        badgeCls = 'admin-pp-badge--visible';
      } else if (c.status === 'REJECTED') {
        badgeCls = 'admin-pp-badge--hidden';
      }

      var evidenceImgs = (c.images && c.images.length > 0)
        ? '<div class="admin-pp-evidence-grid">' + c.images.map(function (im) {
            return '<a href="' + escapeHtml(im.imageUrl) + '" target="_blank" rel="noopener">' +
              '<img src="' + escapeHtml(im.imageUrl) + '" alt="Ảnh minh chứng" /></a>';
          }).join('') + '</div>'
        : '<span style="color:#6B7A6F">Không có hình ảnh đính kèm</span>';

      var batchesHtml = (c.batches && c.batches.length > 0)
        ? c.batches.map(function (b) {
            return '<div class="admin-pp-batch-row">' +
              '<span class="code-mono">' + escapeHtml(b.batchCode) + '</span>' +
              '<span style="color:#6B7A6F">×' + b.allocatedQty + ' (HSD: ' + escapeHtml(b.expiryDate) + ')</span>' +
              '<a href="/truy-xuat/' + encodeURIComponent(b.qrToken) + '" target="_blank" rel="noopener">Xem lô ↗</a>' +
            '</div>';
          }).join('')
        : '<span style="color:#6B7A6F">Không có dữ liệu lô</span>';

      var actionArea = '';
      if (c.status === 'OPEN') {
        actionArea =
          '<div class="admin-pp-action-box">' +
            '<div id="admin-cmp-action-err" class="admin-pp-error" hidden></div>' +
            '<label for="admin-cmp-note" style="font-size:13.5px;font-weight:700">Ghi chú tiếp nhận (hiển thị cho khách, tùy chọn)</label>' +
            '<textarea id="admin-cmp-note" rows="3" class="admin-pp-textarea" placeholder="Ví dụ: AgriTrace đã tiếp nhận khiếu nại và đang kiểm tra lô hàng...">' +
              escapeHtml(c.adminNote || '') +
            '</textarea>' +
            '<div><button type="button" id="admin-cmp-start-btn" class="btn btn-primary btn-sm">Tiếp nhận xử lý</button></div>' +
          '</div>';
      } else if (c.status === 'IN_REVIEW') {
        actionArea =
          '<div class="admin-pp-action-box">' +
            '<div id="admin-cmp-action-err" class="admin-pp-error" hidden></div>' +
            '<div class="admin-pp-radio-row">' +
              '<strong style="font-size:13.5px">Kết quả xử lý:</strong>' +
              '<label><input type="radio" name="admin-cmp-result" value="RESOLVED" checked /> Đã giải quyết</label>' +
              '<label><input type="radio" name="admin-cmp-result" value="REJECTED" /> Từ chối</label>' +
            '</div>' +
            '<label for="admin-cmp-note" style="font-size:13.5px;font-weight:700">Nội dung phản hồi gửi khách hàng *</label>' +
            '<textarea id="admin-cmp-note" rows="3" class="admin-pp-textarea" placeholder="Nhập nội dung phản hồi...">' +
              escapeHtml(c.adminNote || '') +
            '</textarea>' +
            '<div><button type="button" id="admin-cmp-resolve-btn" class="btn btn-primary btn-sm">Cập nhật trạng thái</button></div>' +
          '</div>';
      } else {
        actionArea =
          '<div class="admin-pp-resolved-box">' +
            '<div style="font-weight:700;margin-bottom:6px">Kết quả xử lý: ' + escapeHtml(CMP_STATUS_LABELS[c.status] || c.status) + '</div>' +
            '<div style="font-size:13px;color:#4A5A4E;margin-bottom:8px">' +
              (c.handledByName ? 'Người xử lý: <strong>' + escapeHtml(c.handledByName) + '</strong> · ' : '') +
              (c.resolvedAt ? 'Hoàn tất lúc: ' + formatDateTime(c.resolvedAt, true) : '') +
            '</div>' +
            '<div class="admin-pp-note-readonly">' + escapeHtml(c.adminNote || '') + '</div>' +
          '</div>';
      }

      detail.innerHTML =
        '<div class="admin-pp-detail-head">' +
          '<h2 style="margin:0;font-size:20px">#' + escapeHtml(c.complaintCode) + '</h2>' +
          '<span class="admin-pp-badge ' + badgeCls + '">' + escapeHtml(CMP_STATUS_LABELS[c.status] || c.status) + '</span>' +
        '</div>' +
        '<div class="admin-pp-meta-grid">' +
          '<div><span class="admin-pp-meta-label">Đơn hàng</span>' +
            '<a href="/admin/don-hang/' + encodeURIComponent(c.orderCode) + '" class="admin-pp-meta-link">' + escapeHtml(c.orderCode) + ' ↗</a></div>' +
          '<div><span class="admin-pp-meta-label">Khách hàng</span><strong>' + escapeHtml(c.customerName) + '</strong></div>' +
          '<div><span class="admin-pp-meta-label">Ngày gửi</span><strong>' + formatDateTime(c.createdAt, false) + '</strong></div>' +
        '</div>' +
        '<div class="admin-pp-detail-product">' +
          '<img class="admin-pp-thumb" src="' + escapeHtml(img) + '" alt="' + escapeHtml(c.productName) + '" />' +
          '<div>' +
            '<div style="font-weight:700;font-size:15px">' + escapeHtml(c.productName) + '</div>' +
            '<div style="font-size:13px;color:#6B7A6F">' + escapeHtml(c.variantName) + '</div>' +
          '</div>' +
        '</div>' +
        '<div class="admin-pp-kv">' +
          '<div class="admin-pp-kv-row"><span class="admin-pp-kv-key">Lý do</span><span>' + escapeHtml(c.reason) + '</span></div>' +
          '<div class="admin-pp-kv-row"><span class="admin-pp-kv-key">Mô tả bằng chứng</span><span>' + escapeHtml(c.description) + '</span></div>' +
          '<div class="admin-pp-kv-row"><span class="admin-pp-kv-key">Hình ảnh bằng chứng</span><div>' + evidenceImgs + '</div></div>' +
          '<div class="admin-pp-kv-row"><span class="admin-pp-kv-key">Lô hàng liên quan</span><div>' + batchesHtml + '</div></div>' +
        '</div>' +
        actionArea;

      var startBtn = document.getElementById('admin-cmp-start-btn');
      if (startBtn) {
        startBtn.addEventListener('click', function () {
          submitComplaintTransition(c.id, 'IN_REVIEW', document.getElementById('admin-cmp-note').value.trim(), startBtn);
        });
      }

      var resolveBtn = document.getElementById('admin-cmp-resolve-btn');
      if (resolveBtn) {
        resolveBtn.addEventListener('click', function () {
          var selected = detail.querySelector('input[name="admin-cmp-result"]:checked');
          var targetStatus = selected ? selected.value : 'RESOLVED';
          var note = document.getElementById('admin-cmp-note').value.trim();
          var errEl = document.getElementById('admin-cmp-action-err');
          if (!note) {
            errEl.textContent = 'Vui lòng nhập nội dung phản hồi gửi khách hàng trước khi kết thúc khiếu nại.';
            errEl.hidden = false;
            return;
          }
          submitComplaintTransition(c.id, targetStatus, note, resolveBtn);
        });
      }
    }).catch(function (err) {
      detail.innerHTML = '<p class="admin-pp-empty">' + escapeHtml(err.message) + '</p>';
    });
  }

  function submitComplaintTransition(complaintId, targetStatus, adminNote, btn) {
    var errEl = document.getElementById('admin-cmp-action-err');
    if (errEl) errEl.hidden = true;
    btn.disabled = true;

    api('/api/admin/complaints/' + complaintId + '/status', {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ status: targetStatus, adminNote: adminNote })
    }).then(function () {
      showToast('Đã cập nhật trạng thái khiếu nại thành công.');
      loadComplaints();
    }).catch(function (err) {
      btn.disabled = false;
      if (errEl) {
        errEl.textContent = err.message;
        errEl.hidden = false;
      } else {
        showToast(err.message);
      }
    });
  }

  /* ========================================================================
     Init
     ======================================================================== */
  document.addEventListener('DOMContentLoaded', function () {
    var root = document.getElementById('admin-pp-root');
    if (!root) return;

    state.tab = root.getAttribute('data-initial-tab') || 'reviews';

    // Tab switching
    root.querySelectorAll('[data-admin-pp-tab]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var nextTab = btn.getAttribute('data-admin-pp-tab');
        state.tab = nextTab;
        root.querySelectorAll('[data-admin-pp-tab]').forEach(function (b) {
          var active = b.getAttribute('data-admin-pp-tab') === nextTab;
          b.classList.toggle('is-active', active);
          b.setAttribute('aria-selected', String(active));
        });
        document.getElementById('admin-pp-panel-reviews').hidden = nextTab !== 'reviews';
        document.getElementById('admin-pp-panel-complaints').hidden = nextTab !== 'complaints';
        if (nextTab === 'reviews') {
          loadReviews();
        } else {
          loadComplaints();
        }
      });
    });

    // Review filters
    document.getElementById('admin-rev-status-pills').addEventListener('click', function (e) {
      var btn = e.target.closest('[data-rev-status]');
      if (!btn) return;
      state.revStatus = btn.getAttribute('data-rev-status');
      state.revPage = 0;
      this.querySelectorAll('[data-rev-status]').forEach(function (b) {
        b.classList.toggle('is-active', b === btn);
      });
      loadReviews();
    });

    document.getElementById('admin-rev-product-filter').addEventListener('change', function () {
      state.revProductId = this.value;
      state.revPage = 0;
      loadReviews();
    });

    // Complaint filters
    document.getElementById('admin-cmp-status-pills').addEventListener('click', function (e) {
      var btn = e.target.closest('[data-cmp-status]');
      if (!btn) return;
      state.cmpStatus = btn.getAttribute('data-cmp-status');
      state.cmpPage = 0;
      state.selectedComplaintId = null;
      this.querySelectorAll('[data-cmp-status]').forEach(function (b) {
        b.classList.toggle('is-active', b === btn);
      });
      loadComplaints();
    });

    // Hide review modal controls
    document.getElementById('admin-hide-close').addEventListener('click', closeHideModal);
    document.getElementById('admin-hide-cancel').addEventListener('click', closeHideModal);
    document.getElementById('admin-hide-confirm').addEventListener('click', function () {
      var reason = document.getElementById('admin-hide-reason').value.trim();
      var errEl = document.getElementById('admin-hide-error');
      if (!reason) {
        errEl.textContent = 'Vui lòng nhập lý do ẩn đánh giá.';
        errEl.hidden = false;
        return;
      }
      var btn = this;
      btn.disabled = true;
      errEl.hidden = true;
      api('/api/admin/reviews/' + state.hidingReviewId + '/hide', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ reason: reason })
      }).then(function () {
        btn.disabled = false;
        closeHideModal();
        showToast('Đã ẩn đánh giá thành công.');
        loadReviews();
      }).catch(function (err) {
        btn.disabled = false;
        errEl.textContent = err.message;
        errEl.hidden = false;
      });
    });

    // Initial load
    if (state.tab === 'complaints') {
      loadComplaints();
    } else {
      loadReviews();
    }
  });
})();
