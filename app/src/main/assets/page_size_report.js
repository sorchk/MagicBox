(function () {
  // “桌面宽屏”模式：WebView 位于外层滚动容器里，需要把页面真实内容尺寸
  // 上报给外壳，外壳据此设置 WebView 大小并提供横竖滚动条。
  var MAX_WIDTH = 4096;
  var MAX_HEIGHT = 12000;
  var RECHECK_DELAYS = [0, 300, 800, 1500, 3000, 6000];

  function scrollX() {
    if (typeof window === 'undefined') {
      return 0;
    }
    return Number(window.scrollX) || 0;
  }

  function scrollY() {
    if (typeof window === 'undefined') {
      return 0;
    }
    return Number(window.scrollY) || 0;
  }

  function computedStyle(element) {
    if (typeof window === 'undefined' || typeof window.getComputedStyle !== 'function') {
      return null;
    }
    return window.getComputedStyle(element);
  }

  function contentHeight() {
    var docEl = document.documentElement;
    if (!docEl) {
      return 0;
    }
    var body = document.body;
    var height = Math.max(
      Number(docEl.scrollHeight) || 0,
      body ? Number(body.scrollHeight) || 0 : 0
    );
    var elements = body && typeof body.querySelectorAll === 'function'
      ? body.querySelectorAll('*')
      : [];
    for (var index = 0; index < elements.length; index += 1) {
      var element = elements[index];
      if (!element || typeof element.getBoundingClientRect !== 'function') {
        continue;
      }
      var rect = element.getBoundingClientRect();
      height = Math.max(height, rect.bottom + scrollY());
      var style = computedStyle(element);
      var overflowY = style && style.overflowY ? String(style.overflowY).toLowerCase() : '';
      if (overflowY === 'auto' || overflowY === 'scroll' || overflowY === 'overlay') {
        height = Math.max(height, rect.top + scrollY() + (Number(element.scrollHeight) || 0));
      }
    }
    return Math.max(0, Math.min(MAX_HEIGHT, Math.ceil(height)));
  }

  function contentWidth() {
    var docEl = document.documentElement;
    if (!docEl) {
      return 0;
    }
    var body = document.body;
    var width = Math.max(
      Number(docEl.scrollWidth) || 0,
      body ? Number(body.scrollWidth) || 0 : 0
    );
    var elements = body && typeof body.querySelectorAll === 'function'
      ? body.querySelectorAll('*')
      : [];
    for (var index = 0; index < elements.length; index += 1) {
      var element = elements[index];
      if (!element || typeof element.getBoundingClientRect !== 'function') {
        continue;
      }
      var rect = element.getBoundingClientRect();
      width = Math.max(width, rect.right + scrollX());
    }
    return Math.max(0, Math.min(MAX_WIDTH, Math.ceil(width)));
  }

  function report() {
    if (typeof window === 'undefined') {
      return;
    }
    var bridge = window.MagicBoxPage;
    if (!bridge || typeof bridge.reportSize !== 'function') {
      return;
    }
    try {
      bridge.reportSize(contentWidth(), contentHeight());
    } catch (error) {
      // 忽略桥接失败，等下一次复查。
    }
  }

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = {
      contentHeight: contentHeight,
      contentWidth: contentWidth,
      report: report
    };
    return;
  }

  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return;
  }

  var started = false;

  function start() {
    if (started) {
      return;
    }
    started = true;
    for (var index = 0; index < RECHECK_DELAYS.length; index += 1) {
      setTimeout(report, RECHECK_DELAYS[index]);
    }
    if (typeof window.addEventListener === 'function') {
      window.addEventListener('resize', report);
      window.addEventListener('load', report);
    }
    if (typeof MutationObserver === 'function' && document.documentElement) {
      var pending = false;
      var observer = new MutationObserver(function () {
        if (pending) {
          return;
        }
        pending = true;
        setTimeout(function () {
          pending = false;
          report();
        }, 300);
      });
      observer.observe(document.documentElement, {
        childList: true,
        subtree: true,
        attributes: true,
        characterData: true
      });
    }
    if (typeof ResizeObserver === 'function' && document.body) {
      var resizing = false;
      var resizeObserver = new ResizeObserver(function () {
        if (resizing) {
          return;
        }
        resizing = true;
        setTimeout(function () {
          resizing = false;
          report();
        }, 300);
      });
      resizeObserver.observe(document.body);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start);
    window.addEventListener('load', start);
  } else {
    start();
  }

  // 页面滚动或动态内容变化时也上报一次，避免外壳高度停留在旧值。
  if (typeof window.addEventListener === 'function') {
    window.addEventListener('scroll', report, true);
  }
})();
