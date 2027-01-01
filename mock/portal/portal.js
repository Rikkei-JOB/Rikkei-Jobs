'use strict';

const field = id => document.getElementById(id);
const state = new URLSearchParams(location.search).get('state');
const form = field('login');
const password = field('password');
const account = field('account');
let busy = false;

function showError(text = '') {
  field('error').textContent = text;
  field('error').hidden = !text;
}

function validate(input, text) {
  const note = field(input.id + '-error');
  input.setAttribute('aria-invalid', String(Boolean(text)));
  note.textContent = text;
  note.hidden = !text;
}

function pending(value) {
  busy = value;
  for (const control of document.querySelectorAll('section[aria-labelledby] input, section[aria-labelledby] button')) control.disabled = value;
  field('status').textContent = value ? 'Đang xác thực…' : '';
}

async function request(action, body) {
  const response = await fetch('/lms-demo/' + action, body ? {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
  } : {});
  if (!response.ok) throw new Error(String(response.status));
  return response.status === 204 ? null : response.json();
}

async function start() {
  showError();
  field('retry').hidden = true;
  pending(true);
  try {
    const data = await request('session');
    field('cancel').href = new URL('/login', data.jobs).href;
    field('cancel').hidden = false;
    if (!/^[a-f0-9]{32}$/.test(state || '')) {
      showError('Hãy bắt đầu đăng nhập từ Rikkei Jobs để tạo phiên mới.');
      return;
    }
    form.hidden = Boolean(data.account);
    field('existing').hidden = !data.account;
    if (data.account) {
      field('name').textContent = data.account.name;
      field('email').textContent = data.account.email;
    }
  } catch {
    showError('Không thể kết nối với LMS. Hãy thử lại.');
    field('retry').hidden = false;
  } finally { pending(false); }
}

async function authorize(resume) {
  if (busy) return;
  pending(true);
  showError();
  try {
    const { callback } = await request('authorize', resume ? { state, resume } : {
      state, account: account.value.trim(), password: password.value, remember: field('remember').checked,
    });
    password.value = '';
    field('status').textContent = 'Đã xác thực. Đang quay lại Rikkei Jobs…';
    location.replace(callback);
  } catch (error) {
    password.value = '';
    pending(false);
    if (resume && error.message === '401') {
      await start();
      showError('Phiên LMS đã hết hạn. Vui lòng đăng nhập lại.');
    } else if (error.message === '401') {
      showError('Tài khoản hoặc mật khẩu chưa đúng.');
      password.focus();
    } else if (error.message === '429') {
      showError('Bạn đã thử quá nhiều lần. Vui lòng đợi một phút.');
    } else showError('Không thể đăng nhập lúc này. Vui lòng thử lại.');
  }
}

form.addEventListener('submit', event => {
  event.preventDefault();
  const id = account.value.trim();
  validate(account, !id ? 'Nhập email hoặc mã LMS.' :
    !/^(lms-[a-z]{2}-\d{3}|[a-z0-9._-]+@rikkeijobs\.test)$/i.test(id) ? 'Nhập mã LMS được cấp hoặc email có đuôi @rikkeijobs.test.' : '');
  validate(password, !password.value ? 'Nhập mật khẩu.' :
    new TextEncoder().encode(password.value).length > 72 ? 'Mật khẩu quá dài.' : '');
  const invalid = form.querySelector('[aria-invalid=true]');
  if (invalid) return invalid.focus();
  void authorize(false);
});

for (const input of [account, password]) {
  input.addEventListener('input', () => { validate(input, ''); showError(); });
}
field('reveal').addEventListener('click', event => {
  const show = password.type === 'password';
  password.type = show ? 'text' : 'password';
  event.currentTarget.textContent = show ? 'Ẩn' : 'Hiện';
  event.currentTarget.setAttribute('aria-pressed', String(show));
  event.currentTarget.setAttribute('aria-label', show ? 'Ẩn mật khẩu' : 'Hiện mật khẩu');
});
field('continue').addEventListener('click', () => authorize(true));
field('change').addEventListener('click', async () => {
  pending(true);
  try {
    await request('logout', {});
    form.reset();
    await start();
    account.focus();
  } catch {
    pending(false);
    showError('Chưa đăng xuất được khỏi LMS. Vui lòng thử lại.');
  }
});
field('retry').addEventListener('click', start);
window.addEventListener('pageshow', event => { if (event.persisted) location.reload(); });
void start();

function startGallery() {
  const gallery = document.querySelector('.campus');
  const photos = gallery.querySelectorAll('img');
  const play = field('play');
  let index = 0;
  let timer;
  let touch = null;
  let playing = true;

  function move(step) {
    index = (index + step + photos.length) % photos.length;
    photos.forEach((photo, i) => photo.setAttribute('aria-hidden', String(i !== index)));
    field('counter').textContent = (index + 1) + ' / ' + photos.length;
    clearTimeout(timer);
    if (playing) timer = setTimeout(() => move(1), 3000);
  }

  function setPlaying(value) {
    playing = value;
    play.classList.toggle('playing', playing);
    play.setAttribute('aria-label', playing ? 'Tạm dừng' : 'Phát ảnh');
    move(0);
  }

  field('prev').addEventListener('click', () => move(-1));
  field('next').addEventListener('click', () => move(1));
  play.addEventListener('click', () => setPlaying(!playing));
  gallery.addEventListener('touchstart', event => {
    touch = event.touches.length === 1 ? event.touches[0].clientX : null;
  });
  gallery.addEventListener('touchend', event => {
    if (touch === null) return;
    const delta = event.changedTouches[0].clientX - touch;
    if (Math.abs(delta) > 40) move(delta < 0 ? 1 : -1);
    touch = null;
  });
  setPlaying(playing);
}
startGallery();
