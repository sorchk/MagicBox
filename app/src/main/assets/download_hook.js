(function () {
  if (window.__magicboxDownloadHookInstalled) {
    return;
  }
  window.__magicboxDownloadHookInstalled = true;

  var blobs = new Map();
  window.__magicboxBlobStore = blobs;

  var createObjectURL = window.URL && window.URL.createObjectURL;
  if (typeof createObjectURL !== 'function') {
    return;
  }
  window.URL.createObjectURL = function (value) {
    var url = createObjectURL.apply(window.URL, arguments);
    try {
      if (value && typeof value.size === 'number' && typeof url === 'string'
          && url.indexOf('blob:') === 0) {
        if (blobs.size >= 16) {
          var oldest = blobs.keys().next();
          if (!oldest.done) {
            blobs.delete(oldest.value);
          }
        }
        blobs.set(url, value);
      }
    } catch (error) {
      // Bookkeeping must never break the page's own object URLs.
    }
    return url;
  };
})();
