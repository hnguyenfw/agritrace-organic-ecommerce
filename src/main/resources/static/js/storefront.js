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
        <div class="pdp-v2-price-block">
          <div class="pdp-v2-price-row">
            <span class="pdp-v2-price-main">${formatVnd(regPrice)}</span>
            ${comparePrice && comparePrice > regPrice ? `<span class="pdp-v2-price-old">${formatVnd(comparePrice)}</span>` : ''}
          </div>
          <p class="pdp-v2-stock-line ${regAvail > 0 ? '' : 'is-out'}">
            ${regAvail > 0 ? `Còn có thể chọn thêm: <strong>${regAvail}</strong> ${escapeHtml(unit)}` : 'Tạm hết hàng'}
          </p>
          <div class="pdp-v2-buy-row">
            <div class="pdp-v2-qty">
              <button type="button" data-step="-1" aria-label="Giảm">−</button>
              <input type="number" id="reg-qty-input" value="1" min="1" max="${Math.max(1, regAvail)}" aria-label="Số lượng" />
              <button type="button" data-step="1" aria-label="Tăng">+</button>
            </div>
            <button type="button" class="pdp-v2-add-btn" id="btn-add-regular" ${regAvail <= 0 ? 'disabled' : ''}>
              ${regAvail > 0 ? 'Thêm vào giỏ hàng' : 'Tạm hết hàng'}
            </button>
          </div>
        </div>`;

      for (const fs of flashList) {
        const canSelectMore = Math.max(0, Number(fs.selectableMore ?? fs.saleAvailable ?? 0));
        html += `
          <div class="pdp-v2-flash-box">
            <div class="flex items-center justify-between gap-2 flex-wrap">
              <span class="badge badge-flash">Flash Sale cận hạn −${fs.discountPercent}%</span>
              <span class="text-xs fw-bold" style="color:#8f5611">Tối đa ${fs.maxQtyPerUser} / khách</span>
            </div>
            <p class="fw-bold mt-2" style="margin-bottom:4px">${escapeHtml(fs.title)}</p>
            <div class="pdp-v2-price-row">
              <span class="pdp-v2-price-main" style="color:#c62828">${formatVnd(fs.salePriceVnd)}</span>
              <span class="pdp-v2-price-old">${formatVnd(regPrice)}</span>
            </div>
            <p class="text-sm mt-1" style="margin-bottom:8px;color:${canSelectMore > 0 ? '#8f5611' : '#c62828'}">
              HSD: <strong>${escapeHtml(fs.expiryDate)}</strong> ·
              ${canSelectMore > 0 ? `Còn có thể chọn thêm: <strong>${canSelectMore}</strong> ${escapeHtml(unit)}` : 'Đã hết suất hoặc đạt giới hạn mua'}
            </p>
            <div class="pdp-v2-buy-row">
              <div class="pdp-v2-qty">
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
      document.dispatchEvent(new CustomEvent('pdp:sku-changed', { detail: { skuId: pill.dataset.skuId } }));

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
          <div class="mt-3" style="padding-top:10px;border-top:1px solid #edf3ef">
            <label for="cart-voucher-input" class="field-label">Mã giảm giá (Voucher)</label>
            <div class="flex gap-2">
              <input id="cart-voucher-input" class="field" placeholder="Nhập mã giảm giá…" style="text-transform:uppercase;flex:1" />
              <button type="button" id="cart-voucher-btn" class="btn btn-outline btn-sm" style="white-space:nowrap">Áp dụng</button>
            </div>
            <div id="cart-voucher-msg" class="text-xs mt-1" hidden></div>
          </div>
          <div class="summary-row mt-2" id="cart-discount-row" hidden><span>Giảm giá Voucher</span><strong id="cart-discount-val" style="color:#16a34a">-0đ</strong></div>
          <div class="summary-row total"><span>Tạm tính</span><span id="cart-final-subtotal" style="color:#174b3b">${formatVnd(cart.subtotalVnd)}</span></div>
          <a href="/thanh-toan" class="btn btn-primary btn-block mt-4 ${cart.selectedCount <= 0 ? 'disabled' : ''}" ${cart.selectedCount <= 0 ? 'aria-disabled="true" onclick="return false;"' : ''}>Tiến hành thanh toán</a>
          <a href="/san-pham" class="btn btn-outline btn-block mt-2">Tiếp tục mua sắm</a>
        </aside>
      </div>`;

    const cartVoucherInput = document.getElementById('cart-voucher-input');
    const cartVoucherBtn = document.getElementById('cart-voucher-btn');
    const cartVoucherMsg = document.getElementById('cart-voucher-msg');
    const cartDiscountRow = document.getElementById('cart-discount-row');
    const cartDiscountVal = document.getElementById('cart-discount-val');
    const cartFinalSubtotal = document.getElementById('cart-final-subtotal');
    if (cartVoucherInput && cartVoucherBtn) {
      const savedVoucher = sessionStorage.getItem('agritrace_voucher_code') || '';
      if (savedVoucher) cartVoucherInput.value = savedVoucher;
      const applyCartVoucher = async () => {
        const code = cartVoucherInput.value.trim().toUpperCase();
        if (!code) {
          sessionStorage.removeItem('agritrace_voucher_code');
          if (cartDiscountRow) cartDiscountRow.hidden = true;
          if (cartFinalSubtotal) cartFinalSubtotal.textContent = formatVnd(cart.subtotalVnd);
          if (cartVoucherMsg) cartVoucherMsg.hidden = true;
          return;
        }
        try {
          const res = await apiFetch('/api/vouchers/preview', {
            method: 'POST',
            body: JSON.stringify({ code, subtotalVnd: cart.subtotalVnd })
          });
          const p = res.data;
          sessionStorage.setItem('agritrace_voucher_code', p.code);
          if (cartDiscountRow) cartDiscountRow.hidden = false;
          if (cartDiscountVal) cartDiscountVal.textContent = `-${formatVnd(p.discountVnd)}`;
          if (cartFinalSubtotal) cartFinalSubtotal.textContent = formatVnd(p.subtotalAfterDiscountVnd);
          if (cartVoucherMsg) {
            cartVoucherMsg.textContent = `Áp dụng mã ${p.code} thành công (-${formatVnd(p.discountVnd)}).`;
            cartVoucherMsg.style.color = '#166534';
            cartVoucherMsg.hidden = false;
          }
        } catch (err) {
          sessionStorage.removeItem('agritrace_voucher_code');
          if (cartDiscountRow) cartDiscountRow.hidden = true;
          if (cartFinalSubtotal) cartFinalSubtotal.textContent = formatVnd(cart.subtotalVnd);
          if (cartVoucherMsg) {
            cartVoucherMsg.textContent = err.message;
            cartVoucherMsg.style.color = '#dc2626';
            cartVoucherMsg.hidden = false;
          }
        }
      };
      cartVoucherBtn.addEventListener('click', applyCartVoucher);
      if (savedVoucher && cart.subtotalVnd > 0) applyCartVoucher();
    }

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

  // ---- Shared Leaflet + Esri Map Helpers (Checkout, QR Passport, Farms) ----
  const VIETNAM_REGION_COORDS = {
    'TP. Hồ Chí Minh': [10.7769, 106.7009],
    'Hồ Chí Minh': [10.7769, 106.7009],
    'Hà Nội': [21.0285, 105.8542],
    'Đà Nẵng': [16.0544, 108.2022],
    'Hải Phòng': [20.8449, 106.6881],
    'Cần Thơ': [10.0452, 105.7469],
    'Lâm Đồng': [11.9404, 108.4583],
    'Đà Lạt': [11.9404, 108.4583],
    'Bình Thuận': [10.9289, 108.1021],
    'Đồng Tháp': [10.4938, 105.6882],
    'Sóc Trăng': [9.6025, 105.9739],
    'Thái Nguyên': [21.5672, 105.8252],
    'Đắk Lắk': [12.6667, 108.0500],
    'Phú Quốc': [10.2899, 103.9840],
    'Kiên Giang': [10.0125, 105.0809],
    'Bình Dương': [11.1604, 106.6524],
    'Đồng Nai': [10.9574, 106.8427],
    'Bà Rịa - Vũng Tàu': [10.4114, 107.1362],
    'Long An': [10.5330, 106.4050],
    'Tiền Giang': [10.3600, 106.3600],
    'Bến Tre': [10.2433, 106.3756],
    'An Giang': [10.5216, 105.1259],
    'Khánh Hòa': [12.2388, 109.1967],
    'Gia Lai': [13.9833, 108.0000],
    'Thừa Thiên Huế': [16.4637, 107.5909],
    'Quảng Nam': [15.5394, 108.0191],
    'Nghệ An': [18.6796, 105.6813],
    'Bắc Ninh': [21.1861, 106.0763]
  };

  function resolveVietnamCoords(province, address) {
    const p = String(province || '');
    const a = String(address || '');
    const keys = Object.keys(VIETNAM_REGION_COORDS);
    for (let i = 0; i < keys.length; i++) {
      const k = keys[i];
      if (a.includes(k) || p.includes(k)) {
        return VIETNAM_REGION_COORDS[k];
      }
    }
    return null;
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
      const existingScript = document.querySelector('script[data-leaflet-js]');
      if (existingScript) {
        existingScript.addEventListener('load', () => resolve(window.L || null));
        existingScript.addEventListener('error', () => resolve(null));
        return;
      }
      const script = document.createElement('script');
      script.src = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js';
      script.setAttribute('data-leaflet-js', '1');
      script.onload = () => resolve(window.L || null);
      script.onerror = () => resolve(null);
      document.head.appendChild(script);
    });
  }

  function attachEsriBaseLayer(L, map, onAllFailed) {
    const primary = L.tileLayer(
      'https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/{z}/{y}/{x}',
      { maxZoom: 18, attribution: '&copy; Esri &mdash; OpenStreetMap contributors' }
    );
    let fallbackUsed = false;
    let fallbackErrorCount = 0;
    primary.on('tileerror', () => {
      if (fallbackUsed) return;
      fallbackUsed = true;
      map.removeLayer(primary);
      const secondary = L.tileLayer(
        'https://server.arcgisonline.com/ArcGIS/rest/services/World_Topo_Map/MapServer/tile/{z}/{y}/{x}',
        { maxZoom: 18, attribution: '&copy; Esri' }
      );
      secondary.on('tileerror', () => {
        fallbackErrorCount += 1;
        if (fallbackErrorCount === 3 && typeof onAllFailed === 'function') {
          onAllFailed();
        }
      });
      secondary.addTo(map);
    });
    primary.addTo(map);
  }

  // ---- Checkout Page ----
  async function initCheckoutPage() {
    const form = document.getElementById('checkout-form');
    if (!form) return;

    const provinceSelect = document.getElementById('co-province');
    const districtSelect = document.getElementById('co-district');
    const wardSelect = document.getElementById('co-ward');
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

    const voucherInput = document.getElementById('co-voucher-input');
    const voucherApplyBtn = document.getElementById('co-voucher-apply-btn');
    const voucherClearBtn = document.getElementById('co-voucher-clear-btn');
    const voucherMsgEl = document.getElementById('co-voucher-msg');
    const voucherListEl = document.getElementById('co-voucher-list');
    const discountRowEl = document.getElementById('co-discount-row');
    const discountCodeEl = document.getElementById('co-discount-code');
    const discountAmountEl = document.getElementById('co-discount-amount');

    let appliedVoucherCode = null;
    let appliedDiscountVnd = 0;
    let currentShippingFeeVnd = 0;

    function updateGrandTotal() {
      const finalTotal = Math.max(0, subtotal - appliedDiscountVnd) + currentShippingFeeVnd;
      totalEl.textContent = formatVnd(finalTotal);
    }

    async function applyVoucher(rawCode) {
      const code = (rawCode || '').trim().toUpperCase();
      if (!code) return;
      try {
        const res = await apiFetch('/api/vouchers/preview', {
          method: 'POST',
          body: JSON.stringify({ code, subtotalVnd: subtotal })
        });
        const p = res.data;
        appliedVoucherCode = p.code;
        appliedDiscountVnd = Number(p.discountVnd || 0);
        sessionStorage.setItem('agritrace_voucher_code', p.code);
        if (voucherInput) voucherInput.value = p.code;
        if (voucherClearBtn) voucherClearBtn.hidden = false;
        if (discountRowEl) discountRowEl.hidden = false;
        if (discountCodeEl) discountCodeEl.textContent = p.code;
        if (discountAmountEl) discountAmountEl.textContent = `-${formatVnd(appliedDiscountVnd)}`;
        if (voucherMsgEl) {
          voucherMsgEl.textContent = `Đã áp dụng ${p.code}: giảm ${formatVnd(appliedDiscountVnd)}.`;
          voucherMsgEl.style.color = '#166534';
          voucherMsgEl.hidden = false;
        }
        updateGrandTotal();
      } catch (err) {
        appliedVoucherCode = null;
        appliedDiscountVnd = 0;
        if (voucherClearBtn) voucherClearBtn.hidden = true;
        if (discountRowEl) discountRowEl.hidden = true;
        if (voucherMsgEl) {
          voucherMsgEl.textContent = err.message;
          voucherMsgEl.style.color = '#dc2626';
          voucherMsgEl.hidden = false;
        }
        updateGrandTotal();
      }
    }

    function clearVoucher() {
      appliedVoucherCode = null;
      appliedDiscountVnd = 0;
      sessionStorage.removeItem('agritrace_voucher_code');
      if (voucherInput) voucherInput.value = '';
      if (voucherClearBtn) voucherClearBtn.hidden = true;
      if (discountRowEl) discountRowEl.hidden = true;
      if (voucherMsgEl) voucherMsgEl.hidden = true;
      updateGrandTotal();
    }

    async function loadAvailableVouchers() {
      if (!voucherListEl) return;
      try {
        const res = await fetch('/api/vouchers/available', { credentials: 'same-origin' });
        const json = await res.json();
        const items = json.data || [];
        voucherListEl.innerHTML = items.slice(0, 4).map((v) => {
          const desc = v.discountType === 'PERCENT' ? `-${v.discountValue}%` : `-${formatVnd(v.discountValue)}`;
          return `<button type="button" class="badge badge-near co-voucher-chip" data-code="${escapeHtml(v.code)}" style="border:1px solid #f59e0b;cursor:pointer" title="${escapeHtml(v.description || v.code)}">${escapeHtml(v.code)} (${desc})</button>`;
        }).join('');
        voucherListEl.querySelectorAll('.co-voucher-chip').forEach((btn) => {
          btn.addEventListener('click', () => applyVoucher(btn.dataset.code));
        });
      } catch (err) {
        // ignore optional quick-pick load failure
      }
    }

    if (voucherApplyBtn && voucherInput) {
      voucherApplyBtn.addEventListener('click', () => applyVoucher(voucherInput.value));
    }
    if (voucherClearBtn) {
      voucherClearBtn.addEventListener('click', clearVoucher);
    }
    loadAvailableVouchers();
    const carriedVoucher = sessionStorage.getItem('agritrace_voucher_code');
    if (carriedVoucher) {
      applyVoucher(carriedVoucher);
    }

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

    let isSyncingDropdowns = false;
    let cachedProvinces = [];

    function populateSelect(selectEl, placeholder, items, selectedVal) {
      if (!selectEl) return;
      const opts = [`<option value="">${escapeHtml(placeholder)}</option>`];
      (items || []).forEach((it) => {
        const val = String(it.code ?? '');
        const sel = selectedVal != null && String(selectedVal) === val ? ' selected' : '';
        opts.push(`<option value="${escapeHtml(val)}"${sel}>${escapeHtml(it.name || '')}</option>`);
      });
      selectEl.innerHTML = opts.join('');
      selectEl.disabled = !items || items.length === 0;
    }

    async function loadProvinces() {
      if (!provinceSelect) return;
      try {
        const res = await fetch('/api/shipping/provinces', { credentials: 'same-origin' });
        const json = await res.json();
        cachedProvinces = json?.data || [];
        populateSelect(provinceSelect, '-- Chọn Tỉnh / Thành --', cachedProvinces, resolvedLoc.provinceId);
      } catch (err) {
        console.warn('Could not load provinces:', err);
      }
    }

    async function loadDistricts(provinceId, selectedDistrictId) {
      if (!districtSelect) return;
      if (!provinceId) {
        populateSelect(districtSelect, '-- Chọn Quận / Huyện --', [], null);
        populateSelect(wardSelect, '-- Chọn Phường / Xã --', [], null);
        return;
      }
      try {
        const res = await fetch(`/api/shipping/districts?provinceId=${encodeURIComponent(provinceId)}`, { credentials: 'same-origin' });
        const json = await res.json();
        populateSelect(districtSelect, '-- Chọn Quận / Huyện --', json?.data || [], selectedDistrictId);
      } catch (err) {
        console.warn('Could not load districts:', err);
      }
    }

    async function loadWards(districtId, selectedWardCode) {
      if (!wardSelect) return;
      if (!districtId) {
        populateSelect(wardSelect, '-- Chọn Phường / Xã --', [], null);
        return;
      }
      try {
        const res = await fetch(`/api/shipping/wards?districtId=${encodeURIComponent(districtId)}`, { credentials: 'same-origin' });
        const json = await res.json();
        populateSelect(wardSelect, '-- Chọn Phường / Xã --', json?.data || [], selectedWardCode);
      } catch (err) {
        console.warn('Could not load wards:', err);
      }
    }

    async function syncLocationDropdowns(loc) {
      if (!provinceSelect || !loc || !loc.provinceId) return;
      isSyncingDropdowns = true;
      try {
        if (!cachedProvinces.length) {
          await loadProvinces();
        }
        provinceSelect.value = String(loc.provinceId);
        await loadDistricts(loc.provinceId, loc.districtId);
        if (loc.districtId) {
          await loadWards(loc.districtId, loc.wardCode);
        } else {
          populateSelect(wardSelect, '-- Chọn Phường / Xã --', [], null);
        }
      } finally {
        isSyncingDropdowns = false;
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
            await syncLocationDropdowns(json.data);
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

    function formatVnDate(isoStr, includeTime) {
      if (!isoStr) return '';
      const str = String(isoStr).trim();
      const datePart = str.slice(0, 10);
      const m = datePart.match(/^(\d{4})-(\d{2})-(\d{2})$/);
      if (!m) return str;
      const dmy = `${m[3]}/${m[2]}/${m[1]}`;
      if (includeTime && str.length >= 16 && str.includes('T')) {
        return `${str.slice(11, 16)} · ${dmy}`;
      }
      return dmy;
    }

    function updateFreshDeliveryAvailability(hasDistrict, withinFreshZone) {
      const freshRadio = form.querySelector('input[name="deliveryMode"][value="FRESH_SAME_DAY"]');
      const freshCard = document.getElementById('co-fresh-radio-card');
      const freshReason = document.getElementById('co-fresh-disabled-reason');
      if (!freshRadio) return;

      const shouldDisable = Boolean(hasDistrict && !withinFreshZone);
      freshRadio.disabled = shouldDisable;
      if (freshCard) {
        freshCard.style.opacity = shouldDisable ? '0.65' : '';
        freshCard.style.cursor = shouldDisable ? 'not-allowed' : '';
      }
      if (freshReason) {
        if (shouldDisable) {
          freshReason.textContent = 'Không khả dụng: khu vực đã chọn nằm ngoài phạm vi giao nhanh nội thành TP.HCM.';
          freshReason.hidden = false;
        } else {
          freshReason.hidden = true;
          freshReason.textContent = '';
        }
      }

      if (shouldDisable && freshRadio.checked) {
        const fallbackValue = containsFresh ? 'WAREHOUSE_PICKUP' : 'STANDARD_GHN';
        const fallbackRadio = form.querySelector(`input[name="deliveryMode"][value="${fallbackValue}"]`);
        if (fallbackRadio && !fallbackRadio.disabled) {
          fallbackRadio.checked = true;
          return true;
        }
      }
      return false;
    }

    async function renderCheckoutMap(dist) {
      if (!mapCanvas || !dist) return;
      const showFallback = () => {
        mapCanvas.innerHTML = `<div class="text-xs text-soft" style="padding:16px">Không thể tải nền bản đồ trực tuyến. Khoảng cách ước tính: <strong>${dist.distanceKm} km</strong>. Bạn vẫn có thể chọn Tỉnh/Quận/Phường phía trên để tính phí và đặt hàng bình thường.</div>`;
      };
      const L = await ensureLeafletLoaded();
      if (!L) {
        showFallback();
        return;
      }
      if (!checkoutMap) {
        checkoutMap = L.map(mapCanvas, { scrollWheelZoom: false }).setView([dist.originLat, dist.originLng], 12);
        attachEsriBaseLayer(L, checkoutMap, showFallback);
        mapLayers = L.layerGroup().addTo(checkoutMap);
        checkoutMap.on('click', (ev) => {
          handleMapPinAt(ev.latlng.lat, ev.latlng.lng, true);
        });
      }
      mapLayers.clearLayers();

      const origin = [dist.originLat, dist.originLng];
      const dest = [dist.destLat, dist.destLng];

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
        const hasDistrict = Boolean(resolvedLoc.districtId);
        const switchedMode = updateFreshDeliveryAvailability(hasDistrict, Boolean(dist.withinFreshZone));
        const activeMode = selectedDeliveryMode();

        if (hasDistrict || pinnedLat != null) {
          if (activeMode === 'STANDARD_GHN') {
            distanceTextEl.innerHTML = `Khoảng cách ước tính: <strong>${dist.distanceKm} km</strong>`;
          } else {
            distanceTextEl.innerHTML = `Khoảng cách ước tính: <strong>${dist.distanceKm} km</strong> · Thời gian di chuyển tham khảo: <strong>~${dist.durationMinutes} phút</strong>`;
          }
          if (freshZonePill) {
            if (hasDistrict) {
              freshZonePill.hidden = false;
              freshZonePill.className = `fresh-zone-pill ${dist.withinFreshZone ? 'is-in' : 'is-out'}`;
              freshZonePill.textContent = dist.withinFreshZone
                ? 'Trong khu vực giao nhanh'
                : 'Ngoài khu vực giao nhanh';
            } else {
              freshZonePill.hidden = true;
            }
          }
        } else {
          distanceTextEl.textContent = 'Chọn Tỉnh/Quận/Phường hoặc chấm trên bản đồ để xem khoảng cách ước tính từ Kho trung tâm AgriTrace TP.HCM.';
          if (freshZonePill) freshZonePill.hidden = true;
        }
        renderCheckoutMap(dist);
        if (switchedMode) {
          await refreshQuote();
        }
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
      } else {
        updateFreshDeliveryAvailability(false, true);
      }

      if (!isPickup && !districtId) {
        shipFeeEl.textContent = 'Chọn địa chỉ để tính phí';
        currentShippingFeeVnd = 0;
        updateGrandTotal();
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
        currentShippingFeeVnd = Number(quote.feeVnd || 0);
        shipFeeEl.textContent = quote.freeShipApplied ? '0đ (Miễn phí)' : formatVnd(quote.feeVnd);
        updateGrandTotal();
        const formattedEta = mode === 'STANDARD_GHN'
          ? formatVnDate(quote.ghnExpectedDate || quote.expectedDeliveryUtc7, false)
          : formatVnDate(quote.expectedDeliveryUtc7, true);
        etaBox.innerHTML = `<div><strong>${escapeHtml(quote.carrierLabel)}</strong><br/>${escapeHtml(quote.note)} Dự kiến giao: <strong>${escapeHtml(formattedEta)}</strong></div>`;
        etaBox.hidden = false;
      } catch (err) {
        shipFeeEl.textContent = 'Chưa hợp lệ';
        currentShippingFeeVnd = 0;
        updateGrandTotal();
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
                await syncLocationDropdowns(chosen);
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
    if (provinceSelect) {
      provinceSelect.addEventListener('change', async () => {
        if (isSyncingDropdowns) return;
        const pid = provinceSelect.value ? Number(provinceSelect.value) : null;
        const pname = provinceSelect.selectedOptions[0]?.textContent || null;
        pinnedLat = null;
        pinnedLng = null;
        updatePinnedCoordsText();
        applyResolvedLocation({
          provinceId: pid,
          provinceName: pid ? pname : null,
          districtId: null,
          districtName: null,
          wardCode: null,
          wardName: null
        });
        await loadDistricts(pid, null);
        populateSelect(wardSelect, '-- Chọn Phường / Xã --', [], null);
        await refreshQuote();
      });
    }
    if (districtSelect) {
      districtSelect.addEventListener('change', async () => {
        if (isSyncingDropdowns) return;
        const did = districtSelect.value ? Number(districtSelect.value) : null;
        const dname = districtSelect.selectedOptions[0]?.textContent || null;
        pinnedLat = null;
        pinnedLng = null;
        updatePinnedCoordsText();
        applyResolvedLocation({
          ...resolvedLoc,
          districtId: did,
          districtName: did ? dname : null,
          wardCode: null,
          wardName: null
        });
        await loadWards(did, null);
        await refreshQuote();
      });
    }
    if (wardSelect) {
      wardSelect.addEventListener('change', async () => {
        if (isSyncingDropdowns) return;
        const wcode = wardSelect.value || null;
        const wname = wardSelect.selectedOptions[0]?.textContent || null;
        applyResolvedLocation({
          ...resolvedLoc,
          wardCode: wcode,
          wardName: wcode ? wname : null
        });
        await refreshQuote();
      });
    }

    form.querySelectorAll('input[name="deliveryMode"]').forEach((r) => {
      r.addEventListener('change', refreshQuote);
    });
    form.querySelectorAll('input[name="paymentMethod"]').forEach((r) => {
      r.addEventListener('change', updateSubmitButtonLabel);
    });

    updateSubmitButtonLabel();
    await loadProvinces();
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
        note: form.note.value.trim() || null,
        voucherCode: appliedVoucherCode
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
    const farmName = mapEl.dataset.farmName || '';
    const coords = resolveVietnamCoords(province, address);
    if (!coords) return; // Keep clean text fallback

    const fallbackHtml = mapEl.innerHTML;
    ensureLeafletLoaded().then((L) => {
      if (!L) return;
      mapEl.innerHTML = '';
      mapEl.style.padding = '0';
      const [lat, lng] = coords;
      const map = L.map(mapEl, { scrollWheelZoom: false }).setView([lat, lng], 10);
      attachEsriBaseLayer(L, map, () => {
        mapEl.innerHTML = fallbackHtml || `<div class="text-xs text-soft" style="padding:16px">Địa chỉ vùng trồng: <strong>${escapeHtml(address || province)}</strong></div>`;
      });
      L.marker([lat, lng]).addTo(map)
        .bindPopup(`<strong>${escapeHtml(farmName)}</strong><br/>${escapeHtml(address || province)}`)
        .openPopup();
    });
  }

  // ---- Farms Supply Region Map (/nong-trai) ----
  function initFarmsMap() {
    const mapEl = document.getElementById('farms-supply-map');
    if (!mapEl) return;
    const cards = Array.from(document.querySelectorAll('.farm-card[data-farm-name]'));
    const points = [];
    cards.forEach((card) => {
      const name = card.dataset.farmName || '';
      const code = card.dataset.farmCode || '';
      const province = card.dataset.farmProvince || '';
      const address = card.dataset.farmAddress || '';
      const certCount = Number(card.dataset.certCount || 0);
      const coords = resolveVietnamCoords(province, address);
      if (coords) {
        points.push({ name, code, province, address, certCount, coords });
      }
    });

    const showFallback = () => {
      mapEl.innerHTML = '<div class="text-xs text-soft" style="padding:16px">Không thể tải bản đồ trực tuyến. Vui lòng xem thông tin vùng trồng và chứng nhận ở danh sách nông trại bên dưới.</div>';
    };

    if (!points.length) {
      showFallback();
      return;
    }

    ensureLeafletLoaded().then((L) => {
      if (!L) {
        showFallback();
        return;
      }
      mapEl.innerHTML = '';
      const map = L.map(mapEl, { scrollWheelZoom: false }).setView([14.0, 107.5], 5);
      attachEsriBaseLayer(L, map, showFallback);
      const bounds = [];
      points.forEach((pt, idx) => {
        // Small deterministic offset if multiple farms share the same province center
        const jitterLat = pt.coords[0] + ((idx % 3) - 1) * 0.025;
        const jitterLng = pt.coords[1] + ((Math.floor(idx / 3) % 3) - 1) * 0.025;
        bounds.push([jitterLat, jitterLng]);
        const certLine = pt.certCount > 0 ? `<br/>Chứng nhận hiệu lực: <strong>${pt.certCount}</strong>` : '';
        L.marker([jitterLat, jitterLng]).addTo(map)
          .bindPopup(`<strong>${escapeHtml(pt.name)}</strong> (${escapeHtml(pt.code)})<br/>${escapeHtml(pt.address || pt.province)}${certLine}`);
      });
      if (bounds.length > 1) {
        map.fitBounds(bounds, { padding: [30, 30], maxZoom: 11 });
      } else if (bounds.length === 1) {
        map.setView(bounds[0], 10);
      }
      setTimeout(() => map.invalidateSize(), 60);
    });
  }

  // ---- Social Media Sharing & Referral Link Loyalty Points ----
  async function initSocialShare() {
    const shareBars = document.querySelectorAll('.at-share-bar');
    if (shareBars.length === 0) return;

    const firstBar = shareBars[0];
    const urlParams = new URLSearchParams(window.location.search);
    const refParam = urlParams.get('ref');
    if (refParam && /^\d+$/.test(refParam)) {
      const targetType = firstBar.dataset.shareType || '';
      const targetSlug = firstBar.dataset.shareSlug || '';
      if (targetType && targetSlug) {
        try {
          await apiFetch('/api/social-share/referral-visit', {
            method: 'POST',
            body: JSON.stringify({
              refUserId: Number(refParam),
              targetType,
              targetSlug
            })
          });
        } catch {
          // Non-blocking referral visit tracking
        }
      }
    }

    let myRefCode = null;
    try {
      const refRes = await fetch('/api/social-share/my-ref', { headers: { Accept: 'application/json' } });
      if (refRes.ok) {
        const payload = await refRes.json();
        if (payload?.data?.loggedIn && payload?.data?.refCode) {
          myRefCode = String(payload.data.refCode);
        }
      }
    } catch {
      myRefCode = null;
    }

    function buildReferralShareUrl() {
      const u = new URL(window.location.href);
      u.searchParams.delete('ref');
      if (myRefCode) {
        u.searchParams.set('ref', myRefCode);
      }
      return u.toString();
    }

    shareBars.forEach((bar) => {
      const targetTitle = bar.dataset.shareTitle || document.title;

      bar.querySelectorAll('.at-share-btn').forEach((btn) => {
        btn.addEventListener('click', async () => {
          const platform = btn.dataset.platform || 'COPY_LINK';
          const shareUrl = buildReferralShareUrl();

          if (platform === 'FACEBOOK' || platform === 'ZALO') {
            const shareEndpoint = platform === 'FACEBOOK'
              ? `https://www.facebook.com/sharer/sharer.php?u=${encodeURIComponent(shareUrl)}`
              : `https://sp.zalo.me/share_inline?d=${encodeURIComponent(btoa(unescape(encodeURIComponent(JSON.stringify({ url: shareUrl, title: targetTitle })))))}`;

            window.open(shareEndpoint, 'agritrace_share', 'width=600,height=480');
            if (myRefCode) {
              showToast('Đã tạo link giới thiệu (?ref=' + myRefCode + '). Bạn sẽ nhận +10 điểm khi có người khác mở link này!');
            } else {
              showToast('Đăng nhập để tạo link giới thiệu và nhận +10 điểm khi có người khác mở link.');
            }
            return;
          }

          if (navigator.clipboard && navigator.clipboard.writeText) {
            try {
              await navigator.clipboard.writeText(shareUrl);
              if (myRefCode) {
                showToast('Đã sao chép link giới thiệu (?ref=' + myRefCode + '). Bạn sẽ nhận +10 điểm khi có người khác truy cập!');
              } else {
                showToast('Đã sao chép liên kết. Đăng nhập để nhận link giới thiệu tích điểm!');
              }
            } catch {
              showToast('Không thể sao chép liên kết vào bộ nhớ tạm.', true);
            }
          }
        });
      });
    });
  }

  // ---- Boot ----
  document.addEventListener('DOMContentLoaded', async () => {
    initShell();
    initProductDetail();
    initTracePassport();
    initFarmsMap();
    initSocialShare();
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
