// Fills the sign-in form like a person would: focus, set the value with the browser's own
// setter (so frameworks like React notice), fire input and change events, then click.
// FOYARR_PLAN is replaced with the plan as JSON before this script runs.
(function (plan) {
  'use strict';
  var values = plan.values || [];
  // Also inside shadow trees, like snapshot.js.
  function search(root, selector) {
    var found = root.querySelector(selector);
    if (found) return found;
    var hosts = root.querySelectorAll('*');
    for (var i = 0; i < hosts.length; i++) {
      found = hosts[i].shadowRoot && search(hosts[i].shadowRoot, selector);
      if (found) return found;
    }
    return null;
  }
  function find(ref) {
    return ref ? search(document, '[data-foyarr-ref="' + ref + '"]') : null;
  }
  function setValue(el, value) {
    var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
    var setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
    el.focus();
    el.dispatchEvent(new KeyboardEvent('keydown', { bubbles: true }));
    setter.call(el, value);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
    el.blur();
  }
  for (var i = 0; i < values.length; i++) {
    var field = find(values[i].ref);
    if (!field) return 'missing';
    setValue(field, values[i].value);
  }
  var target = find(plan.click);
  if (target) {
    target.click();
    return 'clicked';
  }
  var inForm = find(plan.submitFormOf);
  var form = inForm && (inForm.form || inForm.closest('form'));
  if (form) {
    if (typeof form.requestSubmit === 'function') form.requestSubmit(); else form.submit();
    return 'submitted';
  }
  return values.length ? 'filled' : 'missing';
})(FOYARR_PLAN);
