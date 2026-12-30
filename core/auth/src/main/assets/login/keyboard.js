// Remote keyboard: the phone types into whatever field has focus on the TV.
// FOYARR_COMMAND is replaced with {"op":"type"|"next"|"submit","text":"..."}.
(function (command) {
  'use strict';
  // Also inside shadow trees, like snapshot.js.
  function inputs(root) {
    var found = Array.prototype.slice.call(root.querySelectorAll('input, textarea'));
    Array.prototype.forEach.call(root.querySelectorAll('*'), function (host) {
      if (host.shadowRoot) found = found.concat(inputs(host.shadowRoot));
    });
    return found;
  }
  function fields() {
    return inputs(document).filter(function (el) {
      var type = (el.getAttribute('type') || 'text').toLowerCase();
      var rect = el.getBoundingClientRect();
      return ['hidden', 'submit', 'button', 'checkbox', 'radio', 'file'].indexOf(type) < 0 && !el.disabled && rect.width > 1 && rect.height > 1;
    });
  }
  var active = document.activeElement;
  while (active && active.shadowRoot && active.shadowRoot.activeElement) active = active.shadowRoot.activeElement;
  var list = fields();
  if (list.indexOf(active) < 0) active = null;
  if (command.op === 'type') {
    var el = active || list[0];
    if (!el) return 'none';
    el.focus();
    var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, (el.value || '') + command.text);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
    return 'typed';
  }
  if (command.op === 'next') {
    var index = active ? list.indexOf(active) : -1;
    var next = list[(index + 1) % Math.max(list.length, 1)];
    if (next) next.focus();
    return next ? 'focused' : 'none';
  }
  if (command.op === 'submit') {
    var current = active || list[0];
    var form = current && (current.form || current.closest('form'));
    if (form) {
      var button = form.querySelector('button[type=submit], button:not([type]), input[type=submit]');
      if (button) button.click(); else if (form.requestSubmit) form.requestSubmit(); else form.submit();
      return 'submitted';
    }
    return 'none';
  }
  return 'unknown';
})(FOYARR_COMMAND);
