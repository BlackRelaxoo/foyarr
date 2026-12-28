// Foyarr phone page. Served by the TV on the local network over plain HTTP. Every value typed
// here is encrypted (X25519 + XSalsa20-Poly1305, via the bundled tweetnacl) with a key that
// includes the code shown on the TV. The code travels in the URL fragment, which the browser
// never sends over the network.
(function () {
  'use strict';

  var T = {
    en: {
      connecting: 'Connecting to the TV…',
      enterCode: 'Enter the code shown on the TV',
      code: 'Code',
      connect: 'Connect',
      wrongCode: 'That code is not right. {n} attempts left.',
      newCode: 'Too many attempts. The TV shows a new code; scan it again.',
      busy: 'Another phone is already connected to the TV.',
      lost: 'The connection to the TV was lost. Scan the code on the TV again.',
      offline: 'Cannot reach the TV. Is the phone on the same Wi-Fi?',
      serverTitle: 'Your Jellyfin server',
      serverText: 'Enter the address you use for Jellyfin in the browser, or paste your invitation link.',
      serverLabel: 'Server address',
      continue: 'Continue',
      working: 'One moment…',
      checking_server: 'Checking the server…',
      proxy: 'The TV is opening the sign-in page…',
      verifying: 'Almost done…',
      emailTitle: 'Your email address',
      emailText: 'The sign-in page will send you a code by email.',
      emailLabel: 'Email address',
      sendCode: 'Send code',
      codeTitle: 'Enter the code from the email',
      codeText: 'Open the email from the sign-in page and type the code.',
      codeSent: 'We sent it to {email}. Check your spam folder too.',
      codeLabel: 'Code',
      sixDigit: 'Six-digit code',
      signInTv: 'Sign in on the TV',
      resend: 'Send the code again',
      connectedTo: 'Connected to “{tv}”',
      encrypted: 'What you type goes encrypted straight to the TV.',
      signIn: 'Sign in',
      chooseTitle: 'How do you want to sign in?',
      formTitle: 'Sign in',
      next: 'Continue',
      remoteTitle: 'Type for the TV',
      remoteText: 'The sign-in page is shown on the TV. What you type here goes into the selected field.',
      remoteUnreadable: 'The TV could not read this sign-in page, so it is shown on the TV.',
      remoteLabel: 'Text',
      searchTitle: 'Search on the TV',
      searchText: 'What you type here is searched for on the TV.',
      searchButton: 'Search',
      rcTitle: 'Remote control',
      rcNothing: 'Nothing is playing',
      rcUp: 'Up', rcDown: 'Down', rcLeft: 'Left', rcRight: 'Right', rcHold: 'Options', rcBack: 'Back', rcMenu: 'Menu',
      rcPlay: 'Play or pause', rcRewind: 'Back', rcForward: 'Forward', rcSeek: 'Position',
      rcAudio: 'Audio', rcSubtitles: 'Subtitles', rcText: 'Text for the TV', rcSend: 'Send', rcBye: 'Disconnect',
      byeText: 'Disconnected from the TV. You can close this page.',
      rcOk: 'OK',
      type: 'Type',
      nextField: 'Next field',
      submit: 'Submit',
      unsupported_google: 'This server only allows Google sign-in. Google does not allow sign-in on TV apps. Ask the server owner to enable sign-in with an email code, or use a service token (Advanced options on the TV).',
      unsupported_passkey: 'This sign-in needs a passkey or security key, which does not work on the TV. Ask the server owner for sign-in with an email code, or use a service token.',
      unsupported_basic_auth: 'This server uses a browser password prompt (HTTP basic auth). Foyarr cannot use it, because Jellyfin needs that header itself. Use a service token instead.',
      unsupportedTitle: 'This sign-in cannot work on a TV',
      jellyfinTitle: 'Sign in to Jellyfin',
      jellyfinText: 'Use your Jellyfin user name and password. The password is not stored.',
      user: 'User name',
      password: 'Password',
      quickConnect: 'Use Quick Connect instead',
      qcTitle: 'Quick Connect',
      qcText: 'Open Jellyfin on a device where you are signed in, go to Quick Connect and enter this code:',
      doneTitle: 'Done',
      doneText: 'The TV does the rest. You can close this page.',
      idleText: 'Nothing to do on the phone right now. Follow the TV.',
      log: 'Download log for support',
      logEmpty: 'The log is empty.',
      e_invalid_address: 'That does not look like a web address.',
      e_unreachable_timeout: 'The server did not answer in time. Check the address.',
      e_unreachable_host_not_found: 'This address was not found. Check for typos.',
      e_unreachable_tls: 'The secure connection failed (certificate problem).',
      e_unreachable_connection_refused: 'The server refused the connection. Check the address and port.',
      e_unreachable_other: 'The server cannot be reached.',
      e_not_jellyfin: 'Something answered, but it is not Jellyfin. Check the address.',
      e_not_seerr: 'Something answered, but it is not Seerr. Check its address on the TV.',
      e_old_server: 'This Jellyfin server is version {v}. Foyarr needs Jellyfin 12 or newer.',
      e_invitation_expired: 'This invitation ended on {d}. Ask for a new one.',
      e_proxy_still_blocking: 'The sign-in finished, but the server still asks for a sign-in. Try again.',
      e_jellyfin_login: 'User name or password is wrong.',
      e_quick_connect: 'Quick Connect is not available on this server. Use your password instead.',
      e_quick_connect_expired: 'The Quick Connect code has expired. Try again.',
      e_proxy_expired: 'The sign-in at the proxy has expired. Start again on the TV.'
    },
    de: {
      connecting: 'Verbinde mit dem Fernseher …',
      enterCode: 'Gib den Code vom Fernseher ein',
      code: 'Code',
      connect: 'Verbinden',
      wrongCode: 'Der Code stimmt nicht. Noch {n} Versuche.',
      newCode: 'Zu viele Versuche. Der Fernseher zeigt einen neuen Code, scanne ihn neu.',
      busy: 'Ein anderes Handy ist schon mit dem Fernseher verbunden.',
      lost: 'Die Verbindung zum Fernseher ist weg. Scanne den Code auf dem Fernseher neu.',
      offline: 'Der Fernseher ist nicht erreichbar. Ist das Handy im selben WLAN?',
      serverTitle: 'Dein Jellyfin-Server',
      serverText: 'Gib die Adresse ein, die du im Browser für Jellyfin benutzt, oder füge deinen Einladungslink ein.',
      serverLabel: 'Serveradresse',
      continue: 'Weiter',
      working: 'Einen Moment …',
      checking_server: 'Server wird geprüft …',
      proxy: 'Der Fernseher öffnet die Anmeldeseite …',
      verifying: 'Fast fertig …',
      emailTitle: 'Deine E-Mail-Adresse',
      emailText: 'Die Anmeldeseite schickt dir einen Code per Mail.',
      emailLabel: 'E-Mail-Adresse',
      sendCode: 'Code senden',
      codeTitle: 'Code aus der Mail eingeben',
      codeText: 'Öffne die Mail der Anmeldeseite und tippe den Code ein.',
      codeSent: 'Wir haben ihn an {email} geschickt. Schau auch im Spam-Ordner nach.',
      codeLabel: 'Code',
      sixDigit: 'Sechsstelliger Code',
      signInTv: 'Am Fernseher anmelden',
      resend: 'Code noch einmal senden',
      connectedTo: 'Verbunden mit „{tv}“',
      encrypted: 'Deine Eingabe geht verschlüsselt direkt an den Fernseher.',
      signIn: 'Anmelden',
      chooseTitle: 'Wie willst du dich anmelden?',
      formTitle: 'Anmelden',
      next: 'Weiter',
      remoteTitle: 'Für den Fernseher tippen',
      remoteText: 'Die Anmeldeseite ist auf dem Fernseher zu sehen. Was du hier tippst, landet im ausgewählten Feld.',
      remoteUnreadable: 'Der Fernseher konnte diese Anmeldeseite nicht lesen, deshalb zeigt er sie selbst an.',
      remoteLabel: 'Text',
      searchTitle: 'Auf dem Fernseher suchen',
      searchText: 'Was du hier tippst, sucht der Fernseher.',
      searchButton: 'Suchen',
      rcTitle: 'Fernbedienung',
      rcNothing: 'Gerade läuft nichts',
      rcUp: 'Hoch', rcDown: 'Runter', rcLeft: 'Links', rcRight: 'Rechts', rcHold: 'Optionen', rcBack: 'Zurück', rcMenu: 'Menü',
      rcPlay: 'Wiedergabe oder Pause', rcRewind: 'Zurückspulen', rcForward: 'Vorspulen', rcSeek: 'Position',
      rcAudio: 'Ton', rcSubtitles: 'Untertitel', rcText: 'Text für den Fernseher', rcSend: 'Senden', rcBye: 'Trennen',
      byeText: 'Vom Fernseher getrennt. Du kannst die Seite schließen.',
      type: 'Tippen',
      nextField: 'Nächstes Feld',
      submit: 'Absenden',
      unsupported_google: 'Dieser Server erlaubt nur die Anmeldung mit Google. Google lässt keine Anmeldung in TV-Apps zu. Bitte den Server-Betreiber, die Anmeldung per Mail-Code zu erlauben, oder nutze ein Service-Token (Erweiterte Optionen auf dem Fernseher).',
      unsupported_passkey: 'Diese Anmeldung braucht einen Passkey oder Sicherheitsschlüssel. Das klappt auf dem Fernseher nicht. Bitte den Server-Betreiber um eine Anmeldung per Mail-Code, oder nutze ein Service-Token.',
      unsupported_basic_auth: 'Dieser Server fragt das Passwort über ein Browser-Fenster ab (HTTP Basic Auth). Das kann Foyarr nicht nutzen, weil Jellyfin diesen Header selbst braucht. Nutze stattdessen ein Service-Token.',
      unsupportedTitle: 'Diese Anmeldung geht auf dem Fernseher nicht',
      jellyfinTitle: 'Bei Jellyfin anmelden',
      jellyfinText: 'Mit deinem Jellyfin-Benutzernamen und Passwort. Das Passwort wird nicht gespeichert.',
      user: 'Benutzername',
      password: 'Passwort',
      quickConnect: 'Lieber Quick Connect nutzen',
      qcTitle: 'Quick Connect',
      qcText: 'Öffne Jellyfin auf einem Gerät, auf dem du angemeldet bist, geh zu Quick Connect und gib diesen Code ein:',
      doneTitle: 'Fertig',
      doneText: 'Der Fernseher macht den Rest. Du kannst die Seite schließen.',
      idleText: 'Gerade gibt es am Handy nichts zu tun. Schau auf den Fernseher.',
      log: 'Protokoll für den Support herunterladen',
      logEmpty: 'Das Protokoll ist leer.',
      e_invalid_address: 'Das sieht nicht nach einer Webadresse aus.',
      e_unreachable_timeout: 'Der Server hat nicht rechtzeitig geantwortet. Prüf die Adresse.',
      e_unreachable_host_not_found: 'Diese Adresse gibt es nicht. Prüf sie auf Tippfehler.',
      e_unreachable_tls: 'Die sichere Verbindung ist fehlgeschlagen (Zertifikatsproblem).',
      e_unreachable_connection_refused: 'Der Server hat die Verbindung abgelehnt. Prüf Adresse und Port.',
      e_unreachable_other: 'Der Server ist nicht erreichbar.',
      e_not_jellyfin: 'Da antwortet etwas, aber nicht Jellyfin. Prüf die Adresse.',
      e_not_seerr: 'Da antwortet etwas, aber nicht Seerr. Prüf die Adresse am Fernseher.',
      e_old_server: 'Dieser Jellyfin-Server hat Version {v}. Foyarr braucht Jellyfin 12 oder neuer.',
      e_invitation_expired: 'Diese Einladung ist am {d} abgelaufen. Frag nach einer neuen.',
      e_proxy_still_blocking: 'Die Anmeldung ist durch, aber der Server fragt trotzdem noch. Versuch es noch mal.',
      e_jellyfin_login: 'Benutzername oder Passwort stimmt nicht.',
      e_quick_connect: 'Quick Connect ist auf diesem Server nicht verfügbar. Nimm dein Passwort.',
      e_quick_connect_expired: 'Der Quick-Connect-Code ist abgelaufen. Versuch es noch mal.',
      e_proxy_expired: 'Die Anmeldung beim Proxy ist abgelaufen. Fang am Fernseher neu an.'
    }
  };
  var lang = /^de\b/i.test(navigator.language || '') ? 'de' : 'en';
  document.documentElement.lang = lang;
  function t(key, vars) {
    var s = T[lang][key] || T.en[key] || key;
    Object.keys(vars || {}).forEach(function (k) { s = s.replace('{' + k + '}', vars[k]); });
    return s;
  }

  // --- Crypto ---------------------------------------------------------------------------------
  var enc = new TextEncoder();
  var dec = new TextDecoder();
  function b64(bytes) { var s = ''; for (var i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i]); return btoa(s); }
  function unb64(text) { var s = atob(text); var out = new Uint8Array(s.length); for (var i = 0; i < s.length; i++) out[i] = s.charCodeAt(i); return out; }
  function concat() {
    var total = 0, i; for (i = 0; i < arguments.length; i++) total += arguments[i].length;
    var out = new Uint8Array(total), offset = 0;
    for (i = 0; i < arguments.length; i++) { out.set(arguments[i], offset); offset += arguments[i].length; }
    return out;
  }

  var session = null; // { sid, key }
  var code = normalise(decodeURIComponent((location.hash || '').slice(1)));
  // Keep the code out of the address bar and history once read.
  if (location.hash && history.replaceState) history.replaceState(null, '', location.pathname);

  function normalise(value) { return (value || '').toUpperCase().replace(/[\s-]/g, ''); }

  function seal(key, action) {
    var nonce = nacl.randomBytes(24);
    return { nonce: b64(nonce), box: b64(nacl.secretbox(enc.encode(JSON.stringify(action)), nonce, key)) };
  }
  function open(key, reply) {
    var plain = nacl.secretbox.open(unb64(reply.box), unb64(reply.nonce), key);
    if (!plain) throw new Error('decrypt');
    return JSON.parse(dec.decode(plain));
  }

  function post(path, body) {
    return fetch(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body), cache: 'no-store' })
      .then(function (r) { return r.json().catch(function () { return {}; }).then(function (j) { return { status: r.status, body: j }; }); });
  }

  function connect() {
    render({ type: 'connecting' });
    return fetch('/api/info', { cache: 'no-store' }).then(function (r) { return r.json(); }).then(function (info) {
      var tvPub = unb64(info.pub);
      var pair = nacl.box.keyPair();
      var shared = nacl.scalarMult(pair.secretKey, tvPub);
      var key = nacl.hash(concat(enc.encode('foyarr-pair-v1'), shared, tvPub, pair.publicKey, enc.encode(code))).slice(0, 32);
      var hello = seal(key, { type: 'hello', lang: lang });
      return post('/api/hello', { pub: b64(pair.publicKey), nonce: hello.nonce, box: hello.box }).then(function (res) {
        if (res.status === 200) {
          session = { sid: res.body.sid, key: key };
          handle(open(key, res.body));
          schedulePoll();
        } else if (res.status === 403) {
          var left = res.body.attemptsLeft || 0;
          askCode(left > 0 ? t('wrongCode', { n: left }) : t('newCode'));
        } else if (res.status === 409) {
          message(t('busy'));
        } else {
          message(t('lost'));
        }
      });
    }).catch(function () { message(t('offline'), true); });
  }

  var pollTimer = null;
  function schedulePoll() {
    clearTimeout(pollTimer);
    pollTimer = setTimeout(function () { send({ type: 'poll' }); }, 1000);
  }

  function send(action) {
    if (!session) return Promise.resolve();
    var body = seal(session.key, action);
    body.sid = session.sid;
    return post('/api/msg', body).then(function (res) {
      if (res.status === 200) {
        handle(open(session.key, res.body));
        schedulePoll();
      } else if (res.status === 401) {
        session = null;
        message(t('lost'));
      } else {
        schedulePoll();
      }
    }).catch(function () { schedulePoll(); });
  }

  // --- Rendering ------------------------------------------------------------------------------
  var app = document.getElementById('app');
  var current = '';

  var brand = document.getElementById('brand');
  function handle(reply) {
    if (reply.tv) { brand.textContent = t('connectedTo', { tv: reply.tv }); brand.className = 'connected'; }
    if (reply.log !== undefined && reply.log !== null) download(reply.log);
    if (reply.screen.type === 'remote') return renderControl(reply.screen);
    control = null;
    var key = JSON.stringify(reply.screen);
    if (key === current) return;
    current = key;
    render(reply.screen);
  }

  function el(tag, attrs, children) {
    var node = document.createElement(tag);
    Object.keys(attrs || {}).forEach(function (k) {
      if (k === 'text') node.textContent = attrs[k];
      else if (k === 'onclick') node.addEventListener('click', attrs[k]);
      else if (attrs[k] !== null && attrs[k] !== undefined) node.setAttribute(k, attrs[k]);
    });
    (children || []).forEach(function (c) { if (c) node.appendChild(c); });
    return node;
  }

  function errorText(code) {
    if (!code) return null;
    if (code.indexOf('old_server:') === 0) return t('e_old_server', { v: code.slice(11) });
    if (code.indexOf('invitation_expired:') === 0) return t('e_invitation_expired', { d: code.slice(19) });
    return T[lang]['e_' + code] ? t('e_' + code) : code;
  }

  function screenView(title, text, body) {
    app.replaceChildren(el('h1', { text: title }));
    if (text) app.appendChild(el('p', { text: text }));
    (body || []).forEach(function (n) { if (n) app.appendChild(n); });
    var first = app.querySelector('input');
    if (first) first.focus();
  }

  function input(id, kind, label, autocomplete, length) {
    var type = { email: 'email', password: 'password', code: 'text', number: 'text' }[kind] || 'text';
    var attrs = { id: id, name: id, type: type, autocomplete: autocomplete || { email: 'email', code: 'one-time-code', password: 'current-password' }[kind] || 'off', autocapitalize: 'none', autocorrect: 'off', spellcheck: 'false' };
    if (kind === 'code' || kind === 'number') { attrs.inputmode = 'numeric'; attrs['class'] = kind === 'code' ? 'code' : null; }
    if (kind === 'url') { attrs.type = 'url'; attrs.inputmode = 'url'; attrs.placeholder = 'https://jellyfin.example.com'; }
    if (length) attrs.maxlength = String(length);
    if (kind === 'code' && length >= 4 && length <= 8) attrs.placeholder = '000000000'.slice(0, length);
    return [el('label', { 'for': id, text: label }), el('input', attrs)];
  }

  function formWith(children, onSubmit) {
    var form = el('form', { novalidate: 'novalidate' }, children);
    form.addEventListener('submit', function (e) { e.preventDefault(); onSubmit(form); });
    return form;
  }

  function busy(form) { Array.prototype.forEach.call(form.querySelectorAll('button'), function (b) { b.disabled = true; }); }

  function render(screen) {
    switch (screen.type) {
      case 'connecting':
        return screenView(t('connecting'), null, [workingDots()]);
      case 'server_address': {
        var parts = input('server', 'url', t('serverLabel'));
        if (screen.value) parts[1].value = screen.value;
        var form = formWith(parts.concat([errorBox(errorText(screen.error)), el('button', { type: 'submit', 'class': 'primary', text: t('continue') })]), function (f) {
          busy(f);
          send({ type: 'server_address', value: f.server.value.trim() });
        });
        return screenView(t('serverTitle'), t('serverText'), [form]);
      }
      case 'working':
        return screenView(t(screen.message || 'working'), null, [workingDots()]);
      case 'form':
        return renderForm(screen);
      case 'remote_keyboard':
        return renderRemote(screen);
      case 'unsupported':
        return screenView(t('unsupportedTitle'), t('unsupported_' + screen.reason));
      case 'jellyfin_login': {
        var user = input('user', 'text', t('user'), 'username');
        var pw = input('password', 'password', t('password'));
        var children = user.concat(pw, [errorBox(errorText(screen.error)), el('button', { type: 'submit', 'class': 'primary', text: t('signIn') })]);
        var jf = formWith(children, function (f) { busy(f); send({ type: 'jellyfin_login', user: f.user.value, password: f.password.value }); });
        var qc = screen.quickConnect ? el('button', { type: 'button', 'class': 'secondary', text: t('quickConnect'), onclick: function () { send({ type: 'quick_connect' }); } }) : null;
        return screenView(t('jellyfinTitle'), screen.serverName ? screen.serverName + ' · ' + t('jellyfinText') : t('jellyfinText'), [jf, qc]);
      }
      case 'quick_connect':
        return screenView(t('qcTitle'), t('qcText'), [el('div', { 'class': 'code-display', text: screen.code })]);
      case 'done':
        return screenView(t('doneTitle'), t('doneText'), [el('div', { 'class': 'done', text: '✓', 'aria-hidden': 'true' })]);
      case 'error':
        return screenView(t('formTitle'), null, [errorBox(errorText(screen.message))]);
      default:
        return screenView('Foyarr', t('idleText'));
    }
  }

  function workingDots() { return el('div', { 'class': 'working' }, [el('span', { 'class': 'dot' })]); }

  function errorBox(text) { return text ? el('div', { 'class': 'error', role: 'alert', text: text }) : null; }

  var lastEmail = null;

  function renderForm(screen) {
    var single = screen.fields.length === 1 ? screen.fields[0] : null;
    var known = null;
    if (screen.purpose === 'email') {
      known = { title: t('emailTitle'), text: t('emailText'), label: t('emailLabel'), button: t('sendCode') };
    } else if (screen.purpose === 'email_code') {
      known = {
        title: t('codeTitle'),
        text: lastEmail ? t('codeSent', { email: lastEmail }) : t('codeText'),
        label: single && single.length === 6 ? t('sixDigit') : t('codeLabel'),
        button: t('signInTv'),
        other: t('resend')
      };
    }
    var title = known ? known.title : (screen.purpose === 'choose' ? t('chooseTitle') : (screen.title || t('formTitle')));
    var children = [];
    screen.fields.forEach(function (f) {
      children = children.concat(input('f_' + f.id, f.kind, known ? known.label : (f.label || f.kind), f.autocomplete, f.length));
    });
    children.push(errorBox(screen.error));
    var primary = screen.buttons.filter(function (b) { return b.primary; })[0];
    if (screen.fields.length) {
      children.push(el('button', { type: 'submit', 'class': 'primary', text: known ? known.button : (primary ? primary.label : t('next')) }));
    }
    var form = formWith(children, function (f) {
      busy(f);
      var values = {};
      screen.fields.forEach(function (field) {
        values[field.id] = f.elements['f_' + field.id].value;
        if (field.kind === 'email') lastEmail = values[field.id].trim();
      });
      send({ type: 'submit_form', step: screen.step, values: values, button: primary ? primary.id : null });
    });
    // Without fields every button is a choice; with fields, other buttons are small links
    // (for example "Send the code again").
    screen.buttons.filter(function (b) { return !screen.fields.length || !b.primary; }).forEach(function (b) {
      var label = screen.fields.length && known && known.other ? known.other : b.label;
      form.appendChild(el('button', { type: 'button', 'class': screen.fields.length ? 'link' : 'secondary', text: label, onclick: function () {
        busy(form);
        send({ type: 'submit_form', step: screen.step, values: {}, button: b.id });
      } }));
    });
    app.replaceChildren(el('h1', { text: title }));
    if (known) app.appendChild(el('p', { text: known.text }));
    app.appendChild(form);
    var first = app.querySelector('input');
    if (first) first.focus();
  }

  function renderRemote(screen) {
    if (screen.reason === 'search') return renderSearch();
    var parts = input('text', 'text', t('remoteLabel'));
    var form = formWith(parts.concat([
      el('button', { type: 'submit', 'class': 'primary', text: t('type') }),
      el('div', { 'class': 'row' }, [
        el('button', { type: 'button', 'class': 'secondary', text: t('nextField'), onclick: function () { send({ type: 'next_field' }); } }),
        el('button', { type: 'button', 'class': 'secondary', text: t('submit'), onclick: function () { send({ type: 'submit' }); } })
      ])
    ]), function (f) {
      var value = f.text.value;
      if (!value) return;
      f.text.value = '';
      send({ type: 'type_text', text: value });
      f.text.focus();
    });
    screenView(t('remoteTitle'), screen.reason === 'unreadable' ? t('remoteUnreadable') + ' ' + t('remoteText') : t('remoteText'), [form]);
  }

  // Search: the whole text goes to the TV, which searches as it arrives.
  function renderSearch() {
    var parts = input('text', 'search', t('remoteLabel'), 'off');
    var form = formWith(parts.concat([
      el('button', { type: 'submit', 'class': 'primary', text: t('searchButton') })
    ]), function (f) {
      var value = f.text.value;
      if (!value) return;
      send({ type: 'type_text', text: value });
      f.text.focus();
    });
    screenView(t('searchTitle'), t('searchText'), [form]);
  }

  function askCode(problem) {
    var parts = input('code', 'text', t('code'), 'off');
    parts[1].setAttribute('class', 'code');
    parts[1].setAttribute('maxlength', '9');
    var form = formWith(parts.concat([errorBox(problem), el('button', { type: 'submit', 'class': 'primary', text: t('connect') })]), function (f) {
      code = normalise(f.code.value);
      current = '';
      connect();
    });
    screenView(t('enterCode'), null, [form]);
  }

  // The remote control is built once and only its playback part changes, so a finger on a button
  // or text being typed is never interrupted by an update.
  var control = null;

  function clockText(ms) {
    var s = Math.floor(ms / 1000), h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60;
    var two = function (n) { return (n < 10 ? '0' : '') + n; };
    return (h ? h + ':' + two(m) : m) + ':' + two(s % 60);
  }

  function renderControl(screen) {
    if (!control) control = buildControl();
    control.title.textContent = screen.title || t('rcNothing');
    control.playback.hidden = !screen.title;
    control.play.textContent = screen.playing ? '❚❚' : '▶';
    if (!control.dragging && screen.durationMs > 0) {
      control.seek.max = String(screen.durationMs);
      control.seek.value = String(screen.positionMs);
    }
    control.time.textContent = clockText(control.dragging ? Number(control.seek.value) : screen.positionMs) + ' / ' + clockText(screen.durationMs);
  }

  function buildControl() {
    current = '';
    function button(key, symbol, label, cls) {
      return el('button', { type: 'button', 'class': 'key ' + (cls || ''), 'aria-label': t(label), id: 'rc-' + key, text: symbol, onclick: function () {
        if (navigator.vibrate) navigator.vibrate(10);
        send({ type: 'key', key: key });
      } });
    }
    var c = { dragging: false };
    c.title = el('p', { 'class': 'playing', id: 'rc-title' });
    c.seek = el('input', { type: 'range', min: '0', max: '1', step: '1000', id: 'rc-seek', 'aria-label': t('rcSeek') });
    c.seek.addEventListener('input', function () { c.dragging = true; });
    c.seek.addEventListener('change', function () { c.dragging = false; send({ type: 'seek', positionMs: Number(c.seek.value) }); });
    c.time = el('p', { 'class': 'muted time' });
    c.play = button('play_pause', '▶', 'rcPlay', 'wide');
    c.playback = el('div', {}, [c.seek, c.time,
      el('div', { 'class': 'keys' }, [button('rewind', '◀◀', 'rcRewind'), c.play, button('forward', '▶▶', 'rcForward')]),
      el('div', { 'class': 'keys' }, [button('audio', t('rcAudio'), 'rcAudio'), button('subtitles', t('rcSubtitles'), 'rcSubtitles')])]);
    var pad = el('div', { 'class': 'pad' }, [
      button('up', '▲', 'rcUp', 'up'), button('left', '◀', 'rcLeft', 'left'), button('ok', 'OK', 'rcOk', 'ok'),
      button('right', '▶', 'rcRight', 'right'), button('down', '▼', 'rcDown', 'down')]);
    var under = el('div', { 'class': 'keys' }, [button('back', t('rcBack'), 'rcBack'), button('hold', t('rcHold'), 'rcHold'), button('menu', t('rcMenu'), 'rcMenu')]);
    var parts = input('text', 'text', t('rcText'), 'off');
    var typing = formWith([parts[0], el('div', { 'class': 'row typing' }, [parts[1], el('button', { type: 'submit', 'class': 'secondary', text: t('rcSend') })])], function (f) {
      if (!f.text.value) return;
      send({ type: 'type_text', text: f.text.value });
      f.text.value = '';
    });
    var bye = el('button', { type: 'button', 'class': 'link', id: 'rc-bye', text: t('rcBye'), onclick: function () {
      var done = function () { message(t('byeText')); };
      clearTimeout(pollTimer);
      send({ type: 'bye' }).then(done, done);
    } });
    app.replaceChildren(el('h1', { 'class': 'hidden-title', text: t('rcTitle') }), c.title, c.playback, pad, under, typing, bye);
    return c;
  }

  function message(text) { control = null; clearTimeout(pollTimer); session = null; current = ''; screenView('Foyarr', null, [errorBox(text)]); }

  function download(text) {
    var blob = new Blob([text || t('logEmpty')], { type: 'text/plain' });
    var a = el('a', { href: URL.createObjectURL(blob), download: 'foyarr-log.txt' });
    document.body.appendChild(a);
    a.click();
    setTimeout(function () { URL.revokeObjectURL(a.href); a.remove(); }, 1000);
  }

  document.getElementById('note').textContent = t('encrypted');
  var logButton = document.getElementById('log');
  logButton.textContent = t('log');
  logButton.addEventListener('click', function () { send({ type: 'download_log' }); });

  if (code.length === 6) connect(); else askCode(null);
})();
