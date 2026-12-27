// Reads the visible sign-in form of the current page for Foyarr. Returns a JSON string.
// Runs inside the proxy's login page in the TV's WebView. Changes nothing except adding
// data-foyarr-ref attributes so fill.js can find the same elements again.
(function () {
  'use strict';
  var REF = 'data-foyarr-ref';
  var counter = Number(document.documentElement.getAttribute('data-foyarr-counter') || '0');

  function text(el) {
    return (el && (el.innerText || el.textContent) || '').replace(/\s+/g, ' ').trim();
  }

  function visible(el) {
    if (!el || el.hidden || el.getAttribute('aria-hidden') === 'true') return false;
    if (el.closest && el.closest('[hidden],[aria-hidden="true"]')) return false;
    var style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
    var rect = el.getBoundingClientRect();
    return rect.width > 1 && rect.height > 1;
  }

  function ref(el) {
    var value = el.getAttribute(REF);
    if (!value) {
      counter += 1;
      value = 'f' + counter;
      el.setAttribute(REF, value);
    }
    return value;
  }

  var forms = Array.prototype.slice.call(document.forms);
  function formIndex(el) {
    var form = el.form || (el.closest && el.closest('form'));
    var index = form ? forms.indexOf(form) : -1;
    return index >= 0 ? index : null;
  }

  function labelFor(el) {
    var parts = [];
    if (el.labels && el.labels.length) {
      for (var i = 0; i < el.labels.length; i++) {
        var clone = el.labels[i].cloneNode(true);
        var inner = clone.querySelectorAll('input,select,textarea,button');
        for (var j = 0; j < inner.length; j++) inner[j].remove();
        parts.push(text(clone));
      }
    }
    var aria = el.getAttribute('aria-label');
    if (aria) parts.push(aria);
    var labelledBy = el.getAttribute('aria-labelledby');
    if (labelledBy) {
      labelledBy.split(/\s+/).forEach(function (id) {
        var target = document.getElementById(id);
        if (target) parts.push(text(target));
      });
    }
    var label = parts.filter(Boolean).join(' ').trim();
    return label || null;
  }

  var FIELD_TYPES = ['', 'text', 'email', 'password', 'tel', 'number', 'search', 'url'];
  var fields = [];
  var inputs = document.querySelectorAll('input, textarea');
  for (var i = 0; i < inputs.length && fields.length < 12; i++) {
    var el = inputs[i];
    var type = (el.getAttribute('type') || (el.tagName === 'TEXTAREA' ? 'text' : '')).toLowerCase();
    if (FIELD_TYPES.indexOf(type) < 0 || el.disabled || el.readOnly || !visible(el)) continue;
    if (el.tabIndex < 0) continue;
    fields.push({
      ref: ref(el),
      type: type || 'text',
      name: el.getAttribute('name'),
      id: el.id || null,
      label: labelFor(el),
      placeholder: el.getAttribute('placeholder'),
      autocomplete: el.getAttribute('autocomplete'),
      inputMode: el.getAttribute('inputmode'),
      maxLength: el.maxLength > 0 ? el.maxLength : null,
      form: formIndex(el)
    });
  }

  var buttons = [];
  var clickables = document.querySelectorAll('button, input[type=submit], input[type=button], a[href], [role=button]');
  for (var k = 0; k < clickables.length && buttons.length < 20; k++) {
    var b = clickables[k];
    if (b.disabled || !visible(b)) continue;
    var tag = b.tagName;
    var label = tag === 'INPUT' ? (b.value || '') : (text(b) || b.getAttribute('aria-label') || b.getAttribute('title') || '');
    label = label.trim();
    if (!label || label.length > 80) continue;
    var kind;
    if (tag === 'A') {
      kind = 'link';
    } else if (tag === 'INPUT') {
      kind = b.type === 'submit' ? 'submit' : 'button';
    } else if (tag === 'BUTTON') {
      kind = (b.getAttribute('type') || 'submit').toLowerCase() === 'submit' && formIndex(b) !== null ? 'submit' : 'button';
    } else {
      kind = 'button';
    }
    buttons.push({ ref: ref(b), label: label, kind: kind, href: tag === 'A' ? b.href : null, form: formIndex(b) });
  }

  var errors = [];
  var errorNodes = document.querySelectorAll('[role=alert], [aria-live=assertive], .error, .alert-danger, .alert-error, .errors, [data-error]');
  for (var e = 0; e < errorNodes.length && errors.length < 3; e++) {
    var message = text(errorNodes[e]);
    if (message && visible(errorNodes[e]) && errors.indexOf(message) < 0) errors.push(message.slice(0, 200));
  }

  var headings = [];
  var hs = document.querySelectorAll('h1, h2');
  for (var h = 0; h < hs.length && headings.length < 3; h++) {
    if (visible(hs[h]) && text(hs[h])) headings.push(text(hs[h]).slice(0, 120));
  }

  var allClickText = buttons.map(function (x) { return x.label + ' ' + (x.href || ''); }).join(' ');
  var google = /google/i.test(allClickText) || /accounts\.google\.com/.test(location.href);
  var passkey = /passkey|security key|sicherheitsschl|webauthn/i.test(allClickText) ||
    !!document.querySelector('input[autocomplete*=webauthn]');

  document.documentElement.setAttribute('data-foyarr-counter', String(counter));
  // Every loaded document gets its own id, so a reloaded page that looks the same (the same
  // error twice, "send the code again") still counts as a new page.
  if (!window.__foyarrLoad) window.__foyarrLoad = String(Date.now()) + '-' + String(Math.random()).slice(2, 10);
  return JSON.stringify({
    load: window.__foyarrLoad,
    url: location.href,
    title: document.title || '',
    headings: headings,
    fields: fields,
    buttons: buttons,
    errors: errors,
    passkey: passkey,
    google: google
  });
})();
