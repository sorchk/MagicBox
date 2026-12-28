(function () {
    'use strict';

    // 全键盘打开期间给可编辑元素加上 inputmode="none"，
    // 让 Chromium/WebView 不再请求系统输入法，同时保留物理按键事件输入。
    if (window.__magicBoxImeSuppress) {
        return;
    }

    var suppressed = false;
    var tracked = [];
    var applyScheduled = false;
    var recoveryPending = false;
    var lastFocusedEditable = null;
    var lastPointerAt = 0;

    function isEditable(element) {
        if (!element || element.nodeType !== 1) {
            return false;
        }
        var tag = element.tagName;
        if (tag === 'TEXTAREA') {
            return true;
        }
        if (tag === 'INPUT') {
            var type = (element.type || 'text').toLowerCase();
            return type !== 'hidden' && type !== 'submit' && type !== 'button'
                    && type !== 'reset' && type !== 'checkbox' && type !== 'radio'
                    && type !== 'file' && type !== 'image' && type !== 'range'
                    && type !== 'color' && type !== 'date' && type !== 'datetime-local'
                    && type !== 'month' && type !== 'week' && type !== 'time';
        }
        return element.isContentEditable === true
                || element.getAttribute('contenteditable') === 'true'
                || element.getAttribute('contenteditable') === '';
    }

    function parentOf(element) {
        if (element.parentElement) {
            return element.parentElement;
        }
        var root = element.getRootNode ? element.getRootNode() : null;
        return root && root.host ? root.host : null;
    }

    function findEditable(target) {
        var element = target && target.nodeType === 1 ? target : target && target.parentElement;
        while (element) {
            if (isEditable(element)) {
                return element;
            }
            element = parentOf(element);
        }
        return null;
    }

    function remember(element) {
        if (!element || !suppressed || !isEditable(element)) {
            return;
        }
        var known = false;
        for (var index = 0; index < tracked.length; index++) {
            if (tracked[index].element === element) {
                known = true;
                break;
            }
        }
        if (!known) {
            tracked.push({
                element: element,
                inputMode: element.getAttribute('inputmode')
            });
        }
        if (element.getAttribute('inputmode') !== 'none') {
            element.setAttribute('inputmode', 'none');
        }
    }

    function deepActiveElement() {
        var active = document.activeElement;
        while (active && active.shadowRoot && active.shadowRoot.activeElement) {
            active = active.shadowRoot.activeElement;
        }
        return active;
    }

    function applyToActiveElement() {
        if (!suppressed) {
            return;
        }
        var active = deepActiveElement();
        remember(findEditable(active));
    }

    function applyToDocument() {
        if (!suppressed) {
            return;
        }
        var fields = document.querySelectorAll('input, textarea, [contenteditable]');
        for (var index = 0; index < fields.length; index++) {
            remember(fields[index]);
        }
        applyToActiveElement();
    }

    function scheduleApply() {
        if (!suppressed || applyScheduled) {
            return;
        }
        applyScheduled = true;
        setTimeout(function () {
            applyScheduled = false;
            applyToDocument();
        }, 0);
    }

    function restore() {
        for (var index = 0; index < tracked.length; index++) {
            var item = tracked[index];
            if (item.element.getAttribute('inputmode') === 'none') {
                if (item.inputMode === null) {
                    item.element.removeAttribute('inputmode');
                } else {
                    item.element.setAttribute('inputmode', item.inputMode);
                }
            }
        }
        tracked = [];
    }

    function blurActive() {
        var active = deepActiveElement();
        var editable = findEditable(active) || lastFocusedEditable;
        lastFocusedEditable = null;
        if (editable && typeof editable.blur === 'function') {
            try {
                editable.blur();
            } catch (error) {
            }
        }
    }

    function postToChildren(message) {
        for (var index = 0; index < window.frames.length; index++) {
            try {
                window.frames[index].postMessage(message, '*');
            } catch (error) {
            }
        }
    }

    function setSuppressed(value, propagate) {
        var wasSuppressed = suppressed;
        suppressed = !!value;
        if (suppressed) {
            recoveryPending = false;
            applyToDocument();
        } else {
            restore();
            if (wasSuppressed) {
                // 输入框保持焦点时，WebView 可能缓存 inputmode。
                // 关闭全键盘后让当前焦点失焦，用户再次点击输入框时会重新读取已恢复的属性。
                blurActive();
                recoveryPending = true;
            }
        }
        if (propagate !== false) {
            postToChildren({
                __magicBoxImeSuppress: true,
                suppressed: suppressed
            });
        }
    }

    function handleFocus(event) {
        var target = event.composedPath ? event.composedPath()[0] : event.target;
        var editable = findEditable(target);
        if (!editable) {
            return;
        }
        if (suppressed) {
            lastFocusedEditable = editable;
            remember(editable);
        } else if (recoveryPending && Date.now() - lastPointerAt < 800) {
            requestSystemIme();
        }
    }

    function handlePointer(event) {
        var target = event.composedPath ? event.composedPath()[0] : event.target;
        var editable = findEditable(target);
        if (!editable) {
            return;
        }
        lastPointerAt = Date.now();
        if (suppressed) {
            lastFocusedEditable = editable;
            remember(editable);
        } else if (recoveryPending) {
            requestSystemIme();
        }
    }

    function requestSystemIme() {
        if (!recoveryPending || suppressed) {
            return;
        }
        try {
            if (window.MagicBoxIme
                    && typeof window.MagicBoxIme.showSystemIme === 'function'
                    && window.MagicBoxIme.showSystemIme() !== false) {
                recoveryPending = false;
            }
        } catch (error) {
        }
    }

    window.__magicBoxSetImeSuppressed = setSuppressed;
    window.addEventListener('message', function (event) {
        var data = event.data;
        if (data && data.__magicBoxImeSuppress === true) {
            setSuppressed(data.suppressed === true, true);
        } else if (data && data.__magicBoxImeSuppressQuery === true) {
            try {
                if (event.source) {
                    event.source.postMessage({
                        __magicBoxImeSuppress: true,
                        suppressed: suppressed
                    }, '*');
                }
            } catch (error) {
            }
        }
    });
    if (window.parent && window.parent !== window) {
        try {
            window.parent.postMessage({ __magicBoxImeSuppressQuery: true }, '*');
        } catch (error) {
        }
    }
    document.addEventListener('focus', handleFocus, true);
    document.addEventListener('focusin', handleFocus, true);
    document.addEventListener('pointerdown', handlePointer, true);
    document.addEventListener('touchstart', handlePointer, true);
    document.addEventListener('mousedown', handlePointer, true);

    var observer = new MutationObserver(function () {
        scheduleApply();
    });
    observer.observe(document, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ['inputmode', 'contenteditable', 'type']
    });

    applyToDocument();
})();
