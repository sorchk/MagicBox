(function () {
  // “自由缩放”模式：页面带 width=device-width 时布局宽度等于屏幕宽度，
  // WebView 会把最小缩放限制在 1，导致只能放大不能缩小。这里把视口改成
  // 桌面宽度并放开缩放范围，让双指可以缩小到看见整页。
  var ZOOM_DEFAULT_WIDTH = 1280;
  var ZOOM_MIN_WIDTH = 980;
  var ZOOM_MAX_WIDTH = 1600;
  var MIN_SCALE = 0.25;
  var MAX_SCALE = 5;
  var RECHECK_DELAYS = [0, 500, 1500, 3000, 6000, 10000];

  function decideZoomWidth(info) {
    if (!info || info.rewritten || !info.hasMobileViewport) {
      return null;
    }
    var contentWidth = Math.ceil(Number(info.scrollWidth) || 0);
    return Math.min(
      ZOOM_MAX_WIDTH,
      Math.max(ZOOM_DEFAULT_WIDTH, Math.max(ZOOM_MIN_WIDTH, contentWidth))
    );
  }

  function buildViewportContent(width) {
    return 'width=' + width
      + ', initial-scale=1'
      + ', minimum-scale=' + MIN_SCALE
      + ', maximum-scale=' + MAX_SCALE
      + ', user-scalable=yes';
  }

  function apply() {
    var root = document.documentElement;
    if (!root || root.hasAttribute('data-magicbox-zoom-viewport')) {
      return;
    }
    var metas = document.querySelectorAll('meta[name="viewport"]');
    var hasMobileViewport = false;
    for (var index = 0; index < metas.length; index += 1) {
      var content = (metas[index].getAttribute('content') || '').toLowerCase();
      if (content.indexOf('width=device-width') !== -1) {
        hasMobileViewport = true;
        break;
      }
    }
    var body = document.body;
    var scrollWidth = Math.max(root.scrollWidth, body ? body.scrollWidth : 0);
    var targetWidth = decideZoomWidth({
      rewritten: false,
      hasMobileViewport: hasMobileViewport,
      scrollWidth: scrollWidth
    });
    if (targetWidth === null) {
      return;
    }
    root.setAttribute('data-magicbox-zoom-viewport', String(targetWidth));
    for (var metaIndex = metas.length - 1; metaIndex >= 0; metaIndex -= 1) {
      metas[metaIndex].parentNode.removeChild(metas[metaIndex]);
    }
    var meta = document.createElement('meta');
    meta.setAttribute('name', 'viewport');
    meta.setAttribute('content', buildViewportContent(targetWidth));
    (document.head || root).appendChild(meta);
  }

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = {
      decideZoomWidth: decideZoomWidth,
      buildViewportContent: buildViewportContent,
      apply: apply
    };
    return;
  }

  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return;
  }

  function start() {
    for (var index = 0; index < RECHECK_DELAYS.length; index += 1) {
      setTimeout(apply, RECHECK_DELAYS[index]);
    }
  }

  if (document.readyState === 'complete') {
    start();
  } else {
    window.addEventListener('load', start);
  }
})();
