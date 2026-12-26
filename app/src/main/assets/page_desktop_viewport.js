(function () {
  // “桌面宽屏”模式：无视页面自带的视口设置，固定按 1280 宽的桌面版布局
  // 渲染；不开放缩放，整页由外层滚动容器滚动。
  var DESKTOP_WIDTH = 1280;
  var RECHECK_DELAYS = [0, 500, 1500, 3000, 6000, 10000];

  function buildViewportContent() {
    return 'width=' + DESKTOP_WIDTH
      + ', initial-scale=1'
      + ', minimum-scale=1'
      + ', maximum-scale=1'
      + ', user-scalable=no';
  }

  function forceViewport() {
    var root = document.documentElement;
    if (!root) {
      return;
    }
    var content = buildViewportContent();
    var metas = document.querySelectorAll('meta[name="viewport"]');
    if (metas.length === 0) {
      var meta = document.createElement('meta');
      meta.setAttribute('name', 'viewport');
      meta.setAttribute('content', content);
      (document.head || root).appendChild(meta);
      return;
    }
    for (var index = 0; index < metas.length; index += 1) {
      if (metas[index].getAttribute('content') !== content) {
        metas[index].setAttribute('content', content);
      }
    }
  }

  if (typeof module !== 'undefined' && module.exports) {
    module.exports = {
      buildViewportContent: buildViewportContent,
      forceViewport: forceViewport
    };
    return;
  }

  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return;
  }

  function start() {
    for (var index = 0; index < RECHECK_DELAYS.length; index += 1) {
      setTimeout(forceViewport, RECHECK_DELAYS[index]);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', start);
    window.addEventListener('load', start);
  } else {
    start();
  }
})();
