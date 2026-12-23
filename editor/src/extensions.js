import { Node, mergeAttributes } from '@tiptap/core';
import CodeBlock from '@tiptap/extension-code-block';

export function parseYouTubeId(url) {
  if (!url) return null;
  const patterns = [
    /(?:youtube\.com\/watch\?[^#\s]*v=)([a-zA-Z0-9_-]{6,15})/i,
    /(?:youtu\.be\/)([a-zA-Z0-9_-]{6,15})/i,
    /(?:youtube(?:-nocookie)?\.com\/embed\/)([a-zA-Z0-9_-]{6,15})/i,
    /(?:youtube\.com\/shorts\/)([a-zA-Z0-9_-]{6,15})/i,
  ];
  for (const re of patterns) {
    const m = url.match(re);
    if (m) return m[1];
  }
  return null;
}

export function parseVimeoId(url) {
  if (!url) return null;
  const m = url.match(/vimeo\.com\/(?:video\/)?(\d{6,12})/i);
  return m ? m[1] : null;
}

export const CODE_LANGUAGES = [
  { value: 'kotlin', label: 'Kotlin' },
  { value: 'java', label: 'Java' },
  { value: 'javascript', label: 'JavaScript' },
  { value: 'typescript', label: 'TypeScript' },
  { value: 'bash', label: 'Bash / Shell' },
  { value: 'sql', label: 'SQL' },
  { value: 'json', label: 'JSON' },
  { value: 'yaml', label: 'YAML' },
  { value: 'xml', label: 'XML / HTML' },
  { value: 'css', label: 'CSS' },
  { value: 'python', label: 'Python' },
  { value: 'dockerfile', label: 'Dockerfile' },
  { value: 'plaintext', label: 'Plain text' },
];

export const MediaFigure = Node.create({
  name: 'mediaFigure',
  group: 'block',
  atom: true,
  draggable: true,
  selectable: true,

  addAttributes() {
    return {
      src: { default: '' },
      alt: { default: '' },
      caption: { default: '' },
      align: { default: 'center' }, // left | center | right | full
      width: { default: 100 }, // 25 | 33 | 50 | 66 | 75 | 100 (or custom 15..100)
    };
  },

  parseHTML() {
    return [
      {
        tag: 'figure.media-figure',
        getAttrs: (el) => {
          const img = el.querySelector('img');
          if (!img) return false;
          const cap = el.querySelector('figcaption');
          const cls = el.className || '';
          let align = 'center';
          if (cls.includes('media-align-left')) align = 'left';
          else if (cls.includes('media-align-right')) align = 'right';
          else if (cls.includes('media-align-full')) align = 'full';
          const wMatch = cls.match(/\bw-(\d{2,3})\b/);
          const styleW = el.style?.width ? parseInt(el.style.width, 10) : NaN;
          const width = wMatch ? parseInt(wMatch[1], 10) : (Number.isFinite(styleW) ? styleW : 100);
          return {
            src: img.getAttribute('src') || '',
            alt: img.getAttribute('alt') || '',
            caption: cap ? cap.textContent || '' : '',
            align,
            width,
          };
        },
      },
      {
        tag: 'img[src]',
        getAttrs: (el) => ({
          src: el.getAttribute('src') || '',
          alt: el.getAttribute('alt') || '',
          caption: '',
          align: 'center',
          width: 100,
        }),
      },
    ];
  },

  renderHTML({ HTMLAttributes }) {
    const align = HTMLAttributes.align || 'center';
    const rawW = Number(HTMLAttributes.width || 100);
    const width = Math.max(15, Math.min(100, Number.isFinite(rawW) ? rawW : 100));
    const presetWidths = [25, 33, 50, 66, 75, 100];
    const isPreset = presetWidths.includes(width);
    const classes = ['media-figure', `media-align-${align}`];
    if (isPreset) classes.push(`w-${width}`);
    const figAttrs = {
      class: classes.join(' '),
      ...(isPreset ? {} : { style: `width: ${width}%;` }),
    };
    const imgAttrs = {
      src: HTMLAttributes.src || '',
      alt: HTMLAttributes.alt || '',
      loading: 'lazy',
      decoding: 'async',
    };
    const children = [['img', imgAttrs]];
    if (HTMLAttributes.caption && String(HTMLAttributes.caption).trim()) {
      children.push(['figcaption', {}, String(HTMLAttributes.caption).trim()]);
    }
    return ['figure', mergeAttributes(figAttrs), ...children];
  },

  addNodeView() {
    return ({ node, editor, getPos }) => {
      const dom = document.createElement('figure');
      dom.contentEditable = 'false';

      const img = document.createElement('img');
      img.draggable = false;
      dom.appendChild(img);

      const capEl = document.createElement('figcaption');
      dom.appendChild(capEl);

      // Resize handle
      const handle = document.createElement('button');
      handle.type = 'button';
      handle.className = 'editor-resize-handle';
      handle.title = 'Arrastrar para redimensionar';
      handle.setAttribute('aria-label', 'Redimensionar imagen');
      dom.appendChild(handle);

      // Floating inspector toolbar when selected
      const controls = document.createElement('div');
      controls.className = 'editor-media-controls';
      dom.appendChild(controls);

      const updateAttrs = (patch) => {
        if (typeof getPos !== 'function') return;
        const pos = getPos();
        if (pos == null) return;
        const tr = editor.state.tr.setNodeMarkup(pos, undefined, { ...currentNode.attrs, ...patch });
        editor.view.dispatch(tr);
      };

      let currentNode = node;

      const renderControls = () => {
        controls.innerHTML = '';
        const makeBtn = (label, active, onClick, title) => {
          const b = document.createElement('button');
          b.type = 'button';
          b.textContent = label;
          if (title) b.title = title;
          if (active) b.classList.add('is-active');
          b.addEventListener('mousedown', (e) => {
            e.preventDefault();
            e.stopPropagation();
            onClick();
          });
          return b;
        };

        const align = currentNode.attrs.align || 'center';
        const width = Number(currentNode.attrs.width || 100);

        controls.appendChild(makeBtn('◧', align === 'left', () => updateAttrs({ align: 'left', width: width === 100 ? 50 : width }), 'Flotar a la izquierda'));
        controls.appendChild(makeBtn('◫', align === 'center', () => updateAttrs({ align: 'center' }), 'Centrar'));
        controls.appendChild(makeBtn('◨', align === 'right', () => updateAttrs({ align: 'right', width: width === 100 ? 50 : width }), 'Flotar a la derecha'));
        controls.appendChild(makeBtn('▣', align === 'full', () => updateAttrs({ align: 'full', width: 100 }), 'Ancho completo'));

        const sep = document.createElement('span');
        sep.className = 'ctrl-sep';
        controls.appendChild(sep);

        [25, 50, 75, 100].forEach((pct) => {
          controls.appendChild(makeBtn(`${pct}%`, width === pct, () => updateAttrs({ width: pct }), `Ancho ${pct}%`));
        });

        const sep2 = document.createElement('span');
        sep2.className = 'ctrl-sep';
        controls.appendChild(sep2);

        controls.appendChild(
          makeBtn('Alt/Pie', false, () => {
            const newAlt = window.prompt('Texto alternativo (SEO / accesibilidad):', currentNode.attrs.alt || '');
            if (newAlt === null) return;
            const newCap = window.prompt('Pie de foto (figcaption, opcional):', currentNode.attrs.caption || '');
            if (newCap === null) return;
            updateAttrs({ alt: newAlt, caption: newCap });
          }, 'Editar texto alternativo y pie de foto')
        );

        controls.appendChild(
          makeBtn('✕', false, () => {
            if (typeof getPos !== 'function') return;
            const pos = getPos();
            if (pos == null) return;
            editor.chain().focus().deleteRange({ from: pos, to: pos + currentNode.nodeSize }).run();
          }, 'Eliminar imagen')
        );
      };

      const applyNode = (n) => {
        currentNode = n;
        const align = n.attrs.align || 'center';
        const w = Math.max(15, Math.min(100, Number(n.attrs.width || 100)));
        const presetWidths = [25, 33, 50, 66, 75, 100];
        dom.className = `media-figure media-align-${align}${presetWidths.includes(w) ? ` w-${w}` : ''} editor-media-node`;
        dom.style.width = `${w}%`;
        img.src = n.attrs.src || '';
        img.alt = n.attrs.alt || '';
        const capText = (n.attrs.caption || '').trim();
        capEl.textContent = capText;
        capEl.style.display = capText ? 'block' : 'none';
        renderControls();
      };

      handle.addEventListener('mousedown', (e) => {
        e.preventDefault();
        e.stopPropagation();
        const startX = e.clientX;
        const parentWidth = dom.parentElement?.getBoundingClientRect().width || 700;
        const startWidthPx = dom.getBoundingClientRect().width;
        let lastPct = Number(currentNode.attrs.width || 100);

        const onMove = (ev) => {
          const delta = ev.clientX - startX;
          const nextPx = Math.max(parentWidth * 0.15, Math.min(parentWidth, startWidthPx + delta));
          lastPct = Math.round((nextPx / parentWidth) * 100);
          dom.style.width = `${lastPct}%`;
        };
        const onUp = () => {
          window.removeEventListener('mousemove', onMove);
          window.removeEventListener('mouseup', onUp);
          // Snap close to common presets
          const presets = [25, 33, 50, 66, 75, 100];
          const snapped = presets.find((p) => Math.abs(p - lastPct) <= 3) ?? lastPct;
          updateAttrs({ width: Math.max(15, Math.min(100, snapped)) });
        };
        window.addEventListener('mousemove', onMove);
        window.addEventListener('mouseup', onUp);
      });

      applyNode(node);

      return {
        dom,
        update: (updatedNode) => {
          if (updatedNode.type.name !== 'mediaFigure') return false;
          applyNode(updatedNode);
          return true;
        },
        selectNode: () => dom.classList.add('ProseMirror-selectednode'),
        deselectNode: () => dom.classList.remove('ProseMirror-selectednode'),
      };
    };
  },
});

export const VideoEmbed = Node.create({
  name: 'videoEmbed',
  group: 'block',
  atom: true,
  draggable: true,
  selectable: true,

  addAttributes() {
    return {
      provider: { default: 'youtube' }, // youtube | vimeo | local
      src: { default: '' },
      videoId: { default: '' },
      title: { default: 'Video' },
      poster: { default: '' },
    };
  },

  parseHTML() {
    return [
      {
        tag: 'div.yt-facade[data-video-id]',
        getAttrs: (el) => ({
          provider: 'youtube',
          videoId: el.getAttribute('data-video-id') || '',
          title: el.getAttribute('data-title') || 'YouTube video',
          src: `https://www.youtube-nocookie.com/embed/${el.getAttribute('data-video-id') || ''}`,
          poster: '',
        }),
      },
      {
        tag: 'div.video-embed',
        getAttrs: (el) => {
          const video = el.querySelector('video');
          if (video) {
            return {
              provider: 'local',
              src: video.getAttribute('src') || '',
              poster: video.getAttribute('poster') || '',
              title: video.getAttribute('title') || 'Video',
              videoId: '',
            };
          }
          const iframe = el.querySelector('iframe');
          if (iframe) {
            const src = iframe.getAttribute('src') || '';
            const ytId = parseYouTubeId(src);
            if (ytId) {
              return { provider: 'youtube', videoId: ytId, src, title: iframe.getAttribute('title') || 'YouTube video', poster: '' };
            }
            const vmId = parseVimeoId(src);
            if (vmId) {
              return { provider: 'vimeo', videoId: vmId, src, title: iframe.getAttribute('title') || 'Vimeo video', poster: '' };
            }
          }
          return false;
        },
      },
      {
        tag: 'video[src]',
        getAttrs: (el) => ({
          provider: 'local',
          src: el.getAttribute('src') || '',
          poster: el.getAttribute('poster') || '',
          title: el.getAttribute('title') || 'Video',
          videoId: '',
        }),
      },
    ];
  },

  renderHTML({ HTMLAttributes }) {
    const provider = HTMLAttributes.provider || 'youtube';
    const title = HTMLAttributes.title || 'Video';
    if (provider === 'youtube' && HTMLAttributes.videoId) {
      const id = HTMLAttributes.videoId;
      return [
        'div',
        { class: 'video-embed' },
        [
          'div',
          {
            class: 'yt-facade',
            'data-video-id': id,
            'data-title': title,
            role: 'button',
            tabindex: '0',
            'aria-label': `Play video: ${title}`,
            style: `background-image: url('https://i.ytimg.com/vi/${id}/hqdefault.jpg');`,
          },
          ['span', { class: 'yt-play-btn', 'aria-hidden': 'true' }, '▶'],
        ],
      ];
    }
    if (provider === 'vimeo' && HTMLAttributes.videoId) {
      return [
        'div',
        { class: 'video-embed' },
        [
          'iframe',
          {
            src: `https://player.vimeo.com/video/${HTMLAttributes.videoId}`,
            title,
            loading: 'lazy',
            allowfullscreen: 'true',
            frameborder: '0',
          },
        ],
      ];
    }
    return [
      'div',
      { class: 'video-embed' },
      [
        'video',
        {
          controls: 'true',
          preload: 'metadata',
          src: HTMLAttributes.src || '',
          ...(HTMLAttributes.poster ? { poster: HTMLAttributes.poster } : {}),
          title,
        },
      ],
    ];
  },

  addNodeView() {
    return ({ node, editor, getPos }) => {
      const wrap = document.createElement('div');
      wrap.className = 'video-embed editor-video-node';
      wrap.contentEditable = 'false';

      const delBtn = document.createElement('button');
      delBtn.type = 'button';
      delBtn.className = 'editor-video-delete';
      delBtn.textContent = '✕ Eliminar video';
      delBtn.addEventListener('mousedown', (e) => {
        e.preventDefault();
        e.stopPropagation();
        const pos = getPos?.();
        if (pos != null) {
          editor.chain().focus().deleteRange({ from: pos, to: pos + node.nodeSize }).run();
        }
      });

      const { provider, videoId, src, title, poster } = node.attrs;
      if (provider === 'youtube' && videoId) {
        const facade = document.createElement('div');
        facade.className = 'yt-facade';
        facade.style.backgroundImage = `url('https://i.ytimg.com/vi/${videoId}/hqdefault.jpg')`;
        const badge = document.createElement('span');
        badge.className = 'yt-play-btn';
        badge.textContent = '▶';
        facade.appendChild(badge);
        wrap.appendChild(facade);
      } else if (provider === 'vimeo' && videoId) {
        const iframe = document.createElement('iframe');
        iframe.src = `https://player.vimeo.com/video/${videoId}`;
        iframe.title = title || 'Vimeo';
        iframe.setAttribute('frameborder', '0');
        wrap.appendChild(iframe);
      } else {
        const video = document.createElement('video');
        video.controls = true;
        video.preload = 'metadata';
        video.src = src || '';
        if (poster) video.poster = poster;
        wrap.appendChild(video);
      }
      wrap.appendChild(delBtn);

      return { dom: wrap };
    };
  },
});

export const Column = Node.create({
  name: 'column',
  content: 'block+',
  isolating: true,
  defining: true,

  parseHTML() {
    return [{ tag: 'div.post-col' }];
  },

  renderHTML() {
    return ['div', { class: 'post-col' }, 0];
  },
});

export const Columns = Node.create({
  name: 'columns',
  group: 'block',
  content: 'column{2,3}',
  isolating: true,
  defining: true,

  addAttributes() {
    return {
      layout: { default: 'cols-2' }, // cols-2 | cols-2-33-67 | cols-2-67-33 | cols-3
    };
  },

  parseHTML() {
    return [
      {
        tag: 'div.post-columns',
        getAttrs: (el) => {
          const cls = el.className || '';
          const match = cls.match(/\b(cols-2-33-67|cols-2-67-33|cols-3|cols-2)\b/);
          return { layout: match ? match[1] : 'cols-2' };
        },
      },
    ];
  },

  renderHTML({ HTMLAttributes }) {
    const layout = HTMLAttributes.layout || 'cols-2';
    return ['div', { class: `post-columns ${layout}` }, 0];
  },
});

export const Callout = Node.create({
  name: 'callout',
  group: 'block',
  content: 'block+',
  defining: true,

  addAttributes() {
    return {
      variant: { default: 'info' }, // info | tip | warning | important | caution
    };
  },

  parseHTML() {
    return [
      {
        tag: 'div.callout',
        getAttrs: (el) => {
          const cls = el.className || '';
          const m = cls.match(/\bcallout-(info|tip|warning|important|caution)\b/);
          return { variant: m ? m[1] : 'info' };
        },
      },
    ];
  },

  renderHTML({ HTMLAttributes }) {
    const variant = HTMLAttributes.variant || 'info';
    return ['div', { class: `callout callout-${variant}` }, 0];
  },
});

export const DetailsSummary = Node.create({
  name: 'detailsSummary',
  content: 'inline*',
  defining: true,
  isolating: true,

  parseHTML() {
    return [{ tag: 'summary' }];
  },

  renderHTML() {
    return ['summary', {}, 0];
  },
});

export const DetailsBlock = Node.create({
  name: 'detailsBlock',
  group: 'block',
  content: 'detailsSummary block+',
  defining: true,
  isolating: true,

  parseHTML() {
    return [{ tag: 'details' }];
  },

  renderHTML() {
    return ['details', { class: 'post-details' }, 0];
  },
});

export const CodeBlockExt = CodeBlock.extend({
  addAttributes() {
    return {
      ...this.parent?.(),
      language: {
        default: 'kotlin',
        parseHTML: (element) => {
          const code = element.querySelector('code');
          const cls = code?.className || element.getAttribute('data-lang') || '';
          const m = cls.match(/language-([a-z0-9_-]+)/i);
          return m ? m[1] : (element.getAttribute('data-lang') || 'kotlin');
        },
        renderHTML: (attrs) => {
          if (!attrs.language) return {};
          return { 'data-lang': attrs.language };
        },
      },
      filename: {
        default: '',
        parseHTML: (element) => element.getAttribute('data-filename') || '',
        renderHTML: (attrs) => (attrs.filename ? { 'data-filename': attrs.filename } : {}),
      },
    };
  },

  renderHTML({ node, HTMLAttributes }) {
    const lang = node.attrs.language || 'plaintext';
    const filename = node.attrs.filename || '';
    const preAttrs = mergeAttributes(
      this.options.HTMLAttributes,
      HTMLAttributes,
      {
        'data-lang': lang,
        ...(filename ? { 'data-filename': filename } : {}),
      }
    );
    return ['pre', preAttrs, ['code', { class: `language-${lang}` }, 0]];
  },
});
