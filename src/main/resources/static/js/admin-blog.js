(function () {
  'use strict';

  var cachedCsrf = null;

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

  async function getCsrf() {
    if (cachedCsrf) return cachedCsrf;
    var res = await fetch('/api/csrf', { credentials: 'same-origin' });
    if (!res.ok) throw new Error('Không lấy được mã CSRF');
    cachedCsrf = await res.json();
    return cachedCsrf;
  }

  async function sendRequest(url, method, bodyObj, isFormData) {
    var csrf = await getCsrf();
    var headers = {};
    headers[csrf.headerName] = csrf.token;
    var body = null;
    if (bodyObj != null) {
      if (isFormData) {
        body = bodyObj;
      } else {
        headers['Content-Type'] = 'application/json';
        body = JSON.stringify(bodyObj);
      }
    }
    var res = await fetch(url, {
      method: method,
      credentials: 'same-origin',
      headers: headers,
      body: body
    });
    var json = null;
    try {
      json = await res.json();
    } catch (ignore) {
      json = null;
    }
    if (!res.ok || (json && json.success === false)) {
      throw new Error((json && json.message) ? json.message : ('Thao tác thất bại (' + res.status + ')'));
    }
    return json ? json.data : null;
  }

  function parseLines(value) {
    if (!value) return [];
    return value
      .split(/\r?\n/)
      .map(function (line) { return line.trim(); })
      .filter(function (line) { return line.length > 0; });
  }

  function parseNullableInt(value) {
    if (value == null || String(value).trim() === '') return null;
    var n = parseInt(value, 10);
    return isNaN(n) ? null : n;
  }

  function toggleRecipePanel() {
    var typeSelect = document.getElementById('post-type');
    var panel = document.getElementById('recipe-fields-panel');
    if (!typeSelect || !panel) return;
    panel.hidden = typeSelect.value !== 'RECIPE';
  }

  function initCategoryForm() {
    var form = document.getElementById('blog-category-form');
    var resetBtn = document.getElementById('cat-reset-btn');
    if (!form) return;

    function resetForm() {
      document.getElementById('cat-id').value = '';
      document.getElementById('cat-name').value = '';
      document.getElementById('cat-slug').value = '';
      document.getElementById('cat-desc').value = '';
      document.getElementById('cat-active').value = 'true';
    }

    if (resetBtn) resetBtn.addEventListener('click', resetForm);

    document.querySelectorAll('[data-edit-cat]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        document.getElementById('cat-id').value = btn.dataset.id || '';
        document.getElementById('cat-name').value = btn.dataset.name || '';
        document.getElementById('cat-slug').value = btn.dataset.slug || '';
        document.getElementById('cat-desc').value = btn.dataset.desc || '';
        document.getElementById('cat-active').value = btn.dataset.active === 'false' ? 'false' : 'true';
        document.getElementById('cat-name').focus();
      });
    });

    document.querySelectorAll('[data-delete-cat]').forEach(function (btn) {
      btn.addEventListener('click', async function () {
        var name = btn.dataset.name || '';
        if (!window.confirm('Xóa chuyên mục "' + name + '"?')) return;
        try {
          await sendRequest('/api/admin/blog/categories/' + btn.dataset.id, 'DELETE', null, false);
          showToast('Đã xóa chuyên mục');
          window.location.reload();
        } catch (err) {
          showToast(err.message);
        }
      });
    });

    form.addEventListener('submit', async function (e) {
      e.preventDefault();
      var id = document.getElementById('cat-id').value.trim();
      var payload = {
        name: document.getElementById('cat-name').value.trim(),
        slug: document.getElementById('cat-slug').value.trim() || null,
        description: document.getElementById('cat-desc').value.trim() || null,
        active: document.getElementById('cat-active').value === 'true'
      };
      try {
        if (id) {
          await sendRequest('/api/admin/blog/categories/' + id, 'PUT', payload, false);
          showToast('Đã cập nhật chuyên mục');
        } else {
          await sendRequest('/api/admin/blog/categories', 'POST', payload, false);
          showToast('Đã tạo chuyên mục mới');
        }
        window.location.reload();
      } catch (err) {
        showToast(err.message);
      }
    });
  }

  function initPostForm() {
    var form = document.getElementById('blog-post-form');
    if (!form) return;

    var typeSelect = document.getElementById('post-type');
    if (typeSelect) {
      typeSelect.addEventListener('change', toggleRecipePanel);
      toggleRecipePanel();
    }

    async function uploadSelectedCoverFile() {
      var fileInput = document.getElementById('post-cover-file');
      if (!fileInput || !fileInput.files || !fileInput.files.length) {
        return null;
      }
      var fd = new FormData();
      fd.append('file', fileInput.files[0]);
      var data = await sendRequest('/api/admin/blog/upload-cover', 'POST', fd, true);
      if (data && data.url) {
        document.getElementById('post-cover-url').value = data.url;
        fileInput.value = '';
        return data.url;
      }
      return null;
    }

    var uploadBtn = document.getElementById('upload-cover-btn');
    if (uploadBtn) {
      uploadBtn.addEventListener('click', async function () {
        var fileInput = document.getElementById('post-cover-file');
        if (!fileInput || !fileInput.files || !fileInput.files.length) {
          showToast('Vui lòng chọn file ảnh trước khi tải lên');
          return;
        }
        uploadBtn.disabled = true;
        try {
          var url = await uploadSelectedCoverFile();
          if (url) {
            showToast('Đã tải ảnh bìa thành công');
          }
        } catch (err) {
          showToast(err.message);
        } finally {
          uploadBtn.disabled = false;
        }
      });
    }

    form.addEventListener('submit', async function (e) {
      e.preventDefault();
      var editingId = form.dataset.editingId ? form.dataset.editingId.trim() : '';

      var coverUrlInput = document.getElementById('post-cover-url');
      var fileInput = document.getElementById('post-cover-file');
      if (fileInput && fileInput.files && fileInput.files.length > 0 && !coverUrlInput.value.trim()) {
        try {
          await uploadSelectedCoverFile();
        } catch (err) {
          showToast(err.message);
          return;
        }
      }
      var postType = document.getElementById('post-type').value;
      var recipeData = null;
      if (postType === 'RECIPE') {
        recipeData = {
          servings: parseNullableInt(document.getElementById('recipe-servings').value),
          prepTimeMinutes: parseNullableInt(document.getElementById('recipe-prep').value),
          cookTimeMinutes: parseNullableInt(document.getElementById('recipe-cook').value),
          ingredients: parseLines(document.getElementById('recipe-ingredients').value),
          instructions: parseLines(document.getElementById('recipe-instructions').value)
        };
      }

      var relatedProducts = [];
      var checked = form.querySelectorAll('input[name="relatedProductIds"]:checked');
      checked.forEach(function (box, idx) {
        relatedProducts.push({
          productId: Number(box.value),
          displayOrder: idx + 1
        });
      });

      var payload = {
        categoryId: Number(document.getElementById('post-category').value),
        title: document.getElementById('post-title').value.trim(),
        slug: document.getElementById('post-slug').value.trim() || null,
        excerpt: document.getElementById('post-excerpt').value.trim() || null,
        content: document.getElementById('post-content').value,
        coverImageUrl: document.getElementById('post-cover-url').value.trim() || null,
        coverImageAlt: document.getElementById('post-cover-alt').value.trim() || null,
        postType: postType,
        recipeData: recipeData,
        status: document.getElementById('post-status').value,
        seoTitle: document.getElementById('seo-title').value.trim() || null,
        metaDescription: document.getElementById('seo-meta-desc').value.trim() || null,
        relatedProducts: relatedProducts
      };

      try {
        var saved;
        if (editingId) {
          saved = await sendRequest('/api/admin/blog/posts/' + editingId, 'PUT', payload, false);
          showToast('Đã cập nhật bài viết');
        } else {
          saved = await sendRequest('/api/admin/blog/posts', 'POST', payload, false);
          showToast('Đã tạo bài viết mới');
        }
        window.location.href = saved && saved.id ? ('/admin/blog/' + saved.id) : '/admin/blog';
      } catch (err) {
        showToast(err.message);
      }
    });

    function bindStatusAction(selector, action, successText) {
      document.querySelectorAll(selector).forEach(function (btn) {
        btn.addEventListener('click', async function () {
          var id = btn.dataset.id || btn.dataset.postId;
          if (!id) return;
          try {
            await sendRequest('/api/admin/blog/posts/' + id + '/' + action, 'POST', null, false);
            showToast(successText);
            window.location.reload();
          } catch (err) {
            showToast(err.message);
          }
        });
      });
    }

    bindStatusAction('#post-publish-btn, [data-quick-publish]', 'publish', 'Đã xuất bản bài viết');
    bindStatusAction('#post-archive-btn, [data-quick-archive]', 'archive', 'Đã lưu trữ bài viết');
  }

  document.addEventListener('DOMContentLoaded', function () {
    if (!document.getElementById('admin-blog-root')) return;
    initCategoryForm();
    initPostForm();
  });
})();
