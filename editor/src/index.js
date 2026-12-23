import { Editor } from '@tiptap/core';
import StarterKit from '@tiptap/starter-kit';
import Underline from '@tiptap/extension-underline';
import Link from '@tiptap/extension-link';
import TextAlign from '@tiptap/extension-text-align';
import Highlight from '@tiptap/extension-highlight';
import Subscript from '@tiptap/extension-subscript';
import Superscript from '@tiptap/extension-superscript';
import Placeholder from '@tiptap/extension-placeholder';
import CharacterCount from '@tiptap/extension-character-count';
import Table from '@tiptap/extension-table';
import TableRow from '@tiptap/extension-table-row';
import TableHeader from '@tiptap/extension-table-header';
import TableCell from '@tiptap/extension-table-cell';
import {
  MediaFigure,
  VideoEmbed,
  Columns,
  Column,
  Callout,
  DetailsBlock,
  DetailsSummary,
  CodeBlockExt,
  CODE_LANGUAGES,
  parseYouTubeId,
  parseVimeoId,
} from './extensions.js';

function buildExtensions(placeholderText) {
  return [
    StarterKit.configure({
      codeBlock: false,
      heading: { levels: [1, 2, 3, 4] },
    }),
    CodeBlockExt,
    Underline,
    Link.configure({ openOnClick: false, autolink: true, linkOnPaste: true }),
    TextAlign.configure({ types: ['heading', 'paragraph'] }),
    Highlight,
    Subscript,
    Superscript,
    Placeholder.configure({ placeholder: placeholderText || 'Escribe tu artículo... (usa / para insertar bloques)' }),
    CharacterCount,
    Table.configure({ resizable: true }),
    TableRow,
    TableHeader,
    TableCell,
    MediaFigure,
    VideoEmbed,
    Columns,
    Column,
    Callout,
    DetailsBlock,
    DetailsSummary,
  ];
}

function makeButton(label, title, onClick, extraClass = '') {
  const btn = document.createElement('button');
  btn.type = 'button';
  btn.className = `tt-btn ${extraClass}`.trim();
  btn.innerHTML = label;
  btn.title = title;
  btn.addEventListener('mousedown', (e) => {
    e.preventDefault();
    onClick();
  });
  return btn;
}

function makeSep() {
  const s = document.createElement('span');
  s.className = 'tt-sep';
  return s;
}

function insertColumns(editor, layout) {
  const count = layout === 'cols-3' ? 3 : 2;
  const cols = Array.from({ length: count }, (_, i) => ({
    type: 'column',
    content: [{ type: 'paragraph', content: [{ type: 'text', text: `Columna ${i + 1}` }] }],
  }));
  editor.chain().focus().insertContent({
    type: 'columns',
    attrs: { layout },
    content: cols,
  }).run();
}

function insertCallout(editor, variant = 'info') {
  const labels = {
    info: 'Nota:',
    tip: 'Tip:',
    warning: 'Advertencia:',
    important: 'Importante:',
    caution: 'Precaución:',
  };
  editor.chain().focus().insertContent({
    type: 'callout',
    attrs: { variant },
    content: [
      {
        type: 'paragraph',
        content: [{ type: 'text', marks: [{ type: 'bold' }], text: `${labels[variant] || 'Nota:'} ` }, { type: 'text', text: 'Escribe aquí...' }],
      },
    ],
  }).run();
}

function insertDetails(editor) {
  editor.chain().focus().insertContent({
    type: 'detailsBlock',
    content: [
      { type: 'detailsSummary', content: [{ type: 'text', text: 'Título desplegable (click para abrir)' }] },
      { type: 'paragraph', content: [{ type: 'text', text: 'Contenido oculto...' }] },
    ],
  }).run();
}

function promptVideo(editor) {
  const raw = window.prompt('Pega URL de YouTube, Vimeo o video local (.mp4/.webm):', 'https://www.youtube.com/watch?v=');
  if (!raw || !raw.trim()) return;
  const url = raw.trim();
  const ytId = parseYouTubeId(url);
  if (ytId) {
    const title = window.prompt('Título del video (opcional):', 'YouTube video') || 'YouTube video';
    editor.chain().focus().insertContent({
      type: 'videoEmbed',
      attrs: { provider: 'youtube', videoId: ytId, src: `https://www.youtube-nocookie.com/embed/${ytId}`, title },
    }).run();
    return;
  }
  const vmId = parseVimeoId(url);
  if (vmId) {
    editor.chain().focus().insertContent({
      type: 'videoEmbed',
      attrs: { provider: 'vimeo', videoId: vmId, src: `https://player.vimeo.com/video/${vmId}`, title: 'Vimeo video' },
    }).run();
    return;
  }
  const poster = window.prompt('URL de imagen poster (opcional):', '') || '';
  editor.chain().focus().insertContent({
    type: 'videoEmbed',
    attrs: { provider: 'local', src: url, poster, title: 'Video' },
  }).run();
}

function promptImageUrl(editor) {
  const url = window.prompt('URL de la imagen:', 'https://');
  if (!url || !url.trim() || url.trim() === 'https://') return;
  const alt = window.prompt('Texto alternativo (SEO / accesibilidad):', '') || '';
  const caption = window.prompt('Pie de foto (opcional):', '') || '';
  editor.chain().focus().insertContent({
    type: 'mediaFigure',
    attrs: { src: url.trim(), alt, caption, align: 'center', width: 100 },
  }).run();
}

function promptCodeBlock(editor) {
  const langOptions = CODE_LANGUAGES.map((l) => l.value).join(', ');
  const lang = window.prompt(`Lenguaje (${langOptions}):`, 'kotlin') || 'kotlin';
  const filename = window.prompt('Nombre de archivo opcional (ej. Main.kt):', '') || '';
  editor.chain().focus().setCodeBlock({ language: lang.trim().toLowerCase(), filename: filename.trim() }).run();
}

function buildSlashItems(editor, opts) {
  return [
    { label: 'Título H2', hint: 'Encabezado de sección', action: () => editor.chain().focus().toggleHeading({ level: 2 }).run() },
    { label: 'Título H3', hint: 'Subsección', action: () => editor.chain().focus().toggleHeading({ level: 3 }).run() },
    { label: 'Imagen (URL)', hint: 'Figura redimensionable', action: () => promptImageUrl(editor) },
    { label: 'Biblioteca S3', hint: 'Subir o elegir imagen/video', action: () => opts.onOpenMediaLibrary?.() },
    { label: 'Video', hint: 'YouTube / Vimeo / MP4', action: () => promptVideo(editor) },
    { label: '2 columnas (50/50)', hint: 'Layout lado a lado', action: () => insertColumns(editor, 'cols-2') },
    { label: '2 columnas (33/67)', hint: 'Imagen izq + texto der', action: () => insertColumns(editor, 'cols-2-33-67') },
    { label: '2 columnas (67/33)', hint: 'Texto izq + imagen der', action: () => insertColumns(editor, 'cols-2-67-33') },
    { label: '3 columnas', hint: 'Grilla de 3 bloques', action: () => insertColumns(editor, 'cols-3') },
    { label: 'Callout Info', hint: 'Nota destacada', action: () => insertCallout(editor, 'info') },
    { label: 'Callout Tip', hint: 'Consejo útil', action: () => insertCallout(editor, 'tip') },
    { label: 'Callout Advertencia', hint: 'Aviso importante', action: () => insertCallout(editor, 'warning') },
    { label: 'Bloque de código', hint: 'Con botón de copia', action: () => promptCodeBlock(editor) },
    { label: 'Tabla (3x3)', hint: 'Con encabezados', action: () => editor.chain().focus().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run() },
    { label: 'Acordeón', hint: 'Bloque desplegable', action: () => insertDetails(editor) },
    { label: 'Separador', hint: 'Línea horizontal', action: () => editor.chain().focus().setHorizontalRule().run() },
  ];
}

function mount(hostElement, opts = {}) {
  hostElement.innerHTML = '';
  const root = document.createElement('div');
  root.className = 'tt-editor-shell';

  const toolbar = document.createElement('div');
  toolbar.className = 'tt-toolbar';

  const editorHost = document.createElement('div');
  editorHost.className = 'tt-editor-surface prose';

  const sourceArea = document.createElement('textarea');
  sourceArea.className = 'tt-source-area font-mono';
  sourceArea.style.display = 'none';

  const statusBar = document.createElement('div');
  statusBar.className = 'tt-statusbar font-mono';

  const slashMenu = document.createElement('div');
  slashMenu.className = 'tt-slash-menu';
  slashMenu.style.display = 'none';

  root.appendChild(toolbar);
  root.appendChild(editorHost);
  root.appendChild(sourceArea);
  root.appendChild(statusBar);
  root.appendChild(slashMenu);
  hostElement.appendChild(root);

  let sourceMode = false;
  let slashOpen = false;
  let slashRange = null;

  const closeSlash = () => {
    slashOpen = false;
    slashRange = null;
    slashMenu.style.display = 'none';
  };

  const editor = new Editor({
    element: editorHost,
    extensions: buildExtensions(opts.placeholder),
    content: opts.initialHtml || '',
    editorProps: {
      handleDrop: (_view, event) => {
        const files = event.dataTransfer?.files;
        if (files && files.length > 0 && opts.onUploadFile) {
          event.preventDefault();
          Array.from(files).forEach((f) => opts.onUploadFile(f));
          return true;
        }
        return false;
      },
      handlePaste: (_view, event) => {
        const files = event.clipboardData?.files;
        if (files && files.length > 0 && opts.onUploadFile) {
          const mediaFile = Array.from(files).find((f) => f.type.startsWith('image/') || f.type.startsWith('video/'));
          if (mediaFile) {
            event.preventDefault();
            opts.onUploadFile(mediaFile);
            return true;
          }
        }
        return false;
      },
      handleKeyDown: (_view, event) => {
        if (event.key === 'Escape' && slashOpen) {
          closeSlash();
          return true;
        }
        return false;
      },
    },
    onUpdate: ({ editor: ed }) => {
      const html = ed.getHTML();
      opts.onChange?.(html);
      updateStatus();
      refreshToolbar();
      checkSlashTrigger();
    },
    onSelectionUpdate: () => {
      refreshToolbar();
      checkSlashTrigger();
    },
  });

  const slashItems = buildSlashItems(editor, opts);

  const checkSlashTrigger = () => {
    const { from, empty } = editor.state.selection;
    if (!empty) return closeSlash();
    const $from = editor.state.doc.resolve(from);
    const textBefore = $from.parent.textBetween(0, $from.parentOffset, '\n', '\0');
    const m = textBefore.match(/(?:^|\s)\/([a-z0-9áéíóúñ ]*)$/i);
    if (!m) return closeSlash();

    const query = m[1].trim().toLowerCase();
    const filtered = slashItems.filter(
      (item) => !query || item.label.toLowerCase().includes(query) || item.hint.toLowerCase().includes(query)
    );
    if (filtered.length === 0) return closeSlash();

    slashRange = { from: from - m[1].length - 1, to: from };
    slashMenu.innerHTML = '';
    filtered.forEach((item) => {
      const row = document.createElement('button');
      row.type = 'button';
      row.className = 'tt-slash-item';
      row.innerHTML = `<strong>${item.label}</strong><span>${item.hint}</span>`;
      row.addEventListener('mousedown', (e) => {
        e.preventDefault();
        if (slashRange) {
          editor.chain().focus().deleteRange(slashRange).run();
        }
        closeSlash();
        item.action();
      });
      slashMenu.appendChild(row);
    });
    slashOpen = true;
    slashMenu.style.display = 'block';
  };

  const getStats = () => {
    const words = editor.storage.characterCount.words();
    const chars = editor.storage.characterCount.characters();
    const minutes = Math.max(1, Math.ceil(words / 200));
    return { words, chars, minutes };
  };

  const updateStatus = () => {
    const { words, chars, minutes } = getStats();
    statusBar.textContent = `${words} palabras · ${chars} caracteres · ~${minutes} min lectura · Tip: escribe "/" para insertar bloques`;
  };

  const toggleSource = () => {
    sourceMode = !sourceMode;
    if (sourceMode) {
      sourceArea.value = editor.getHTML();
      editorHost.style.display = 'none';
      sourceArea.style.display = 'block';
      closeSlash();
    } else {
      editor.commands.setContent(sourceArea.value, false);
      opts.onChange?.(editor.getHTML());
      sourceArea.style.display = 'none';
      editorHost.style.display = 'block';
      updateStatus();
    }
    refreshToolbar();
  };

  sourceArea.addEventListener('input', () => {
    opts.onChange?.(sourceArea.value);
  });

  const blockSelect = document.createElement('select');
  blockSelect.className = 'tt-select';
  [
    { v: 'p', l: 'Párrafo' },
    { v: 'h1', l: 'Título 1' },
    { v: 'h2', l: 'Título 2' },
    { v: 'h3', l: 'Título 3' },
    { v: 'h4', l: 'Título 4' },
  ].forEach(({ v, l }) => {
    const opt = document.createElement('option');
    opt.value = v;
    opt.textContent = l;
    blockSelect.appendChild(opt);
  });
  blockSelect.addEventListener('change', () => {
    const v = blockSelect.value;
    if (v === 'p') editor.chain().focus().setParagraph().run();
    else editor.chain().focus().toggleHeading({ level: parseInt(v.slice(1), 10) }).run();
  });

  const btnBold = makeButton('<b>B</b>', 'Negrita', () => editor.chain().focus().toggleBold().run());
  const btnItalic = makeButton('<i>I</i>', 'Cursiva', () => editor.chain().focus().toggleItalic().run());
  const btnUnderline = makeButton('<u>U</u>', 'Subrayado', () => editor.chain().focus().toggleUnderline().run());
  const btnStrike = makeButton('<s>S</s>', 'Tachado', () => editor.chain().focus().toggleStrike().run());
  const btnHighlight = makeButton('🖍', 'Resaltar', () => editor.chain().focus().toggleHighlight().run());
  const btnCode = makeButton('&lt;/&gt;', 'Código inline', () => editor.chain().focus().toggleCode().run());
  const btnQuote = makeButton('❝', 'Cita', () => editor.chain().focus().toggleBlockquote().run());
  const btnCodeBlock = makeButton('⧠ Code', 'Bloque de código con copia', () => promptCodeBlock(editor));

  const btnBullet = makeButton('• Lista', 'Lista con viñetas', () => editor.chain().focus().toggleBulletList().run());
  const btnOrdered = makeButton('1. Lista', 'Lista numerada', () => editor.chain().focus().toggleOrderedList().run());

  const btnAlignL = makeButton('≡', 'Alinear izquierda', () => editor.chain().focus().setTextAlign('left').run());
  const btnAlignC = makeButton('═', 'Centrar texto', () => editor.chain().focus().setTextAlign('center').run());
  const btnAlignR = makeButton('≣', 'Alinear derecha', () => editor.chain().focus().setTextAlign('right').run());

  const btnLink = makeButton('🔗', 'Insertar enlace', () => {
    const prev = editor.getAttributes('link').href || 'https://';
    const url = window.prompt('URL del enlace:', prev);
    if (url === null) return;
    if (!url.trim()) editor.chain().focus().unsetLink().run();
    else editor.chain().focus().setLink({ href: url.trim() }).run();
  });

  const btnImage = makeButton('🖼 Img', 'Insertar imagen por URL', () => promptImageUrl(editor));
  const btnMedia = makeButton('☁ S3', 'Biblioteca de medios (subir o elegir imagen/video)', () => opts.onOpenMediaLibrary?.());
  const btnVideo = makeButton('🎬 Video', 'Insertar video YouTube / Vimeo / local', () => promptVideo(editor));

  const layoutSelect = document.createElement('select');
  layoutSelect.className = 'tt-select';
  [
    { v: '', l: '⊞ Columnas...' },
    { v: 'cols-2', l: '2 cols (50/50)' },
    { v: 'cols-2-33-67', l: '2 cols (33/67)' },
    { v: 'cols-2-67-33', l: '2 cols (67/33)' },
    { v: 'cols-3', l: '3 columnas' },
  ].forEach(({ v, l }) => {
    const o = document.createElement('option');
    o.value = v;
    o.textContent = l;
    layoutSelect.appendChild(o);
  });
  layoutSelect.addEventListener('change', () => {
    if (layoutSelect.value) {
      insertColumns(editor, layoutSelect.value);
      layoutSelect.value = '';
    }
  });

  const calloutSelect = document.createElement('select');
  calloutSelect.className = 'tt-select';
  [
    { v: '', l: '💡 Callout...' },
    { v: 'info', l: 'Nota (Info)' },
    { v: 'tip', l: 'Tip' },
    { v: 'warning', l: 'Advertencia' },
    { v: 'important', l: 'Importante' },
    { v: 'caution', l: 'Precaución' },
  ].forEach(({ v, l }) => {
    const o = document.createElement('option');
    o.value = v;
    o.textContent = l;
    calloutSelect.appendChild(o);
  });
  calloutSelect.addEventListener('change', () => {
    if (calloutSelect.value) {
      insertCallout(editor, calloutSelect.value);
      calloutSelect.value = '';
    }
  });

  const btnTable = makeButton('▦ Tabla', 'Insertar tabla 3x3', () => editor.chain().focus().insertTable({ rows: 3, cols: 3, withHeaderRow: true }).run());
  const btnDetails = makeButton('▾ Acordeón', 'Bloque desplegable', () => insertDetails(editor));
  const btnHr = makeButton('―', 'Línea divisoria', () => editor.chain().focus().setHorizontalRule().run());
  const btnUndo = makeButton('↶', 'Deshacer', () => editor.chain().focus().undo().run());
  const btnRedo = makeButton('↷', 'Rehacer', () => editor.chain().focus().redo().run());
  const btnSource = makeButton('HTML', 'Ver / editar HTML', () => toggleSource());

  [
    blockSelect, makeSep(),
    btnBold, btnItalic, btnUnderline, btnStrike, btnHighlight, btnCode, makeSep(),
    btnAlignL, btnAlignC, btnAlignR, makeSep(),
    btnBullet, btnOrdered, btnQuote, btnCodeBlock, makeSep(),
    btnLink, btnImage, btnMedia, btnVideo, makeSep(),
    layoutSelect, calloutSelect, btnTable, btnDetails, btnHr, makeSep(),
    btnUndo, btnRedo, btnSource,
  ].forEach((el) => toolbar.appendChild(el));

  const tableBar = document.createElement('div');
  tableBar.className = 'tt-table-bar';
  tableBar.style.display = 'none';
  tableBar.appendChild(makeButton('+ Fila', 'Agregar fila debajo', () => editor.chain().focus().addRowAfter().run()));
  tableBar.appendChild(makeButton('− Fila', 'Eliminar fila', () => editor.chain().focus().deleteRow().run()));
  tableBar.appendChild(makeButton('+ Col', 'Agregar columna', () => editor.chain().focus().addColumnAfter().run()));
  tableBar.appendChild(makeButton('− Col', 'Eliminar columna', () => editor.chain().focus().deleteColumn().run()));
  tableBar.appendChild(makeButton('✕ Tabla', 'Eliminar tabla', () => editor.chain().focus().deleteTable().run()));
  root.insertBefore(tableBar, editorHost);

  const refreshToolbar = () => {
    btnBold.classList.toggle('is-active', editor.isActive('bold'));
    btnItalic.classList.toggle('is-active', editor.isActive('italic'));
    btnUnderline.classList.toggle('is-active', editor.isActive('underline'));
    btnStrike.classList.toggle('is-active', editor.isActive('strike'));
    btnHighlight.classList.toggle('is-active', editor.isActive('highlight'));
    btnCode.classList.toggle('is-active', editor.isActive('code'));
    btnQuote.classList.toggle('is-active', editor.isActive('blockquote'));
    btnCodeBlock.classList.toggle('is-active', editor.isActive('codeBlock'));
    btnBullet.classList.toggle('is-active', editor.isActive('bulletList'));
    btnOrdered.classList.toggle('is-active', editor.isActive('orderedList'));
    btnLink.classList.toggle('is-active', editor.isActive('link'));
    btnSource.classList.toggle('is-active', sourceMode);
    tableBar.style.display = editor.isActive('table') && !sourceMode ? 'flex' : 'none';

    if (editor.isActive('heading', { level: 1 })) blockSelect.value = 'h1';
    else if (editor.isActive('heading', { level: 2 })) blockSelect.value = 'h2';
    else if (editor.isActive('heading', { level: 3 })) blockSelect.value = 'h3';
    else if (editor.isActive('heading', { level: 4 })) blockSelect.value = 'h4';
    else blockSelect.value = 'p';
  };

  updateStatus();
  refreshToolbar();

  return {
    getHtml: () => (sourceMode ? sourceArea.value : editor.getHTML()),
    setHtml: (html) => {
      if (sourceMode) {
        sourceArea.value = html || '';
      } else {
        editor.commands.setContent(html || '', false);
      }
      updateStatus();
    },
    insertMedia: (asset) => {
      if (!asset || !asset.url) return false;
      const isVideo = (asset.contentType || '').startsWith('video/');
      const safeUrl = String(asset.url);
      const safeAlt = String(asset.altText || asset.originalName || '').replace(/"/g, '&quot;');
      const fallbackHtml = isVideo
        ? `<div class="video-embed"><video controls preload="metadata" src="${safeUrl}" title="${safeAlt}"></video></div>`
        : `<figure class="media-figure media-align-center w-100"><img src="${safeUrl}" alt="${safeAlt}" loading="lazy" decoding="async"></figure>`;

      if (sourceMode) {
        sourceArea.value = (sourceArea.value ? sourceArea.value + '\n' : '') + fallbackHtml;
        opts.onChange?.(sourceArea.value);
        return true;
      }

      const nodeJson = isVideo
        ? {
            type: 'videoEmbed',
            attrs: { provider: 'local', src: safeUrl, title: asset.originalName || 'Video' },
          }
        : {
            type: 'mediaFigure',
            attrs: {
              src: safeUrl,
              alt: asset.altText || asset.originalName || '',
              caption: '',
              align: 'center',
              width: 100,
            },
          };

      let inserted = false;
      try {
        const { doc, selection } = editor.state;
        const pos = selection.$from && selection.$from.depth >= 1
          ? selection.$from.after(1)
          : doc.content.size;
        const targetPos = Number.isFinite(pos) ? Math.min(pos, doc.content.size) : doc.content.size;
        inserted = editor.chain().focus().insertContentAt(targetPos, nodeJson).run();
      } catch (_err) {
        inserted = false;
      }

      if (!inserted) {
        try {
          inserted = editor.chain().insertContentAt(editor.state.doc.content.size, nodeJson).run();
        } catch (_err) {
          inserted = false;
        }
      }

      if (!inserted) {
        editor.commands.setContent((editor.getHTML() || '') + fallbackHtml, true);
        inserted = true;
      }

      opts.onChange?.(editor.getHTML());
      updateStatus();
      return inserted;
    },
    getStats,
    toggleSource,
    destroy: () => {
      editor.destroy();
      hostElement.innerHTML = '';
    },
  };
}

window.BlogEditor = { mount };
