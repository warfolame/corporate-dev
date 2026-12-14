// Move Order Tracker: the back-office page. One script, no libraries.
//
// The access token lives in exactly one place: the `accessToken` variable in this closure.
// It is never put into the URL, localStorage, sessionStorage, a cookie or the page text.
// Log out = set it to null. Server data is written with textContent only, never as HTML.
(() => {
  'use strict';

  const LOG_LIMIT = 20;
  const PAGE_SIZE = 10;
  const QUOTE_DELAY_MS = 250;
  const STATUSES = ['REQUESTED', 'SCHEDULED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED'];
  const STATUS_LABEL = {
    REQUESTED: 'Requested', SCHEDULED: 'Scheduled', IN_PROGRESS: 'In progress',
    COMPLETED: 'Completed', CANCELLED: 'Cancelled',
  };
  const EVENT_LABEL = {
    CREATED: 'Order taken', DEPOSIT_PAID: 'Deposit recorded', SCHEDULED: 'Crew booked',
    STARTED: 'Move started', COMPLETED: 'Completed, money settled', CANCELLED: 'Cancelled',
  };

  let accessToken = null;   // the JWT; only ever sent as "Authorization: Bearer ..."
  let expiresAt = 0;        // when the token stops working, in ms since epoch (from expiresIn)
  let countdownTimer = null;
  let me = null;            // { username, roles, manager } from GET /api/me

  const orders = { status: '', q: '', page: 0, totalPages: 0, selected: null };
  let quoteTimer = null;
  let quoteSeq = 0;

  const $ = (id) => document.getElementById(id);
  const kzt = new Intl.NumberFormat('en-US');
  const money = (n) => (n === null || n === undefined ? '—' : kzt.format(n) + ' KZT');

  // ---------------------------------------------------------------- HTTP

  function newCorrelationId() {
    const bytes = new Uint8Array(6);
    crypto.getRandomValues(bytes);
    return 'page-' + Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
  }

  /**
   * One call to our API. Sends X-Correlation-Id, and the token when there is one.
   * Returns { status, json, tokenSent, correlationId }; status 0 means the server did not answer.
   * A 401 although a token was sent means it expired: the page drops it and shows the sign-in form.
   */
  async function call(method, path, body, { withToken = true } = {}) {
    const correlationId = newCorrelationId();
    const headers = { 'Accept': 'application/json', 'X-Correlation-Id': correlationId };
    if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
    }
    const tokenSent = withToken && accessToken !== null;
    if (tokenSent) {
      headers['Authorization'] = 'Bearer ' + accessToken;
    }

    let status = 0;
    let json = null;
    try {
      const response = await fetch(path, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
        cache: 'no-store',
        credentials: 'omit',
        redirect: 'error',
      });
      status = response.status;
      if ((response.headers.get('Content-Type') || '').includes('json')) {
        try {
          json = await response.json();
        } catch (ignored) {
          json = null;
        }
      }
    } catch (networkError) {
      status = 0;
    }

    const shownId = json && typeof json.correlationId === 'string' ? json.correlationId : correlationId;
    logRequest(method, path, status, tokenSent, shownId);
    if (status === 401 && tokenSent) {
      showSignedOut('Your session has expired. Please sign in again.');
    }
    return { status, json, tokenSent, correlationId: shownId, ok: status >= 200 && status < 300 };
  }

  // ---------------------------------------------------------------- DOM helpers

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function button(label, className, onClick) {
    const node = el('button', 'btn' + (className ? ' ' + className : ''), label);
    node.type = 'button';
    node.addEventListener('click', onClick);
    return node;
  }

  function httpBadge(status) {
    const label = status === 0 ? 'no answer' : 'HTTP ' + status;
    const kind = status === 401 || status === 403 ? String(status) : String(Math.floor(status / 100));
    return el('span', 'http http--' + kind, label);
  }

  function statusChip(token) {
    const known = STATUSES.includes(token);
    return el('span', 'status' + (known ? ' status--' + token : ''), known ? STATUS_LABEL[token] : token);
  }

  function show(box, kind) {
    box.className = 'outcome' + (kind ? ' outcome--' + kind : '');
    box.replaceChildren();
    box.hidden = false;
    return box;
  }

  function hide(box) {
    box.hidden = true;
    box.replaceChildren();
  }

  function info(box, text) {
    show(box, null).append(el('p', null, text));
  }

  /** A plain title for a failed request: people read sentences, not HTTP codes. */
  function failureTitle(status) {
    switch (status) {
      case 0: return 'No connection to the server';
      case 400: return 'Please check the form';
      case 401: return 'Please sign in';
      case 403: return 'You do not have permission for this';
      case 404: return 'Not found';
      case 409: return 'This cannot be done right now';
      case 422: return 'The payment was declined';
      case 503: return 'A partner service is not answering';
      default: return 'Something went wrong';
    }
  }

  /**
   * A failure in words. The server's own message (from our error record) or the page's explanation,
   * never the HTTP status or the error code. On a declined payment or a server-side problem the page adds
   * a reference: the request's X-Correlation-Id, which support finds in the server log.
   */
  function renderError(box, result, headline, explain) {
    show(box, result.status === 0 || result.status === 503 ? 'warn' : 'error');
    box.append(el('p', 'outcome__head', headline || failureTitle(result.status)));

    const json = result.json;
    if (explain) {
      box.append(el('p', null, explain));
    } else if (result.status === 0) {
      box.append(el('p', null, 'Check the internet connection and try again.'));
    } else if (json && typeof json.message === 'string') {
      box.append(el('p', null, sentence(json.message)));
    }
    // only where a person may call support: a declined payment or a server-side problem
    if (result.status === 422 || result.status >= 500) {
      box.append(el('p', 'meta', 'Reference for support: ' + result.correlationId));
    }
    return box;
  }

  /** A success in words: what happened, nothing technical. */
  function renderOk(box, result, headline, lines = []) {
    show(box, 'ok');
    box.append(el('p', 'outcome__head', headline));
    for (const line of lines.filter(Boolean)) {
      box.append(typeof line === 'string' ? el('p', null, line) : line);
    }
    return box;
  }

  /** "title must not be blank" -> "Title must not be blank." */
  function sentence(text) {
    const t = String(text).trim();
    if (!t) return t;
    const first = t.charAt(0).toUpperCase() + t.slice(1);
    return /[.!?]$/.test(first) ? first : first + '.';
  }

  function formatDate(iso) {
    if (!iso) return '—';
    const [y, m, d] = String(iso).split('-').map(Number);
    return new Date(y, m - 1, d).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' });
  }

  function formatTime(iso) {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('en-GB', {
      day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', hour12: false,
    });
  }

  /** Today in the browser's zone as yyyy-mm-dd: the server checks dates in Asia/Almaty. */
  function isoDay(offsetDays = 0) {
    const d = new Date();
    d.setDate(d.getDate() + offsetDays);
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  }

  function busy(node, on) {
    if (node) node.disabled = on;
  }

  // ---------------------------------------------------------------- request log

  function logRequest(method, path, status, tokenSent, correlationId) {
    const list = $('request-log');
    const item = el('li');
    item.append(httpBadge(status), el('strong', null, method), el('span', 'path', path));
    const time = new Date().toLocaleTimeString([], { hour12: false });
    item.append(el('span', 'meta',
        time + ' · token ' + (tokenSent ? 'sent (Bearer, hidden)' : 'not sent') + ' · correlationId ' + correlationId));
    list.prepend(item);
    while (list.children.length > LOG_LIMIT) {
      list.lastElementChild.remove();
    }
  }

  // ---------------------------------------------------------------- session

  function roleNames(authorities) {
    return (Array.isArray(authorities) ? authorities : [])
        .filter((a) => typeof a === 'string' && a.startsWith('ROLE_'))
        .map((a) => a.substring('ROLE_'.length));
  }

  function showSignedIn(body) {
    const roles = roleNames(body.authorities);
    me = { username: body.username, roles, manager: roles.includes('MANAGER') };
    $('pill-user').textContent = me.username;
    $('pill-role').textContent = roles.join(', ') || '(no role)';
    $('pill-role').className = 'chip chip--role' + (me.manager ? ' chip--senior' : '');
    document.body.classList.toggle('is-manager', me.manager);

    $('signed-out').hidden = true;
    $('signed-in').hidden = false;
    $('session').hidden = false;
    startCountdown();
    showView('orders');
  }

  function showSignedOut(message) {
    accessToken = null;
    expiresAt = 0;
    me = null;
    stopCountdown();
    document.body.classList.remove('is-manager');
    orders.selected = null;

    $('signed-in').hidden = true;
    $('session').hidden = true;
    $('signed-out').hidden = false;
    $('password').value = '';
    // nothing from the last session stays on the page
    for (const id of ['orders-body', 'detail-facts', 'detail-actions', 'detail-history', 'crews-body',
      'status-bars', 'status-table', 'upcoming-body', 'staff-body', 'quote-lines']) {
      $(id).replaceChildren();
    }
    $('detail').hidden = true;
    $('detail-empty').hidden = false;
    if (message) {
      info($('login-outcome'), message);
    } else {
      hide($('login-outcome'));
    }
    $('username').focus();
  }

  /**
   * Logout: the token is dropped from memory, then the page proves it. The next call, GET /api/me,
   * goes without a token and the server answers 401 UNAUTHENTICATED. The page says so in words
   * ("you are signed out"); the 401 and its reference id are in the technical log.
   */
  async function logout() {
    showSignedOut('Signing out…');
    const check = await call('GET', '/api/me', undefined, { withToken: false });
    if (accessToken !== null) {
      return; // signed in again while the check ran
    }
    if (check.status === 401) {
      info($('login-outcome'), 'You are signed out. The old session no longer works: sign in again to continue.');
    } else {
      renderError($('login-outcome'), check, 'Sign-out could not be confirmed',
          'Close the browser tab to be sure, then sign in again.');
    }
  }

  function startCountdown() {
    stopCountdown();
    const tick = () => {
      const left = Math.max(0, Math.round((expiresAt - Date.now()) / 1000));
      const mm = String(Math.floor(left / 60)).padStart(2, '0');
      const ss = String(left % 60).padStart(2, '0');
      $('pill-time').textContent = left > 0 ? mm + ':' + ss : 'expired';
    };
    tick();
    countdownTimer = setInterval(tick, 1000);
  }

  function stopCountdown() {
    if (countdownTimer !== null) {
      clearInterval(countdownTimer);
      countdownTimer = null;
    }
  }

  async function login(event) {
    event.preventDefault();
    const submit = $('login-button');
    busy(submit, true);
    try {
      info($('login-outcome'), 'Signing in…');
      const body = { username: $('username').value.trim(), password: $('password').value };
      const result = await call('POST', '/api/v1/auth/login', body, { withToken: false });
      const json = result.json;
      if (result.status === 200 && json && typeof json.accessToken === 'string') {
        accessToken = json.accessToken;
        expiresAt = Date.now() + Number(json.expiresIn) * 1000;
        $('password').value = '';
        const who = await call('GET', '/api/me');
        if (who.ok && who.json) {
          hide($('login-outcome'));
          showSignedIn(who.json);
        } else {
          accessToken = null;
          renderError($('login-outcome'), who, 'Could not open your account');
        }
      } else {
        accessToken = null;
        renderError($('login-outcome'), result, result.status === 401 ? 'Wrong username or password' : 'Could not sign in',
            result.status === 401 ? 'Check both and try again.' : null);
      }
    } finally {
      busy(submit, false);
    }
  }

  function fillDevUser(event) {
    $('username').value = event.currentTarget.dataset.fill;
    $('password').value = event.currentTarget.dataset.password;
    $('login-button').focus();
  }

  // ---------------------------------------------------------------- tabs

  const LOADERS = {
    orders: () => loadOrders(),
    new: () => prepareNewOrder(),
    crews: () => loadCrews(),
    reports: () => loadReport(),
    staff: () => loadStaff(),
  };

  function showView(name) {
    if (!me) return;
    if ((name === 'reports' || name === 'staff') && !me.manager) {
      name = 'orders';
    }
    for (const tab of document.querySelectorAll('.tab')) {
      if (tab.dataset.view === name) {
        tab.setAttribute('aria-current', 'page');
      } else {
        tab.removeAttribute('aria-current');
      }
    }
    for (const view of document.querySelectorAll('.view')) {
      view.hidden = view.id !== 'view-' + name;
    }
    LOADERS[name]();
  }

  // ---------------------------------------------------------------- orders list

  async function loadOrders() {
    const params = new URLSearchParams({ page: String(orders.page), size: String(PAGE_SIZE) });
    if (orders.status) params.set('status', orders.status);
    if (orders.q) params.set('q', orders.q);
    const result = await call('GET', '/api/v2/move-orders?' + params);
    const body = $('orders-body');
    if (!result.ok || !result.json) {
      body.replaceChildren();
      $('orders-empty').hidden = false;
      $('orders-empty').textContent = 'Could not load the orders. Please try again.';
      return;
    }
    const page = result.json;
    orders.totalPages = page.totalPages;
    body.replaceChildren(...page.items.map(orderRow));
    $('orders-empty').hidden = page.items.length > 0;
    $('orders-empty').textContent = 'No orders match.';
    $('page-info').textContent = page.total === 0 ? '0 orders'
        : 'Page ' + (page.page + 1) + ' of ' + Math.max(1, page.totalPages) + ' · ' + page.total + ' orders';
    $('page-prev').disabled = page.page <= 0;
    $('page-next').disabled = page.page + 1 >= page.totalPages;
  }

  function orderRow(order) {
    const row = el('tr');
    if (order.id === orders.selected) row.classList.add('is-selected');
    const open = el('button', 'link mono', order.businessKey);
    open.type = 'button';
    open.dataset.id = order.id;
    open.addEventListener('click', () => openOrder(order.id));
    const numberCell = el('td');
    numberCell.append(open);

    const customer = el('td');
    customer.append(el('span', null, order.customerName || '—'));
    if (order.customerPhone) customer.append(el('span', 'sub mono', order.customerPhone));

    const move = el('td');
    move.append(el('span', 'clip', order.title));
    if (order.rooms) move.append(el('span', 'sub', order.rooms === 1 ? '1 room' : order.rooms + ' rooms'));

    const price = el('td', 'num');
    price.append(el('span', null, order.priceKzt === null ? '—' : kzt.format(order.priceKzt)));
    if (order.priceKzt !== null) {
      price.append(el('span', 'sub', order.depositPaid ? 'deposit paid' : 'no deposit'));
    }

    const crew = el('td');
    if (order.crewName) {
      crew.append(el('span', null, order.crewName), el('span', 'sub', formatDate(order.moveDate)));
    } else {
      crew.append(el('span', 'muted', '—'));
    }

    const status = el('td');
    status.append(statusChip(order.status));
    row.append(numberCell, customer, move, price, crew, status);
    return row;
  }

  function setFilter(event) {
    orders.status = event.currentTarget.dataset.status;
    orders.page = 0;
    for (const filter of document.querySelectorAll('.filter')) {
      filter.setAttribute('aria-pressed', String(filter === event.currentTarget));
    }
    loadOrders();
  }

  function search(event) {
    event.preventDefault();
    orders.q = $('search').value.trim();
    orders.page = 0;
    loadOrders();
  }

  // ---------------------------------------------------------------- order detail

  async function openOrder(id, outcome) {
    orders.selected = id;
    for (const row of $('orders-body').children) {
      const link = row.querySelector('button');
      row.classList.toggle('is-selected', false);
      if (link && link.dataset.id === id) row.classList.add('is-selected');
    }
    const [card, history] = await Promise.all([
      call('GET', '/api/v2/move-orders/' + encodeURIComponent(id)),
      call('GET', '/api/v2/move-orders/' + encodeURIComponent(id) + '/history'),
    ]);
    if (!card.ok || !card.json) {
      $('detail').hidden = false;
      $('detail-empty').hidden = true;
      renderError($('detail-outcome'), card, 'Could not open the order');
      return;
    }
    renderDetail(card.json, history.ok && Array.isArray(history.json) ? history.json : []);
    if (outcome) {
      outcome($('detail-outcome'));
    } else {
      hide($('detail-outcome'));
    }
    if (window.matchMedia('(max-width: 960px)').matches) {
      $('order-panel').scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
  }

  function fact(list, label, value, className) {
    const box = el('div');
    box.append(el('dt', null, label), el('dd', className, value));
    list.append(box);
  }

  function renderDetail(order, history) {
    $('detail-empty').hidden = true;
    $('detail').hidden = false;
    $('detail-title').textContent = order.businessKey;
    $('detail-status').replaceChildren(statusChip(order.status));
    $('detail-name').textContent = order.title;

    const facts = $('detail-facts');
    facts.replaceChildren();
    if (order.customer) {
      fact(facts, 'Customer', order.customer.name);
      fact(facts, 'Phone', order.customer.phone, 'mono');
    }
    if (order.move) {
      fact(facts, 'From', order.move.from);
      fact(facts, 'To', order.move.to);
      fact(facts, 'Rooms · distance', order.move.rooms + ' rooms · ' + order.move.distanceKm + ' km');
      fact(facts, 'Floor', order.move.floor + (order.move.elevator ? ', elevator' : ', stairs only'));
    }
    if (order.price) {
      fact(facts, 'Price', money(order.price.totalKzt));
      fact(facts, 'Deposit', money(order.price.depositKzt) + (order.depositPaid ? ' · paid' : ' · not paid'));
    } else {
      fact(facts, 'Deposit', order.depositPaid ? 'paid' : 'not paid');
    }
    fact(facts, 'Crew · day', order.booking
        ? order.booking.crewName + ' · ' + formatDate(order.booking.moveDate) : 'not booked');
    fact(facts, 'Taken', formatTime(order.createdAt));
    if (order.cancelReason) {
      fact(facts, 'Cancel reason', order.cancelReason);
    }

    renderActions(order);
    renderHistory(history);
  }

  function renderActions(order) {
    const box = $('detail-actions');
    box.replaceChildren();
    const actions = Array.isArray(order.actions) ? order.actions : [];
    const path = (suffix) => '/api/v2/move-orders/' + encodeURIComponent(order.id) + '/' + suffix;

    if (actions.includes('DEPOSIT')) {
      const deposit = order.price ? ' (' + money(order.price.depositKzt) + ')' : '';
      box.append(actionBlock('A crew is booked only after the deposit.',
          button('Record deposit' + deposit, 'btn--primary', (e) =>
              act(e.currentTarget, order, 'POST', path('deposit'), undefined, 'Deposit recorded'))));
    }
    if (actions.includes('SCHEDULE')) {
      box.append(scheduleForm(order, path('schedule')));
    }
    if (actions.includes('START')) {
      const today = isoDay();
      const early = order.booking && order.booking.moveDate > today;
      box.append(actionBlock(early ? 'The move is booked for ' + formatDate(order.booking.moveDate)
              + ': it cannot start earlier.' : 'The crew is at the door.',
          button('Start the move', 'btn--primary', (e) =>
              act(e.currentTarget, order, 'POST', path('start'), undefined, 'The move has started'))));
    }
    if (order.status === 'IN_PROGRESS') {
      if (actions.includes('COMPLETE')) {
        box.append(actionBlock('The payment is settled first; only then is the move completed.',
            button('Complete and settle', 'btn--danger', (e) => completeOrder(e.currentTarget, order, path('complete')))));
      } else {
        box.append(actionBlock('Only a manager can complete a move.',
            button('Complete (manager only)', null, (e) => completeOrder(e.currentTarget, order, path('complete')))));
      }
    }
    if (actions.includes('CANCEL')) {
      box.append(cancelForm(order, path('cancel')));
    }
    if (box.children.length === 0) {
      box.append(el('p', 'hint', order.status === 'COMPLETED'
          ? 'Completed: the money is settled. Nothing more to do.'
          : 'Cancelled: the crew\'s day is free again.'));
    }
  }

  function actionBlock(text, ...controls) {
    const block = el('div', 'action');
    const row = el('div', 'row');
    row.append(...controls);
    block.append(row, el('p', 'hint', text));
    return block;
  }

  function scheduleForm(order, path) {
    const form = el('form', 'action action--form');
    form.noValidate = true;
    const rooms = order.move ? order.move.rooms : 1;

    const dateLabel = el('label', null, 'Move day');
    dateLabel.htmlFor = 'schedule-day';
    const date = el('input');
    date.type = 'date';
    date.id = 'schedule-day';
    date.min = isoDay();
    date.value = isoDay(1);

    const crewLabel = el('label', null, 'Crew');
    crewLabel.htmlFor = 'schedule-crew';
    const crew = el('select');
    crew.id = 'schedule-crew';

    const submit = el('button', 'btn btn--primary', 'Book the crew');
    submit.type = 'submit';
    const hint = el('p', 'hint', 'One move per crew per day. A crew of N movers takes up to 2N rooms.');

    async function loadCrewOptions() {
      crew.replaceChildren(el('option', null, 'Loading…'));
      const result = await call('GET', '/api/v2/crews?freeOn=' + encodeURIComponent(date.value));
      crew.replaceChildren();
      if (!result.ok || !Array.isArray(result.json)) {
        crew.append(el('option', null, 'Could not load the crews'));
        return;
      }
      let firstFree = null;
      for (const c of result.json.filter((x) => x.active)) {
        const tooSmall = c.maxRooms < rooms;
        const reason = c.free === false ? 'busy' : tooSmall ? 'too small' : 'free';
        const option = el('option', null, c.name + ' — ' + reason + ' (' + c.size + ' movers, up to ' + c.maxRooms + ' rooms)');
        option.value = c.id;
        // busy crews stay selectable: picking one shows the server's 409 CREW_BUSY
        if (reason === 'free' && firstFree === null) firstFree = c.id;
        crew.append(option);
      }
      if (firstFree) crew.value = firstFree;
    }

    date.addEventListener('change', loadCrewOptions);
    form.addEventListener('submit', (event) => {
      event.preventDefault();
      act(submit, order, 'POST', path, { crewId: crew.value, moveDate: date.value }, 'Crew booked');
    });

    const cols = el('div', 'cols cols--2');
    const left = el('div');
    left.append(dateLabel, date);
    const right = el('div');
    right.append(crewLabel, crew);
    cols.append(left, right);
    form.append(el('p', 'action__title', 'Book a crew'), cols, submit, hint);
    loadCrewOptions();
    return form;
  }

  function cancelForm(order, path) {
    const details = el('details', 'action action--cancel');
    details.append(el('summary', null, 'Cancel the order…'));
    const form = el('form');
    form.noValidate = true;
    const label = el('label', null, 'Reason');
    label.htmlFor = 'cancel-reason';
    const reason = el('input');
    reason.type = 'text';
    reason.id = 'cancel-reason';
    reason.maxLength = 200;
    reason.placeholder = 'customer moved the date to spring';
    const submit = el('button', 'btn', 'Cancel the order');
    submit.type = 'submit';
    form.append(label, reason, submit,
        el('p', 'hint', 'A booked crew\'s day becomes free again. A reason is required.'));
    form.addEventListener('submit', (event) => {
      event.preventDefault();
      act(submit, order, 'POST', path, { reason: reason.value.trim() }, 'Order cancelled');
    });
    details.append(form);
    return details;
  }

  /**
   * One lifecycle action. On success the card and the list are read again.
   * On failure nothing changed on the server, so the card and the form stay as they are.
   */
  async function act(control, order, method, path, body, headline, lines) {
    busy(control, true);
    try {
      const result = await call(method, path, body);
      if (result.status === 401) return;
      if (!result.ok) {
        renderError($('detail-outcome'), result, null, explainFailure(result));
        return;
      }
      await openOrder(order.id, (box) => renderOk(box, result, headline, lines));
      loadOrders();
    } finally {
      busy(control, false);
    }
  }

  function completeOrder(control, order, path) {
    return act(control, order, 'POST', path, undefined, 'Payment settled, the move is completed',
        ['The payment provider confirmed the payment and the order is closed.']);
  }

  function explainFailure(result) {
    const code = result.json && result.json.code;
    switch (result.status) {
      case 403: return 'Only a manager can do this. Nothing was changed.';
      case 409:
        if (code === 'CREW_BUSY') return 'That crew already has a move on that day. Pick another crew or day.';
        if (code === 'CREW_UNAVAILABLE') return 'This crew is too small or not active. Pick a bigger one.';
        return null; // the server's sentence says why
      case 422: return 'The payment provider declined the payment. The order is still in progress.';
      case 503: return 'The payment provider did not answer in time. The order is still in progress: try again in a minute.';
      default: return null;
    }
  }

  function renderHistory(history) {
    const list = $('detail-history');
    list.replaceChildren();
    if (history.length === 0) {
      list.append(el('li', 'muted', 'No events.'));
      return;
    }
    for (const event of history) {
      const item = el('li', 'timeline__item timeline__item--' + event.type);
      const head = el('p', 'timeline__head');
      head.append(el('strong', null, EVENT_LABEL[event.type] || event.type),
          el('span', 'muted', formatTime(event.at) + ' · ' + event.actor));
      item.append(head);
      if (event.note) item.append(el('p', 'timeline__note', event.note));
      list.append(item);
    }
  }

  // ---------------------------------------------------------------- new order

  function newBusinessKey() {
    const digits = new Uint16Array(1);
    crypto.getRandomValues(digits);
    return 'MO-' + new Date().getFullYear() + '-' + String(1000 + (digits[0] % 9000));
  }

  function prepareNewOrder() {
    if (!$('f-key').value) $('f-key').value = newBusinessKey();
    scheduleQuote();
  }

  function quoteBody() {
    return {
      rooms: Number($('f-rooms').value),
      distanceKm: Number($('f-km').value),
      floor: Number($('f-floor').value),
      elevator: $('f-elevator').checked,
    };
  }

  function scheduleQuote() {
    clearTimeout(quoteTimer);
    quoteTimer = setTimeout(loadQuote, QUOTE_DELAY_MS);
  }

  async function loadQuote() {
    const seq = ++quoteSeq;
    const result = await call('POST', '/api/v2/quotes', quoteBody());
    if (seq !== quoteSeq) return;   // an older answer that arrived late
    const lines = $('quote-lines');
    if (!result.ok || !result.json) {
      const message = result.json && result.json.message ? result.json.message : 'HTTP ' + result.status;
      const row = el('tr');
      row.append(el('td', 'muted', 'No price: ' + message));
      lines.replaceChildren(row);
      $('quote-total').textContent = '—';
      $('quote-deposit').textContent = '—';
      return;
    }
    lines.replaceChildren(...result.json.lines.map((line) => {
      const row = el('tr');
      row.append(el('th', null, line.label), el('td', 'num', money(line.amountKzt)));
      row.firstChild.scope = 'row';
      return row;
    }));
    $('quote-total').textContent = money(result.json.totalKzt);
    $('quote-deposit').textContent = money(result.json.depositKzt);
  }

  async function createOrder(event) {
    event.preventDefault();
    const submit = event.submitter || $('new-form').querySelector('[type="submit"]');
    busy(submit, true);
    try {
      const body = {
        businessKey: $('f-key').value.trim(),
        title: $('f-title').value.trim() || null,
        customerName: $('f-name').value.trim(),
        customerPhone: $('f-phone').value.trim(),
        fromAddress: $('f-from').value.trim(),
        toAddress: $('f-to').value.trim(),
        ...quoteBody(),
      };
      const result = await call('POST', '/api/v2/move-orders', body);
      const box = $('new-outcome');
      if (result.status === 201 && result.json) {
        const order = result.json;
        const open = button('Open ' + order.businessKey, 'btn--small', () => {
          orders.status = '';
          orders.q = '';
          orders.page = 0;
          $('search').value = '';
          for (const f of document.querySelectorAll('.filter')) f.setAttribute('aria-pressed', String(f.dataset.status === ''));
          showView('orders');
          openOrder(order.id);
        });
        renderOk(box, result, 'Order ' + order.businessKey + ' is registered',
            ['Price ' + money(order.price && order.price.totalKzt) + ', deposit '
              + money(order.price && order.price.depositKzt) + '.', open]);
      } else if (result.status !== 401) {
        renderError(box, result, result.status === 409 ? 'This order number is already used' : null,
            result.status === 409 ? 'An order with this number already exists. Press "New number" for a fresh one.' : null);
      }
    } finally {
      busy(submit, false);
    }
  }

  // ---------------------------------------------------------------- crews

  async function loadCrews() {
    if (!$('crews-day').value) $('crews-day').value = isoDay();
    const result = await call('GET', '/api/v2/crews?freeOn=' + encodeURIComponent($('crews-day').value));
    const body = $('crews-body');
    if (!result.ok || !Array.isArray(result.json)) {
      body.replaceChildren();
      if (result.status !== 401) renderError($('crews-outcome'), result, 'Could not load the crews');
      return;
    }
    body.replaceChildren(...result.json.map(crewRow));
  }

  function crewRow(crew) {
    const row = el('tr');
    if (!crew.active) row.classList.add('is-off');
    const state = el('td');
    if (!crew.active) {
      state.append(el('span', 'chip', 'not active'));
    } else if (crew.free === false) {
      state.append(el('span', 'chip chip--warn', 'booked'));
    } else {
      state.append(el('span', 'chip chip--ok', 'free'));
    }
    const actions = el('td', 'manager-only');
    const verb = crew.active ? 'deactivate' : 'activate';
    actions.append(button(crew.active ? 'Deactivate' : 'Activate', 'btn--small', async (e) => {
      busy(e.currentTarget, true);
      const result = await call('POST', '/api/v2/crews/' + encodeURIComponent(crew.id) + '/' + verb);
      if (result.ok) {
        renderOk($('crews-outcome'), result, crew.name + (crew.active ? ' is not active' : ' is active again'));
      } else if (result.status !== 401) {
        renderError($('crews-outcome'), result);
      }
      loadCrews();
    }));
    row.append(el('td', 'strong', crew.name), el('td', 'num', crew.size), el('td', null, crew.truck),
        el('td', 'num', crew.maxRooms), state, actions);
    return row;
  }

  async function createCrew(event) {
    event.preventDefault();
    const body = { name: $('c-name').value.trim(), size: Number($('c-size').value), truck: $('c-truck').value.trim() };
    const result = await call('POST', '/api/v2/crews', body);
    if (result.status === 201) {
      renderOk($('crews-outcome'), result, body.name + ' added');
      $('c-name').value = '';
    } else if (result.status !== 401) {
      renderError($('crews-outcome'), result);
    }
    loadCrews();
  }

  // ---------------------------------------------------------------- reports

  async function loadReport() {
    const result = await call('GET', '/api/v2/reports/summary');
    if (!result.ok || !result.json) {
      $('kpi-revenue').textContent = '—';
      return;
    }
    const r = result.json;
    $('kpi-revenue').textContent = kzt.format(r.completedRevenueKzt);
    $('kpi-pipeline').textContent = kzt.format(r.pipelineKzt);
    $('kpi-deposits').textContent = kzt.format(r.depositsAwaitingKzt);
    $('kpi-deposits-note').textContent = r.depositsAwaiting === 1
        ? '1 requested order has not paid' : r.depositsAwaiting + ' requested orders have not paid';

    const counts = STATUSES.map((s) => [s, Number(r.byStatus[s] || 0)]);
    const max = Math.max(1, ...counts.map(([, n]) => n));
    const bars = $('status-bars');
    bars.replaceChildren(...counts.map(([status, n]) => {
      const row = el('div', 'bar');
      row.title = STATUS_LABEL[status] + ': ' + n + (n === 1 ? ' order' : ' orders');
      const track = el('div', 'bar__track');
      const fill = el('div', 'bar__fill');
      fill.style.width = (n / max * 100) + '%';
      track.append(fill, el('span', 'bar__value', n));
      row.append(el('span', 'bar__label', STATUS_LABEL[status]), track);
      return row;
    }));
    $('status-table').replaceChildren(...counts.map(([status, n]) => {
      const row = el('tr');
      row.append(el('th', null, STATUS_LABEL[status]), el('td', null, n));
      return row;
    }));

    $('upcoming-body').replaceChildren(...r.upcoming.map((m) => {
      const row = el('tr');
      const status = el('td');
      status.append(statusChip(m.status));
      row.append(el('td', null, formatDate(m.date)), el('td', null, m.crewName), el('td', 'mono', m.orderNumber),
          el('td', 'num', m.rooms === null ? '—' : m.rooms), status);
      return row;
    }));
    $('upcoming-empty').hidden = r.upcoming.length > 0;
  }

  // ---------------------------------------------------------------- staff

  async function loadStaff() {
    const result = await call('GET', '/api/v2/staff');
    const body = $('staff-body');
    if (!result.ok || !Array.isArray(result.json)) {
      body.replaceChildren();
      if (result.status !== 401) renderError($('staff-outcome'), result, 'Could not load the staff');
      return;
    }
    body.replaceChildren(...result.json.map(staffRow));
    $('staff-empty').hidden = result.json.length > 0;
  }

  function staffRow(member) {
    const row = el('tr');
    if (!member.enabled) row.classList.add('is-off');
    const login = el('td');
    login.append(el('span', member.enabled ? 'chip chip--ok' : 'chip', member.enabled ? 'enabled' : 'disabled'));
    const actions = el('td');
    if (me && member.username !== me.username) {
      const verb = member.enabled ? 'disable' : 'enable';
      actions.append(button(member.enabled ? 'Disable' : 'Enable', 'btn--small', async (e) => {
        busy(e.currentTarget, true);
        const result = await call('POST', '/api/v2/staff/' + encodeURIComponent(member.username) + '/' + verb);
        if (result.ok) {
          renderOk($('staff-outcome'), result, member.username + ' is ' + verb + 'd',
              [member.enabled ? 'They can no longer sign in; an open session ends within 15 minutes.' : '']);
        } else if (result.status !== 401) {
          renderError($('staff-outcome'), result);
        }
        loadStaff();
      }));
    } else {
      actions.append(el('span', 'muted', 'you'));
    }
    row.append(el('td', 'mono', member.username), el('td', null, member.role), login,
        el('td', 'muted', member.createdBy), actions);
    return row;
  }

  async function createStaff(event) {
    event.preventDefault();
    const body = { username: $('s-user').value.trim(), password: $('s-pass').value, role: $('s-role').value };
    const result = await call('POST', '/api/v2/staff', body);
    $('s-pass').value = '';
    if (result.status === 201) {
      renderOk($('staff-outcome'), result, body.username + ' can sign in as a ' + String(body.role).toLowerCase());
      $('s-user').value = '';
    } else if (result.status !== 401) {
      renderError($('staff-outcome'), result);
    }
    loadStaff();
  }

  // ---------------------------------------------------------------- wiring

  function wire() {
    $('login-form').addEventListener('submit', login);
    // the classroom users exist only in the dev profile on a laptop: a server shows the sign-in alone
    $('dev-card').hidden = !['localhost', '127.0.0.1', '[::1]'].includes(location.hostname);
    for (const fill of document.querySelectorAll('[data-fill]')) {
      fill.addEventListener('click', fillDevUser);
    }
    $('logout-button').addEventListener('click', logout);

    for (const tab of document.querySelectorAll('.tab')) {
      tab.addEventListener('click', () => showView(tab.dataset.view));
    }

    for (const filter of document.querySelectorAll('.filter')) {
      filter.addEventListener('click', setFilter);
    }
    $('search-form').addEventListener('submit', search);
    $('orders-refresh').addEventListener('click', () => {
      loadOrders();
      if (orders.selected) openOrder(orders.selected);
    });
    $('page-prev').addEventListener('click', () => { orders.page = Math.max(0, orders.page - 1); loadOrders(); });
    $('page-next').addEventListener('click', () => { orders.page += 1; loadOrders(); });

    $('new-form').addEventListener('submit', createOrder);
    $('f-key-new').addEventListener('click', () => { $('f-key').value = newBusinessKey(); });
    for (const id of ['f-rooms', 'f-km', 'f-floor', 'f-elevator']) {
      $(id).addEventListener('input', scheduleQuote);
    }

    $('crews-day').addEventListener('change', loadCrews);
    $('crews-day-form').addEventListener('submit', (e) => { e.preventDefault(); loadCrews(); });
    $('crew-form').addEventListener('submit', createCrew);

    $('reports-refresh').addEventListener('click', loadReport);
    $('staff-form').addEventListener('submit', createStaff);
  }

  wire();
})();
