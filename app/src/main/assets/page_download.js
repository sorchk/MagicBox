(function () {
  var id = __MAGICBOX_ID__;
  var url = __MAGICBOX_URL__;
  var fallbackName = __MAGICBOX_NAME__;
  var fallbackMime = __MAGICBOX_MIME__;
  var bridge = window.MagicBoxDownload;
  var CHUNK_SIZE = 512 * 1024;

  function reportFailure(message) {
    try {
      if (bridge) {
        bridge.fail(id, String(message || 'unknown error'));
      }
    } catch (error) {
      // The download is already gone; nothing else to report to.
    }
  }

  function save(blob, name, mime) {
    if (!bridge) {
      return;
    }
    var size = blob && typeof blob.size === 'number' ? blob.size : 0;
    try {
      bridge.begin(id, name || fallbackName, mime || fallbackMime, size);
    } catch (error) {
      return;
    }
    if (!size) {
      try {
        bridge.end(id);
      } catch (error) {
        // The host reports its own failures.
      }
      return;
    }
    var offset = 0;
    function nextChunk() {
      if (offset >= size) {
        try {
          bridge.end(id);
        } catch (error) {
          // The host reports its own failures.
        }
        return;
      }
      var reader = new FileReader();
      reader.onload = function () {
        var text = String(reader.result || '');
        var comma = text.indexOf(',');
        var base64 = comma >= 0 ? text.substring(comma + 1) : text;
        try {
          bridge.chunk(id, base64);
        } catch (error) {
          reportFailure(error && error.message ? error.message : 'write failed');
          return;
        }
        offset += CHUNK_SIZE;
        nextChunk();
      };
      reader.onerror = function () {
        reportFailure('read failed');
      };
      reader.readAsDataURL(blob.slice(offset, offset + CHUNK_SIZE));
    }
    nextChunk();
  }

  function nameFromDisposition(header) {
    if (!header) {
      return '';
    }
    var extended = /filename\*\s*=\s*([^;]+)/i.exec(header);
    if (extended) {
      var value = extended[1].trim().replace(/^"|"$/g, '');
      var separator = value.indexOf("''");
      if (separator >= 0) {
        value = value.substring(separator + 2);
      }
      try {
        return decodeURIComponent(value);
      } catch (error) {
        return value;
      }
    }
    var plain = /filename\s*=\s*("([^"]*)"|[^;]+)/i.exec(header);
    if (plain) {
      return (plain[2] !== undefined ? plain[2] : plain[1]).trim();
    }
    return '';
  }

  try {
    var store = window.__magicboxBlobStore;
    var known = null;
    if (typeof url === 'string' && url.indexOf('blob:') === 0 && store) {
      known = store.get(url);
    }
    if (known) {
      save(known, fallbackName, known.type || fallbackMime);
      return;
    }
    fetch(url, { credentials: 'include' })
      .then(function (response) {
        if (!response.ok) {
          throw new Error('HTTP ' + response.status);
        }
        var name = nameFromDisposition(response.headers.get('Content-Disposition'))
            || fallbackName;
        var mime = response.headers.get('Content-Type') || fallbackMime;
        return response.blob().then(function (blob) {
          save(blob, name, mime);
        });
      })
      .catch(function (error) {
        reportFailure(error && error.message ? error.message : 'fetch failed');
      });
  } catch (error) {
    reportFailure(error && error.message ? error.message : 'failed');
  }
})();
