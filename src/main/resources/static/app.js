const API = '/api/habits';
const originalFetch = window.fetch.bind(window);

window.fetch = async (input, init = {}) => {
  const method = (init.method || 'GET').toUpperCase();
  const headers = new Headers(init.headers || {});
  if (['POST', 'PUT', 'PATCH', 'DELETE'].includes(method)) {
    const response = await originalFetch('/api/csrf', { credentials: 'same-origin' });
    if (response.status === 401) {
      window.location.assign('/oauth2/authorization/cognito');
      throw new Error('Authentication required.');
    }
    if (!response.ok) {
      throw new Error('Your session expired. Sign in again.');
    }
    const csrf = await response.json();
    headers.set(csrf.headerName, csrf.token);
  }

  const response = await originalFetch(input, {
    ...init,
    headers,
    credentials: 'same-origin'
  });
  if (response.status === 401) {
    window.location.assign('/oauth2/authorization/cognito');
    throw new Error('Authentication required.');
  }
  return response;
};

async function fetchHabits() {
  const res = await fetch(API);
  if (!res.ok) {
    throw new Error('Unable to load habits.');
  }
  const habits = await res.json();
  render(habits);
}

function render(habits) {
  const grid = document.getElementById('habitGrid');
  const empty = document.getElementById('emptyState');
  grid.innerHTML = '';
  empty.classList.toggle('hidden', habits.length !== 0);

  habits.forEach(h => {
    const card = document.createElement('div');
    card.className = 'habit-card';
    card.innerHTML = `
      <div class="habit-top">
        <div>
          <p class="habit-name">${escapeHtml(h.name)}</p>
          ${h.description ? `<p class="habit-desc">${escapeHtml(h.description)}</p>` : ''}
        </div>
        <span class="badge">${h.frequency}</span>
      </div>
      <div class="streaks">
        <div><b>${h.currentStreak}</b>current streak</div>
        <div><b>${h.longestStreak}</b>longest streak</div>
        <div><b>${h.completedDates.length}</b>total done</div>
      </div>
      <div class="actions">
        <button class="complete" data-action="complete" data-id="${h.id}">✓ Mark today done</button>
        <button data-action="stats" data-id="${h.id}">Stats</button>
        <button class="delete" data-action="delete" data-id="${h.id}">Delete</button>
      </div>
    `;
    grid.appendChild(card);
  });
}

function escapeHtml(str) {
  const div = document.createElement('div');
  div.textContent = str ?? '';
  return div.innerHTML;
}

document.getElementById('addForm').addEventListener('submit', async (e) => {
  e.preventDefault();
  const form = e.target;
  const payload = {
    name: form.name.value.trim(),
    description: form.description.value.trim(),
    frequency: form.frequency.value
  };
  if (!payload.name) return;

  const response = await fetch(API, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  });
  if (!response.ok) {
    alert('Unable to save this habit. Please try again.');
    return;
  }
  form.reset();
  fetchHabits();
});

document.getElementById('habitGrid').addEventListener('click', async (e) => {
  const btn = e.target.closest('button[data-action]');
  if (!btn) return;
  const id = btn.dataset.id;
  const action = btn.dataset.action;

  if (action === 'complete') {
    await fetch(`${API}/${id}/complete`, { method: 'POST' });
    fetchHabits();
  } else if (action === 'delete') {
    if (confirm('Delete this habit?')) {
      await fetch(`${API}/${id}`, { method: 'DELETE' });
      fetchHabits();
    }
  } else if (action === 'stats') {
    const res = await fetch(`${API}/${id}/stats`);
    const stats = await res.json();
    alert(
      `${stats.name}\n` +
      `Total completions: ${stats.totalCompletions}\n` +
      `Current streak: ${stats.currentStreak}\n` +
      `Longest streak: ${stats.longestStreak}\n` +
      `Last 7 days completion rate: ${stats.last7DaysCompletionRate}%`
    );
  }
});

document.getElementById('logoutButton').addEventListener('click', async () => {
  const response = await fetch('/logout', { method: 'POST' });
  if (response.ok || response.redirected) {
    window.location.assign('/');
  }
});

fetchHabits();
