'use strict';

const base = document.body.dataset.base;
const list = document.getElementById('list');
const state = document.getElementById('state');
const STATUS_LABEL = { ENROLLED: 'Đã ghi danh', IN_PROGRESS: 'Đang học', COMPLETED: 'Hoàn thành' };

function el(tag, props = {}, ...children) {
  const node = Object.assign(document.createElement(tag), props);
  node.append(...children);
  return node;
}

function setState(text, fail = false) {
  state.textContent = text;
  state.className = fail ? 'fail' : '';
}

async function call(method, body) {
  const response = await fetch(base + '/enrollments', {
    method,
    headers: body ? { 'Content-Type': 'application/json' } : {},
    body: body ? JSON.stringify(body) : undefined,
  });
  if (!response.ok) {
    let message = 'Không thể kết nối với LMS (' + response.status + '). Hãy thử lại.';
    try { message = (await response.json()).message || message; } catch { /* không có JSON */ }
    throw new Error(message);
  }
  return response.json();
}

function field(id, label, input) {
  input.id = id;
  return el('div', {}, el('label', { htmlFor: id }, label), input);
}

function renderRow(item, index) {
  const progress = el('input', { type: 'number', min: 0, max: 100, step: 1, value: item.progress });
  const score = el('input', { type: 'number', min: 0, max: 10, step: 0.1, value: item.score ?? '', placeholder: '0–10' });
  const status = el('select');
  for (const [value, label] of Object.entries(STATUS_LABEL)) {
    status.append(el('option', { value, textContent: label, selected: value === item.status }));
  }
  const save = el('button', { type: 'button', textContent: 'Lưu' });
  const done = el('button', { type: 'button', className: 'primary', textContent: 'Hoàn thành' });
  const msg = el('p', { className: 'msg', role: 'status' });
  const row = el('div', { className: 'row' },
    el('div', { className: 'who' }, el('strong', { textContent: item.studentName }), el('span', { textContent: item.courseName + ' · ' + item.lmsUserId })),
    field('p' + index, 'Tiến độ (%)', progress),
    field('s' + index, 'Điểm (0–10)', score),
    field('t' + index, 'Trạng thái', status),
    el('div', { className: 'actions' }, save, done),
    msg);

  const show = (text, fail) => { msg.textContent = text; msg.className = fail ? 'msg fail' : 'msg'; };
  // Ô trống nghĩa là chưa có điểm (null); số ngoài khoảng để server báo lỗi bằng tiếng Việt.
  const numberOf = input => (input.value.trim() === '' ? null : Number(input.value));

  async function submit(complete) {
    const body = { lmsUserId: item.lmsUserId, courseId: item.courseId };
    const points = numberOf(score);
    score.setAttribute('aria-invalid', 'false');
    if (complete && points === null) {
      score.setAttribute('aria-invalid', 'true');
      score.focus();
      return show('Nhập điểm từ 0 đến 10 trước khi bấm Hoàn thành.', true);
    }
    body.progress = complete ? 100 : numberOf(progress) ?? 0;
    body.score = points;
    body.status = complete ? 'COMPLETED' : status.value;
    save.disabled = done.disabled = true;
    show('Đang lưu…', false);
    try {
      const saved = await call('POST', body);
      progress.value = saved.progress;
      score.value = saved.score ?? '';
      status.value = saved.status;
      show('Đã lưu: ' + STATUS_LABEL[saved.status] + '. Sinh viên bấm Làm mới bên Rikkei Jobs để thấy kết quả.', false);
    } catch (error) {
      show(error.message, true);
    } finally {
      save.disabled = done.disabled = false;
    }
  }
  save.addEventListener('click', () => submit(false));
  done.addEventListener('click', () => submit(true));
  return row;
}

async function load() {
  list.replaceChildren();
  setState('Đang tải danh sách…');
  try {
    const items = await call('GET');
    setState(items.length ? items.length + ' lượt ghi danh.' : '');
    if (!items.length) {
      list.append(el('div', { className: 'empty', textContent: 'Chưa có sinh viên nào ghi danh. Hãy đăng nhập Rikkei Jobs bằng tài khoản ứng viên và ghi danh một khóa học trước, rồi bấm Tải lại danh sách.' }));
    }
    items.forEach((item, index) => list.append(renderRow(item, index)));
  } catch (error) {
    setState(error.message, true);
  }
}

document.getElementById('reload').addEventListener('click', load);
load();
