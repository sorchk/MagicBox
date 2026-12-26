'use strict';

const assert = require('assert');

function runZoomApply(options) {
  const opts = options || {};
  const root = {
    attributes: {},
    scrollWidth: opts.scrollWidth || 360,
    hasAttribute(name) {
      return Object.prototype.hasOwnProperty.call(this.attributes, name);
    },
    setAttribute(name, value) {
      this.attributes[name] = String(value);
    }
  };
  if (opts.alreadyRewritten) {
    root.attributes['data-magicbox-zoom-viewport'] = '1280';
  }
  const head = {
    children: [],
    appendChild(node) {
      this.children.push(node);
    }
  };
  const metas = opts.metas || [
    {
      getAttribute(name) {
        return name === 'content' ? 'width=device-width, initial-scale=1' : null;
      },
      parentNode: {
        removeChild() {}
      }
    }
  ];
  const document = {
    readyState: 'loading',
    documentElement: root,
    head: head,
    body: { scrollWidth: opts.scrollWidth || 360 },
    querySelectorAll(selector) {
      assert.strictEqual(selector, 'meta[name="viewport"]');
      return metas;
    },
    createElement(tagName) {
      assert.strictEqual(tagName, 'meta');
      return {
        attributes: {},
        setAttribute(name, value) {
          this.attributes[name] = String(value);
        }
      };
    }
  };
  const window = {
    addEventListener() {}
  };
  global.window = window;
  global.document = document;
  delete require.cache[require.resolve('../app/src/main/assets/page_zoom_adapt.js')];
  const module = require('../app/src/main/assets/page_zoom_adapt.js');
  module.apply();
  const result = {
    width: root.attributes['data-magicbox-zoom-viewport'] || null,
    headMeta: head.children.length === 0 ? null : head.children[0].attributes
  };
  delete global.window;
  delete global.document;
  return result;
}

// 移动端视口页面在“自由缩放”模式下改成桌面宽度并放开缩放范围，才能缩小看整页。
{
  const result = runZoomApply({ scrollWidth: 360 });
  assert.strictEqual(result.width, '1280');
  assert.strictEqual(
    result.headMeta.content,
    'width=1280, initial-scale=1, minimum-scale=0.25, maximum-scale=5, user-scalable=yes'
  );
}

// 内容比默认桌面宽度更宽时按内容宽度展开，上限 1600。
{
  assert.strictEqual(runZoomApply({ scrollWidth: 1500 }).width, '1500');
  assert.strictEqual(runZoomApply({ scrollWidth: 3000 }).width, '1600');
}

// 没有 width=device-width 的页面（布局本就宽于屏幕，可正常缩小）不改写。
{
  const result = runZoomApply({
    metas: [
      {
        getAttribute(name) {
          return name === 'content' ? 'width=1280' : null;
        },
        parentNode: { removeChild() {} }
      }
    ]
  });
  assert.strictEqual(result.width, null);
  assert.strictEqual(result.headMeta, null);
}

// 已改写过的页面不重复改写。
{
  const result = runZoomApply({ alreadyRewritten: true });
  assert.strictEqual(result.headMeta, null);
}

function runDesktopApply(options) {
  const opts = options || {};
  const root = {};
  const head = {
    children: [],
    appendChild(node) {
      this.children.push(node);
    }
  };
  const metas = opts.metas || [
    {
      attributes: { name: 'viewport', content: 'width=device-width, initial-scale=1' },
      getAttribute(name) {
        return this.attributes[name] || null;
      },
      setAttribute(name, value) {
        this.attributes[name] = String(value);
      }
    }
  ];
  global.window = { addEventListener() {} };
  global.document = {
    readyState: 'complete',
    documentElement: root,
    head: head,
    querySelectorAll(selector) {
      assert.strictEqual(selector, 'meta[name="viewport"]');
      return metas;
    },
    createElement(tagName) {
      assert.strictEqual(tagName, 'meta');
      return {
        attributes: {},
        setAttribute(name, value) {
          this.attributes[name] = String(value);
        }
      };
    }
  };
  delete require.cache[require.resolve('../app/src/main/assets/page_desktop_viewport.js')];
  const module = require('../app/src/main/assets/page_desktop_viewport.js');
  module.forceViewport();
  const result = {
    content: metas.length === 0 ? null : metas[0].getAttribute('content'),
    createdMeta: head.children.length === 0 ? null : head.children[0].attributes
  };
  delete global.window;
  delete global.document;
  return result;
}

// 桌面宽屏模式：无视页面原有移动端视口，强制 1920 宽并放开 0.2~5 缩放。
{
  const result = runDesktopApply();
  assert.strictEqual(
    result.content,
    'width=1280, initial-scale=1, minimum-scale=1, maximum-scale=1, user-scalable=no'
  );
}

// 页面没有 viewport meta 时自建一个。
{
  const result = runDesktopApply({ metas: [] });
  assert.ok(result.createdMeta);
  assert.strictEqual(result.createdMeta.name, 'viewport');
  assert.strictEqual(
    result.createdMeta.content,
    'width=1280, initial-scale=1, minimum-scale=1, maximum-scale=1, user-scalable=no'
  );
}

function loadSizeReport() {
  delete require.cache[require.resolve('../app/src/main/assets/page_size_report.js')];
  return require('../app/src/main/assets/page_size_report.js');
}

function runSizeReport(elements, rootScrollHeight, bodyScrollHeight) {
  global.window = {
    scrollY: 0,
    getComputedStyle(node) {
      return node._style || {};
    }
  };
  global.document = {
    documentElement: { scrollWidth: 360, clientWidth: 360, scrollHeight: rootScrollHeight },
    body: {
      scrollWidth: 360,
      scrollHeight: bodyScrollHeight,
      children: elements,
      querySelectorAll() {
        return elements;
      }
    }
  };
  const result = loadSizeReport().contentHeight();
  delete global.window;
  delete global.document;
  return result;
}

// 高度按内容测量，不因视口高度而永不收缩。
{
  const result = runSizeReport(
    [
      {
        _style: {},
        getBoundingClientRect() {
          return { width: 360, height: 500, bottom: 500, top: 0 };
        }
      }
    ],
    800,
    800
  );
  assert.strictEqual(result, 800);
}

// 100vh 外壳里的内部滚动容器：高度要包含它的完整内容，否则桌面宽屏看不到下面。
{
  const result = runSizeReport(
    [
      {
        _style: { overflowY: 'auto' },
        scrollHeight: 3000,
        getBoundingClientRect() {
          return { width: 1280, height: 700, top: 60, bottom: 760 };
        }
      }
    ],
    760,
    760
  );
  assert.strictEqual(result, 3060);
}

// 超过上限时截断，避免 100vh 内容循环增长。
{
  const result = runSizeReport(
    [
      {
        _style: { overflowY: 'scroll' },
        scrollHeight: 50000,
        getBoundingClientRect() {
          return { width: 1280, height: 700, top: 0, bottom: 700 };
        }
      }
    ],
    700,
    700
  );
  assert.strictEqual(result, 12000);
}

console.log('page_scripts_check passed');
