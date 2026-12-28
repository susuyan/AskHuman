/* Android WebView bridge shim for shared WebMarkdown resources.
 *
 * Bridges iOS WKWebView `window.webkit.messageHandlers[name].postMessage(payload)` calls to
 * Android `@JavascriptInterface` `window.AHAndroidBridge.postMessage(name, json)` without
 * forking `render.js`, `style.css`, `notes.js`, `find.js`, or `annotator.js`.
 */
(function () {
  'use strict';

  var ASYNC_HANDLERS = {
    drawDiagram: true,
    documentThumbnail: true
  };

  var pendingRequests = Object.create(null);
  var nextRequestId = 1;

  function safeStringify(value) {
    try {
      if (value === undefined) return 'null';
      return JSON.stringify(value);
    } catch (err) {
      return JSON.stringify(String(value));
    }
  }

  function invokeNative(name, payloadJson) {
    if (window.AHAndroidBridge && typeof window.AHAndroidBridge.postMessage === 'function') {
      window.AHAndroidBridge.postMessage(String(name), payloadJson);
    }
  }

  window.__ahAndroidResolve = function (id, value) {
    var entry = pendingRequests[id];
    if (!entry) return;
    delete pendingRequests[id];
    entry.resolve(value);
  };

  window.__ahAndroidReject = function (id, reason) {
    var entry = pendingRequests[id];
    if (!entry) return;
    delete pendingRequests[id];
    entry.reject(new Error(String(reason || 'Android bridge request failed')));
  };

  function createHandler(name) {
    return {
      postMessage: function (payload) {
        if (ASYNC_HANDLERS[name]) {
          return new Promise(function (resolve, reject) {
            var reqId = nextRequestId++;
            pendingRequests[reqId] = { resolve: resolve, reject: reject };
            try {
              var envelope = safeStringify({
                requestId: reqId,
                payload: payload === undefined ? null : payload
              });
              invokeNative(name, envelope);
            } catch (err) {
              delete pendingRequests[reqId];
              reject(err);
            }
          });
        }
        invokeNative(name, safeStringify(payload));
        return undefined;
      }
    };
  }

  var handlerCache = Object.create(null);
  var handlersProxy = typeof Proxy === 'function'
    ? new Proxy(handlerCache, {
        get: function (target, prop) {
          if (typeof prop !== 'string') return target[prop];
          if (!target[prop]) target[prop] = createHandler(prop);
          return target[prop];
        },
        has: function (_target, prop) {
          return typeof prop === 'string';
        }
      })
    : handlerCache;

  if (typeof Proxy !== 'function') {
    [
      'ready', 'height', 'rendered', 'copy', 'expand', 'openLink',
      'openInlineAsset', 'loadInlineImage', 'registerHtml', 'htmlSelection',
      'failed', 'log', 'selection', 'noteTap', 'notes', 'find', 'source',
      'drawDiagram', 'documentThumbnail', 'ahHtmlAnnotate'
    ].forEach(function (name) {
      handlerCache[name] = createHandler(name);
    });
  }

  window.webkit = window.webkit || {};
  window.webkit.messageHandlers = handlersProxy;

  // Rewrite `ah-html://sandbox/<token>` iframe assignments to the virtual HTTPS origin
  // (`https://sandbox.askhuman.invalid/sandbox/<token>`) so Chromium enforces full HTTP CSP headers
  // and `postMessage` consistently across every Android WebView version.
  var iframeSrcDesc = typeof HTMLIFrameElement !== 'undefined'
    ? Object.getOwnPropertyDescriptor(HTMLIFrameElement.prototype, 'src')
    : null;
  if (iframeSrcDesc && typeof iframeSrcDesc.set === 'function') {
    Object.defineProperty(HTMLIFrameElement.prototype, 'src', {
      configurable: true,
      enumerable: iframeSrcDesc.enumerable,
      get: function () {
        return iframeSrcDesc.get ? iframeSrcDesc.get.call(this) : this.getAttribute('src');
      },
      set: function (value) {
        var str = String(value || '');
        if (str.indexOf('ah-html://sandbox/') === 0) {
          str = 'https://sandbox.askhuman.invalid/sandbox/' + str.slice('ah-html://sandbox/'.length);
        }
        iframeSrcDesc.set.call(this, str);
      }
    });
  }

  // Track explicit Compose light/dark theme so `style.css`, `render.js`, `find.js`, and
  // inline HTML previews match the in-app theme even when it differs from OS night mode.
  var forcedDark = null;
  var darkMediaListeners = [];
  var nativeMatchMedia = typeof window.matchMedia === 'function'
    ? window.matchMedia.bind(window)
    : null;

  function isDarkActive() {
    if (forcedDark !== null) return forcedDark;
    return nativeMatchMedia ? nativeMatchMedia('(prefers-color-scheme: dark)').matches : false;
  }

  if (nativeMatchMedia) {
    window.matchMedia = function (query) {
      var trimmed = String(query || '').trim();
      if (trimmed === '(prefers-color-scheme: dark)' || trimmed === 'prefers-color-scheme: dark') {
        var realMql = nativeMatchMedia(query);
        var wrapped = {
          media: realMql.media,
          onchange: null,
          get matches() {
            return isDarkActive();
          },
          addEventListener: function (type, listener) {
            if (type === 'change' && typeof listener === 'function') {
              darkMediaListeners.push({ mql: wrapped, fn: listener });
            }
          },
          removeEventListener: function (type, listener) {
            if (type !== 'change') return;
            darkMediaListeners = darkMediaListeners.filter(function (entry) {
              return entry.fn !== listener;
            });
          },
          addListener: function (listener) {
            if (typeof listener === 'function') {
              darkMediaListeners.push({ mql: wrapped, fn: listener });
            }
          },
          removeListener: function (listener) {
            darkMediaListeners = darkMediaListeners.filter(function (entry) {
              return entry.fn !== listener;
            });
          }
        };
        return wrapped;
      }
      return nativeMatchMedia(query);
    };
  }

  // Android typography and theme override stylesheet.
  // Replaces Apple-only `-apple-system-body` and `-apple-system-caption1` while preserving
  // 100% of `style.css` and `render.js` table layout, sticky columns, and card mode rules.
  var STYLE_ID = 'ah-android-overrides';
  var currentFontScale = 1.0;

  function buildOverrideCss(fontScale, dark) {
    var scale = (typeof fontScale === 'number' && isFinite(fontScale) && fontScale > 0)
      ? Math.max(0.5, Math.min(3.5, fontScale))
      : 1.0;
    var bodyPx = (17 * scale).toFixed(2).replace(/\.00$/, '');
    var captionPx = (12 * scale).toFixed(2).replace(/\.00$/, '');

    var themeVars = dark
      ? [
          '--fg: #dedee2;',
          '--heading: #f5f5f7;',
          '--marker: #aaadb4;',
          '--pre: #202124;',
          '--row-line: #f6f8ff29;',
          '--fg2: rgba(235, 235, 245, 0.6);',
          '--link: #75b2ff;',
          '--ok: #30d158;',
          '--code-bg: #f5f5f518;',
          '--border: rgba(84, 84, 88, 0.65);',
          '--surface: #1c1c1e;',
          '--quote-border: rgba(235, 235, 245, 0.3);',
          '--btn-bg: rgba(60, 60, 67, 0.85);',
          '--note: #bf5af2;',
          '--wait: #ff9f0a;'
        ].join(' ')
      : [
          '--fg: #303033;',
          '--heading: #18181b;',
          '--marker: #737783;',
          '--pre: #f3f4f6;',
          '--row-line: #0a142321;',
          '--fg2: rgba(60, 60, 67, 0.6);',
          '--link: #1857c8;',
          '--ok: #34c759;',
          '--code-bg: #18181b15;',
          '--border: rgba(60, 60, 67, 0.29);',
          '--surface: #ffffff;',
          '--quote-border: rgba(60, 60, 67, 0.3);',
          '--btn-bg: rgba(255, 255, 255, 0.85);',
          '--note: #af52de;',
          '--wait: #ff9500;'
        ].join(' ');

    var highlightRule = dark
      ? '.ah-hl { color: var(--hl-d, inherit); }\n' +
        'pre code::highlight(ah-find), pre code *::highlight(ah-find) { background-color: rgba(255, 214, 10, 0.78); color: #111114; }\n' +
        'pre code::highlight(ah-find-current), pre code *::highlight(ah-find-current) { background-color: rgba(255, 159, 10, 0.92); color: #111114; }'
      : '.ah-hl { color: var(--hl-l, inherit); }\n' +
        'pre code::highlight(ah-find), pre code *::highlight(ah-find) { background-color: rgba(255, 214, 10, 0.72); color: #111114; }\n' +
        'pre code::highlight(ah-find-current), pre code *::highlight(ah-find-current) { background-color: rgba(255, 159, 10, 0.9); color: #111114; }';

    return [
      ':root {',
      '  color-scheme: ' + (dark ? 'dark' : 'light') + ';',
      '  --ah-font-sans: system-ui, "Roboto", "Noto Sans CJK SC", sans-serif;',
      '  --ah-body-size: ' + bodyPx + 'px;',
      '  --ah-caption-size: ' + captionPx + 'px;',
      '  --mono: ui-monospace, "Roboto Mono", Menlo, monospace;',
      '  ' + themeVars,
      '}',
      'body:not(.ah-source-page) {',
      '  font-family: var(--ah-font-sans);',
      '  font-size: var(--ah-body-size);',
      '  line-height: 1.43;',
      '}',
      '.has-bar > .blk-bar {',
      '  font-family: var(--ah-font-sans);',
      '  font-size: var(--ah-caption-size);',
      '  line-height: 1.33;',
      '}',
      highlightRule
    ].join('\n');
  }

  function applyOverrides() {
    var root = document.documentElement;
    var dark = isDarkActive();
    if (root) {
      root.setAttribute('data-theme', dark ? 'dark' : 'light');
      root.classList.toggle('theme-dark', dark);
      root.classList.toggle('theme-light', !dark);
    }
    var head = document.head || root;
    if (!head) return;
    var styleEl = document.getElementById(STYLE_ID);
    if (!styleEl) {
      styleEl = document.createElement('style');
      styleEl.id = STYLE_ID;
    }
    styleEl.textContent = buildOverrideCss(currentFontScale, dark);
    // Keep at the end of <head> so cascade overrides Apple-only font rules in style.css.
    head.appendChild(styleEl);
  }

  window.__ahAndroidSetTypography = function (fontScale) {
    if (typeof fontScale === 'number' && isFinite(fontScale) && fontScale > 0) {
      currentFontScale = fontScale;
    }
    applyOverrides();
    return 1;
  };

  window.__ahAndroidSetTheme = function (dark) {
    var nextDark = !!dark;
    var changed = forcedDark !== null && forcedDark !== nextDark;
    forcedDark = nextDark;
    applyOverrides();
    if (changed) {
      darkMediaListeners.slice().forEach(function (entry) {
        try {
          entry.fn.call(entry.mql, { matches: nextDark, media: '(prefers-color-scheme: dark)' });
        } catch (_e) {
          /* ignore listener failure */
        }
      });
    }
    return 1;
  };

  window.__ahAndroidConfigure = function (dark, fontScale) {
    if (typeof fontScale === 'number' && isFinite(fontScale) && fontScale > 0) {
      currentFontScale = fontScale;
    }
    window.__ahAndroidSetTheme(dark);
    return 1;
  };

  // Forward uncaught script errors and CSP violations to native diagnostics log.
  function logError(text) {
    try {
      window.webkit.messageHandlers.log.postMessage(String(text).slice(0, 500));
    } catch (_e) {
      /* ignore */
    }
  }
  window.addEventListener('error', function (e) {
    var file = (e.filename || '').split('/').pop();
    logError('script error: ' + e.message + ' (' + file + ':' + e.lineno + ')');
  });
  document.addEventListener('securitypolicyviolation', function (e) {
    logError('blocked by page policy: ' + e.violatedDirective + ' ' + String(e.blockedURI || '').slice(0, 80));
  });

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', applyOverrides);
  } else {
    applyOverrides();
  }
})();
