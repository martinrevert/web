(function () {
  const COPY_ICON =
    '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
    '<rect x="9" y="9" width="13" height="13" rx="2" ry="2"></rect>' +
    '<path d="M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1"></path>' +
    '</svg>';
  const CHECK_ICON =
    '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' +
    '<polyline points="20 6 9 17 4 12"></polyline>' +
    '</svg>';

  function copyText(text) {
    if (navigator.clipboard && window.isSecureContext) {
      return navigator.clipboard.writeText(text);
    }
    return new Promise((resolve, reject) => {
      try {
        const ta = document.createElement('textarea');
        ta.value = text;
        ta.style.position = 'fixed';
        ta.style.left = '-9999px';
        document.body.appendChild(ta);
        ta.select();
        document.execCommand('copy');
        document.body.removeChild(ta);
        resolve();
      } catch (err) {
        reject(err);
      }
    });
  }

  function buildCopyButton(getText, copyLabel, copiedLabel) {
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'code-copy-btn';
    btn.setAttribute('aria-label', copyLabel);
    btn.innerHTML = `${COPY_ICON}<span>${copyLabel}</span>`;
    let timer = null;
    btn.addEventListener('click', () => {
      const value = getText();
      copyText(value).then(() => {
        btn.classList.add('copied');
        btn.innerHTML = `${CHECK_ICON}<span>${copiedLabel}</span>`;
        if (timer) clearTimeout(timer);
        timer = setTimeout(() => {
          btn.classList.remove('copied');
          btn.innerHTML = `${COPY_ICON}<span>${copyLabel}</span>`;
        }, 2000);
      });
    });
    return btn;
  }

  function enhanceCodeBlocks(container, copyLabel, copiedLabel) {
    // 1. Standard <pre> blocks (TipTap & Markdown HTML)
    container.querySelectorAll('pre').forEach((pre) => {
      if (pre.closest('.code-block-wrapper')) return;
      const codeEl = pre.querySelector('code');
      const rawLang =
        pre.getAttribute('data-lang') ||
        (codeEl?.className?.match(/language-([a-z0-9_-]+)/i)?.[1] ?? '');
      const filename = pre.getAttribute('data-filename') || '';

      const wrapper = document.createElement('div');
      wrapper.className = 'code-block-wrapper';

      const header = document.createElement('div');
      header.className = 'code-block-header';

      const meta = document.createElement('div');
      meta.className = 'code-block-meta font-mono';
      if (filename) {
        const fn = document.createElement('span');
        fn.className = 'code-block-filename';
        fn.textContent = filename;
        meta.appendChild(fn);
      }
      if (rawLang) {
        const badge = document.createElement('span');
        badge.className = 'code-block-lang';
        badge.textContent = rawLang.toUpperCase();
        meta.appendChild(badge);
      }
      header.appendChild(meta);
      header.appendChild(buildCopyButton(() => (codeEl ? codeEl.textContent : pre.textContent) || '', copyLabel, copiedLabel));

      pre.parentNode.insertBefore(wrapper, pre);
      wrapper.appendChild(header);
      wrapper.appendChild(pre);
    });

    // 2. Legacy Quill 2 code blocks (<div class="ql-code-block-container">)
    container.querySelectorAll('.ql-code-block-container').forEach((box) => {
      if (box.closest('.code-block-wrapper')) return;
      const wrapper = document.createElement('div');
      wrapper.className = 'code-block-wrapper';

      const header = document.createElement('div');
      header.className = 'code-block-header';
      const meta = document.createElement('div');
      meta.className = 'code-block-meta font-mono';
      const badge = document.createElement('span');
      badge.className = 'code-block-lang';
      badge.textContent = 'CODE';
      meta.appendChild(badge);
      header.appendChild(meta);

      const getQuillText = () => {
        const lines = Array.from(box.querySelectorAll('.ql-code-block'));
        return lines.length > 0 ? lines.map((l) => l.textContent).join('\n') : (box.textContent || '');
      };
      header.appendChild(buildCopyButton(getQuillText, copyLabel, copiedLabel));

      box.parentNode.insertBefore(wrapper, box);
      wrapper.appendChild(header);
      wrapper.appendChild(box);
    });
  }

  function enhanceYouTubeFacades(container) {
    container.querySelectorAll('.yt-facade[data-video-id]').forEach((el) => {
      if (el.dataset.bound === 'true') return;
      el.dataset.bound = 'true';
      const activate = () => {
        const id = el.getAttribute('data-video-id');
        if (!id) return;
        const title = el.getAttribute('data-title') || 'YouTube video';
        const iframe = document.createElement('iframe');
        iframe.src = `https://www.youtube-nocookie.com/embed/${id}?autoplay=1&rel=0`;
        iframe.title = title;
        iframe.setAttribute('allow', 'accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture');
        iframe.setAttribute('allowfullscreen', 'true');
        iframe.setAttribute('frameborder', '0');
        el.replaceWith(iframe);
      };
      el.addEventListener('click', activate);
      el.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          activate();
        }
      });
    });
  }

  function lazyHighlight(container) {
    const codeNodes = container.querySelectorAll('pre code[class*="language-"]');
    if (codeNodes.length === 0) return;

    const apply = () => {
      if (!window.hljs) return;
      codeNodes.forEach((node) => {
        if (!node.dataset.highlighted) {
          window.hljs.highlightElement(node);
        }
      });
    };

    if (window.hljs) {
      apply();
      return;
    }

    if (!document.getElementById('hljs-css')) {
      const link = document.createElement('link');
      link.id = 'hljs-css';
      link.rel = 'stylesheet';
      link.href = 'https://cdn.jsdelivr.net/gh/highlightjs/cdn-release@11.11.1/build/styles/github-dark.min.css';
      document.head.appendChild(link);
    }

    const existing = document.getElementById('hljs-js');
    if (existing) {
      existing.addEventListener('load', apply, { once: true });
      return;
    }

    const script = document.createElement('script');
    script.id = 'hljs-js';
    script.src = 'https://cdn.jsdelivr.net/gh/highlightjs/cdn-release@11.11.1/build/highlight.min.js';
    script.defer = true;
    script.addEventListener('load', apply, { once: true });
    document.head.appendChild(script);
  }

  function enhanceLightbox(container) {
    const imgs = Array.from(container.querySelectorAll('img')).filter((img) => !img.closest('.editor-media-node'));
    if (imgs.length === 0) return;

    const openLightbox = (startIndex) => {
      let idx = startIndex;
      const overlay = document.createElement('div');
      overlay.className = 'lightbox-overlay';
      overlay.setAttribute('role', 'dialog');
      overlay.setAttribute('aria-modal', 'true');

      const img = document.createElement('img');
      img.className = 'lightbox-img';
      const closeBtn = document.createElement('button');
      closeBtn.type = 'button';
      closeBtn.className = 'lightbox-close';
      closeBtn.textContent = '✕';
      closeBtn.setAttribute('aria-label', 'Close');

      const update = () => {
        img.src = imgs[idx].src;
        img.alt = imgs[idx].alt || '';
      };

      const close = () => {
        document.removeEventListener('keydown', onKey);
        overlay.remove();
      };

      const onKey = (e) => {
        if (e.key === 'Escape') close();
        if (e.key === 'ArrowRight' && imgs.length > 1) {
          idx = (idx + 1) % imgs.length;
          update();
        }
        if (e.key === 'ArrowLeft' && imgs.length > 1) {
          idx = (idx - 1 + imgs.length) % imgs.length;
          update();
        }
      };

      closeBtn.addEventListener('click', close);
      overlay.addEventListener('click', (e) => {
        if (e.target === overlay) close();
      });
      document.addEventListener('keydown', onKey);

      overlay.appendChild(img);
      overlay.appendChild(closeBtn);
      document.body.appendChild(overlay);
      update();
    };

    imgs.forEach((img, index) => {
      if (img.dataset.lightboxBound === 'true') return;
      img.dataset.lightboxBound = 'true';
      img.style.cursor = 'zoom-in';
      img.addEventListener('click', () => openLightbox(index));
    });
  }

  function buildToc(container, tocTarget) {
    if (!tocTarget) return;
    const headings = Array.from(container.querySelectorAll('h2, h3'));
    tocTarget.innerHTML = '';
    if (headings.length < 2) {
      tocTarget.closest('.post-toc-card')?.classList.add('is-empty');
      return;
    }
    tocTarget.closest('.post-toc-card')?.classList.remove('is-empty');

    const usedIds = new Set();
    const links = [];

    headings.forEach((h, i) => {
      if (!h.id) {
        let slug = (h.textContent || `section-${i + 1}`)
          .toLowerCase()
          .normalize('NFD')
          .replace(/[\u0300-\u036f]/g, '')
          .replace(/[^a-z0-9\s-]/g, '')
          .trim()
          .replace(/\s+/g, '-')
          .slice(0, 60);
        if (!slug) slug = `section-${i + 1}`;
        let unique = slug;
        let n = 2;
        while (usedIds.has(unique)) {
          unique = `${slug}-${n++}`;
        }
        h.id = unique;
      }
      usedIds.add(h.id);

      const a = document.createElement('a');
      a.href = `#${h.id}`;
      a.textContent = h.textContent || '';
      a.className = h.tagName === 'H3' ? 'toc-link toc-sub' : 'toc-link';
      tocTarget.appendChild(a);
      links.push({ el: h, link: a });
    });

    if ('IntersectionObserver' in window) {
      const obs = new IntersectionObserver(
        (entries) => {
          entries.forEach((entry) => {
            if (entry.isIntersecting) {
              links.forEach((l) => l.link.classList.toggle('active', l.el === entry.target));
            }
          });
        },
        { rootMargin: '-80px 0px -70% 0px', threshold: 0 }
      );
      links.forEach((l) => obs.observe(l.el));
    }
  }

  function enhance(container, options = {}) {
    if (!container) return;
    const copyLabel = options.copyLabel || 'Copy';
    const copiedLabel = options.copiedLabel || 'Copied!';
    enhanceCodeBlocks(container, copyLabel, copiedLabel);
    enhanceYouTubeFacades(container);
    if (options.highlight !== false) lazyHighlight(container);
    if (options.lightbox) enhanceLightbox(container);
    if (options.tocTarget) buildToc(container, options.tocTarget);
  }

  window.BlogReader = { enhance, enhanceCodeBlocks, enhanceYouTubeFacades, enhanceLightbox, buildToc };
})();
