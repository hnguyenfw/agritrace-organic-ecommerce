(() => {
  'use strict';

  const MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024;
  const ALLOWED_IMAGE_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp']);

  const app = document.getElementById('admin-support-app');
  if (!app) {
    return;
  }

  const connStateEl = document.getElementById('admin-support-conn-state');
  const totalUnreadEl = document.getElementById('admin-support-total-unread');
  const sidebarBadgeEl = document.getElementById('admin-sidebar-support-badge');
  const refreshBtn = document.getElementById('admin-support-refresh-btn');

  const statusTabs = Array.from(document.querySelectorAll('[data-status-filter]'));
  const categoryFilterEl = document.getElementById('admin-support-category-filter');
  const searchInputEl = document.getElementById('admin-support-search');
  const listEl = document.getElementById('admin-support-list');
  const listFootEl = document.getElementById('admin-support-list-foot');
  const loadMoreBtn = document.getElementById('admin-support-load-more');

  const threadEmptyEl = document.getElementById('admin-support-thread-empty');
  const threadPanelEl = document.getElementById('admin-support-thread-panel');
  const threadCustomerEl = document.getElementById('admin-support-thread-customer');
  const threadCodeEl = document.getElementById('admin-support-thread-code');
  const threadMetaEl = document.getElementById('admin-support-thread-meta');
  const statusSelectEl = document.getElementById('admin-support-status-select');
  const categorySelectEl = document.getElementById('admin-support-category-select');
  const bannerEl = document.getElementById('admin-support-banner');

  const messagesWrapEl = document.getElementById('admin-support-messages');
  const messagesListEl = document.getElementById('admin-support-messages-list');
  const loadOlderBtn = document.getElementById('admin-support-load-older');
  const cannedBarEl = document.getElementById('admin-support-canned-bar');

  const attachPreviewEl = document.getElementById('admin-support-attach-preview');
  const attachThumbEl = document.getElementById('admin-support-attach-thumb');
  const attachNameEl = document.getElementById('admin-support-attach-name');
  const attachStatusEl = document.getElementById('admin-support-attach-status');
  const attachClearBtn = document.getElementById('admin-support-attach-clear');
  const attachInputEl = document.getElementById('admin-support-attach-input');
  const attachBtn = document.getElementById('admin-support-attach-btn');

  const composerForm = document.getElementById('admin-support-composer-form');
  const inputEl = document.getElementById('admin-support-input');
  const sendBtn = document.getElementById('admin-support-send-btn');
  const contextPanelEl = document.getElementById('admin-support-context-panel');

  const state = {
    csrf: null,
    stompClient: null,
    stompConnected: false,
    hasConnectedOnce: false,
    filters: { status: '', category: '', q: '' },
    page: 0,
    totalPages: 0,
    conversations: [],
    activeConversationId: null,
    activeDetail: null,
    messagesById: new Map(),
    hasMoreOlder: false,
    lastReadSentByConv: new Map(),
    cannedReplies: [],
    pendingAttachment: null,
    uploadingAttachment: false,
    objectUrl: null,
    searchTimer: null,
    viewRequestToken: 0,
    uploadToken: 0
  };

  function escapeHtml(value) {
    return String(value ?? '')
      .replaceAll('&', '&amp;')
      .replaceAll('<', '&lt;')
      .replaceAll('>', '&gt;')
      .replaceAll('"', '&quot;')
      .replaceAll("'", '&#39;');
  }

  function isSafeImageUrl(rawUrl, allowStaticImages = false) {
    if (!rawUrl || typeof rawUrl !== 'string') return false;
    const url = rawUrl.trim();
    if (!url || url.includes('..') || url.includes('\\') || /[\u0000-\u0020\u007f]/.test(url)) return false;
    if (url.startsWith('/uploads/') || url.startsWith('https://')) return true;
    return allowStaticImages && url.startsWith('/images/');
  }

  function isSafeLinkUrl(rawUrl) {
    if (!rawUrl || typeof rawUrl !== 'string') return false;
    const url = rawUrl.trim();
    if (!url || url.includes('\\') || /[\u0000-\u0020\u007f]/.test(url)) return false;
    return (url.startsWith('/') && !url.startsWith('//')) || url.startsWith('https://');
  }

  function formatVnd(amount) {
    const n = Number(amount || 0);
    return new Intl.NumberFormat('vi-VN').format(Math.round(n)) + ' đ';
  }

  function formatTime(iso) {
    if (!iso) return '';
    try {
      const d = new Date(iso);
      if (Number.isNaN(d.getTime())) return '';
      return d.toLocaleString('vi-VN', {
        hour: '2-digit',
        minute: '2-digit',
        day: '2-digit',
        month: '2-digit'
      });
    } catch {
      return '';
    }
  }

  function makeUuid() {
    if (window.crypto && typeof window.crypto.randomUUID === 'function') {
      return window.crypto.randomUUID();
    }
    return 'adm-' + Date.now() + '-' + Math.random().toString(16).slice(2, 12);
  }

  function setBanner(text, isError = false) {
    if (!bannerEl) return;
    if (!text) {
      bannerEl.hidden = true;
      bannerEl.textContent = '';
      bannerEl.classList.remove('is-error');
      return;
    }
    bannerEl.textContent = text;
    bannerEl.classList.toggle('is-error', isError);
    bannerEl.hidden = false;
  }

  function setConnState(text, mode) {
    if (!connStateEl) return;
    connStateEl.textContent = text;
    connStateEl.classList.toggle('is-online', mode === 'online');
    connStateEl.classList.toggle('is-error', mode === 'error');
  }

  function updateTotalUnread(total) {
    const count = Math.max(0, Number(total || 0));
    if (totalUnreadEl) {
      totalUnreadEl.textContent = count > 99 ? '99+' : String(count);
    }
    if (sidebarBadgeEl) {
      sidebarBadgeEl.textContent = count > 99 ? '99+' : String(count);
      sidebarBadgeEl.hidden = count <= 0;
    }
  }

  async function fetchCsrf(forceRefresh = false) {
    if (state.csrf && !forceRefresh) return state.csrf;
    const res = await fetch('/api/csrf', { credentials: 'same-origin' });
    if (!res.ok) throw new Error('Không lấy được mã bảo mật CSRF');
    state.csrf = await res.json();
    return state.csrf;
  }

  async function apiJson(url, options = {}) {
    const method = (options.method || 'GET').toUpperCase();
    const headers = new Headers(options.headers || {});
    const isFormData = typeof FormData !== 'undefined' && options.body instanceof FormData;
    if (options.body && !isFormData && !headers.has('Content-Type')) {
      headers.set('Content-Type', 'application/json');
    }
    if (['POST', 'PUT', 'PATCH', 'DELETE'].includes(method)) {
      const csrf = await fetchCsrf();
      headers.set(csrf.headerName, csrf.token);
    }
    const res = await fetch(url, {
      ...options,
      method,
      headers,
      credentials: 'same-origin'
    });
    const text = await res.text();
    let payload = null;
    try {
      payload = text ? JSON.parse(text) : null;
    } catch {
      payload = null;
    }
    if (!res.ok || (payload && payload.success === false)) {
      const err = new Error(payload?.message || `Yêu cầu thất bại (${res.status})`);
      err.status = res.status;
      err.code = payload?.code;
      throw err;
    }
    return payload?.data ?? payload;
  }

  function contextBadgeLabel(conv) {
    if (!conv) return 'Tư vấn chung';
    if (conv.contextType === 'ORDER') return conv.orderCode ? `Đơn ${conv.orderCode}` : 'Đơn hàng';
    if (conv.contextType === 'BATCH') return conv.batchCode ? `Lô ${conv.batchCode}` : 'Lô QR';
    if (conv.contextType === 'PRODUCT') return conv.productName || 'Sản phẩm';
    return 'Chung';
  }

  function statusBadgeClass(status) {
    if (status === 'OPEN') return 'badge-success';
    if (status === 'WAITING_CUSTOMER') return 'badge-warn';
    return 'badge-neutral';
  }

  function matchesActiveFilters(conv) {
    if (!conv) return false;
    if (state.filters.status && conv.status !== state.filters.status) return false;
    if (state.filters.category && conv.issueCategory !== state.filters.category) return false;
    if (state.filters.q) {
      const q = state.filters.q.toLowerCase();
      const hay = [
        conv.conversationCode,
        conv.customerName,
        conv.customerEmail,
        conv.orderCode,
        conv.batchCode,
        conv.qrToken,
        conv.productName
      ].filter(Boolean).join(' ').toLowerCase();
      if (!hay.includes(q)) return false;
    }
    return true;
  }

  function sortConversations() {
    state.conversations.sort((a, b) => {
      const ta = a.lastMessageAt || a.updatedAt || a.createdAt || '';
      const tb = b.lastMessageAt || b.updatedAt || b.createdAt || '';
      return tb.localeCompare(ta);
    });
  }

  function upsertConversation(summary) {
    if (!summary || !summary.id) return;
    const idx = state.conversations.findIndex((c) => c.id === summary.id);
    if (matchesActiveFilters(summary)) {
      if (idx >= 0) {
        state.conversations[idx] = summary;
      } else {
        state.conversations.unshift(summary);
      }
      sortConversations();
    } else if (idx >= 0) {
      state.conversations.splice(idx, 1);
    }
    renderInboxList();
    if (state.activeConversationId === summary.id) {
      if (state.activeDetail) {
        state.activeDetail.conversation = summary;
      }
      renderThreadHeader(summary);
    }
  }

  function renderInboxList() {
    if (!listEl) return;
    if (!state.conversations.length) {
      listEl.innerHTML = '<div class="empty-box">Không có hội thoại phù hợp bộ lọc.</div>';
    } else {
      listEl.innerHTML = state.conversations.map((conv) => {
        const unread = Number(conv.adminUnreadCount || 0);
        const active = conv.id === state.activeConversationId;
        return `
          <button type="button" class="support-inbox-item ${active ? 'is-active' : ''}" data-conv-id="${escapeHtml(conv.id)}">
            <div class="support-inbox-item-top">
              <strong class="support-inbox-customer">${escapeHtml(conv.customerName || conv.customerEmail)}</strong>
              ${unread > 0 ? `<span class="nav-unread-badge">${unread > 99 ? '99+' : unread}</span>` : ''}
            </div>
            <div class="support-inbox-tags">
              <span class="badge badge-info">${escapeHtml(contextBadgeLabel(conv))}</span>
              <span class="badge ${statusBadgeClass(conv.status)}">${escapeHtml(conv.statusLabel || conv.status)}</span>
            </div>
            <div class="support-inbox-preview">${escapeHtml(conv.lastMessagePreview || 'Hội thoại mới mở')}</div>
            <div class="support-inbox-meta">
              <span>${escapeHtml(conv.issueCategoryLabel || '')}</span>
              <span>${escapeHtml(formatTime(conv.lastMessageAt || conv.updatedAt || conv.createdAt))}</span>
            </div>
            ${conv.lastAdminResponderName ? `<div class="support-inbox-responder">Phản hồi: ${escapeHtml(conv.lastAdminResponderName)}</div>` : ''}
          </button>`;
      }).join('');
      listEl.querySelectorAll('[data-conv-id]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const id = Number(btn.getAttribute('data-conv-id'));
          if (id > 0) selectConversation(id);
        });
      });
    }
    if (listFootEl) {
      listFootEl.hidden = state.page + 1 >= state.totalPages;
    }
  }

  function renderThreadHeader(conv) {
    if (!conv) return;
    if (threadCustomerEl) threadCustomerEl.textContent = conv.customerName || conv.customerEmail || 'Khách hàng';
    if (threadCodeEl) threadCodeEl.textContent = conv.conversationCode || ('#' + conv.id);
    if (threadMetaEl) {
      const bits = [conv.customerEmail, contextBadgeLabel(conv)];
      if (conv.lastAdminResponderName) {
        bits.push('Phản hồi cuối: ' + conv.lastAdminResponderName);
      }
      threadMetaEl.textContent = bits.filter(Boolean).join(' · ');
    }
    if (statusSelectEl) statusSelectEl.value = conv.status || 'OPEN';
    if (categorySelectEl) categorySelectEl.value = conv.issueCategory || 'GENERAL';

    const resolved = conv.status === 'RESOLVED';
    if (inputEl) inputEl.disabled = resolved;
    if (sendBtn) sendBtn.disabled = resolved || state.uploadingAttachment;
    if (attachBtn) attachBtn.disabled = resolved || state.uploadingAttachment;
  }

  function renderMessages(preserveScroll = false) {
    if (!messagesListEl || !messagesWrapEl) return;
    const prevHeight = messagesWrapEl.scrollHeight;
    const prevScroll = messagesWrapEl.scrollTop;
    const sorted = Array.from(state.messagesById.values()).sort((a, b) => Number(a.id) - Number(b.id));

    if (!sorted.length) {
      messagesListEl.innerHTML = '<div class="empty-box">Chưa có tin nhắn trong hội thoại này.</div>';
    } else {
      messagesListEl.innerHTML = sorted.map((msg) => {
        if (msg.messageType === 'SYSTEM_NOTICE' || msg.senderRole === 'SYSTEM') {
          return `<div class="support-admin-msg-system">${escapeHtml(msg.content)}</div>`;
        }
        const mine = msg.senderRole === 'ADMIN';
        const imgHtml = isSafeImageUrl(msg.attachmentUrl)
          ? `<a href="${escapeHtml(msg.attachmentUrl)}" target="_blank" rel="noopener" class="support-admin-msg-img"><img src="${escapeHtml(msg.attachmentUrl)}" alt="${escapeHtml(msg.attachmentName || 'Hình ảnh đính kèm')}" loading="lazy" /></a>`
          : '';
        const textHtml = msg.content ? `<div class="support-admin-msg-text">${escapeHtml(msg.content)}</div>` : '';
        return `
          <div class="support-admin-msg-row ${mine ? 'is-mine' : 'is-customer'}">
            <div class="support-admin-msg-bubble">
              <div class="support-admin-msg-sender">${escapeHtml(msg.senderDisplayName || (mine ? 'Quản trị viên' : 'Khách hàng'))}</div>
              ${textHtml}
              ${imgHtml}
              <div class="support-admin-msg-time">${escapeHtml(formatTime(msg.createdAt))}</div>
            </div>
          </div>`;
      }).join('');
    }
    if (loadOlderBtn) loadOlderBtn.hidden = !state.hasMoreOlder;
    if (preserveScroll) {
      messagesWrapEl.scrollTop = prevScroll + (messagesWrapEl.scrollHeight - prevHeight);
    } else {
      messagesWrapEl.scrollTop = messagesWrapEl.scrollHeight;
    }
  }

  function renderCannedReplies() {
    if (!cannedBarEl) return;
    if (!state.cannedReplies.length) {
      cannedBarEl.innerHTML = '';
      return;
    }
    cannedBarEl.innerHTML = state.cannedReplies.map((r, idx) =>
      `<button type="button" class="support-canned-chip" data-canned-idx="${idx}" title="${escapeHtml(r.content)}">${escapeHtml(r.title)}</button>`
    ).join('');
    cannedBarEl.querySelectorAll('[data-canned-idx]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const reply = state.cannedReplies[Number(btn.getAttribute('data-canned-idx'))];
        if (!reply || !inputEl || inputEl.disabled) return;
        inputEl.value = inputEl.value ? (inputEl.value.trimEnd() + '\n' + reply.content) : reply.content;
        inputEl.focus();
      });
    });
  }

  function externalLinkHtml(url, label) {
    if (!isSafeLinkUrl(url)) return '';
    return `<a href="${escapeHtml(url)}" target="_blank" rel="noopener" class="support-ctx-link">${escapeHtml(label)} ↗</a>`;
  }

  function renderContextPanel(detail) {
    if (!contextPanelEl) return;
    if (!detail) {
      contextPanelEl.innerHTML = '<div class="empty-box">Không có dữ liệu ngữ cảnh.</div>';
      return;
    }
    const sections = [];

    if (detail.customer) {
      const c = detail.customer;
      sections.push(`
        <div class="support-ctx-card">
          <div class="support-ctx-card-title">Khách hàng</div>
          <div class="support-ctx-kv"><strong>${escapeHtml(c.fullName || '—')}</strong></div>
          <div class="support-ctx-kv">${escapeHtml(c.email || '—')}</div>
          ${c.phone ? `<div class="support-ctx-kv">SĐT: <span class="font-mono">${escapeHtml(c.phone)}</span></div>` : ''}
        </div>`);
    }

    if (detail.orderContext) {
      const o = detail.orderContext;
      const items = Array.isArray(o.items) ? o.items : [];
      const itemRows = items.length
        ? `<ul class="support-ctx-items">${items.map((it) => `
            <li>
              <strong>${escapeHtml(it.productName || '')}</strong>
              ${it.variantName ? ` · ${escapeHtml(it.variantName)}` : ''}
              <span class="font-mono"> ×${escapeHtml(it.quantity)}</span>
              <span class="font-mono"> (${escapeHtml(formatVnd(it.lineTotalVnd))})</span>
            </li>`).join('')}</ul>`
        : '';
      const allocs = Array.isArray(o.allocations) ? o.allocations : [];
      const allocRows = allocs.length
        ? `<div class="table-scroll support-fefo-wrap">
            <table class="data-table support-fefo-table">
              <thead>
                <tr>
                  <th>Lô FEFO</th>
                  <th>HSD</th>
                  <th>SL</th>
                  <th>Trạng thái</th>
                  <th>Mở</th>
                </tr>
              </thead>
              <tbody>
                ${allocs.map((a) => `
                  <tr>
                    <td class="font-mono">${escapeHtml(a.batchCode)}</td>
                    <td class="tabular-nums">${escapeHtml(a.expiryDate || '—')}</td>
                    <td class="tabular-nums">${escapeHtml(a.allocatedQty)}</td>
                    <td><span class="badge badge-neutral">${escapeHtml(a.liveBatchStatusLabel || a.liveBatchStatus || a.allocationStatusLabel)}</span></td>
                    <td>
                      <div class="support-inline-links">
                        ${externalLinkHtml(a.adminBatchLink, 'Lô')}
                        ${externalLinkHtml(a.traceLink, 'QR')}
                      </div>
                    </td>
                  </tr>`).join('')}
              </tbody>
            </table>
          </div>`
        : '<p class="text-muted" style="margin:6px 0 0;font-size:12px">Chưa có lô phân bổ FEFO.</p>';

      sections.push(`
        <div class="support-ctx-card">
          <div class="support-ctx-card-head">
            <div class="support-ctx-card-title">Đơn hàng <span class="font-mono">${escapeHtml(o.orderCode)}</span></div>
            ${externalLinkHtml(o.adminOrderLink, 'Xem đơn')}
          </div>
          <div class="support-axis-grid">
            <div class="support-axis-box">
              <span class="support-axis-label">1. Đơn hàng</span>
              <span class="badge badge-info">${escapeHtml(o.orderStatusLabel || o.orderStatus)}</span>
            </div>
            <div class="support-axis-box">
              <span class="support-axis-label">2. Thanh toán (${escapeHtml(o.paymentMethod || '')})</span>
              <span class="badge badge-warn">${escapeHtml(o.paymentStatusLabel || o.paymentStatus)}</span>
            </div>
            <div class="support-axis-box">
              <span class="support-axis-label">3. Vận chuyển</span>
              <span class="badge badge-neutral">${escapeHtml(o.shipmentStatusLabel || o.shipmentStatus)}</span>
            </div>
          </div>
          <div class="support-ctx-kv">Tổng tiền: <strong class="font-mono">${escapeHtml(formatVnd(o.totalAmountVnd))}</strong></div>
          <div class="support-ctx-kv">Ngày đặt: ${escapeHtml(formatTime(o.createdAt))}</div>
          ${items.length ? `<div class="support-ctx-subtitle">Sản phẩm trong đơn</div>${itemRows}` : ''}
          <div class="support-ctx-subtitle">Phân bổ lô FEFO</div>
          ${allocRows}
        </div>`);
    }

    if (detail.batchContext) {
      const b = detail.batchContext;
      sections.push(`
        <div class="support-ctx-card">
          <div class="support-ctx-card-head">
            <div class="support-ctx-card-title">Lô hàng <span class="font-mono">${escapeHtml(b.batchCode)}</span></div>
            <span class="badge badge-info">${escapeHtml(b.liveBatchStatusLabel || b.liveBatchStatus)}</span>
          </div>
          <div class="support-ctx-kv"><strong>${escapeHtml(b.productName || '')}</strong> · ${escapeHtml(b.variantName || '')}</div>
          <div class="support-ctx-kv">SKU: <span class="font-mono">${escapeHtml(b.skuCode || '')}</span></div>
          <div class="support-ctx-kv">Nông trại: ${escapeHtml(b.farmName || '')}${b.farmProvince ? ' (' + escapeHtml(b.farmProvince) + ')' : ''}</div>
          <div class="support-ctx-kv">Thu hoạch: ${escapeHtml(b.harvestDate || '—')} · HSD: <strong>${escapeHtml(b.expiryDate || '—')}</strong></div>
          <div class="support-ctx-kv tabular-nums">Tồn: ${escapeHtml(b.onHandQty)} · Giữ: ${escapeHtml(b.reservedQty)} · Khả dụng: <strong>${escapeHtml(b.freeQty)}</strong></div>
          <div class="support-inline-links" style="margin-top:8px">
            ${externalLinkHtml(b.adminBatchLink, 'Mở quản lý lô')}
            ${externalLinkHtml(b.traceLink, 'Mở hộ chiếu QR')}
          </div>
        </div>`);
    }

    if (detail.productContext) {
      const p = detail.productContext;
      const thumbHtml = isSafeImageUrl(p.primaryImageUrl, true)
        ? `<img class="support-prod-thumb" src="${escapeHtml(p.primaryImageUrl)}" alt="${escapeHtml(p.name)}" />`
        : '';
      sections.push(`
        <div class="support-ctx-card">
          <div class="support-ctx-card-head">
            <div class="support-ctx-card-title">Sản phẩm</div>
            ${externalLinkHtml(p.productLink, 'Mở PDP')}
          </div>
          <div class="support-prod-row">
            ${thumbHtml}
            <div class="min-w-0">
              <div class="support-ctx-kv"><strong>${escapeHtml(p.name)}</strong></div>
              <div class="support-ctx-kv">${escapeHtml(p.categoryName || '')} · ${escapeHtml(p.deliveryGroupLabel || p.deliveryGroup || '')}</div>
              ${p.farmName ? `<div class="support-ctx-kv">Nông trại: ${escapeHtml(p.farmName)}</div>` : ''}
            </div>
          </div>
        </div>`);
    }

    contextPanelEl.innerHTML = sections.join('') || '<div class="empty-box">Hội thoại tư vấn chung (chưa gắn đơn/lô/sản phẩm).</div>';
  }

  function maxLoadedMessageId() {
    let maxId = 0;
    for (const id of state.messagesById.keys()) {
      const n = Number(id);
      if (n > maxId) maxId = n;
    }
    return maxId;
  }

  function minLoadedMessageId() {
    let minId = Infinity;
    for (const id of state.messagesById.keys()) {
      const n = Number(id);
      if (n > 0 && n < minId) minId = n;
    }
    return minId === Infinity ? null : minId;
  }

  function emitReadIfVisible(convId) {
    if (!convId || !state.stompConnected || !state.stompClient) return;
    if (document.visibilityState === 'hidden') return;
    const maxId = maxLoadedMessageId();
    if (!maxId) return;
    const prevSent = Number(state.lastReadSentByConv.get(convId) || 0);
    if (maxId <= prevSent) return;
    state.lastReadSentByConv.set(convId, maxId);
    state.stompClient.publish({
      destination: '/app/support/read',
      body: JSON.stringify({ conversationId: convId, lastReadMessageId: maxId })
    });
  }

  function clearPendingAttachment() {
    state.uploadToken += 1;
    if (state.objectUrl) {
      URL.revokeObjectURL(state.objectUrl);
      state.objectUrl = null;
    }
    state.pendingAttachment = null;
    state.uploadingAttachment = false;
    if (attachInputEl) attachInputEl.value = '';
    if (attachPreviewEl) attachPreviewEl.hidden = true;
    const resolved = state.activeDetail?.conversation?.status === 'RESOLVED';
    if (sendBtn) sendBtn.disabled = Boolean(resolved);
    if (attachBtn) attachBtn.disabled = Boolean(resolved);
  }

  async function loadConversations(page = 0, append = false) {
    const params = new URLSearchParams();
    params.set('page', String(page));
    params.set('size', '20');
    if (state.filters.status) params.set('status', state.filters.status);
    if (state.filters.category) params.set('issueCategory', state.filters.category);
    if (state.filters.q) params.set('q', state.filters.q);

    const data = await apiJson('/api/admin/support/conversations?' + params.toString());
    state.page = Number(data.page || 0);
    state.totalPages = Number(data.totalPages || 0);
    updateTotalUnread(data.totalUnread);
    const items = data.items || [];
    if (append) {
      const seen = new Set(state.conversations.map((c) => c.id));
      items.forEach((c) => {
        if (!seen.has(c.id)) state.conversations.push(c);
      });
    } else {
      state.conversations = items;
    }
    renderInboxList();
  }

  async function selectConversation(convId) {
    const reqToken = ++state.viewRequestToken;
    state.activeConversationId = convId;
    clearPendingAttachment();
    setBanner('');
    renderInboxList();
    if (threadEmptyEl) threadEmptyEl.hidden = true;
    if (threadPanelEl) threadPanelEl.hidden = false;
    messagesListEl.innerHTML = '<div class="empty-box">Đang tải tin nhắn…</div>';
    contextPanelEl.innerHTML = '<div class="empty-box">Đang tải ngữ cảnh…</div>';

    try {
      const [detail, msgPage] = await Promise.all([
        apiJson(`/api/admin/support/conversations/${encodeURIComponent(convId)}`),
        apiJson(`/api/admin/support/conversations/${encodeURIComponent(convId)}/messages?limit=30`)
      ]);
      if (state.activeConversationId !== convId || state.viewRequestToken !== reqToken) return;
      state.activeDetail = detail;
      renderThreadHeader(detail.conversation);
      renderContextPanel(detail);
      state.messagesById.clear();
      (msgPage.messages || []).forEach((m) => state.messagesById.set(m.id, m));
      state.hasMoreOlder = Boolean(msgPage.hasMore);
      renderMessages(false);
      emitReadIfVisible(convId);
    } catch (err) {
      if (state.activeConversationId !== convId || state.viewRequestToken !== reqToken) return;
      setBanner(err.message || 'Không tải được chi tiết hội thoại', true);
    }
  }

  async function loadOlderMessages() {
    const targetConvId = state.activeConversationId;
    const reqToken = state.viewRequestToken;
    const minId = minLoadedMessageId();
    if (!targetConvId || !minId) return;
    loadOlderBtn.disabled = true;
    try {
      const page = await apiJson(`/api/admin/support/conversations/${encodeURIComponent(targetConvId)}/messages?beforeId=${encodeURIComponent(minId)}&limit=30`);
      if (state.activeConversationId !== targetConvId || state.viewRequestToken !== reqToken) return;
      (page.messages || []).forEach((m) => state.messagesById.set(m.id, m));
      state.hasMoreOlder = Boolean(page.hasMore);
      renderMessages(true);
    } catch (err) {
      if (state.activeConversationId !== targetConvId || state.viewRequestToken !== reqToken) return;
      setBanner(err.message || 'Không tải được tin cũ hơn', true);
    } finally {
      loadOlderBtn.disabled = false;
    }
  }

  async function catchUpAfterReconnect() {
    try {
      await loadConversations(0, false);
    } catch {
      // Non-fatal
    }
    const targetConvId = state.activeConversationId;
    const reqToken = state.viewRequestToken;
    if (!targetConvId) return;
    const maxId = maxLoadedMessageId();
    try {
      const query = maxId > 0 ? `?afterId=${encodeURIComponent(maxId)}&limit=50` : '?limit=30';
      const [detail, page] = await Promise.all([
        apiJson(`/api/admin/support/conversations/${encodeURIComponent(targetConvId)}`),
        apiJson(`/api/admin/support/conversations/${encodeURIComponent(targetConvId)}/messages${query}`)
      ]);
      if (state.activeConversationId !== targetConvId || state.viewRequestToken !== reqToken) return;
      state.activeDetail = detail;
      renderThreadHeader(detail.conversation);
      renderContextPanel(detail);
      let added = false;
      (page.messages || []).forEach((m) => {
        if (!state.messagesById.has(m.id)) added = true;
        state.messagesById.set(m.id, m);
      });
      if (added) renderMessages(false);
      emitReadIfVisible(targetConvId);
    } catch {
      // Retry on next reconnect
    }
  }

  function handleAdminEvent(event) {
    if (!event) return;
    if (typeof event.totalUnread === 'number') {
      updateTotalUnread(event.totalUnread);
    }
    if (event.conversation) {
      upsertConversation(event.conversation);
    }
    if (event.eventType === 'MESSAGE_CREATED' && event.conversation && event.conversation.id === state.activeConversationId) {
      if (event.message) state.messagesById.set(event.message.id, event.message);
      if (event.systemNotice) state.messagesById.set(event.systemNotice.id, event.systemNotice);
      renderMessages(false);
      if (event.message && event.message.senderRole === 'CUSTOMER') {
        emitReadIfVisible(state.activeConversationId);
      }
    }
  }

  function connectStomp() {
    if (typeof window.StompJs === 'undefined' || !window.StompJs.Client) {
      setConnState('Thiếu STOMP', 'error');
      return;
    }
    const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    const brokerURL = `${protocol}//${window.location.host}/ws/support`;
    const client = new window.StompJs.Client({
      brokerURL,
      reconnectDelay: 3000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      beforeConnect: async () => {
        try {
          const csrf = await fetchCsrf(state.hasConnectedOnce);
          client.connectHeaders = { [csrf.headerName]: csrf.token };
        } catch {
          // Keep existing headers if refresh transiently fails
        }
      },
      onConnect: () => {
        state.stompConnected = true;
        setConnState('Trực tuyến', 'online');
        client.subscribe('/topic/admin/support', (frame) => {
          try {
            handleAdminEvent(JSON.parse(frame.body));
          } catch {
            // Ignore malformed frame
          }
        });
        client.subscribe('/user/queue/support/errors', (frame) => {
          try {
            const err = JSON.parse(frame.body);
            setBanner(err.message || 'Thao tác STOMP thất bại', true);
          } catch {
            setBanner('Lỗi kết nối hỗ trợ', true);
          }
        });

        if (state.hasConnectedOnce) {
          catchUpAfterReconnect();
        } else {
          state.hasConnectedOnce = true;
          emitReadIfVisible(state.activeConversationId);
        }
      },
      onWebSocketClose: () => {
        state.stompConnected = false;
        setConnState('Đang kết nối lại…', 'warn');
      },
      onStompError: (frame) => {
        state.stompConnected = false;
        setConnState('Lỗi kết nối', 'error');
        setBanner(frame.headers?.message || 'Kết nối STOMP gặp sự cố', true);
      }
    });
    state.stompClient = client;
    client.activate();
  }

  async function handleFileSelected(file) {
    if (!file || !state.activeConversationId) return;
    if (!ALLOWED_IMAGE_TYPES.has(file.type)) {
      setBanner('Chỉ hỗ trợ ảnh JPG, PNG hoặc WebP.', true);
      attachInputEl.value = '';
      return;
    }
    if (file.size > MAX_ATTACHMENT_BYTES) {
      setBanner('Dung lượng ảnh tối đa 5MB.', true);
      attachInputEl.value = '';
      return;
    }
    setBanner('');
    clearPendingAttachment();
    const targetConvId = state.activeConversationId;
    const reqToken = state.viewRequestToken;
    const uploadToken = ++state.uploadToken;
    state.uploadingAttachment = true;
    state.objectUrl = URL.createObjectURL(file);
    if (attachThumbEl) attachThumbEl.src = state.objectUrl;
    if (attachNameEl) attachNameEl.textContent = file.name;
    if (attachStatusEl) attachStatusEl.textContent = 'Đang tải lên…';
    if (attachPreviewEl) attachPreviewEl.hidden = false;
    if (sendBtn) sendBtn.disabled = true;

    try {
      const formData = new FormData();
      formData.append('file', file);
      const uploaded = await apiJson(`/api/admin/support/conversations/${encodeURIComponent(targetConvId)}/attachments`, {
        method: 'POST',
        body: formData
      });
      if (state.activeConversationId !== targetConvId || state.viewRequestToken !== reqToken || state.uploadToken !== uploadToken) {
        return;
      }
      state.pendingAttachment = {
        attachmentUrl: uploaded.attachmentUrl,
        attachmentName: uploaded.originalFilename || file.name
      };
      if (attachStatusEl) attachStatusEl.textContent = 'Sẵn sàng gửi';
    } catch (err) {
      if (state.activeConversationId !== targetConvId || state.viewRequestToken !== reqToken || state.uploadToken !== uploadToken) {
        return;
      }
      setBanner(err.message || 'Không tải lên được hình ảnh', true);
      clearPendingAttachment();
    } finally {
      if (state.uploadToken === uploadToken) {
        state.uploadingAttachment = false;
        const resolved = state.activeDetail?.conversation?.status === 'RESOLVED';
        if (sendBtn) sendBtn.disabled = Boolean(resolved);
      }
    }
  }

  function handleSend(evt) {
    evt.preventDefault();
    const convId = state.activeConversationId;
    if (!convId || state.uploadingAttachment) return;
    if (state.activeDetail?.conversation?.status === 'RESOLVED') return;

    const content = (inputEl?.value || '').trim();
    const att = state.pendingAttachment;
    if (!content && !att) return;
    if (!state.stompConnected || !state.stompClient) {
      setBanner('Chưa kết nối STOMP — vui lòng chờ kết nối lại.', true);
      return;
    }
    state.stompClient.publish({
      destination: '/app/support/send',
      body: JSON.stringify({
        conversationId: convId,
        content: content || null,
        attachmentUrl: att ? att.attachmentUrl : null,
        attachmentName: att ? att.attachmentName : null,
        clientMessageId: makeUuid()
      })
    });
    inputEl.value = '';
    clearPendingAttachment();
    setBanner('');
  }

  // Event bindings
  statusTabs.forEach((tab) => {
    tab.addEventListener('click', () => {
      statusTabs.forEach((t) => {
        t.classList.remove('active');
        t.setAttribute('aria-selected', 'false');
      });
      tab.classList.add('active');
      tab.setAttribute('aria-selected', 'true');
      state.filters.status = tab.getAttribute('data-status-filter') || '';
      loadConversations(0, false).catch((err) => setBanner(err.message, true));
    });
  });

  if (categoryFilterEl) {
    categoryFilterEl.addEventListener('change', () => {
      state.filters.category = categoryFilterEl.value || '';
      loadConversations(0, false).catch((err) => setBanner(err.message, true));
    });
  }

  if (searchInputEl) {
    searchInputEl.addEventListener('input', () => {
      window.clearTimeout(state.searchTimer);
      state.searchTimer = window.setTimeout(() => {
        state.filters.q = searchInputEl.value.trim();
        loadConversations(0, false).catch((err) => setBanner(err.message, true));
      }, 260);
    });
  }

  if (loadMoreBtn) {
    loadMoreBtn.addEventListener('click', () => {
      loadConversations(state.page + 1, true).catch((err) => setBanner(err.message, true));
    });
  }

  if (refreshBtn) {
    refreshBtn.addEventListener('click', () => {
      catchUpAfterReconnect();
    });
  }

  if (statusSelectEl) {
    statusSelectEl.addEventListener('change', async () => {
      const targetConvId = state.activeConversationId;
      if (!targetConvId) return;
      const prevStatus = state.activeDetail?.conversation?.status || 'OPEN';
      try {
        const updated = await apiJson(`/api/admin/support/conversations/${encodeURIComponent(targetConvId)}/status`, {
          method: 'PATCH',
          body: JSON.stringify({ status: statusSelectEl.value })
        });
        upsertConversation(updated);
        if (state.activeConversationId === targetConvId) {
          setBanner('');
        }
      } catch (err) {
        if (state.activeConversationId === targetConvId) {
          statusSelectEl.value = state.activeDetail?.conversation?.status || prevStatus;
          setBanner(err.message || 'Không cập nhật được trạng thái', true);
        }
      }
    });
  }

  if (categorySelectEl) {
    categorySelectEl.addEventListener('change', async () => {
      const targetConvId = state.activeConversationId;
      if (!targetConvId) return;
      const prevCategory = state.activeDetail?.conversation?.issueCategory || 'GENERAL';
      try {
        const updated = await apiJson(`/api/admin/support/conversations/${encodeURIComponent(targetConvId)}/category`, {
          method: 'PATCH',
          body: JSON.stringify({ issueCategory: categorySelectEl.value })
        });
        upsertConversation(updated);
        if (state.activeConversationId === targetConvId) {
          setBanner('');
        }
      } catch (err) {
        if (state.activeConversationId === targetConvId) {
          categorySelectEl.value = state.activeDetail?.conversation?.issueCategory || prevCategory;
          setBanner(err.message || 'Không cập nhật được nhóm vấn đề', true);
        }
      }
    });
  }

  if (loadOlderBtn) loadOlderBtn.addEventListener('click', loadOlderMessages);
  if (attachBtn && attachInputEl) {
    attachBtn.addEventListener('click', () => attachInputEl.click());
    attachInputEl.addEventListener('change', () => {
      if (attachInputEl.files && attachInputEl.files[0]) {
        handleFileSelected(attachInputEl.files[0]);
      }
    });
  }
  if (attachClearBtn) attachClearBtn.addEventListener('click', clearPendingAttachment);
  if (composerForm) composerForm.addEventListener('submit', handleSend);
  if (inputEl) {
    inputEl.addEventListener('keydown', (evt) => {
      if (evt.key === 'Enter' && !evt.shiftKey) {
        evt.preventDefault();
        handleSend(evt);
      }
    });
  }
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      emitReadIfVisible(state.activeConversationId);
    }
  });

  // Boot
  const rawConversationId = new URL(window.location.href).searchParams.get('conversationId');
  const deepLinkConversationId = rawConversationId && /^\d+$/.test(rawConversationId) && Number(rawConversationId) > 0
    ? Number(rawConversationId)
    : null;

  Promise.all([
    fetchCsrf(),
    loadConversations(0, false),
    apiJson('/api/admin/support/canned-replies').then((replies) => {
      state.cannedReplies = Array.isArray(replies) ? replies : [];
      renderCannedReplies();
    })
  ])
    .then(() => {
      connectStomp();
      if (deepLinkConversationId) {
        selectConversation(deepLinkConversationId);
      }
    })
    .catch((err) => {
      setConnState('Lỗi khởi tạo', 'error');
      setBanner(err.message || 'Không thể tải hộp thư hỗ trợ', true);
    });
})();
