(function () {
    'use strict';

    if (window.__magicBoxAutofillGuard) {
        return;
    }

    function isPasswordInput(field) {
        return !!field && field.tagName === 'INPUT'
                && (field.type || '').toLowerCase() === 'password';
    }

    function notifyAutofillMode(field) {
        try {
            if (window.MagicBoxAutofill
                    && typeof window.MagicBoxAutofill.setPasswordField === 'function') {
                window.MagicBoxAutofill.setPasswordField(isPasswordInput(field));
            }
        } catch (error) {
        }
    }

    function isCredentialField(field) {
        if (field.tagName === 'INPUT' && (field.type || '').toLowerCase() === 'password') {
            return true;
        }
        if (field.tagName === 'INPUT' && (field.type || '').toLowerCase() === 'search') {
            return false;
        }

        var form = field.form || null;
        if (!form) {
            var parent = field.parentElement;
            while (parent && parent !== document.documentElement) {
                if (parent.tagName === 'FORM') {
                    form = parent;
                    break;
                }
                parent = parent.parentElement;
            }
        }
        if (!form || !form.querySelector || !form.querySelector('input[type="password"]')) {
            return false;
        }

        var hints = (field.getAttribute('autocomplete') || '').toLowerCase();
        if (hints.indexOf('username') >= 0
                || hints.indexOf('email') >= 0
                || hints.indexOf('current-password') >= 0
                || hints.indexOf('new-password') >= 0) {
            return true;
        }

        var type = (field.type || '').toLowerCase();
        if (type === 'email' || type === 'tel') {
            return true;
        }

        var text = ((field.name || '') + ' ' + (field.id || '') + ' '
                + (field.getAttribute('placeholder') || '') + ' '
                + (field.getAttribute('aria-label') || '')).toLowerCase();
        return text.indexOf('username') >= 0
                || text.indexOf('user_name') >= 0
                || text.indexOf('user-name') >= 0
                || text.indexOf('userid') >= 0
                || text.indexOf('user_id') >= 0
                || text.indexOf('loginname') >= 0
                || text.indexOf('login_name') >= 0
                || text.indexOf('login-name') >= 0
                || text.indexOf('loginuser') >= 0
                || text.indexOf('login_user') >= 0
                || text.indexOf('login-user') >= 0
                || text.indexOf('loginid') >= 0
                || text.indexOf('login_id') >= 0
                || text.indexOf('login-id') >= 0
                || text.indexOf('userlogin') >= 0
                || text.indexOf('user_login') >= 0
                || text.indexOf('user-login') >= 0
                || text.indexOf('account') >= 0
                || text.indexOf('email') >= 0
                || text.indexOf('mail') >= 0
                || text.indexOf('phone') >= 0
                || text.indexOf('mobile') >= 0
                || text.indexOf('手机') >= 0
                || text.indexOf('邮箱') >= 0
                || text.indexOf('用户名') >= 0
                || text.indexOf('帐号') >= 0
                || text.indexOf('账号') >= 0
                || field.name === 'user'
                || field.id === 'user'
                || field.name === 'login'
                || field.id === 'login';
    }

    function apply() {
        var fields = document.querySelectorAll('input, textarea');
        for (var i = 0; i < fields.length; i++) {
            var field = fields[i];
            if (field.tagName === 'INPUT') {
                var type = (field.type || 'text').toLowerCase();
                if (type === 'password') {
                    continue;
                }
                if (type === 'hidden' || type === 'submit' || type === 'button'
                        || type === 'reset' || type === 'checkbox' || type === 'radio'
                        || type === 'file' || type === 'image' || type === 'range'
                        || type === 'color' || type === 'date' || type === 'datetime-local'
                        || type === 'month' || type === 'week' || type === 'time') {
                    continue;
                }
            }

            if (isCredentialField(field)) {
                if (field.tagName === 'INPUT') {
                    var credentialType = (field.type || '').toLowerCase();
                    var autocomplete = (field.getAttribute('autocomplete') || '').toLowerCase();
                    if (credentialType !== 'password'
                            && (!autocomplete || autocomplete === 'off' || autocomplete === 'on')) {
                        field.setAttribute(
                                'autocomplete',
                                credentialType === 'email' ? 'email' : 'username');
                    }
                }
                continue;
            }

            if ((field.getAttribute('autocomplete') || '').toLowerCase() !== 'off') {
                field.setAttribute('autocomplete', 'off');
            }
        }
    }

    var applyScheduled = false;
    function scheduleApply() {
        if (applyScheduled) {
            return;
        }
        applyScheduled = true;
        setTimeout(function () {
            applyScheduled = false;
            apply();
        }, 0);
    }

    window.__magicBoxAutofillGuard = apply;
    document.addEventListener('focusin', function (event) {
        var target = event.composedPath ? event.composedPath()[0] : event.target;
        if (target) {
            notifyAutofillMode(target);
            apply();
        }
    }, true);
    document.addEventListener('focusout', function (event) {
        notifyAutofillMode(event.relatedTarget);
    }, true);
    function prepareAutofillForPointer(event) {
        var target = event.composedPath ? event.composedPath()[0] : event.target;
        if (target && !isPasswordInput(target)) {
            notifyAutofillMode(target);
        }
    }
    document.addEventListener('pointerdown', prepareAutofillForPointer, true);
    document.addEventListener('touchstart', prepareAutofillForPointer, true);
    document.addEventListener('mousedown', prepareAutofillForPointer, true);

    if (document.documentElement) {
        apply();
    }
    if (document.activeElement) {
        notifyAutofillMode(document.activeElement);
    }
    var observer = new MutationObserver(scheduleApply);
    observer.observe(document, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ['type', 'autocomplete', 'name', 'id']
    });
})();
