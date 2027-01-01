(function () {
  'use strict';

  var STAR_LABELS = {
    1: 'Rất tệ',
    2: 'Không hài lòng',
    3: 'Bình thường',
    4: 'Tốt',
    5: 'Tuyệt vời'
  };

  var COMPLAINT_REASONS = [
    'Sản phẩm bị hư hỏng / dập nát',
    'Sản phẩm không đúng mô tả hoặc quy cách',
    'Thiếu số lượng so với đơn hàng',
    'Sản phẩm có dấu hiệu hết hạn / kém tươi',
    'Lý do khác'
  ];

  var COMPLAINT_STATUS_LABELS = {
    OPEN: 'Mới gửi',
    IN_REVIEW: 'Đang xử lý',
    RESOLVED: 'Đã giải quyết',
    REJECTED: 'Từ chối'
  };

  var csrfPromise = null;
  var orderItemsMap = {};
  var myReviewsCache = null;

  function escapeHtml(str) {
    if (str == null) return '';
    return String(str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function formatDate(isoStr, includeTime) {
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

  function renderStarsHtml(rating, sizeClass) {
    var html = '<span class="pp-stars ' + (sizeClass || '') + '" aria-label="' + rating + ' trên 5 sao">';
    for (var i = 1; i <= 5; i++) {
      html += '<span class="pp-star' + (i <= rating ? ' is-filled' : '') + '">★</span>';
    }
    html += '</span>';
    return html;
  }

  function showToast(message) {
    var toast = document.getElementById('app-toast');
    if (!toast) return;
    toast.textContent = message;
    toast.hidden = false;
    clearTimeout(toast._ppTimer);
    toast._ppTimer = setTimeout(function () {
      toast.hidden = true;
    }, 3200);
  }

  async function getCsrf() {
    if (!csrfPromise) {
      csrfPromise = (async () => {
        try {
          const res = await fetch('/api/csrf', { credentials: 'same-origin' });
          const data = await res.json();
          const payload = data && data.data ? data.data : data;
          return {
            headerName: payload.headerName || 'X-CSRF-TOKEN',
            token: payload.token || ''
          };
        } catch {
          return { headerName: 'X-CSRF-TOKEN', token: '' };
        }
      })();
    }
    return csrfPromise;
  }

  async function apiRequest(url, options = {}) {
    const method = (options.method || 'GET').toUpperCase();
    const needsCsrf = method !== 'GET' && method !== 'HEAD';
    const headers = Object.assign({}, options.headers || {});

    if (needsCsrf) {
      const csrf = await getCsrf();
      if (csrf && csrf.token) {
        headers[csrf.headerName] = csrf.token;
      }
    }

    const res = await fetch(url, {
      method,
      headers,
      body: options.body,
      credentials: 'same-origin'
    });
    const json = await res.json().catch(() => ({}));
    if (!res.ok || json.success === false) {
      const err = new Error(json.message || 'Không thể thực hiện yêu cầu.');
      err.code = json.code || 'ERROR';
      err.status = res.status;
      throw err;
    }
    return json.data;
  }

  /* ========================================================================
     01. Product Detail Page — Public Reviews Pagination
     ======================================================================== */
  function initProductReviews() {
    var section = document.getElementById('pdp-reviews-section');
    if (!section) return;
    var productId = section.getAttribute('data-product-id');
    var listEl = document.getElementById('pdp-reviews-list');
    var pagerEl = document.getElementById('pdp-reviews-pagination');
    if (!productId || !listEl || !pagerEl) return;

    function loadPage(page) {
      apiRequest('/api/products/' + productId + '/reviews?page=' + page + '&size=5')
        .then(function (data) {
          renderPublicReviews(listEl, pagerEl, data, loadPage);
        })
        .catch(function (err) {
          showToast(err.message);
        });
    }

    pagerEl.addEventListener('click', function (e) {
      var btn = e.target.closest('button[data-page], button[data-page-prev], button[data-page-next]');
      if (!btn || btn.disabled) return;
      var cur = parseInt(pagerEl.getAttribute('data-current-page') || '0', 10);
      var target = cur;
      if (btn.hasAttribute('data-page-prev')) {
        target = Math.max(0, cur - 1);
      } else if (btn.hasAttribute('data-page-next')) {
        target = cur + 1;
      } else {
        target = parseInt(btn.getAttribute('data-page'), 10);
      }
      loadPage(target);
    });
  }

  function renderPublicReviews(listEl, pagerEl, data, onPage) {
    var items = data.items || [];
    if (items.length === 0) {
      listEl.innerHTML =
        '<div class="pp-empty-box">' +
        '<p class="pp-empty-title">Chưa có đánh giá nào cho sản phẩm này</p>' +
        '</div>';
    } else {
      listEl.innerHTML = items.map(function (rev) {
        var initial = rev.customerName ? rev.customerName.trim().charAt(0).toUpperCase() : 'K';
        var variantTag = rev.variantName
          ? '<span class="pp-variant-tag">' + escapeHtml(rev.variantName) + '</span>'
          : '';
        var editedNote = rev.editedAt ? ' <span class="pp-edited-note">· Đã chỉnh sửa</span>' : '';
        var contentHtml = rev.content
          ? '<p class="pp-review-content">' + escapeHtml(rev.content) + '</p>'
          : '';
        return (
          '<article class="pp-review-item">' +
            '<div class="pp-review-avatar" aria-hidden="true">' + escapeHtml(initial) + '</div>' +
            '<div class="pp-review-body">' +
              '<div class="pp-review-meta">' +
                '<strong class="pp-review-author">' + escapeHtml(rev.customerName) + '</strong>' +
                variantTag +
              '</div>' +
              '<div class="pp-review-date">' + formatDate(rev.createdAt, false) + editedNote + '</div>' +
              renderStarsHtml(rev.rating, 'pp-stars--sm') +
              contentHtml +
            '</div>' +
          '</article>'
        );
      }).join('');
    }

    pagerEl.setAttribute('data-current-page', String(data.page));
    pagerEl.setAttribute('data-total-pages', String(data.totalPages));
    if (data.totalPages <= 1) {
      pagerEl.innerHTML = '';
      return;
    }

    var btns = '<button type="button" class="pp-page-btn" data-page-prev="true"' +
      (data.hasPrevious ? '' : ' disabled') + ' aria-label="Trang trước">&lsaquo;</button>';
    for (var p = 0; p < data.totalPages; p++) {
      btns += '<button type="button" class="pp-page-btn' + (p === data.page ? ' is-active' : '') +
        '" data-page="' + p + '">' + (p + 1) + '</button>';
    }
    btns += '<button type="button" class="pp-page-btn" data-page-next="true"' +
      (data.hasNext ? '' : ' disabled') + ' aria-label="Trang sau">&rsaquo;</button>';
    pagerEl.innerHTML = btns;
  }

  /* ========================================================================
     02–05. Account Orders & Order Detail — Review & Complaint Modals
     ======================================================================== */
  function initOrderModals() {
    var dataScript = document.getElementById('pp-order-items-data');
    if (!dataScript) return;
    try {
      orderItemsMap = JSON.parse(dataScript.textContent || '{}');
    } catch (e) {
      orderItemsMap = {};
    }

    document.addEventListener('click', function (e) {
      var closeBtn = e.target.closest('[data-pp-close]');
      if (closeBtn) {
        closeModal(closeBtn.getAttribute('data-pp-close'));
        return;
      }

      if (e.target.classList && e.target.classList.contains('pp-modal-backdrop')) {
        e.target.hidden = true;
        return;
      }

      var orderAction = e.target.closest('[data-pp-order-action]');
      if (orderAction) {
        var action = orderAction.getAttribute('data-pp-order-action');
        var code = orderAction.getAttribute('data-order-code');
        var items = orderItemsMap[code] || [];
        if (action === 'review') {
          openReviewForOrder(items);
        } else if (action === 'complaint') {
          openComplaintForOrder(items);
        }
        return;
      }

      var itemAction = e.target.closest('[data-pp-item-action]');
      if (itemAction) {
        var act = itemAction.getAttribute('data-pp-item-action');
        var oCode = itemAction.getAttribute('data-order-code');
        var itemId = Number(itemAction.getAttribute('data-order-item-id'));
        var list = orderItemsMap[oCode] || [];
        var found = list.find(function (it) { return it.orderItemId === itemId; });
        if (!found) return;
        if (act === 'review') {
          openReviewForItem(found);
        } else if (act === 'complaint') {
          openComplaintForItem(found);
        }
      }
    });

    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') {
        closeModal('review');
        closeModal('complaint');
      }
    });
  }

  function openModal(type, title) {
    var backdrop = document.getElementById('pp-' + type + '-modal');
    var titleEl = document.getElementById('pp-' + type + '-modal-title');
    if (titleEl) titleEl.textContent = title;
    if (backdrop) backdrop.hidden = false;
  }

  function closeModal(type) {
    var backdrop = document.getElementById('pp-' + type + '-modal');
    if (backdrop) backdrop.hidden = true;
  }

  function productStripHtml(item, showOrderCode) {
    return (
      '<div class="pp-modal-product">' +
        '<img src="' + escapeHtml(item.productImageUrl) + '" alt="' + escapeHtml(item.productName) + '" />' +
        '<div>' +
          '<div style="font-weight:700;font-size:15px;color:#202820">' + escapeHtml(item.productName) + '</div>' +
          '<div style="font-size:13px;color:#6B7A6F">' + escapeHtml(item.variantName) + '</div>' +
          (showOrderCode ? '<div style="font-size:12.5px;color:#6B7A6F">Mã đơn hàng: ' + escapeHtml(item.orderCode) + '</div>' : '') +
        '</div>' +
      '</div>'
    );
  }

  /* --- Review Flow (04) --- */
  function openReviewForOrder(items) {
    var eligible = items.filter(function (it) { return it.canCreateReview || it.canViewReview; });
    if (eligible.length === 0) {
      showToast('Không có sản phẩm đủ điều kiện đánh giá trong đơn hàng này.');
      return;
    }
    if (eligible.length === 1) {
      openReviewForItem(eligible[0]);
      return;
    }

    openModal('review', 'Chọn sản phẩm để đánh giá');
    var body = document.getElementById('pp-review-modal-body');
    var foot = document.getElementById('pp-review-modal-foot');
    foot.className = 'pp-modal-foot';
    foot.innerHTML = '<button type="button" class="pp-btn pp-btn--outline" data-pp-close="review">Đóng</button>';

    body.innerHTML = '<div class="pp-picker-list">' + eligible.map(function (it) {
      var label = it.canCreateReview ? 'Đánh giá' : 'Xem đánh giá';
      var cls = it.canCreateReview ? 'pp-btn--primary' : 'pp-btn--outline';
      return (
        '<div class="pp-picker-item">' +
          '<div class="pp-item-main">' +
            '<img class="pp-item-thumb" style="width:48px;height:48px" src="' + escapeHtml(it.productImageUrl) + '" alt="" />' +
            '<div class="pp-item-info">' +
              '<div style="font-weight:700;font-size:14px">' + escapeHtml(it.productName) + '</div>' +
              '<div style="font-size:12.5px;color:#6B7A6F">' + escapeHtml(it.variantName) + '</div>' +
            '</div>' +
          '</div>' +
          '<button type="button" class="pp-btn ' + cls + '" data-pick-review="' + it.orderItemId + '">' + label + '</button>' +
        '</div>'
      );
    }).join('') + '</div>';

    body.querySelectorAll('[data-pick-review]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var id = Number(btn.getAttribute('data-pick-review'));
        var chosen = eligible.find(function (x) { return x.orderItemId === id; });
        if (chosen) openReviewForItem(chosen);
      });
    });
  }

  function openReviewForItem(item) {
    if (item.canCreateReview) {
      renderReviewForm(item, null);
      return;
    }
    if (item.reviewDeleted) {
      showToast('Bạn đã xóa đánh giá cho sản phẩm này và không thể đánh giá lại.');
      return;
    }

    openModal('review', 'Đánh giá của bạn');
    var body = document.getElementById('pp-review-modal-body');
    var foot = document.getElementById('pp-review-modal-foot');
    body.innerHTML = '<p class="pp-hint">Đang tải đánh giá của bạn…</p>';
    foot.innerHTML = '';

    var loadReviews = myReviewsCache
      ? Promise.resolve(myReviewsCache)
      : apiRequest('/api/reviews/me').then(function (list) {
          myReviewsCache = list || [];
          return myReviewsCache;
        });

    loadReviews.then(function (list) {
      var rev = list.find(function (r) {
        return r.id === item.reviewId || r.productId === item.productId;
      });
      if (!rev) {
        body.innerHTML = '<div class="pp-error-msg">Không tìm thấy đánh giá hiển thị. Nếu bạn đã xóa đánh giá này trước đó, hệ thống không cho phép đánh giá lại.</div>';
        foot.className = 'pp-modal-foot';
        foot.innerHTML = '<button type="button" class="pp-btn pp-btn--outline" data-pp-close="review">Đóng</button>';
        return;
      }
      renderReviewView(item, rev);
    }).catch(function (err) {
      body.innerHTML = '<div class="pp-error-msg">' + escapeHtml(err.message) + '</div>';
      foot.className = 'pp-modal-foot';
      foot.innerHTML = '<button type="button" class="pp-btn pp-btn--outline" data-pp-close="review">Đóng</button>';
    });
  }

  function renderReviewForm(item, existingReview) {
    var isEdit = existingReview != null;
    openModal('review', isEdit ? 'Chỉnh sửa đánh giá' : 'Đánh giá sản phẩm');

    var selectedRating = isEdit ? existingReview.rating : 5;
    var body = document.getElementById('pp-review-modal-body');
    var foot = document.getElementById('pp-review-modal-foot');

    body.innerHTML =
      productStripHtml(item, false) +
      '<div id="pp-rev-error" class="pp-error-msg" hidden></div>' +
      '<div class="pp-star-picker" id="pp-star-picker">' +
        [1, 2, 3, 4, 5].map(function (n) {
          return '<button type="button" class="pp-star-btn' + (n <= selectedRating ? ' is-active' : '') +
            '" data-star="' + n + '" aria-label="' + n + ' sao">★</button>';
        }).join('') +
        '<span class="pp-star-label" id="pp-star-label">' + STAR_LABELS[selectedRating] + '</span>' +
      '</div>' +
      '<div class="pp-field">' +
        '<label for="pp-rev-content">Nhận xét (không bắt buộc)</label>' +
        '<textarea id="pp-rev-content" rows="4" placeholder="Chia sẻ trải nghiệm của bạn về sản phẩm...">' +
          escapeHtml(isEdit ? (existingReview.content || '') : '') +
        '</textarea>' +
      '</div>' +
      '<p class="pp-hint">' +
        (isEdit
          ? 'Đây là lần chỉnh sửa duy nhất cho đánh giá này.'
          : 'Bạn có thể chỉnh sửa đánh giá một lần sau khi gửi.') +
      '</p>';

    foot.className = 'pp-modal-foot';
    foot.innerHTML =
      '<button type="button" class="pp-btn pp-btn--outline" data-pp-close="review">Hủy</button>' +
      '<button type="button" class="pp-btn pp-btn--primary" id="pp-rev-submit">' +
        (isEdit ? 'Lưu thay đổi' : 'Gửi đánh giá') +
      '</button>';

    var picker = document.getElementById('pp-star-picker');
    var labelEl = document.getElementById('pp-star-label');
    picker.addEventListener('click', function (e) {
      var btn = e.target.closest('[data-star]');
      if (!btn) return;
      selectedRating = Number(btn.getAttribute('data-star'));
      picker.querySelectorAll('[data-star]').forEach(function (b) {
        b.classList.toggle('is-active', Number(b.getAttribute('data-star')) <= selectedRating);
      });
      labelEl.textContent = STAR_LABELS[selectedRating];
    });

    document.getElementById('pp-rev-submit').addEventListener('click', function () {
      var submitBtn = this;
      var errEl = document.getElementById('pp-rev-error');
      var content = document.getElementById('pp-rev-content').value.trim();
      errEl.hidden = true;
      submitBtn.disabled = true;

      var url = isEdit ? ('/api/reviews/' + existingReview.id) : '/api/reviews';
      var method = isEdit ? 'PUT' : 'POST';
      var payload = isEdit
        ? { rating: selectedRating, content: content }
        : { productId: item.productId, orderItemId: item.orderItemId, rating: selectedRating, content: content };

      apiRequest(url, {
        method: method,
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(payload)
      }).then(function () {
        myReviewsCache = null;
        closeModal('review');
        showToast(isEdit ? 'Đã cập nhật đánh giá thành công.' : 'Cảm ơn bạn đã gửi đánh giá!');
        window.location.reload();
      }).catch(function (err) {
        submitBtn.disabled = false;
        errEl.textContent = err.message;
        errEl.hidden = false;
      });
    });
  }

  function renderReviewView(item, rev) {
    openModal('review', 'Đánh giá của bạn');
    var body = document.getElementById('pp-review-modal-body');
    var foot = document.getElementById('pp-review-modal-foot');

    var canEdit = rev.status === 'VISIBLE' && rev.editCount === 0;
    var hiddenBanner = rev.status === 'HIDDEN'
      ? '<div class="pp-warn-box"><strong>Đánh giá đã bị quản trị viên ẩn.</strong>' +
          (rev.hiddenReason ? '<br/>Lý do: ' + escapeHtml(rev.hiddenReason) : '') +
        '</div>'
      : '';
    var editNote;
    if (canEdit) {
      editNote = 'Bạn còn 1 lần chỉnh sửa.';
    } else if (rev.status === 'HIDDEN') {
      editNote = 'Đánh giá đang bị ẩn không thể chỉnh sửa.';
    } else {
      editNote = 'Bạn đã sử dụng hết lượt chỉnh sửa cho đánh giá này.';
    }

    body.innerHTML =
      productStripHtml(item, false) +
      '<div id="pp-rev-view-err" class="pp-error-msg" hidden></div>' +
      hiddenBanner +
      '<div class="flex items-center gap-3 flex-wrap">' +
        renderStarsHtml(rev.rating, 'pp-stars--lg') +
        '<span class="pp-reviews-sep">|</span>' +
        '<span style="font-size:13.5px;color:#6B7A6F">' + formatDate(rev.createdAt, false) +
          (rev.editedAt ? ' · Đã chỉnh sửa' : '') + '</span>' +
      '</div>' +
      '<p style="margin:0;font-size:15px;line-height:1.6;color:#202820;white-space:pre-line">' +
        (rev.content ? escapeHtml(rev.content) : '<span style="color:#6B7A6F">(Không có nhận xét)</span>') +
      '</p>' +
      '<p class="pp-hint">' + editNote + '</p>';

    foot.className = 'pp-modal-foot pp-modal-foot--between';
    foot.innerHTML =
      '<button type="button" class="pp-btn pp-btn--danger-link" id="pp-rev-delete">Xóa đánh giá</button>' +
      '<div class="flex items-center gap-2">' +
        '<button type="button" class="pp-btn pp-btn--outline" data-pp-close="review">Đóng</button>' +
        (canEdit ? '<button type="button" class="pp-btn pp-btn--primary" id="pp-rev-edit">Chỉnh sửa</button>' : '') +
      '</div>';

    var editBtn = document.getElementById('pp-rev-edit');
    if (editBtn) {
      editBtn.addEventListener('click', function () {
        renderReviewForm(item, rev);
      });
    }

    document.getElementById('pp-rev-delete').addEventListener('click', function () {
      if (!window.confirm('Bạn chắc chắn muốn xóa đánh giá này? Sau khi xóa, bạn không thể đánh giá lại sản phẩm này.')) {
        return;
      }
      var errEl = document.getElementById('pp-rev-view-err');
      errEl.hidden = true;
      apiRequest('/api/reviews/' + rev.id, { method: 'DELETE' })
        .then(function () {
          myReviewsCache = null;
          closeModal('review');
          showToast('Đã xóa đánh giá.');
          window.location.reload();
        })
        .catch(function (err) {
          errEl.textContent = err.message;
          errEl.hidden = false;
        });
    });
  }

  /* --- Complaint Flow (05) --- */
  function openComplaintForOrder(items) {
    var eligible = items.filter(function (it) { return it.canCreateComplaint || it.hasComplaints; });
    if (eligible.length === 0) {
      showToast('Không có sản phẩm nào trong thời hạn khiếu nại.');
      return;
    }
    if (eligible.length === 1) {
      openComplaintForItem(eligible[0]);
      return;
    }

    openModal('complaint', 'Chọn sản phẩm để khiếu nại');
    var body = document.getElementById('pp-complaint-modal-body');
    var foot = document.getElementById('pp-complaint-modal-foot');
    foot.className = 'pp-modal-foot';
    foot.innerHTML = '<button type="button" class="pp-btn pp-btn--outline" data-pp-close="complaint">Đóng</button>';

    body.innerHTML = '<div class="pp-picker-list">' + eligible.map(function (it) {
      var viewOnly = it.activeComplaintId != null || (!it.canCreateComplaint && it.hasComplaints);
      var label = viewOnly ? 'Xem khiếu nại' : 'Khiếu nại';
      return (
        '<div class="pp-picker-item">' +
          '<div class="pp-item-main">' +
            '<img class="pp-item-thumb" style="width:48px;height:48px" src="' + escapeHtml(it.productImageUrl) + '" alt="" />' +
            '<div class="pp-item-info">' +
              '<div style="font-weight:700;font-size:14px">' + escapeHtml(it.productName) + '</div>' +
              '<div style="font-size:12.5px;color:#6B7A6F">' + escapeHtml(it.variantName) + '</div>' +
            '</div>' +
          '</div>' +
          '<button type="button" class="pp-btn pp-btn--outline" data-pick-complaint="' + it.orderItemId + '">' + label + '</button>' +
        '</div>'
      );
    }).join('') + '</div>';

    body.querySelectorAll('[data-pick-complaint]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var id = Number(btn.getAttribute('data-pick-complaint'));
        var chosen = eligible.find(function (x) { return x.orderItemId === id; });
        if (chosen) openComplaintForItem(chosen);
      });
    });
  }

  function openComplaintForItem(item) {
    if (item.activeComplaintId != null || (!item.canCreateComplaint && item.hasComplaints)) {
      loadAndRenderComplaintDetail(item, item.activeComplaintId || item.latestComplaintId);
      return;
    }
    if (item.hasComplaints && item.canCreateComplaint) {
      loadAndRenderComplaintDetail(item, item.latestComplaintId);
      return;
    }
    renderComplaintForm(item);
  }

  function renderComplaintForm(item) {
    openModal('complaint', 'Gửi khiếu nại');
    var body = document.getElementById('pp-complaint-modal-body');
    var foot = document.getElementById('pp-complaint-modal-foot');
    var selectedFiles = [];
    var windowText = item.deliveryGroup === 'FRESH'
      ? 'Hạn gửi khiếu nại: 48 giờ kể từ khi hoàn thành đơn hàng (nhóm hàng tươi sống).'
      : 'Hạn gửi khiếu nại: 7 ngày kể từ khi hoàn thành đơn hàng (nhóm hàng tiêu chuẩn).';

    body.innerHTML =
      productStripHtml(item, true) +
      '<div id="pp-cmp-error" class="pp-error-msg" hidden></div>' +
      '<div class="pp-field">' +
        '<label for="pp-cmp-reason-select">Lý do khiếu nại *</label>' +
        '<select id="pp-cmp-reason-select">' +
          COMPLAINT_REASONS.map(function (r) {
            return '<option value="' + escapeHtml(r) + '">' + escapeHtml(r) + '</option>';
          }).join('') +
        '</select>' +
      '</div>' +
      '<div class="pp-field" id="pp-cmp-custom-wrap" hidden>' +
        '<label for="pp-cmp-custom-reason">Nhập lý do cụ thể (tối đa 160 ký tự) *</label>' +
        '<input type="text" id="pp-cmp-custom-reason" maxlength="160" placeholder="Ví dụ: Bao bì rách khi giao hàng..." />' +
      '</div>' +
      '<div class="pp-field">' +
        '<label for="pp-cmp-desc">Mô tả vấn đề *</label>' +
        '<textarea id="pp-cmp-desc" rows="3" placeholder="Mô tả chi tiết tình trạng sản phẩm khi nhận hàng..."></textarea>' +
      '</div>' +
      '<div class="pp-field">' +
        '<label>Ảnh minh chứng (không bắt buộc, tối đa 3 ảnh)</label>' +
        '<input type="file" id="pp-cmp-file-input" accept="image/jpeg,image/png,image/webp" multiple hidden />' +
        '<div id="pp-cmp-upload-grid" class="pp-upload-grid"></div>' +
      '</div>' +
      '<p class="pp-hint">' + windowText + '</p>';

    foot.className = 'pp-modal-foot';
    foot.innerHTML =
      '<button type="button" class="pp-btn pp-btn--outline" data-pp-close="complaint">Hủy</button>' +
      '<button type="button" class="pp-btn pp-btn--primary" id="pp-cmp-submit">Gửi khiếu nại</button>';

    var reasonSelect = document.getElementById('pp-cmp-reason-select');
    var customWrap = document.getElementById('pp-cmp-custom-wrap');
    reasonSelect.addEventListener('change', function () {
      customWrap.hidden = reasonSelect.value !== 'Lý do khác';
    });

    var fileInput = document.getElementById('pp-cmp-file-input');
    var grid = document.getElementById('pp-cmp-upload-grid');

    function redrawFiles() {
      var html = selectedFiles.map(function (entry, idx) {
        return (
          '<div class="pp-upload-thumb">' +
            '<img src="' + entry.previewUrl + '" alt="Ảnh minh chứng ' + (idx + 1) + '" />' +
            '<button type="button" class="pp-upload-remove" data-remove-idx="' + idx + '" aria-label="Gỡ ảnh">&times;</button>' +
          '</div>'
        );
      }).join('');
      if (selectedFiles.length < 3) {
        html += '<button type="button" class="pp-upload-add" id="pp-cmp-add-img"><span style="font-size:22px">+</span><span>Tối đa 3 ảnh</span></button>';
      }
      grid.innerHTML = html;

      var addBtn = document.getElementById('pp-cmp-add-img');
      if (addBtn) {
        addBtn.addEventListener('click', function () { fileInput.click(); });
      }
      grid.querySelectorAll('[data-remove-idx]').forEach(function (rm) {
        rm.addEventListener('click', function () {
          var idx = Number(rm.getAttribute('data-remove-idx'));
          URL.revokeObjectURL(selectedFiles[idx].previewUrl);
          selectedFiles.splice(idx, 1);
          redrawFiles();
        });
      });
    }

    fileInput.addEventListener('change', function () {
      var errEl = document.getElementById('pp-cmp-error');
      errEl.hidden = true;
      var files = Array.from(fileInput.files || []);
      for (var i = 0; i < files.length; i++) {
        if (selectedFiles.length >= 3) {
          errEl.textContent = 'Mỗi khiếu nại chỉ được đính kèm tối đa 3 hình ảnh.';
          errEl.hidden = false;
          break;
        }
        if (files[i].size > 5 * 1024 * 1024) {
          errEl.textContent = 'Mỗi ảnh không được vượt quá 5MB.';
          errEl.hidden = false;
          continue;
        }
        selectedFiles.push({ file: files[i], previewUrl: URL.createObjectURL(files[i]) });
      }
      fileInput.value = '';
      redrawFiles();
    });

    redrawFiles();

    document.getElementById('pp-cmp-submit').addEventListener('click', function () {
      var submitBtn = this;
      var errEl = document.getElementById('pp-cmp-error');
      errEl.hidden = true;

      var reason = reasonSelect.value === 'Lý do khác'
        ? document.getElementById('pp-cmp-custom-reason').value.trim()
        : reasonSelect.value;
      var desc = document.getElementById('pp-cmp-desc').value.trim();

      if (!reason) {
        errEl.textContent = 'Vui lòng nhập lý do khiếu nại.';
        errEl.hidden = false;
        return;
      }
      if (!desc) {
        errEl.textContent = 'Vui lòng nhập mô tả chi tiết vấn đề.';
        errEl.hidden = false;
        return;
      }

      var formData = new FormData();
      formData.append('orderItemId', String(item.orderItemId));
      formData.append('reason', reason);
      formData.append('description', desc);
      selectedFiles.forEach(function (entry) {
        formData.append('images', entry.file);
      });

      submitBtn.disabled = true;
      apiRequest('/api/complaints', { method: 'POST', body: formData })
        .then(function () {
          closeModal('complaint');
          showToast('Đã gửi khiếu nại thành công.');
          window.location.reload();
        })
        .catch(function (err) {
          submitBtn.disabled = false;
          errEl.textContent = err.message;
          errEl.hidden = false;
        });
    });
  }

  function loadAndRenderComplaintDetail(item, complaintId) {
    openModal('complaint', 'Chi tiết khiếu nại');
    var body = document.getElementById('pp-complaint-modal-body');
    var foot = document.getElementById('pp-complaint-modal-foot');
    body.innerHTML = '<p class="pp-hint">Đang tải thông tin khiếu nại…</p>';
    foot.innerHTML = '';

    apiRequest('/api/complaints/' + complaintId)
      .then(function (cmp) {
        renderComplaintDetail(item, cmp);
      })
      .catch(function (err) {
        body.innerHTML = '<div class="pp-error-msg">' + escapeHtml(err.message) + '</div>';
        foot.className = 'pp-modal-foot';
        foot.innerHTML = '<button type="button" class="pp-btn pp-btn--outline" data-pp-close="complaint">Đóng</button>';
      });
  }

  function renderComplaintDetail(item, cmp) {
    openModal('complaint', 'Chi tiết khiếu nại');
    var body = document.getElementById('pp-complaint-modal-body');
    var foot = document.getElementById('pp-complaint-modal-foot');

    var switcherHtml = '';
    if (item.complaintIds && item.complaintIds.length > 1) {
      switcherHtml = '<div class="pp-complaint-switcher">' +
        item.complaintIds.map(function (cid, idx) {
          return '<button type="button" class="pp-chip-btn' + (cid === cmp.id ? ' is-active' : '') +
            '" data-switch-cmp="' + cid + '">Lần ' + (item.complaintIds.length - idx) + '</button>';
        }).join('') + '</div>';
    }

    var badgeClass = 'badge-warn';
    if (cmp.status === 'RESOLVED') {
      badgeClass = 'badge-safe';
    } else if (cmp.status === 'REJECTED') {
      badgeClass = 'badge-danger';
    }

    var step2Class = '';
    if (cmp.status === 'IN_REVIEW') {
      step2Class = 'is-current';
    } else if (cmp.status === 'RESOLVED' || cmp.status === 'REJECTED') {
      step2Class = 'is-done';
    }

    var step3Class = '';
    var step3Label = 'Kết quả';
    if (cmp.status === 'RESOLVED') {
      step3Class = 'is-done';
      step3Label = 'Đã giải quyết';
    } else if (cmp.status === 'REJECTED') {
      step3Class = 'is-rejected';
      step3Label = 'Từ chối';
    }

    var imagesHtml = (cmp.images && cmp.images.length > 0)
      ? '<div class="pp-upload-grid">' + cmp.images.map(function (img) {
          return '<a href="' + escapeHtml(img.imageUrl) + '" target="_blank" rel="noopener" class="pp-upload-thumb">' +
            '<img src="' + escapeHtml(img.imageUrl) + '" alt="Ảnh minh chứng" /></a>';
        }).join('') + '</div>'
      : '<span class="pp-hint">Không có ảnh minh chứng</span>';

    var batchesHtml = (cmp.batches && cmp.batches.length > 0)
      ? '<div class="pp-batch-links">' + cmp.batches.map(function (b) {
          return '<a href="/truy-xuat/' + encodeURIComponent(b.qrToken) + '" target="_blank" rel="noopener" class="pp-batch-chip">' +
            escapeHtml(b.batchCode) + ' (SL: ' + b.allocatedQty + ')</a>';
        }).join('') + '</div>'
      : '';

    body.innerHTML =
      switcherHtml +
      '<div class="flex items-center gap-2 flex-wrap">' +
        '<strong class="code-mono" style="font-size:15px">' + escapeHtml(cmp.complaintCode) + '</strong>' +
        '<span class="pp-reviews-sep">|</span>' +
        '<span class="badge ' + badgeClass + '">' + escapeHtml(COMPLAINT_STATUS_LABELS[cmp.status] || cmp.status) + '</span>' +
      '</div>' +
      productStripHtml(item, true) +
      '<div class="pp-vsteps">' +
        '<div class="pp-vstep is-done">' +
          '<span class="pp-vstep-dot">✓</span>' +
          '<div><div style="font-weight:700;font-size:13.5px">Đã gửi</div><div class="pp-hint">' + formatDate(cmp.createdAt, true) + '</div></div>' +
        '</div>' +
        '<div class="pp-vstep ' + step2Class + '">' +
          '<span class="pp-vstep-dot">' + (step2Class === 'is-done' ? '✓' : '●') + '</span>' +
          '<div><div style="font-weight:700;font-size:13.5px">Đang xử lý</div>' +
            (step2Class ? '<div class="pp-hint">' + formatDate(cmp.updatedAt, true) + '</div>' : '') +
          '</div>' +
        '</div>' +
        '<div class="pp-vstep ' + step3Class + '">' +
          '<span class="pp-vstep-dot">' + (cmp.status === 'RESOLVED' ? '✓' : (cmp.status === 'REJECTED' ? '×' : '')) + '</span>' +
          '<div><div style="font-weight:700;font-size:13.5px">' + step3Label + '</div>' +
            (cmp.resolvedAt ? '<div class="pp-hint">' + formatDate(cmp.resolvedAt, true) + '</div>' : '') +
          '</div>' +
        '</div>' +
      '</div>' +
      '<div style="display:grid;gap:8px;font-size:14px">' +
        '<div><strong>Lý do:</strong> ' + escapeHtml(cmp.reason) + '</div>' +
        '<div><strong>Mô tả:</strong> ' + escapeHtml(cmp.description) + '</div>' +
        '<div><strong>Ảnh minh chứng:</strong><div class="mt-1">' + imagesHtml + '</div></div>' +
        (batchesHtml ? '<div><strong>Lô hàng liên quan:</strong>' + batchesHtml + '</div>' : '') +
      '</div>' +
      '<div>' +
        '<div style="font-weight:700;font-size:14px;margin-bottom:6px">Phản hồi từ AgriTrace</div>' +
        '<div class="pp-response-box">' +
          (cmp.adminNote ? escapeHtml(cmp.adminNote) : '<span style="color:#6B7A6F">AgriTrace đã ghi nhận và sẽ phản hồi sớm nhất.</span>') +
        '</div>' +
      '</div>';

    foot.className = 'pp-modal-foot';
    foot.innerHTML =
      (item.canCreateComplaint
        ? '<button type="button" class="pp-btn pp-btn--primary" id="pp-cmp-new-btn">Gửi khiếu nại mới</button>'
        : '') +
      '<button type="button" class="pp-btn pp-btn--outline" data-pp-close="complaint">Đóng</button>';

    body.querySelectorAll('[data-switch-cmp]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        loadAndRenderComplaintDetail(item, Number(btn.getAttribute('data-switch-cmp')));
      });
    });

    var newBtn = document.getElementById('pp-cmp-new-btn');
    if (newBtn) {
      newBtn.addEventListener('click', function () {
        renderComplaintForm(item);
      });
    }
  }

  /* ========================================================================
     PDP Option B: 3-Tab Switcher, Jump to Reviews, and Per-SKU Supply Sync
     ======================================================================== */
  function initPdpTabsAndSupply() {
    const tabButtons = document.querySelectorAll('[data-pdp-tab]');
    if (!tabButtons.length) return;

    function activateTab(tabName) {
      tabButtons.forEach((btn) => {
        const isMatch = btn.dataset.pdpTab === tabName;
        btn.classList.toggle('is-active', isMatch);
        btn.setAttribute('aria-selected', String(isMatch));
      });
      ['desc', 'origin', 'reviews'].forEach((name) => {
        const panel = document.getElementById(`pdp-tab-panel-${name}`);
        if (panel) panel.hidden = name !== tabName;
      });
    }

    tabButtons.forEach((btn) => {
      btn.addEventListener('click', () => activateTab(btn.dataset.pdpTab));
    });

    const jumpReviews = document.getElementById('pdp-jump-reviews');
    const tabsAnchor = document.getElementById('pdp-tabs-anchor');
    if (jumpReviews) {
      jumpReviews.addEventListener('click', (e) => {
        e.preventDefault();
        activateTab('reviews');
        if (tabsAnchor) {
          tabsAnchor.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }
      });
    }

    // Per-SKU farm & certification rendering in Tab 2
    const supplyDataEl = document.getElementById('pdp-supply-by-sku-data');
    const supplyListEl = document.getElementById('pdp-supply-list');
    if (!supplyDataEl || !supplyListEl) return;

    let supplyBySku = {};
    try {
      supplyBySku = JSON.parse(supplyDataEl.textContent || '{}');
    } catch {
      supplyBySku = {};
    }

    const traceDataEl = document.getElementById('pdp-trace-by-sku-data');
    const traceListEl = document.getElementById('pdp-qr-trace-list');
    let traceBySku = {};
    if (traceDataEl) {
      try {
        traceBySku = JSON.parse(traceDataEl.textContent || '{}');
      } catch {
        traceBySku = {};
      }
    }

    function renderSupplyForSku(skuId) {
      const farms = supplyBySku[String(skuId)] || [];
      if (farms.length === 0) {
        supplyListEl.innerHTML =
          '<div class="pdp-v2-supply-empty">Quy cách này hiện chưa có lô hàng đang mở bán.</div>';
      } else {
        supplyListEl.innerHTML = farms.map((sf) => {
          const certs = sf.certificationLabels || [];
          const certsHtml = certs.length > 0
            ? certs.map((c) => `<span class="pdp-v2-cert-pill">${escapeHtml(c)}</span>`).join('')
            : '<span class="pdp-v2-cert-none">Chưa có chứng nhận hiển thị</span>';
          return `
            <div class="pdp-v2-supply-row">
              <div class="pdp-v2-supply-farm">${escapeHtml(sf.farmName)}</div>
              <div class="pdp-v2-supply-certs">${certsHtml}</div>
            </div>`;
        }).join('');
      }

      if (traceListEl) {
        const batches = traceBySku[String(skuId)] || [];
        if (batches.length === 0) {
          traceListEl.innerHTML =
            '<div class="pdp-v2-supply-empty">Quy cách này hiện chưa có mã QR lô hàng đang mở bán.</div>';
        } else {
          traceListEl.innerHTML = batches.map((tb) => {
            const token = encodeURIComponent(tb.qrToken || '');
            const harvestHtml = tb.harvestDate
              ? `<div class="text-xs text-muted">Thu hoạch: ${escapeHtml(tb.harvestDate)}</div>`
              : '';
            return `
              <div style="display:flex;gap:12px;align-items:center;padding:12px;border:1px solid var(--border-soft);border-radius:12px;background:#f8fbf9">
                <img src="/qr/${token}.png?size=120" alt="QR ${escapeHtml(tb.batchCode || '')}" width="82" height="82"
                     style="border-radius:8px;border:1px solid #d9e6df;background:#fff;flex-shrink:0" />
                <div style="min-width:0;flex:1">
                  <div class="fw-bold text-sm">${escapeHtml(tb.batchCode || '')}</div>
                  ${harvestHtml}
                  <div class="text-xs mt-1" style="word-break:break-all;color:#1b4d3e">
                    Mã: <code>${escapeHtml(tb.qrToken || '')}</code>
                  </div>
                  <div style="display:flex;gap:6px;flex-wrap:wrap;margin-top:8px">
                    <a href="/truy-xuat/${token}" class="btn btn-primary btn-sm" style="padding:4px 10px;font-size:0.75rem">Tra cứu QR</a>
                    <button type="button" class="btn btn-ghost btn-sm" style="padding:4px 10px;font-size:0.75rem"
                            onclick="navigator.clipboard?.writeText('${escapeHtml(tb.qrToken || '')}');this.textContent='Đã chép';setTimeout(()=>this.textContent='Sao chép mã',1500)">Sao chép mã</button>
                  </div>
                </div>
              </div>`;
          }).join('');
        }
      }
    }

    document.addEventListener('pdp:sku-changed', (e) => {
      if (e.detail && e.detail.skuId) {
        renderSupplyForSku(e.detail.skuId);
      }
    });
  }

  document.addEventListener('DOMContentLoaded', function () {
    initPdpTabsAndSupply();
    initProductReviews();
    initOrderModals();
  });
})();
