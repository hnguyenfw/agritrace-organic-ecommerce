(() => {
  'use strict';

  const MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024;
  const ALLOWED_IMAGE_TYPES = new Set(['image/jpeg', 'image/png', 'image/webp']);
  const VALID_CONTEXT_TYPES = new Set(['GENERAL', 'ORDER', 'PRODUCT', 'BATCH']);

  const body = document.body;
  const isAuthenticated = body.dataset.authenticated === 'true';
  const isAdmin = body.dataset.isAdmin === 'true';

  const fab = document.getElementById('support-chat-fab');
  const badge = document.getElementById('support-chat-badge');
  const panel = document.getElementById('support-chat-panel');
  const closeBtn = document.getElementById('support-close-btn');
  const backBtn = document.getElementById('support-back-btn');

  if (!fab || !panel) {
    return;
  }

  function escapeHtml(value) {
    return String(value ?? '')
      .replaceAll('&', '&amp;')
      .replaceAll('<', '&lt;')
      .replaceAll('>', '&gt;')
      .replaceAll('"', '&quot;')
      .replaceAll("'", '&#39;');
  }

  function isSafeImageUrl(rawUrl) {
    if (!rawUrl || typeof rawUrl !== 'string') return false;
    const url = rawUrl.trim();
    if (!url || url.includes('..') || url.includes('\\') || /[\u0000-\u0020\u007f]/.test(url)) return false;
    return url.startsWith('/uploads/') || url.startsWith('https://');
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

  function buildNextUrl(contextType) {
    const url = new URL(window.location.href);
    url.searchParams.set('openSupport', '1');
    if (contextType && VALID_CONTEXT_TYPES.has(contextType) && contextType !== 'GENERAL') {
      url.searchParams.set('supportContext', contextType);
    }
    return url.pathname + url.search;
  }

  function setPanelOpen(open) {
    panel.hidden = !open;
    fab.setAttribute('aria-expanded', open ? 'true' : 'false');
    if (open) {
      panel.focus?.();
    } else {
      fab.focus?.();
    }
  }

  function setUnreadBadge(count) {
    if (!badge) return;
    const n = Math.max(0, Number(count || 0));
    badge.textContent = n > 99 ? '99+' : String(n);
    badge.hidden = n <= 0;
  }

  // ---- Guest mode: zero /api/csrf, zero /api/support, zero WebSocket calls ----
  if (!isAuthenticated) {
    const guestLoginLink = document.getElementById('support-guest-login-link');

    function showGuestPanel(contextType) {
      if (guestLoginLink) {
        const nextUrl = buildNextUrl(contextType);
        guestLoginLink.setAttribute('href', '/dang-nhap?next=' + encodeURIComponent(nextUrl));
      }
      setPanelOpen(true);
    }

    fab.addEventListener('click', () => {
      if (panel.hidden) {
        showGuestPanel(null);
      } else {
        setPanelOpen(false);
      }
    });
    if (closeBtn) {
      closeBtn.addEventListener('click', () => setPanelOpen(false));
    }
    document.addEventListener('keydown', (evt) => {
      if (evt.key === 'Escape' && !panel.hidden) {
        setPanelOpen(false);
      }
    });
    document.querySelectorAll('[data-support-trigger]').forEach((btn) => {
      btn.addEventListener('click', () => {
        showGuestPanel(btn.getAttribute('data-support-context'));
      });
    });
    return;
  }

  // ---- Admin on Storefront: link to /admin/ho-tro, zero customer WS calls ----
  if (isAdmin) {
    fab.addEventListener('click', () => setPanelOpen(panel.hidden));
    if (closeBtn) {
      closeBtn.addEventListener('click', () => setPanelOpen(false));
    }
    document.addEventListener('keydown', (evt) => {
      if (evt.key === 'Escape' && !panel.hidden) {
        setPanelOpen(false);
      }
    });
    document.querySelectorAll('[data-support-trigger]').forEach((btn) => {
      btn.addEventListener('click', () => setPanelOpen(true));
    });
    return;
  }

  // ---- Authenticated Customer (ROLE_USER) ----
  const presenceDot = document.getElementById('support-presence-dot');
  const presenceText = document.getElementById('support-presence-text');
  const hoursText = document.getElementById('support-hours-text');
  const connBanner = document.getElementById('support-conn-banner');

  const viewList = document.getElementById('support-view-list');
  const viewChat = document.getElementById('support-view-chat');
  const newGeneralBtn = document.getElementById('support-new-general-btn');
  const convListEl = document.getElementById('support-conv-list');

  const contextBarEl = document.getElementById('support-chat-context-bar');
  const resolvedBanner = document.getElementById('support-resolved-banner');
  const reopenNewBtn = document.getElementById('support-reopen-new-btn');
  const messagesWrap = document.getElementById('support-messages');
  const messagesListEl = document.getElementById('support-messages-list');
  const loadOlderBtn = document.getElementById('support-load-older-btn');

  const attachPreview = document.getElementById('support-attach-preview');
  const attachThumb = document.getElementById('support-attach-thumb');
  const attachNameEl = document.getElementById('support-attach-name');
  const attachStatusEl = document.getElementById('support-attach-status');
  const attachClearBtn = document.getElementById('support-attach-clear-btn');
  const attachInput = document.getElementById('support-attach-input');
  const attachBtn = document.getElementById('support-attach-btn');

  const composerForm = document.getElementById('support-composer-form');
  const messageInput = document.getElementById('support-message-input');
  const sendBtn = document.getElementById('support-send-btn');

  const state = {
    initialized: false,
    initPromise: null,
    csrf: null,
    stompClient: null,
    stompConnected: false,
    hasConnectedOnce: false,
    conversations: [],
    activeConversationId: null,
    activeContextRequest: null,
    messagesById: new Map(),
    hasMoreOlder: false,
    lastReadSentByConv: new Map(),
    pendingAttachment: null,
    uploadingAttachment: false,
    objectUrl: null,
    viewRequestToken: 0,
    uploadToken: 0
  };

  function showConnBanner(text, isError = false) {
    if (!connBanner) return;
    if (!text) {
      connBanner.hidden = true;
      connBanner.textContent = '';
      connBanner.classList.remove('is-error');
      return;
    }
    connBanner.textContent = text;
    connBanner.classList.toggle('is-error', isError);
    connBanner.hidden = false;
  }

  function updatePresence(adminOnline, supportHours) {
    if (presenceDot) {
      presenceDot.classList.toggle('is-online', Boolean(adminOnline));
    }
    if (presenceText) {
      presenceText.textContent = adminOnline ? 'Trực tuyến' : 'Ngoại tuyến';
    }
    if (hoursText && supportHours) {
      hoursText.textContent = supportHours;
    }
  }

  function makeUuid() {
    if (window.crypto && typeof window.crypto.randomUUID === 'function') {
      return window.crypto.randomUUID();
    }
    return 'msg-' + Date.now() + '-' + Math.random().toString(16).slice(2, 12);
  }

  async function fetchCsrf(forceRefresh = false) {
    if (state.csrf && !forceRefresh) {
      return state.csrf;
    }
    const res = await fetch('/api/csrf', { credentials: 'same-origin' });
    if (!res.ok) {
      throw new Error('Không lấy được mã bảo mật CSRF');
    }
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

  function contextLabel(conv) {
    if (!conv) return 'Tư vấn chung';
    switch (conv.contextType) {
      case 'ORDER':
        return conv.orderCode ? `Đơn ${conv.orderCode}` : 'Đơn hàng';
      case 'PRODUCT':
        return conv.productName ? conv.productName : 'Sản phẩm';
      case 'BATCH':
        return conv.batchCode ? `Lô ${conv.batchCode}` : 'Lô hàng QR';
      default:
        return 'Tư vấn chung';
    }
  }

  function statusBadgeClass(status) {
    if (status === 'OPEN') return 'badge-safe';
    if (status === 'WAITING_CUSTOMER') return 'badge-warn';
    return 'badge-muted';
  }

  function upsertConversation(summary) {
    if (!summary || !summary.id) return;
    const idx = state.conversations.findIndex((c) => c.id === summary.id);
    if (idx >= 0) {
      state.conversations[idx] = summary;
    } else {
      state.conversations.unshift(summary);
    }
    state.conversations.sort((a, b) => {
      const ta = a.lastMessageAt || a.updatedAt || a.createdAt || '';
      const tb = b.lastMessageAt || b.updatedAt || b.createdAt || '';
      return tb.localeCompare(ta);
    });
    renderConversationList();
    if (state.activeConversationId === summary.id) {
      renderActiveHeader(summary);
    }
  }

  function getActiveConversation() {
    return state.conversations.find((c) => c.id === state.activeConversationId) || null;
  }

  function renderConversationList() {
    if (!convListEl) return;
    if (!state.conversations.length) {
      convListEl.innerHTML = '<p class="support-empty-text">Chưa có hội thoại nào. Hãy nhấn nút phía trên hoặc hỏi trực tiếp từ đơn hàng, sản phẩm hay trang truy xuất QR.</p>';
      return;
    }
    convListEl.innerHTML = state.conversations.map((conv) => {
      const unread = Number(conv.customerUnreadCount || 0);
      const preview = conv.lastMessagePreview || 'Bắt đầu cuộc trò chuyện…';
      return `
        <button type="button" class="support-conv-item ${conv.id === state.activeConversationId ? 'is-active' : ''}" data-conv-id="${escapeHtml(conv.id)}">
          <div class="support-conv-top">
            <span class="support-conv-ctx">${escapeHtml(contextLabel(conv))}</span>
            <span class="badge ${statusBadgeClass(conv.status)}">${escapeHtml(conv.statusLabel || conv.status)}</span>
          </div>
          <div class="support-conv-preview">${escapeHtml(preview)}</div>
          <div class="support-conv-meta">
            <span>${escapeHtml(formatTime(conv.lastMessageAt || conv.updatedAt || conv.createdAt))}</span>
            ${unread > 0 ? `<span class="support-item-unread">${unread > 99 ? '99+' : unread}</span>` : ''}
          </div>
        </button>`;
    }).join('');
    convListEl.querySelectorAll('[data-conv-id]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const id = Number(btn.getAttribute('data-conv-id'));
        if (id > 0) openConversationView(id);
      });
    });
  }

  function renderActiveHeader(conv) {
    if (!contextBarEl) return;
    if (!conv) {
      contextBarEl.innerHTML = '';
      return;
    }
    const isResolved = conv.status === 'RESOLVED';
    contextBarEl.innerHTML = `
      <div class="support-ctx-info">
        <span class="support-ctx-title">${escapeHtml(contextLabel(conv))}</span>
        <span class="support-ctx-sub">${escapeHtml(conv.issueCategoryLabel || '')} · <span class="code-mono">${escapeHtml(conv.conversationCode || '')}</span></span>
      </div>
      <span class="badge ${statusBadgeClass(conv.status)}">${escapeHtml(conv.statusLabel || conv.status)}</span>`;
    if (resolvedBanner) {
      resolvedBanner.hidden = !isResolved;
    }
    if (messageInput) messageInput.disabled = isResolved;
    if (sendBtn) sendBtn.disabled = isResolved || state.uploadingAttachment;
    if (attachBtn) attachBtn.disabled = isResolved || state.uploadingAttachment;
  }

  function renderMessages(preserveScroll = false) {
    if (!messagesListEl || !messagesWrap) return;
    const prevHeight = messagesWrap.scrollHeight;
    const prevScroll = messagesWrap.scrollTop;
    const sorted = Array.from(state.messagesById.values()).sort((a, b) => Number(a.id) - Number(b.id));

    if (!sorted.length) {
      messagesListEl.innerHTML = '<p class="support-empty-text">Chưa có tin nhắn. Hãy gửi câu hỏi để CSKH AgriTrace hỗ trợ bạn ngay.</p>';
    } else {
      messagesListEl.innerHTML = sorted.map((msg) => {
        if (msg.messageType === 'SYSTEM_NOTICE' || msg.senderRole === 'SYSTEM') {
          return `<div class="support-msg-system">${escapeHtml(msg.content)}</div>`;
        }
        const mine = msg.senderRole === 'CUSTOMER';
        const imgHtml = isSafeImageUrl(msg.attachmentUrl)
          ? `<a href="${escapeHtml(msg.attachmentUrl)}" target="_blank" rel="noopener" class="support-msg-img-link"><img src="${escapeHtml(msg.attachmentUrl)}" alt="${escapeHtml(msg.attachmentName || 'Hình ảnh đính kèm')}" loading="lazy" /></a>`
          : '';
        const textHtml = msg.content ? `<div class="support-msg-text">${escapeHtml(msg.content)}</div>` : '';
        return `
          <div class="support-msg-row ${mine ? 'is-mine' : 'is-other'}">
            <div class="support-msg-bubble">
              ${!mine ? `<div class="support-msg-sender">${escapeHtml(msg.senderDisplayName || 'CSKH AgriTrace')}</div>` : ''}
              ${textHtml}
              ${imgHtml}
              <div class="support-msg-time">${escapeHtml(formatTime(msg.createdAt))}</div>
            </div>
          </div>`;
      }).join('');
    }

    if (loadOlderBtn) {
      loadOlderBtn.hidden = !state.hasMoreOlder;
    }
    if (preserveScroll) {
      messagesWrap.scrollTop = prevScroll + (messagesWrap.scrollHeight - prevHeight);
    } else {
      messagesWrap.scrollTop = messagesWrap.scrollHeight;
    }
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
    if (panel.hidden || viewChat.hidden || document.visibilityState === 'hidden') return;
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
    if (attachInput) attachInput.value = '';
    if (attachPreview) attachPreview.hidden = true;
    const conv = getActiveConversation();
    if (sendBtn) sendBtn.disabled = Boolean(conv && conv.status === 'RESOLVED');
  }

  function showListView() {
    state.viewRequestToken += 1;
    state.activeConversationId = null;
    viewList.hidden = false;
    viewChat.hidden = true;
    if (backBtn) backBtn.hidden = true;
    clearPendingAttachment();
    renderConversationList();
  }

  async function loadInitialMessages(convId, reqToken) {
    const page = await apiJson(`/api/support/conversations/${encodeURIComponent(convId)}/messages?limit=30`);
    if (state.activeConversationId !== convId || state.viewRequestToken !== reqToken) return;
    state.messagesById.clear();
    (page.messages || []).forEach((m) => state.messagesById.set(m.id, m));
    state.hasMoreOlder = Boolean(page.hasMore);
    renderMessages(false);
    emitReadIfVisible(convId);
  }

  async function loadOlderMessages() {
    const targetConvId = state.activeConversationId;
    const reqToken = state.viewRequestToken;
    const minId = minLoadedMessageId();
    if (!targetConvId || !minId) return;
    loadOlderBtn.disabled = true;
    try {
      const page = await apiJson(`/api/support/conversations/${encodeURIComponent(targetConvId)}/messages?beforeId=${encodeURIComponent(minId)}&limit=30`);
      if (state.activeConversationId !== targetConvId || state.viewRequestToken !== reqToken) return;
      (page.messages || []).forEach((m) => state.messagesById.set(m.id, m));
      state.hasMoreOlder = Boolean(page.hasMore);
      renderMessages(true);
    } catch (err) {
      if (state.activeConversationId !== targetConvId || state.viewRequestToken !== reqToken) return;
      showConnBanner(err.message || 'Không tải được tin nhắn cũ hơn', true);
    } finally {
      loadOlderBtn.disabled = false;
    }
  }

  async function catchUpMessagesAfterReconnect() {
    try {
      const listPage = await apiJson('/api/support/conversations?page=0&size=20');
      state.conversations = listPage.items || [];
      setUnreadBadge(listPage.totalUnread);
      renderConversationList();
    } catch {
      // Non-fatal
    }
    const targetConvId = state.activeConversationId;
    const reqToken = state.viewRequestToken;
    if (!targetConvId) return;
    const maxId = maxLoadedMessageId();
    try {
      const query = maxId > 0 ? `?afterId=${encodeURIComponent(maxId)}&limit=50` : '?limit=30';
      const page = await apiJson(`/api/support/conversations/${encodeURIComponent(targetConvId)}/messages${query}`);
      if (state.activeConversationId !== targetConvId || state.viewRequestToken !== reqToken) return;
      let added = false;
      (page.messages || []).forEach((m) => {
        if (!state.messagesById.has(m.id)) {
          added = true;
        }
        state.messagesById.set(m.id, m);
      });
      if (added) {
        renderMessages(false);
      }
      const active = getActiveConversation();
      if (active) renderActiveHeader(active);
      emitReadIfVisible(targetConvId);
    } catch {
      // Will retry on next reconnect
    }
  }

  async function openConversationView(convId) {
    const reqToken = ++state.viewRequestToken;
    state.activeConversationId = convId;
    clearPendingAttachment();
    viewList.hidden = true;
    viewChat.hidden = false;
    if (backBtn) backBtn.hidden = false;
    const conv = getActiveConversation();
    if (conv) {
      state.activeContextRequest = {
        contextType: conv.contextType || 'GENERAL',
        orderId: conv.orderId || null,
        orderCode: conv.orderCode || null,
        productId: conv.productId || null,
        batchId: conv.batchId || null,
        qrToken: conv.qrToken || null
      };
      renderActiveHeader(conv);
    }
    renderConversationList();
    messagesListEl.innerHTML = '<p class="support-empty-text">Đang tải tin nhắn…</p>';
    try {
      await loadInitialMessages(convId, reqToken);
    } catch (err) {
      if (state.activeConversationId !== convId || state.viewRequestToken !== reqToken) return;
      showConnBanner(err.message || 'Không tải được nội dung hội thoại', true);
    }
  }

  async function openContextualConversation(reqPayload) {
    setPanelOpen(true);
    showConnBanner('');
    try {
      await ensureInitialized();
      const conv = await apiJson('/api/support/conversations', {
        method: 'POST',
        body: JSON.stringify(reqPayload)
      });
      upsertConversation(conv);
      await openConversationView(conv.id);
    } catch (err) {
      showConnBanner(err.message || 'Không thể mở cuộc trò chuyện hỗ trợ', true);
    }
  }

  function handleCustomerEvent(event) {
    if (!event) return;
    if (typeof event.totalUnread === 'number') {
      setUnreadBadge(event.totalUnread);
    }
    if (event.conversation) {
      upsertConversation(event.conversation);
    }
    if (event.eventType === 'MESSAGE_CREATED' && event.conversation && event.conversation.id === state.activeConversationId) {
      if (event.message) state.messagesById.set(event.message.id, event.message);
      if (event.systemNotice) state.messagesById.set(event.systemNotice.id, event.systemNotice);
      renderMessages(false);
      emitReadIfVisible(state.activeConversationId);
    }
  }

  function connectStomp() {
    if (state.stompClient || typeof window.StompJs === 'undefined' || !window.StompJs.Client) {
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
        showConnBanner('');
        client.subscribe('/user/queue/support', (frame) => {
          try {
            handleCustomerEvent(JSON.parse(frame.body));
          } catch {
            // Ignore malformed frame
          }
        });
        client.subscribe('/user/queue/support/errors', (frame) => {
          try {
            const err = JSON.parse(frame.body);
            showConnBanner(err.message || 'Không thể gửi tin nhắn', true);
          } catch {
            showConnBanner('Đã xảy ra lỗi kết nối hỗ trợ', true);
          }
        });
        client.subscribe('/topic/support/presence', (frame) => {
          try {
            const p = JSON.parse(frame.body);
            updatePresence(p.adminOnline, p.supportHours);
          } catch {
            // Ignore malformed frame
          }
        });

        if (state.hasConnectedOnce) {
          catchUpMessagesAfterReconnect();
        } else {
          state.hasConnectedOnce = true;
          emitReadIfVisible(state.activeConversationId);
        }
      },
      onWebSocketClose: () => {
        state.stompConnected = false;
        if (!panel.hidden) {
          showConnBanner('Mất kết nối tạm thời — đang tự động kết nối lại…', false);
        }
      },
      onStompError: (frame) => {
        state.stompConnected = false;
        showConnBanner(frame.headers?.message || 'Kết nối hỗ trợ gặp sự cố', true);
      }
    });
    state.stompClient = client;
    client.activate();
  }

  async function ensureInitialized() {
    if (state.initialized) return;
    if (state.initPromise) return state.initPromise;
    state.initPromise = (async () => {
      await fetchCsrf();
      const boot = await apiJson('/api/support/bootstrap');
      updatePresence(boot.adminOnline, boot.supportHours);
      setUnreadBadge(boot.totalUnread);
      state.conversations = boot.conversations || [];
      renderConversationList();
      state.initialized = true;
      connectStomp();
    })().catch((err) => {
      state.initPromise = null;
      throw err;
    });
    return state.initPromise;
  }

  async function handleFileSelected(file) {
    if (!file || !state.activeConversationId) return;
    if (!ALLOWED_IMAGE_TYPES.has(file.type)) {
      showConnBanner('Chỉ hỗ trợ ảnh JPG, PNG hoặc WebP.', true);
      attachInput.value = '';
      return;
    }
    if (file.size > MAX_ATTACHMENT_BYTES) {
      showConnBanner('Dung lượng ảnh tối đa 5MB.', true);
      attachInput.value = '';
      return;
    }
    showConnBanner('');
    clearPendingAttachment();
    const targetConvId = state.activeConversationId;
    const reqToken = state.viewRequestToken;
    const uploadToken = ++state.uploadToken;
    state.uploadingAttachment = true;
    state.objectUrl = URL.createObjectURL(file);
    if (attachThumb) attachThumb.src = state.objectUrl;
    if (attachNameEl) attachNameEl.textContent = file.name;
    if (attachStatusEl) attachStatusEl.textContent = 'Đang tải lên…';
    if (attachPreview) attachPreview.hidden = false;
    if (sendBtn) sendBtn.disabled = true;

    try {
      const formData = new FormData();
      formData.append('file', file);
      const uploaded = await apiJson(`/api/support/conversations/${encodeURIComponent(targetConvId)}/attachments`, {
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
      showConnBanner(err.message || 'Không tải lên được hình ảnh', true);
      clearPendingAttachment();
    } finally {
      if (state.uploadToken === uploadToken) {
        state.uploadingAttachment = false;
        const conv = getActiveConversation();
        if (sendBtn) sendBtn.disabled = Boolean(conv && conv.status === 'RESOLVED');
      }
    }
  }

  function handleSend(evt) {
    evt.preventDefault();
    const convId = state.activeConversationId;
    if (!convId) return;
    const conv = getActiveConversation();
    if (conv && conv.status === 'RESOLVED') return;
    if (state.uploadingAttachment) return;

    const content = (messageInput?.value || '').trim();
    const att = state.pendingAttachment;
    if (!content && !att) return;
    if (!state.stompConnected || !state.stompClient) {
      showConnBanner('Đang kết nối lại tới máy chủ, vui lòng thử gửi sau giây lát.', true);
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
    messageInput.value = '';
    messageInput.style.height = 'auto';
    clearPendingAttachment();
    showConnBanner('');
  }

  function payloadFromTrigger(btn) {
    const contextType = btn.getAttribute('data-support-context') || 'GENERAL';
    const orderIdRaw = btn.getAttribute('data-order-id');
    const productIdRaw = btn.getAttribute('data-product-id');
    const batchIdRaw = btn.getAttribute('data-batch-id');
    return {
      contextType: VALID_CONTEXT_TYPES.has(contextType) ? contextType : 'GENERAL',
      orderId: orderIdRaw ? Number(orderIdRaw) : null,
      orderCode: btn.getAttribute('data-order-code') || null,
      productId: productIdRaw ? Number(productIdRaw) : null,
      batchId: batchIdRaw ? Number(batchIdRaw) : null,
      qrToken: btn.getAttribute('data-qr-token') || null
    };
  }

  fab.addEventListener('click', async () => {
    if (!panel.hidden) {
      setPanelOpen(false);
      return;
    }
    setPanelOpen(true);
    try {
      await ensureInitialized();
      emitReadIfVisible(state.activeConversationId);
    } catch (err) {
      showConnBanner(err.message || 'Không khởi tạo được hỗ trợ trực tuyến', true);
    }
  });

  if (closeBtn) closeBtn.addEventListener('click', () => setPanelOpen(false));
  if (backBtn) backBtn.addEventListener('click', showListView);
  if (newGeneralBtn) {
    newGeneralBtn.addEventListener('click', () => openContextualConversation({ contextType: 'GENERAL' }));
  }
  if (reopenNewBtn) {
    reopenNewBtn.addEventListener('click', () => {
      const ctx = state.activeContextRequest || { contextType: 'GENERAL' };
      openContextualConversation(ctx);
    });
  }
  if (loadOlderBtn) loadOlderBtn.addEventListener('click', loadOlderMessages);
  if (attachBtn && attachInput) {
    attachBtn.addEventListener('click', () => attachInput.click());
    attachInput.addEventListener('change', () => {
      if (attachInput.files && attachInput.files[0]) {
        handleFileSelected(attachInput.files[0]);
      }
    });
  }
  if (attachClearBtn) attachClearBtn.addEventListener('click', clearPendingAttachment);
  if (composerForm) composerForm.addEventListener('submit', handleSend);
  if (messageInput) {
    messageInput.addEventListener('keydown', (evt) => {
      if (evt.key === 'Enter' && !evt.shiftKey) {
        evt.preventDefault();
        handleSend(evt);
      }
    });
    messageInput.addEventListener('input', () => {
      messageInput.style.height = 'auto';
      messageInput.style.height = Math.min(110, messageInput.scrollHeight) + 'px';
    });
  }
  document.addEventListener('keydown', (evt) => {
    if (evt.key === 'Escape' && !panel.hidden) {
      setPanelOpen(false);
    }
  });
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      emitReadIfVisible(state.activeConversationId);
    }
  });
  document.querySelectorAll('[data-support-trigger]').forEach((btn) => {
    btn.addEventListener('click', () => {
      openContextualConversation(payloadFromTrigger(btn));
    });
  });

  // Handle ?openSupport=1 auto-open after login redirect and clean URL
  const currentUrl = new URL(window.location.href);
  if (currentUrl.searchParams.get('openSupport') === '1') {
    const requestedCtx = currentUrl.searchParams.get('supportContext');
    currentUrl.searchParams.delete('openSupport');
    currentUrl.searchParams.delete('supportContext');
    const cleanPath = currentUrl.pathname + currentUrl.search + currentUrl.hash;
    window.history.replaceState({}, '', cleanPath);

    const matchingTrigger = requestedCtx
      ? document.querySelector(`[data-support-trigger][data-support-context="${CSS.escape(requestedCtx)}"]`)
      : null;
    if (matchingTrigger) {
      openContextualConversation(payloadFromTrigger(matchingTrigger));
    } else {
      setPanelOpen(true);
      ensureInitialized().catch((err) => {
        showConnBanner(err.message || 'Không khởi tạo được hỗ trợ trực tuyến', true);
      });
    }
  } else {
    ensureInitialized().catch(() => {
      // Silent background init failure; will retry on user click
    });
  }
})();
