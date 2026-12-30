(() => {
  'use strict';

  const GUEST_CART_KEY = 'agritrace_guest_cart_v1';
  const MAX_GUEST_ITEMS = 50;
  let csrfPromise = null;
  let toastTimer = null;

  const isAuth = () => document.body.dataset.authenticated === 'true';

  function formatVnd(amount) {
    const n = Number(amount || 0);
    return new Intl.NumberFormat('vi-VN').format(Math.round(n)) + 'đ';
  }

  function showToast(message, isError = false) {
    const el = document.getElementById('app-toast');
    if (!el) return;
    el.textContent = message;
    el.classList.toggle('error', isError);
    el.hidden = false;
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { el.hidden = true; }, 2800);
  }

  function escapeHtml(str) {
    return String(str ?? '')
      .replaceAll('&', '&amp;')
      .replaceAll('<', '&lt;')
      .replaceAll('>', '&gt;')
      .replaceAll('"', '&quot;')
      .replaceAll("'", '&#39;');
  }

  async function getCsrf() {
    if (!csrfPromise) {
      csrfPromise = fetch('/api/csrf', { credentials: 'same-origin' })
        .then((res) => {
          if (!res.ok) throw new Error('Không lấy được mã bảo mật CSRF');
          return res.json();
        })
        .catch((err) => {
          csrfPromise = null;
          throw err;
        });
    }
    return csrfPromise;
  }

  async function apiFetch(url, options = {}) {
    const method = (options.method || 'GET').toUpperCase();
    const headers = new Headers(options.headers || {});
    if (options.body && !headers.has('Content-Type')) {
      headers.set('Content-Type', 'application/json');
    }
    if (['POST', 'PUT', 'PATCH', 'DELETE'].includes(method)) {
      const csrf = await getCsrf();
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
    if (!res.ok) {
      const errMsg = payload?.message || `Lỗi yêu cầu (${res.status})`;
      const err = new Error(errMsg);
      err.status = res.status;
      err.code = payload?.code;
      err.payload = payload;
      throw err;
    }
    return payload;
  }

  // ---- Guest localStorage Cart ----
  function readGuestCart() {
    try {
      const raw = localStorage.getItem(GUEST_CART_KEY);
      if (!raw) return [];
      const arr = JSON.parse(raw);
      return Array.isArray(arr) ? arr.slice(0, MAX_GUEST_ITEMS) : [];
    } catch {
      return [];
    }
  }

  function writeGuestCart(items) {
    try {
      localStorage.setItem(GUEST_CART_KEY, JSON.stringify(items.slice(0, MAX_GUEST_ITEMS)));
    } catch {
      // Ignore quota errors
    }
  }

  function guestLineKey(item) {
    return item.saleType === 'FLASH_SALE'
      ? `FS:${item.skuId}:${item.flashSaleId}`
      : `REG:${item.skuId}`;
  }

  function addGuestItem(entry) {
    const items = readGuestCart();
    const key = guestLineKey(entry);
    const existing = items.find((i) => guestLineKey(i) === key);
    const qty = Math.max(1, Number(entry.qty || 1));
    if (existing) {
      const maxCap = Number(entry.maxQty || 999);
      existing.qty = Math.min(maxCap, Number(existing.qty || 0) + qty);
      existing.unitPriceSnapshotVnd = Number(entry.unitPriceSnapshotVnd || existing.unitPriceSnapshotVnd || 0);
      if (entry.productName) existing.productName = entry.productName;
      if (entry.variantName) existing.variantName = entry.variantName;
      if (entry.imageUrl) existing.imageUrl = entry.imageUrl;
      if (entry.unit) existing.unit = entry.unit;
      if (entry.productSlug) existing.productSlug = entry.productSlug;
      if (entry.deliveryGroup) existing.deliveryGroup = entry.deliveryGroup;
      if (entry.weightGrams) existing.weightGrams = Number(entry.weightGrams);
    } else {
      if (items.length >= MAX_GUEST_ITEMS) {
        throw new Error(`Giỏ hàng tạm tối đa ${MAX_GUEST_ITEMS} dòng sản phẩm`);
      }
      items.push({
        skuId: Number(entry.skuId),
        saleType: entry.saleType === 'FLASH_SALE' ? 'FLASH_SALE' : 'REGULAR',
        flashSaleId: entry.flashSaleId ? Number(entry.flashSaleId) : null,
        qty,
        unitPriceSnapshotVnd: Number(entry.unitPriceSnapshotVnd || 0),
        productName: entry.productName || 'Sản phẩm',
        variantName: entry.variantName || '',
        unit: entry.unit || '',
        imageUrl: entry.imageUrl || '/images/products/agri_rice_st25_1797776546878.jpg',
        productSlug: entry.productSlug || '',
        deliveryGroup: entry.deliveryGroup || 'STANDARD',
        weightGrams: Number(entry.weightGrams || 500)
      });
    }
    writeGuestCart(items);
    return items;
  }

  function updateBadges(count) {
    const badge = document.getElementById('header-cart-count');
    const drawerCount = document.getElementById('drawer-cart-count');
    const safeCount = Math.max(0, Number(count || 0));
    if (badge) {
      badge.textContent = safeCount > 99 ? '99+' : String(safeCount);
      badge.hidden = safeCount <= 0;
    }
    if (drawerCount) {
      drawerCount.textContent = `(${safeCount})`;
    }
  }

  async function autoMergeGuestCartIfNeeded() {
    if (!isAuth()) return;
    const guestItems = readGuestCart();
    if (!guestItems.length) return;
    const payload = guestItems.slice(0, MAX_GUEST_ITEMS).map((item) => ({
      skuId: Number(item.skuId),
      saleType: item.saleType === 'FLASH_SALE' ? 'FLASH_SALE' : 'REGULAR',
      flashSaleId: item.flashSaleId ? Number(item.flashSaleId) : null,
      qty: Math.max(1, Number(item.qty || 1)),
      unitPriceSnapshotVnd: Number(item.unitPriceSnapshotVnd || 0)
    }));
    try {
      await apiFetch('/api/cart/sync/merge', {
        method: 'POST',
        body: JSON.stringify(payload)
      });
      localStorage.removeItem(GUEST_CART_KEY);
      showToast('Đã đồng bộ giỏ hàng tạm vào tài khoản');
    } catch (err) {
      // Leave guest cart intact only if unexpected server failure
      console.warn('Auto-merge cart failed:', err.message);
    }
  }

  async function fetchCurrentCart() {
    if (isAuth()) {
      const res = await apiFetch('/api/cart');
      return res.data;
    }
    const items = readGuestCart();
    let subtotal = 0;
    let totalQty = 0;
    let weight = 0;
    let containsFresh = false;
    const lines = items.map((i, idx) => {
      const price = Number(i.unitPriceSnapshotVnd || 0);
      const qty = Math.max(1, Number(i.qty || 1));
      subtotal += price * qty;
      totalQty += qty;
      weight += Number(i.weightGrams || 500) * qty;
      if (i.deliveryGroup === 'FRESH') containsFresh = true;
      return {
        id: idx,
        lineKey: guestLineKey(i),
        skuId: i.skuId,
        productName: i.productName,
        productSlug: i.productSlug,
        variantName: i.variantName,
        unit: i.unit,
        primaryImageUrl: i.imageUrl,
        deliveryGroup: i.deliveryGroup,
        saleType: i.saleType,
        flashSaleId: i.flashSaleId,
        quantity: qty,
        selected: true,
        unitPriceSnapshotVnd: price,
        liveUnitPriceVnd: price,
        lineTotalVnd: price * qty,
        status: 'OK',
        selectable: true,
        isGuest: true
      };
    });
    return {
      items: lines,
      totalItems: lines.length,
      totalQuantity: totalQty,
      selectedCount: lines.length,
      subtotalVnd: subtotal,
      totalWeightGrams: weight,
      containsFresh,
      hasExceptions: false
    };
  }

  function renderCartDrawer(cart) {
    const body = document.getElementById('cart-drawer-body');
    const subtotalEl = document.getElementById('drawer-cart-subtotal');
    if (!body || !subtotalEl) return;
    updateBadges(cart?.totalQuantity || 0);
    subtotalEl.textContent = formatVnd(cart?.subtotalVnd || 0);

    const lines = cart?.items || [];
    if (!lines.length) {
      body.innerHTML = `
        <div class="empty-state">
          <p class="fw-bold" style="margin:0">Giỏ hàng đang trống</p>
          <p class="text-sm text-soft mt-2">Chọn vài món nông sản tươi sạch cho gian bếp của bạn nhé.</p>
          <a href="/san-pham" class="btn btn-primary btn-sm mt-3">Khám phá sản phẩm</a>
        </div>`;
      return;
    }

    body.innerHTML = lines.map((line) => {
      const img = escapeHtml(line.primaryImageUrl || '/images/products/agri_rice_st25_1797776546878.jpg');
      const isFlash = line.saleType === 'FLASH_SALE';
      const badge = isFlash ? '<span class="badge badge-flash">Flash Sale</span>' : '';
      const exc = line.status && line.status !== 'OK'
        ? `<div class="text-xs text-danger mt-1 fw-bold">${escapeHtml(line.statusMessage || line.status)}</div>`
        : '';
      return `
        <div class="cart-line" style="grid-template-columns:64px 1fr;gap:12px">
          <img class="cart-line-img" style="width:64px;height:64px" src="${img}" alt="" />
          <div class="min-w-0">
            <div class="flex items-center justify-between gap-2">
              <strong class="text-sm break-word">${escapeHtml(line.productName)}</strong>
              <button type="button" class="icon-btn" style="width:30px;height:30px" data-drawer-remove="${escapeHtml(line.isGuest ? line.lineKey : line.id)}" data-is-guest="${line.isGuest ? '1' : '0'}" aria-label="Xóa">×</button>
            </div>
            <div class="text-xs text-soft">${escapeHtml(line.variantName || '')} ${line.unit ? '· ' + escapeHtml(line.unit) : ''} ${badge}</div>
            ${exc}
            <div class="flex items-center justify-between mt-2">
              <span class="text-xs fw-bold">SL: ${line.quantity}</span>
              <strong class="text-sm" style="color:${isFlash ? '#c9682e' : '#26795c'}">${formatVnd(line.lineTotalVnd)}</strong>
            </div>
          </div>
        </div>`;
    }).join('');

    body.querySelectorAll('[data-drawer-remove]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const id = btn.dataset.drawerRemove;
        const guest = btn.dataset.isGuest === '1';
        try {
          if (guest) {
            const next = readGuestCart().filter((item) => guestLineKey(item) !== id);
            writeGuestCart(next);
          } else {
            await apiFetch(`/api/cart/items/${id}`, { method: 'DELETE' });
          }
          const updated = await fetchCurrentCart();
          renderCartDrawer(updated);
          if (document.getElementById('cart-page-root')) {
            renderCartPage(updated);
          }
        } catch (err) {
          showToast(err.message, true);
        }
      });
    });
  }

  async function addToCartGlobal(entry) {
    if (isAuth()) {
      const res = await apiFetch('/api/cart/items', {
        method: 'POST',
        body: JSON.stringify({
          skuId: Number(entry.skuId),
          saleType: entry.saleType === 'FLASH_SALE' ? 'FLASH_SALE' : 'REGULAR',
          flashSaleId: entry.flashSaleId ? Number(entry.flashSaleId) : null,
          qty: Math.max(1, Number(entry.qty || 1))
        })
      });
      renderCartDrawer(res.data);
      return res.data;
    } else {
      addGuestItem(entry);
      const cart = await fetchCurrentCart();
      renderCartDrawer(cart);
      return cart;
    }
  }

  // ---- Mobile menu & Cart drawer controls ----
  function initShell() {
    const mobileDialog = document.getElementById('mobile-menu-dialog');
    const openMenu = document.getElementById('open-mobile-menu');
    const closeMenu = document.getElementById('close-mobile-menu');
    if (mobileDialog && openMenu) {
      openMenu.addEventListener('click', () => mobileDialog.showModal());
      closeMenu?.addEventListener('click', () => mobileDialog.close());
      mobileDialog.addEventListener('click', (e) => {
        if (e.target === mobileDialog) mobileDialog.close();
      });
    }

    const drawerBackdrop = document.getElementById('cart-drawer-backdrop');
    const openCart = document.getElementById('open-cart-drawer');
    const closeCart = document.getElementById('close-cart-drawer');
    if (drawerBackdrop && openCart) {
      openCart.addEventListener('click', async () => {
        drawerBackdrop.hidden = false;
        try {
          const cart = await fetchCurrentCart();
          renderCartDrawer(cart);
        } catch (err) {
          showToast(err.message, true);
        }
      });
      closeCart?.addEventListener('click', () => { drawerBackdrop.hidden = true; });
      drawerBackdrop.addEventListener('click', (e) => {
        if (e.target === drawerBackdrop) drawerBackdrop.hidden = true;
      });
    }

    // Password reveal buttons
    document.querySelectorAll('[data-toggle-password]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const input = document.getElementById(btn.dataset.togglePassword);
        if (!input) return;
        const showing = input.type === 'text';
        input.type = showing ? 'password' : 'text';
        btn.textContent = showing ? 'Hiện' : 'Ẩn';
        btn.setAttribute('aria-label', showing ? 'Hiện mật khẩu' : 'Ẩn mật khẩu');
      });
    });

    // Quick add-to-cart buttons on cards
    document.querySelectorAll('[data-quick-add]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        btn.disabled = true;
        try {
          await addToCartGlobal({
            skuId: btn.dataset.skuId,
            saleType: btn.dataset.saleType || 'REGULAR',
            flashSaleId: btn.dataset.flashSaleId || null,
            qty: Number(btn.dataset.qty || 1),
            unitPriceSnapshotVnd: Number(btn.dataset.price || 0),
            productName: btn.dataset.productName,
            variantName: btn.dataset.variantName,
            unit: btn.dataset.unit,
            imageUrl: btn.dataset.imageUrl,
            productSlug: btn.dataset.productSlug,
            deliveryGroup: btn.dataset.deliveryGroup,
            weightGrams: btn.dataset.weightGrams
          });
          showToast('Đã thêm sản phẩm vào giỏ hàng');
        } catch (err) {
          showToast(err.message, true);
        } finally {
          btn.disabled = false;
        }
      });
    });
  }

  // ---- Product Detail Page SKU Switcher ----
  async function initProductDetail() {
    const root = document.getElementById('pdp-root');
    if (!root) return;
    const productId = root.dataset.productId;
    const mainImg = document.getElementById('pdp-main-image');
    document.querySelectorAll('.pdp-thumb').forEach((thumb) => {
      thumb.addEventListener('click', () => {
        document.querySelectorAll('.pdp-thumb').forEach((t) => t.classList.remove('active'));
        thumb.classList.add('active');
        if (mainImg && thumb.dataset.src) mainImg.src = thumb.dataset.src;
      });
    });

    let availability = null;
    try {
      const res = await fetch(`/api/products/${productId}/availability`, { credentials: 'same-origin' });
      if (res.ok) {
        const json = await res.json();
        availability = json.data;
      }
    } catch {
      availability = null;
    }

    const offerContainer = document.getElementById('pdp-offer-container');
    const pills = Array.from(document.querySelectorAll('.sku-pill'));
    if (!offerContainer || !pills.length) return;

    function renderOfferForSku(skuId) {
      const pill = pills.find((p) => p.dataset.skuId === String(skuId)) || pills[0];
      pills.forEach((p) => p.classList.toggle('active', p === pill));

      const skuData = availability?.skus?.find((s) => String(s.skuId) === String(pill.dataset.skuId));
      const regAvail = skuData ? Number(skuData.regularAvailable || 0) : Number(pill.dataset.regularAvailable || 0);
      const regPrice = skuData ? Number(skuData.priceVnd || 0) : Number(pill.dataset.priceVnd || 0);
      const comparePrice = pill.dataset.comparePrice ? Number(pill.dataset.comparePrice) : null;
      const flashList = skuData?.flashSales || [];
      const unit = pill.dataset.unit || 'gói';

      let html = `
        <div class="offer-card">
          <div class="flex items-center justify-between gap-2 flex-wrap">
            <span class="badge badge-safe">Hàng thường (Tươi mới)</span>
            <span class="text-xs fw-bold text-soft">SKU: ${escapeHtml(pill.dataset.skuCode || '')}</span>
          </div>
          <div class="mt-3 flex items-center gap-2 flex-wrap">
            <span style="font-size:24px;font-weight:800;color:#174b3b">${formatVnd(regPrice)}</span>
            ${comparePrice && comparePrice > regPrice ? `<span class="price-old">${formatVnd(comparePrice)}</span>` : ''}
            <span class="text-sm text-soft">/ ${escapeHtml(unit)}</span>
          </div>
          <p class="text-sm mt-2" style="margin-bottom:12px;color:${regAvail > 0 ? '#276b54' : '#a13932'}">
            ${regAvail > 0 ? `Còn có thể chọn thêm: <strong>${regAvail}</strong> ${escapeHtml(unit)}` : 'Tạm hết hàng'}
          </p>
          <div class="flex items-center gap-3 flex-wrap">
            <div class="qty-stepper">
              <button type="button" data-step="-1" aria-label="Giảm">−</button>
              <input type="number" id="reg-qty-input" value="1" min="1" max="${Math.max(1, regAvail)}" aria-label="Số lượng" />
              <button type="button" data-step="1" aria-label="Tăng">+</button>
            </div>
            <button type="button" class="btn btn-primary" id="btn-add-regular" ${regAvail <= 0 ? 'disabled' : ''}>
              ${regAvail > 0 ? 'Thêm vào giỏ hàng' : 'Tạm hết hàng'}
            </button>
          </div>
        </div>`;

      for (const fs of flashList) {
        const canSelectMore = Math.max(0, Number(fs.selectableMore ?? fs.saleAvailable ?? 0));
        html += `
          <div class="offer-card flash">
            <div class="flex items-center justify-between gap-2 flex-wrap">
              <span class="badge badge-flash">Flash Sale cận hạn −${fs.discountPercent}%</span>
              <span class="text-xs fw-bold" style="color:#8f5611">Tối đa ${fs.maxQtyPerUser} / khách</span>
            </div>
            <p class="fw-bold mt-2" style="margin-bottom:4px">${escapeHtml(fs.title)}</p>
            <div class="flex items-center gap-2 flex-wrap">
              <span style="font-size:24px;font-weight:800;color:#c9682e">${formatVnd(fs.salePriceVnd)}</span>
              <span class="price-old">${formatVnd(regPrice)}</span>
              <span class="text-sm text-soft">/ ${escapeHtml(unit)}</span>
            </div>
            <p class="text-sm mt-2" style="margin-bottom:6px;color:#8f5611">
              Lô <strong class="code-mono">${escapeHtml(fs.batchCode)}</strong> · HSD: <strong>${escapeHtml(fs.expiryDate)}</strong>
            </p>
            <p class="text-sm" style="margin:0 0 12px;color:${canSelectMore > 0 ? '#8f5611' : '#a13932'}">
              ${canSelectMore > 0 ? `Còn có thể chọn thêm: <strong>${canSelectMore}</strong> ${escapeHtml(unit)}` : 'Đã hết suất hoặc đạt giới hạn mua'}
            </p>
            <div class="flex items-center gap-3 flex-wrap">
              <div class="qty-stepper">
                <button type="button" data-fs-step="-1" data-fs-id="${fs.campaignId}" aria-label="Giảm">−</button>
                <input type="number" id="fs-qty-${fs.campaignId}" value="1" min="1" max="${Math.max(1, canSelectMore)}" aria-label="Số lượng Flash Sale" />
                <button type="button" data-fs-step="1" data-fs-id="${fs.campaignId}" aria-label="Tăng">+</button>
              </div>
              <button type="button" class="btn btn-peach" data-add-flash="${fs.campaignId}" data-fs-price="${fs.salePriceVnd}" data-fs-max="${canSelectMore}" ${canSelectMore <= 0 ? 'disabled' : ''}>
                Mua Flash Sale
              </button>
            </div>
          </div>`;
      }

      offerContainer.innerHTML = html;

      // Wire regular qty stepper
      const regInput = document.getElementById('reg-qty-input');
      offerContainer.querySelectorAll('[data-step]').forEach((b) => {
        b.addEventListener('click', () => {
          if (!regInput) return;
          const next = Number(regInput.value || 1) + Number(b.dataset.step);
          regInput.value = String(Math.min(Math.max(1, regAvail), Math.max(1, next)));
        });
      });

      document.getElementById('btn-add-regular')?.addEventListener('click', async (e) => {
        const btn = e.currentTarget;
        btn.disabled = true;
        try {
          await addToCartGlobal({
            skuId: pill.dataset.skuId,
            saleType: 'REGULAR',
            qty: Math.max(1, Number(regInput?.value || 1)),
            unitPriceSnapshotVnd: regPrice,
            maxQty: regAvail,
            productName: root.dataset.productName,
            variantName: pill.dataset.variantName,
            unit,
            imageUrl: root.dataset.productImage,
            productSlug: root.dataset.productSlug,
            deliveryGroup: root.dataset.deliveryGroup,
            weightGrams: pill.dataset.weightGrams
          });
          showToast('Đã thêm sản phẩm vào giỏ hàng');
        } catch (err) {
          showToast(err.message, true);
        } finally {
          btn.disabled = regAvail <= 0;
        }
      });

      // Wire flash sale steppers & add buttons
      offerContainer.querySelectorAll('[data-fs-step]').forEach((b) => {
        b.addEventListener('click', () => {
          const inp = document.getElementById(`fs-qty-${b.dataset.fsId}`);
          if (!inp) return;
          const next = Number(inp.value || 1) + Number(b.dataset.fsStep);
          inp.value = String(Math.min(Number(inp.max || 1), Math.max(1, next)));
        });
      });

      offerContainer.querySelectorAll('[data-add-flash]').forEach((btn) => {
        btn.addEventListener('click', async () => {
          const fsId = btn.dataset.addFlash;
          const inp = document.getElementById(`fs-qty-${fsId}`);
          btn.disabled = true;
          try {
            await addToCartGlobal({
              skuId: pill.dataset.skuId,
              saleType: 'FLASH_SALE',
              flashSaleId: fsId,
              qty: Math.max(1, Number(inp?.value || 1)),
              unitPriceSnapshotVnd: Number(btn.dataset.fsPrice || 0),
              maxQty: Number(btn.dataset.fsMax || 1),
              productName: root.dataset.productName,
              variantName: pill.dataset.variantName,
              unit,
              imageUrl: root.dataset.productImage,
              productSlug: root.dataset.productSlug,
              deliveryGroup: root.dataset.deliveryGroup,
              weightGrams: pill.dataset.weightGrams
            });
            showToast('Đã thêm suất Flash Sale vào giỏ hàng');
          } catch (err) {
            showToast(err.message, true);
          } finally {
            btn.disabled = Number(btn.dataset.fsMax || 0) <= 0;
          }
        });
      });
    }

    pills.forEach((pill) => {
      pill.addEventListener('click', () => renderOfferForSku(pill.dataset.skuId));
    });
    renderOfferForSku(pills[0].dataset.skuId);
  }

  // ---- Cart Page ----
  function renderCartPage(cart) {
    const root = document.getElementById('cart-page-root');
    if (!root) return;
    updateBadges(cart?.totalQuantity || 0);

    const lines = cart?.items || [];
    if (!lines.length) {
      root.innerHTML = `
        <div class="empty-state">
          <p class="fw-extra" style="font-size:18px;margin:0">Giỏ hàng của bạn đang trống</p>
          <p class="text-sm text-soft mt-2">Hãy chọn thêm rau củ, trái cây tươi ngon hoặc các suất Flash Sale cận hạn.</p>
          <div class="flex justify-between gap-2 mt-4" style="justify-content:center;flex-wrap:wrap">
            <a href="/san-pham" class="btn btn-primary">Khám phá sản phẩm</a>
            <a href="/flash-sale" class="btn btn-outline">Xem Flash Sale</a>
          </div>
        </div>`;
      return;
    }

    const linesHtml = lines.map((line) => {
      const hasExc = line.status && line.status !== 'OK';
      const isFlash = line.saleType === 'FLASH_SALE';
      const img = escapeHtml(line.primaryImageUrl || '/images/products/agri_rice_st25_1797776546878.jpg');
      const selectDisabled = !line.isGuest && !line.selectable ? 'disabled' : '';
      const ackBtn = !line.isGuest && line.status === 'PRICE_CHANGED'
        ? `<button type="button" class="btn btn-sm btn-outline mt-2" data-cart-ack="${line.id}">Chấp nhận giá mới (${formatVnd(line.liveUnitPriceVnd)})</button>`
        : '';
      return `
        <div class="cart-line ${hasExc ? 'has-exception' : ''}">
          <input type="checkbox" ${line.selected ? 'checked' : ''} ${selectDisabled}
                 data-cart-select="${line.id}" aria-label="Chọn ${escapeHtml(line.productName)}"
                 style="width:18px;height:18px;margin-top:6px;accent-color:#174b3b" ${line.isGuest ? 'disabled' : ''} />
          <img class="cart-line-img" src="${img}" alt="${escapeHtml(line.productName)}" />
          <div class="min-w-0">
            <div class="flex items-start justify-between gap-2 flex-wrap">
              <div>
                <a href="/san-pham/${escapeHtml(line.productSlug || '')}" class="fw-extra" style="font-size:15px">${escapeHtml(line.productName)}</a>
                <div class="text-xs text-soft mt-1">
                  ${escapeHtml(line.variantName || '')} ${line.unit ? '· ' + escapeHtml(line.unit) : ''}
                  ${isFlash ? '<span class="badge badge-flash">Flash Sale</span>' : '<span class="badge badge-safe">Hàng thường</span>'}
                  ${line.deliveryGroup === 'FRESH' ? '<span class="badge badge-info">Tươi sống (FRESH)</span>' : ''}
                </div>
              </div>
              <button type="button" class="btn btn-sm btn-danger-outline" data-cart-remove="${escapeHtml(line.isGuest ? line.lineKey : line.id)}" data-is-guest="${line.isGuest ? '1' : '0'}">Xóa</button>
            </div>
            ${hasExc ? `<div class="alert alert-warning mt-2" style="padding:8px 12px;font-size:13px">${escapeHtml(line.statusMessage || line.status)}</div>` : ''}
            ${ackBtn}
            <div class="flex items-center justify-between gap-3 flex-wrap mt-3">
              <div class="qty-stepper">
                <button type="button" data-cart-qty="-1" data-item-id="${escapeHtml(line.isGuest ? line.lineKey : line.id)}" data-cur="${line.quantity}" data-is-guest="${line.isGuest ? '1' : '0'}">−</button>
                <span>${line.quantity}</span>
                <button type="button" data-cart-qty="1" data-item-id="${escapeHtml(line.isGuest ? line.lineKey : line.id)}" data-cur="${line.quantity}" data-is-guest="${line.isGuest ? '1' : '0'}">+</button>
              </div>
              <div style="text-align:right">
                <div class="text-xs text-soft">${formatVnd(line.liveUnitPriceVnd)} / ${escapeHtml(line.unit || 'sp')}</div>
                <strong style="font-size:16px;color:${isFlash ? '#c9682e' : '#174b3b'}">${formatVnd(line.lineTotalVnd)}</strong>
              </div>
            </div>
          </div>
        </div>`;
    }).join('');

    const guestNote = !isAuth()
      ? `<div class="alert alert-info mb-3" style="font-size:13px">Bạn đang dùng giỏ hàng tạm. Vui lòng <a href="/dang-nhap" style="text-decoration:underline;font-weight:700">đăng nhập</a> để đồng bộ và đặt hàng.</div>`
      : '';
    const excNote = cart.hasExceptions
      ? `<div class="alert alert-warning mb-3" style="font-size:13px">Một số sản phẩm có thay đổi giá hoặc tồn kho nên tạm bỏ chọn. Vui lòng kiểm tra trước khi thanh toán.</div>`
      : '';

    root.innerHTML = `
      <div class="two-col-layout">
        <div class="card">${guestNote}${excNote}${linesHtml}</div>
        <aside class="card">
          <h2 style="margin:0 0 12px;font-size:19px;font-weight:800">Tóm tắt giỏ hàng</h2>
          <div class="summary-row"><span>Số dòng đã chọn</span><strong>${cart.selectedCount} / ${cart.totalItems}</strong></div>
          <div class="summary-row"><span>Tổng khối lượng</span><strong>${(cart.totalWeightGrams / 1000).toFixed(2)} kg</strong></div>
          <div class="summary-row"><span>Nhóm hàng tươi sống (FRESH)</span><strong>${cart.containsFresh ? 'Có' : 'Không'}</strong></div>
          <div class="summary-row total"><span>Tạm tính</span><span style="color:#174b3b">${formatVnd(cart.subtotalVnd)}</span></div>
          <a href="/thanh-toan" class="btn btn-primary btn-block mt-4 ${cart.selectedCount <= 0 ? 'disabled' : ''}" ${cart.selectedCount <= 0 ? 'aria-disabled="true" onclick="return false;"' : ''}>Tiến hành thanh toán</a>
          <a href="/san-pham" class="btn btn-outline btn-block mt-2">Tiếp tục mua sắm</a>
        </aside>
      </div>`;

    root.querySelectorAll('[data-cart-qty]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const delta = Number(btn.dataset.cartQty);
        const cur = Number(btn.dataset.cur);
        const next = cur + delta;
        const id = btn.dataset.itemId;
        const guest = btn.dataset.isGuest === '1';
        if (next < 1) return;
        try {
          if (guest) {
            const list = readGuestCart();
            const found = list.find((i) => guestLineKey(i) === id);
            if (found) found.qty = next;
            writeGuestCart(list);
            const updated = await fetchCurrentCart();
            renderCartPage(updated);
            renderCartDrawer(updated);
          } else {
            const res = await apiFetch(`/api/cart/items/${id}`, {
              method: 'PATCH',
              body: JSON.stringify({ qty: next })
            });
            renderCartPage(res.data);
            renderCartDrawer(res.data);
          }
        } catch (err) {
          showToast(err.message, true);
        }
      });
    });

    root.querySelectorAll('[data-cart-remove]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const id = btn.dataset.cartRemove;
        const guest = btn.dataset.isGuest === '1';
        try {
          if (guest) {
            writeGuestCart(readGuestCart().filter((i) => guestLineKey(i) !== id));
            const updated = await fetchCurrentCart();
            renderCartPage(updated);
            renderCartDrawer(updated);
          } else {
            const res = await apiFetch(`/api/cart/items/${id}`, { method: 'DELETE' });
            renderCartPage(res.data);
            renderCartDrawer(res.data);
          }
        } catch (err) {
          showToast(err.message, true);
        }
      });
    });

    root.querySelectorAll('[data-cart-select]').forEach((cb) => {
      cb.addEventListener('change', async () => {
        try {
          const res = await apiFetch(`/api/cart/items/${cb.dataset.cartSelect}/select`, {
            method: 'PATCH',
            body: JSON.stringify({ selected: cb.checked })
          });
          renderCartPage(res.data);
        } catch (err) {
          showToast(err.message, true);
          const refreshed = await fetchCurrentCart();
          renderCartPage(refreshed);
        }
      });
    });

    root.querySelectorAll('[data-cart-ack]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        try {
          const res = await apiFetch(`/api/cart/items/${btn.dataset.cartAck}/acknowledge-price`, {
            method: 'POST'
          });
          renderCartPage(res.data);
          showToast('Đã xác nhận giá mới');
        } catch (err) {
          showToast(err.message, true);
        }
      });
    });
  }

  async function initCartPage() {
    if (!document.getElementById('cart-page-root')) return;
    try {
      const cart = await fetchCurrentCart();
      renderCartPage(cart);
    } catch (err) {
      showToast(err.message, true);
    }
  }

  // ---- Checkout Page ----
  async function initCheckoutPage() {
    const form = document.getElementById('checkout-form');
    if (!form) return;

    const addressInput = document.getElementById('co-address');
    const nameInput = document.getElementById('co-name');
    const phoneInput = document.getElementById('co-phone');
    const shipFeeEl = document.getElementById('co-shipping-fee');
    const totalEl = document.getElementById('co-total');
    const etaBox = document.getElementById('co-eta-box');
    const errBox = document.getElementById('co-error-box');
    const submitBtn = document.getElementById('co-submit-btn');
    const addressBlock = document.getElementById('co-address-fields');
    const pickupInfo = document.getElementById('co-pickup-info');
    const distanceTextEl = document.getElementById('co-distance-text');
    const pinnedCoordsEl = document.getElementById('co-pinned-coords');
    const resolvedRegionEl = document.getElementById('co-resolved-region');
    const freshZonePill = document.getElementById('co-fresh-zone-pill');
    const mapCanvas = document.getElementById('co-map-canvas');
    const suggestionsBox = document.getElementById('co-address-suggestions');
    const geolocateBtn = document.getElementById('co-geolocate-btn');

    const subtotal = Number(form.dataset.subtotal || 0);
    const weightGrams = Number(form.dataset.weight || 0);
    const containsFresh = form.dataset.containsFresh === 'true';

    // Stable idempotency key per checkout page view
    const idemInput = document.getElementById('co-idempotency-key');
    if (idemInput && !idemInput.value) {
      idemInput.value = (crypto.randomUUID ? crypto.randomUUID() : `idem-${Date.now()}-${Math.random().toString(16).slice(2)}`);
    }

    let checkoutMap = null;
    let mapLayers = null;
    let pinnedLat = null;
    let pinnedLng = null;
    let searchDebounceTimer = null;
    let resolvedLoc = {
      provinceId: null,
      provinceName: null,
      districtId: null,
      districtName: null,
      wardCode: null,
      wardName: null
    };

    function applyResolvedLocation(loc) {
      resolvedLoc = {
        provinceId: loc?.provinceId ?? null,
        provinceName: loc?.provinceName ?? null,
        districtId: loc?.districtId ?? null,
        districtName: loc?.districtName ?? null,
        wardCode: loc?.wardCode ?? null,
        wardName: loc?.wardName ?? null
      };
      if (resolvedRegionEl) {
        const parts = [resolvedLoc.wardName, resolvedLoc.districtName, resolvedLoc.provinceName].filter(Boolean);
        if (parts.length) {
          resolvedRegionEl.textContent = parts.join(' · ');
          resolvedRegionEl.hidden = false;
        } else {
          resolvedRegionEl.hidden = true;
        }
      }
    }

    function updatePinnedCoordsText() {
      if (!pinnedCoordsEl) return;
      if (pinnedLat != null && pinnedLng != null) {
        pinnedCoordsEl.textContent = `Ghim bản đồ: ${pinnedLat.toFixed(5)}, ${pinnedLng.toFixed(5)} (kéo ghim hoặc chấm điểm khác để chỉnh)`;
        pinnedCoordsEl.hidden = false;
      } else {
        pinnedCoordsEl.hidden = true;
      }
    }

    function hideSuggestions() {
      if (suggestionsBox) {
        suggestionsBox.hidden = true;
        suggestionsBox.innerHTML = '';
      }
    }

    async function handleMapPinAt(lat, lng, shouldReverseGeocode) {
      pinnedLat = Number(lat);
      pinnedLng = Number(lng);
      updatePinnedCoordsText();
      if (shouldReverseGeocode) {
        try {
          const res = await fetch(`/api/shipping/geocode/reverse?lat=${encodeURIComponent(pinnedLat)}&lng=${encodeURIComponent(pinnedLng)}`, { credentials: 'same-origin' });
          const json = await res.json();
          if (json?.data) {
            applyResolvedLocation(json.data);
            if (json.data.shortAddress && addressInput) {
              addressInput.value = json.data.shortAddress;
              addressInput.classList.remove('is-invalid');
            }
          }
        } catch (err) {
          console.warn('Reverse geocode failed:', err);
        }
      }
      await refreshQuote();
    }

    function ensureLeafletLoaded() {
      if (window.L) return Promise.resolve(window.L);
      return new Promise((resolve) => {
        if (!document.querySelector('link[data-leaflet-css]')) {
          const link = document.createElement('link');
          link.rel = 'stylesheet';
          link.href = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.css';
          link.setAttribute('data-leaflet-css', '1');
          document.head.appendChild(link);
        }
        const script = document.createElement('script');
        script.src = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js';
        script.onload = () => resolve(window.L || null);
        script.onerror = () => resolve(null);
        document.head.appendChild(script);
      });
    }

    async function renderCheckoutMap(dist) {
      if (!mapCanvas || !dist) return;
      const L = await ensureLeafletLoaded();
      if (!L) {
        mapCanvas.innerHTML = `<div class="text-xs text-soft" style="padding:16px">Khoảng cách ước tính: <strong>${dist.distanceKm} km</strong> (~${dist.durationMinutes} phút).</div>`;
        return;
      }
      if (!checkoutMap) {
        checkoutMap = L.map(mapCanvas, { scrollWheelZoom: false }).setView([dist.originLat, dist.originLng], 12);
        L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
          attribution: '&copy; OpenStreetMap'
        }).addTo(checkoutMap);
        mapLayers = L.layerGroup().addTo(checkoutMap);
        checkoutMap.on('click', (ev) => {
          handleMapPinAt(ev.latlng.lat, ev.latlng.lng, true);
        });
      }
      mapLayers.clearLayers();

      const origin = [dist.originLat, dist.originLng];
      const dest = [dist.destLat, dist.destLng];

      L.circle(origin, {
        radius: (dist.freshRadiusKm || 15) * 1000,
        color: '#1f6f54',
        fillColor: '#22c55e',
        fillOpacity: 0.08,
        weight: 1.5,
        dashArray: '5,5'
      }).addTo(mapLayers);

      L.marker(origin).addTo(mapLayers).bindPopup(`<strong>${escapeHtml(dist.warehouseName || 'Kho trung tâm AgriTrace')}</strong>`);

      if (Math.abs(dist.destLat - dist.originLat) > 0.0005 || Math.abs(dist.destLng - dist.originLng) > 0.0005) {
        const destMarker = L.marker(dest, { draggable: true }).addTo(mapLayers)
          .bindPopup(`<strong>Điểm giao (kéo để chỉnh):</strong><br/>${escapeHtml(dist.destinationLabel || 'Địa chỉ nhận hàng')}`);
        destMarker.on('dragend', () => {
          const pos = destMarker.getLatLng();
          handleMapPinAt(pos.lat, pos.lng, true);
        });
        L.polyline([origin, dest], { color: '#174b3b', weight: 3, dashArray: '6,6' }).addTo(mapLayers);
        checkoutMap.fitBounds([origin, dest], { padding: [26, 26], maxZoom: 15 });
      } else {
        checkoutMap.setView(origin, 12);
      }
      setTimeout(() => checkoutMap && checkoutMap.invalidateSize(), 60);
    }

    async function refreshDistance() {
      const mode = selectedDeliveryMode();
      if (mode === 'WAREHOUSE_PICKUP') return;
      try {
        const res = await apiFetch('/api/shipping/distance', {
          method: 'POST',
          body: JSON.stringify({
            provinceId: resolvedLoc.provinceId,
            provinceName: resolvedLoc.provinceName,
            districtId: resolvedLoc.districtId,
            districtName: resolvedLoc.districtName,
            wardName: resolvedLoc.wardName,
            addressLine: addressInput ? addressInput.value.trim() : null,
            destLat: pinnedLat,
            destLng: pinnedLng
          })
        });
        const dist = res.data;
        if (!dist) return;
        const sourceLabel = dist.source === 'google_maps_api'
          ? 'Google Maps API'
          : (dist.source === 'map_pin' ? 'Ghim bản đồ chính xác' : 'Bản đồ vùng giao AgriTrace');
        if (resolvedLoc.districtId || pinnedLat != null) {
          distanceTextEl.innerHTML = `Khoảng cách: <strong>${dist.distanceKm} km</strong> · Thời gian dự kiến: <strong>~${dist.durationMinutes} phút</strong> <span class="text-soft">(${sourceLabel})</span>`;
          if (freshZonePill) {
            freshZonePill.hidden = false;
            freshZonePill.className = `fresh-zone-pill ${dist.withinFreshZone ? 'is-in' : 'is-out'}`;
            if (dist.withinFreshZone) {
              freshZonePill.textContent = dist.distanceKm <= dist.freshRadiusKm
                ? `Trong vùng tươi sống (≤ ${dist.freshRadiusKm} km)`
                : 'Trong vùng tươi sống (Nội thành TP.HCM)';
            } else {
              freshZonePill.textContent = `Ngoài vùng tươi sống (> ${dist.freshRadiusKm} km)`;
            }
          }
        } else {
          distanceTextEl.textContent = 'Nhập địa chỉ hoặc chấm trên bản đồ để tính khoảng cách từ Kho trung tâm AgriTrace TP.HCM.';
          if (freshZonePill) freshZonePill.hidden = true;
        }
        renderCheckoutMap(dist);
      } catch (err) {
        console.warn('Distance estimate failed:', err);
      }
    }

    function selectedDeliveryMode() {
      return form.querySelector('input[name="deliveryMode"]:checked')?.value || 'WAREHOUSE_PICKUP';
    }

    function selectedPaymentMethod() {
      return form.querySelector('input[name="paymentMethod"]:checked')?.value || 'COD';
    }

    function updateSubmitButtonLabel() {
      if (!submitBtn || submitBtn.disabled) return;
      submitBtn.textContent = selectedPaymentMethod() === 'VNPAY'
        ? 'Thanh toán qua VNPay'
        : 'Đặt hàng ngay (COD)';
    }

    async function refreshQuote() {
      const mode = selectedDeliveryMode();
      const isPickup = mode === 'WAREHOUSE_PICKUP';
      addressBlock.style.display = isPickup ? 'none' : 'block';
      if (pickupInfo) pickupInfo.hidden = !isPickup;
      errBox.hidden = true;
      etaBox.hidden = true;

      const districtId = resolvedLoc.districtId ? Number(resolvedLoc.districtId) : 0;
      const wardCode = resolvedLoc.wardCode || '';

      if (!isPickup) {
        refreshDistance();
      }

      if (!isPickup && !districtId) {
        shipFeeEl.textContent = 'Nhập địa chỉ / chấm bản đồ';
        totalEl.textContent = formatVnd(subtotal);
        return;
      }

      try {
        const res = await apiFetch('/api/shipping/quote', {
          method: 'POST',
          body: JSON.stringify({
            districtId,
            wardCode,
            totalWeightGrams: weightGrams,
            subtotalVnd: subtotal,
            containsFresh,
            deliveryMode: mode
          })
        });
        const quote = res.data;
        shipFeeEl.textContent = quote.freeShipApplied ? '0đ (Miễn phí)' : formatVnd(quote.feeVnd);
        totalEl.textContent = formatVnd(subtotal + Number(quote.feeVnd || 0));
        etaBox.innerHTML = `<div><strong>${escapeHtml(quote.carrierLabel)}</strong><br/>${escapeHtml(quote.note)} Dự kiến giao (UTC+7): <strong>${escapeHtml((quote.expectedDeliveryUtc7 || '').replace('T', ' ').slice(0, 16))}</strong></div>`;
        etaBox.hidden = false;
      } catch (err) {
        shipFeeEl.textContent = 'Chưa hợp lệ';
        totalEl.textContent = formatVnd(subtotal);
        errBox.textContent = err.message;
        errBox.hidden = false;
      }
    }

    function clearInvalidHighlights() {
      [nameInput, phoneInput, addressInput].forEach((el) => {
        if (el) el.classList.remove('is-invalid');
      });
    }

    function validateCheckoutForm(mode) {
      clearInvalidHighlights();
      const name = nameInput ? nameInput.value.trim() : '';
      const phone = phoneInput ? phoneInput.value.trim().replace(/\s+/g, '') : '';
      if (name.length < 2) {
        nameInput?.classList.add('is-invalid');
        nameInput?.focus();
        return 'Vui lòng nhập họ và tên người nhận (tối thiểu 2 ký tự).';
      }
      if (!/^0[35789]\d{8,9}$/.test(phone)) {
        phoneInput?.classList.add('is-invalid');
        phoneInput?.focus();
        return 'Số điện thoại không hợp lệ (ví dụ: 0901234567).';
      }
      if (mode !== 'WAREHOUSE_PICKUP') {
        if (!addressInput || addressInput.value.trim().length < 4) {
          addressInput?.classList.add('is-invalid');
          addressInput?.focus();
          return 'Vui lòng nhập địa chỉ giao hàng hoặc chấm vị trí trên bản đồ.';
        }
        if (!resolvedLoc.districtId) {
          addressInput?.classList.add('is-invalid');
          addressInput?.focus();
          return 'Vui lòng chọn một địa chỉ gợi ý hoặc chấm ghim trên bản đồ để xác định khu vực giao hàng.';
        }
      }
      return null;
    }

    if (addressInput) {
      addressInput.addEventListener('input', () => {
        addressInput.classList.remove('is-invalid');
        clearTimeout(searchDebounceTimer);
        const raw = addressInput.value.trim();
        if (raw.length < 3) {
          hideSuggestions();
          return;
        }
        searchDebounceTimer = setTimeout(async () => {
          try {
            const res = await fetch(`/api/shipping/geocode/search?q=${encodeURIComponent(raw)}`, { credentials: 'same-origin' });
            const json = await res.json();
            const items = json.data || [];
            if (!items.length || !suggestionsBox) {
              hideSuggestions();
              return;
            }
            suggestionsBox.innerHTML = items.map((it, idx) => `
              <button type="button" class="address-suggestion-item" role="option" data-idx="${idx}">
                <span class="address-suggestion-title">${escapeHtml(it.shortAddress || it.displayName)}</span>
                <span class="address-suggestion-sub">${escapeHtml(it.displayName)}</span>
              </button>
            `).join('');
            suggestionsBox.hidden = false;
            suggestionsBox.querySelectorAll('.address-suggestion-item').forEach((btn) => {
              btn.addEventListener('click', async () => {
                const chosen = items[Number(btn.dataset.idx)];
                if (!chosen) return;
                addressInput.value = chosen.shortAddress || chosen.displayName;
                applyResolvedLocation(chosen);
                hideSuggestions();
                await handleMapPinAt(chosen.lat, chosen.lng, false);
              });
            });
          } catch (err) {
            hideSuggestions();
          }
        }, 320);
      });
      document.addEventListener('click', (ev) => {
        if (suggestionsBox && !suggestionsBox.contains(ev.target) && ev.target !== addressInput) {
          hideSuggestions();
        }
      });
    }
    if (geolocateBtn) {
      geolocateBtn.addEventListener('click', () => {
        if (!navigator.geolocation) {
          errBox.textContent = 'Trình duyệt không hỗ trợ định vị GPS.';
          errBox.hidden = false;
          return;
        }
        geolocateBtn.textContent = '⏳ Đang định vị…';
        navigator.geolocation.getCurrentPosition(
          async (pos) => {
            geolocateBtn.textContent = '📍 Lấy vị trí hiện tại';
            await handleMapPinAt(pos.coords.latitude, pos.coords.longitude, true);
          },
          () => {
            geolocateBtn.textContent = '📍 Lấy vị trí hiện tại';
            errBox.textContent = 'Không thể lấy vị trí hiện tại. Bạn có thể chấm trực tiếp lên bản đồ.';
            errBox.hidden = false;
          },
          { enableHighAccuracy: true, timeout: 8000 }
        );
      });
    }
    form.querySelectorAll('input[name="deliveryMode"]').forEach((r) => {
      r.addEventListener('change', refreshQuote);
    });
    form.querySelectorAll('input[name="paymentMethod"]').forEach((r) => {
      r.addEventListener('change', updateSubmitButtonLabel);
    });

    updateSubmitButtonLabel();
    await refreshQuote();

    let submitting = false;
    form.addEventListener('submit', async (e) => {
      e.preventDefault();
      if (submitting) return;
      errBox.hidden = true;

      const mode = selectedDeliveryMode();
      // Auto-resolve typed address if user did not click a suggestion yet
      if (mode !== 'WAREHOUSE_PICKUP' && !resolvedLoc.districtId && addressInput && addressInput.value.trim().length >= 3) {
        try {
          const geoRes = await fetch(`/api/shipping/geocode/search?q=${encodeURIComponent(addressInput.value.trim())}`, { credentials: 'same-origin' });
          const geoJson = await geoRes.json();
          const first = geoJson?.data?.[0];
          if (first) {
            applyResolvedLocation(first);
            await handleMapPinAt(first.lat, first.lng, false);
          }
        } catch (err) {
          // handled by validateCheckoutForm below
        }
      }

      const validationMsg = validateCheckoutForm(mode);
      if (validationMsg) {
        errBox.textContent = validationMsg;
        errBox.hidden = false;
        errBox.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
        return;
      }

      const paymentMethod = selectedPaymentMethod();
      const linesRaw = JSON.parse(form.dataset.lines || '[]');
      if (!linesRaw.length) {
        errBox.textContent = 'Không có sản phẩm hợp lệ được chọn để đặt hàng.';
        errBox.hidden = false;
        return;
      }

      const payload = {
        idempotencyKey: idemInput.value,
        lines: linesRaw,
        recipientName: nameInput.value.trim(),
        recipientPhone: phoneInput.value.trim().replace(/\s+/g, ''),
        provinceId: resolvedLoc.provinceId,
        provinceName: resolvedLoc.provinceName,
        districtId: resolvedLoc.districtId,
        districtName: resolvedLoc.districtName,
        wardCode: resolvedLoc.wardCode,
        wardName: resolvedLoc.wardName,
        addressLine: addressInput ? (addressInput.value.trim() || null) : null,
        deliveryMode: mode,
        paymentMethod,
        note: form.note.value.trim() || null
      };

      submitting = true;
      submitBtn.disabled = true;
      const origLabel = submitBtn.textContent;
      submitBtn.textContent = paymentMethod === 'VNPAY'
        ? 'Đang tạo đơn & chuyển hướng VNPay…'
        : 'Đang xử lý đơn hàng…';

      try {
        const res = await apiFetch('/api/checkout/orders', {
          method: 'POST',
          body: JSON.stringify(payload)
        });
        const data = res.data;
        if (data?.paymentUrl) {
          window.location.href = data.paymentUrl;
        } else if (data?.orderCode) {
          window.location.href = `/tai-khoan/don-hang/${encodeURIComponent(data.orderCode)}`;
        } else {
          window.location.href = '/tai-khoan/don-hang';
        }
      } catch (err) {
        errBox.textContent = err.message;
        errBox.hidden = false;
        submitting = false;
        submitBtn.disabled = false;
        submitBtn.textContent = origLabel;
      }
    });
  }

  // ---- QR Trace Passport: Expandable history & optional Leaflet map ----
  function initTracePassport() {
    document.querySelectorAll('[data-toggle-history]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const panel = document.getElementById(btn.dataset.toggleHistory);
        if (!panel) return;
        const willOpen = panel.hidden;
        panel.hidden = !willOpen;
        btn.setAttribute('aria-expanded', willOpen ? 'true' : 'false');
        btn.textContent = willOpen ? 'Ẩn lịch sử phiên bản' : btn.dataset.closedLabel;
      });
    });

    const mapEl = document.getElementById('trace-map');
    if (!mapEl) return;
    const province = mapEl.dataset.province || '';
    const address = mapEl.dataset.address || '';
    const coords = {
      'Lâm Đồng': [11.9404, 108.4583],
      'Đà Lạt': [11.9404, 108.4583],
      'Bình Thuận': [10.9289, 108.1021],
      'Đồng Tháp': [10.4938, 105.6882],
      'Sóc Trăng': [9.6025, 105.9739],
      'Thái Nguyên': [21.5942, 105.8482],
      'TP. Hồ Chí Minh': [10.8231, 106.6297],
      'Đắk Lắk': [12.6667, 108.0500]
    };
    const key = Object.keys(coords).find((k) => province.includes(k) || address.includes(k));
    if (!key) return; // Keep clean text fallback

    const link = document.createElement('link');
    link.rel = 'stylesheet';
    link.href = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.css';
    document.head.appendChild(link);

    const script = document.createElement('script');
    script.src = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js';
    script.async = true;
    script.onload = () => {
      if (!window.L) return;
      mapEl.innerHTML = '';
      mapEl.style.padding = '0';
      const [lat, lng] = coords[key];
      const map = window.L.map(mapEl).setView([lat, lng], 10);
      window.L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
        attribution: '&copy; OpenStreetMap'
      }).addTo(map);
      window.L.marker([lat, lng]).addTo(map)
        .bindPopup(`<strong>${escapeHtml(mapEl.dataset.farmName || '')}</strong><br/>${escapeHtml(address || province)}`)
        .openPopup();
    };
    // Silently keep text address fallback if offline/blocked
    script.onerror = () => {};
    document.head.appendChild(script);
  }

  // ---- Boot ----
  document.addEventListener('DOMContentLoaded', async () => {
    initShell();
    initProductDetail();
    initTracePassport();
    await autoMergeGuestCartIfNeeded();
    try {
      const cart = await fetchCurrentCart();
      updateBadges(cart?.totalQuantity || 0);
    } catch {
      // Non-blocking badge init
    }
    await initCartPage();
    await initCheckoutPage();
  });
})();
