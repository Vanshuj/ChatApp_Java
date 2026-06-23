// ===== Application State =====
const state = {
  username: null,
  role: null, // USER or ADMIN
  currentRoomName: null,
  roomsList: [], // Cache of available rooms
  onlineUsers: [], // Cache of online users
  tempPassword: null
};

// Bootstrap Modal Instances
let createRoomModalInstance = null;
let adminPanelModalInstance = null;
let editUserModalInstance = null;
let editRoomModalInstance = null;

let socket = null;

// ============================================================
// Layout View Handlers
// ============================================================
function showAuthScreen() {
  document.getElementById('auth-screen').classList.remove('d-none');
  document.getElementById('main-layout').classList.add('d-none');
}

function showMainLayout() {
  document.getElementById('auth-screen').classList.add('d-none');
  document.getElementById('main-layout').classList.remove('d-none');
}

function showExploreRooms() {
  document.getElementById('explore-screen').classList.remove('d-none');
  document.getElementById('chat-screen').classList.add('d-none');
  state.currentRoomName = null;
  localStorageRemove('jc_room_name');
  
  // Clear active sidebar room highlight
  document.querySelectorAll('.room-nav-link').forEach(link => link.classList.remove('active'));
}

function showActiveChatRoom() {
  document.getElementById('explore-screen').classList.add('d-none');
  document.getElementById('chat-screen').classList.remove('d-none');
}

// ===== Init: restore session if token present =====
window.addEventListener('DOMContentLoaded', () => {
  // Initialize Bootstrap Modals
  createRoomModalInstance = new bootstrap.Modal(document.getElementById('createRoomModal'));
  adminPanelModalInstance = new bootstrap.Modal(document.getElementById('adminPanelModal'));
  
  // These modals were Spring Boot specific, let's keep references but not used much
  editUserModalInstance = new bootstrap.Modal(document.getElementById('adminEditUserModal'));
  editRoomModalInstance = new bootstrap.Modal(document.getElementById('adminEditRoomModal'));

  // Session Restore
  const savedUsername = localStorageGet('jc_username');
  const savedPassword = localStorageGet('jc_password');
  const savedRole = localStorageGet('jc_role');
  const savedRoomName = localStorageGet('jc_room_name');

  if (savedUsername && savedPassword) {
    state.username = savedUsername;
    state.role = savedRole || 'USER';

    // Populate Sidebar profile details
    document.getElementById('user-display-name').textContent = state.username;
    if (state.role === 'ADMIN') {
      document.getElementById('admin-nav-section').classList.remove('d-none');
    }

    showMainLayout();
    
    // Connect to WebSocket and login automatically
    connectWebSocket(savedUsername, () => {
      sendJson({
        type: "LOGIN",
        username: savedUsername,
        password: savedPassword
      });
      
      if (savedRoomName) {
        setTimeout(() => joinRoom(savedRoomName), 500);
      } else {
        showExploreRooms();
      }
    });
  } else {
    showAuthScreen();
  }
  
  // Attach event handlers for Auth screen tab toggling
  document.getElementById('goto-register').addEventListener('click', (e) => {
    e.preventDefault();
    document.getElementById('login-card').classList.add('d-none');
    document.getElementById('register-card').classList.remove('d-none');
  });

  document.getElementById('goto-login').addEventListener('click', (e) => {
    e.preventDefault();
    document.getElementById('register-card').classList.add('d-none');
    document.getElementById('login-card').classList.remove('d-none');
  });
});

// ============================================================
// WebSocket Connection & Communication
// ============================================================
function connectWebSocket(username, onConnectCallback) {
  if (socket && socket.readyState === WebSocket.OPEN) {
    if (onConnectCallback) onConnectCallback();
    return;
  }

  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
  const host = window.location.host || 'localhost:8080';
  const url = `${protocol}//${host}/chat/${encodeURIComponent(username)}`;
  
  console.log("Connecting to WebSocket: " + url);
  socket = new WebSocket(url);

  socket.onopen = () => {
    console.log("WebSocket connection established");
    if (onConnectCallback) onConnectCallback();
  };

  socket.onmessage = (event) => {
    try {
      const msg = JSON.parse(event.data);
      handleServerMessage(msg);
    } catch (e) {
      console.error("Error parsing server message: ", e, event.data);
    }
  };

  socket.onclose = (event) => {
    console.log("WebSocket connection closed", event);
    if (state.username) {
      appendSystemMessage("Connection lost. Attempting to reconnect in 3 seconds...");
      setTimeout(() => {
        if (state.username) {
          const pass = localStorageGet("jc_password");
          connectWebSocket(state.username, () => {
            sendJson({
              type: "LOGIN",
              username: state.username,
              password: pass
            });
          });
        }
      }, 3000);
    }
  };

  socket.onerror = (err) => {
    console.error("WebSocket error", err);
  };
}

function sendJson(obj) {
  if (socket && socket.readyState === WebSocket.OPEN) {
    socket.send(JSON.stringify(obj));
  } else {
    console.error("WebSocket is not open. Delayed payload:", obj);
  }
}

// ============================================================
// Server Message Router
// ============================================================
function handleServerMessage(msg) {
  if (msg.type === "ERROR") {
    const errorText = msg.error || "An error occurred";
    const authScreenVisible = !document.getElementById('auth-screen').classList.contains('d-none');
    
    if (authScreenVisible) {
      const loginCardVisible = !document.getElementById('login-card').classList.contains('d-none');
      showAuthError(loginCardVisible ? 'login' : 'register', errorText);
      // Close connection since auth failed
      if (socket) {
        socket.onclose = null; // Do not auto-reconnect
        socket.close();
      }
    } else {
      alert(errorText);
      if (errorText.toLowerCase().includes("blocked") || errorText.toLowerCase().includes("location")) {
        triggerLogout();
      }
    }
    return;
  }

  switch (msg.type) {
    case "LOGIN_SUCCESS":
      onAuthSuccess(msg.payload);
      break;
    case "REGISTER_SUCCESS":
      console.log("Registration successful:", msg.payload.username);
      break;
    case "ROOM_LIST":
      state.roomsList = msg.payload.rooms;
      renderRoomsStats();
      renderSidebarRooms();
      renderExploreRooms();
      renderAdminRoomsList();
      break;
    case "ONLINE_USERS":
      state.onlineUsers = msg.payload.users;
      renderOnlineUsersCount();
      renderAdminUsersList();
      break;
    case "HISTORY":
      renderHistory(msg.payload.messages);
      break;
    case "MESSAGE":
      handleIncomingChat(msg.payload);
      break;
    case "USER_JOINED":
      if (state.currentRoomName === msg.payload.room) {
        appendSystemMessage(`${msg.payload.username} has joined the room.`);
      }
      break;
    case "USER_LEFT":
      if (state.currentRoomName === msg.payload.room) {
        appendSystemMessage(`${msg.payload.username} has left the room.`);
      }
      break;
    case "ROOM_MEMBERS":
      if (state.currentRoomName === msg.payload.room) {
        renderRoomMembersList(msg.payload.members);
      }
      break;
    case "USER_LIST":
      renderAdminUsersList(msg.payload.users);
      break;
    case "USER_BLOCKED":
      alert(`User ${msg.payload.username} has been blocked.`);
      sendJson({ type: "GET_USERS" });
      break;
    case "USER_UNBLOCKED":
      alert(`User ${msg.payload.username} has been unblocked.`);
      sendJson({ type: "GET_USERS" });
      break;
    case "ROOM_CREATED":
      alert(`Room ${msg.payload.room} created successfully.`);
      sendJson({ type: "GET_ROOMS" });
      break;
    case "ROOM_DELETED":
      alert(`Room ${msg.payload.room} deleted successfully.`);
      sendJson({ type: "GET_ROOMS" });
      break;
  }
}

// ============================================================
// Auth Page Actions
// ============================================================
function showAuthError(formType, msg) {
  const el = document.getElementById(`auth-error-${formType}`);
  el.textContent = msg;
  el.classList.remove('d-none');
}

function hideAuthErrors() {
  document.getElementById('auth-error-login').classList.add('d-none');
  document.getElementById('auth-error-register').classList.add('d-none');
}

document.getElementById('login-form').addEventListener('submit', (e) => {
  e.preventDefault();
  hideAuthErrors();
  const username = document.getElementById('login-username').value.trim();
  const password = document.getElementById('login-password').value;
  
  state.tempPassword = password;
  
  connectWebSocket(username, () => {
    sendJson({
      type: "LOGIN",
      username: username,
      password: password
    });
  });
});

document.getElementById('register-form').addEventListener('submit', (e) => {
  e.preventDefault();
  hideAuthErrors();
  const username = document.getElementById('register-username').value.trim();
  const password = document.getElementById('register-password').value;
  const confirm = document.getElementById('register-confirm').value;

  if (password !== confirm) {
    showAuthError('register', 'Passwords do not match');
    return;
  }

  state.tempPassword = password;

  connectWebSocket(username, () => {
    sendJson({
      type: "REGISTER",
      username: username,
      password: password
    });
  });
});

function onAuthSuccess(payload) {
  state.username = payload.username;
  state.role = payload.role || 'USER';
  
  localStorageSet('jc_username', payload.username);
  localStorageSet('jc_role', state.role);
  if (state.tempPassword) {
    localStorageSet('jc_password', state.tempPassword);
    state.tempPassword = null;
  }
  
  // Set User Display details
  document.getElementById('user-display-name').textContent = state.username;
  
  // Show admin links if user has ADMIN role
  if (state.role === 'ADMIN') {
    document.getElementById('admin-nav-section').classList.remove('d-none');
  } else {
    document.getElementById('admin-nav-section').classList.add('d-none');
  }

  showMainLayout();
  
  const savedRoomName = localStorageGet('jc_room_name');
  if (savedRoomName) {
    joinRoom(savedRoomName);
  } else {
    showExploreRooms();
    sendJson({ type: "GET_ROOMS" });
  }
}

document.getElementById('logout-btn').addEventListener('click', (e) => {
  e.preventDefault();
  triggerLogout();
});

function triggerLogout() {
  leaveCurrentRoom();
  localStorageRemove('jc_username');
  localStorageRemove('jc_password');
  localStorageRemove('jc_role');
  localStorageRemove('jc_room_name');
  
  state.username = null;
  state.role = null;
  
  if (socket) {
    socket.onclose = null; // Prevent auto-reconnect on logout
    socket.close();
    socket = null;
  }
  
  showAuthScreen();
}

// ============================================================
// Main Grid & Sidebar Room Rendering
// ============================================================
function renderRoomsStats() {
  document.getElementById('total-rooms-count').textContent = state.roomsList.length;
}

function renderOnlineUsersCount() {
  document.getElementById('total-online-users').textContent = state.onlineUsers.length;
}

function renderSidebarRooms() {
  const sidebarList = document.getElementById('sidebar-rooms-list');
  sidebarList.innerHTML = '';

  state.roomsList.forEach(room => {
    const li = document.createElement('li');
    li.className = 'nav-item';
    const isActive = room.name === state.currentRoomName ? 'active' : '';
    li.innerHTML = `
      <a href="#" class="nav-link room-nav-link ${isActive}" data-room-name="${escapeHtml(room.name)}">
        <i class="fa-regular fa-comments me-2"></i>
        <span>${escapeHtml(room.name)}</span>
      </a>
    `;
    sidebarList.appendChild(li);
  });

  // Re-attach sidebar nav listeners
  document.querySelectorAll('.room-nav-link').forEach(link => {
    link.addEventListener('click', (e) => {
      e.preventDefault();
      joinRoom(link.dataset.roomName);
    });
  });
}

function renderExploreRooms() {
  const gridEl = document.getElementById('explore-rooms-grid');
  gridEl.innerHTML = '';

  state.roomsList.forEach((room) => {
    const col = document.createElement('div');
    col.className = 'col-md-6 col-lg-4';

    const isGeneral = room.name.toLowerCase() === 'general';
    const isTech = room.name.toLowerCase() === 'tech-talk';

    let cardContent = '';

    if (isTech) {
      cardContent = `
        <div class="room-explore-card shadow-sm">
          <div class="room-image-banner">
            <div class="banner-icon"><i class="fa-solid fa-code"></i></div>
            <div class="banner-text">${escapeHtml(room.name)}</div>
            <div class="banner-sub">${room.memberCount} members</div>
          </div>
          <p class="small mb-3">Dive deep into technology and coding conversations.</p>
          <div class="mb-3 d-flex gap-2">
            <span class="badge bg-secondary-custom">#java</span>
            <span class="badge bg-secondary-custom">#websockets</span>
          </div>
          <button class="btn-join-room join-btn" data-room-name="${escapeHtml(room.name)}">Join Room</button>
        </div>
      `;
    } else if (isGeneral) {
      cardContent = `
        <div class="room-explore-card popular-card shadow-sm">
          <span class="room-badge-popular">POPULAR</span>
          <div class="room-icon-wrapper"><i class="fa-regular fa-comment-dots"></i></div>
          <h4>${escapeHtml(room.name)}</h4>
          <p class="small mb-3">The main lounge for general topics.</p>
          <div class="member-avatars">
            <img src="https://api.dicebear.com/7.x/initials/svg?seed=Admin&backgroundColor=00639b" alt="Admin">
            <span class="more-members">+${room.memberCount}</span>
          </div>
          <button class="btn-join-room join-btn" data-room-name="${escapeHtml(room.name)}">Join Room</button>
        </div>
      `;
    } else {
      cardContent = `
        <div class="room-explore-card shadow-sm">
          <div class="room-icon-wrapper"><i class="fa-solid fa-shuffle"></i></div>
          <h4>${escapeHtml(room.name)}</h4>
          <p class="small mb-3">A place for casual and random chat.</p>
          <div class="text-muted small mb-3"><i class="fa-regular fa-clock me-1"></i> Active channel</div>
          <button class="btn-join-room join-btn" data-room-name="${escapeHtml(room.name)}">Join Room</button>
        </div>
      `;
    }

    col.innerHTML = cardContent;
    gridEl.appendChild(col);
  });

  // Create Room dotted card (only for ADMIN on main explore page)
  if (state.role === 'ADMIN') {
    const createCol = document.createElement('div');
    createCol.className = 'col-md-6 col-lg-4';
    createCol.innerHTML = `
      <div class="room-explore-card create-room-dotted-card" id="btn-create-room-dotted">
        <div class="create-icon-circle"><i class="fa-solid fa-plus"></i></div>
        <h5>Create New Room</h5>
        <p class="text-muted mb-0">Admin: Spawn a new room chat</p>
      </div>
    `;
    gridEl.appendChild(createCol);

    const createDottedBtn = document.getElementById('btn-create-room-dotted');
    if (createDottedBtn) {
      createDottedBtn.addEventListener('click', () => {
        createRoomModalInstance.show();
      });
    }
  }

  // Attach Grid Room Join listeners
  document.querySelectorAll('.join-btn').forEach(btn => {
    btn.addEventListener('click', () => {
      joinRoom(btn.dataset.roomName);
    });
  });
}

// Sidebar Create Button (visible to all but checked as admin on backend)
document.getElementById('sidebar-action-btn').addEventListener('click', () => {
  if (state.role === 'ADMIN') {
    createRoomModalInstance.show();
  } else {
    alert("Only administrators can create new rooms.");
  }
});

document.getElementById('create-room-form').addEventListener('submit', (e) => {
  e.preventDefault();
  const name = document.getElementById('new-room-name').value.trim();
  if (name) {
    sendJson({
      type: "CREATE_ROOM",
      room: name
    });
    createRoomModalInstance.hide();
    document.getElementById('new-room-name').value = '';
    document.getElementById('new-room-desc').value = '';
  }
});

// Explore screen local filtering search bar
document.getElementById('room-search-input').addEventListener('input', (e) => {
  const query = e.target.value.toLowerCase().trim();
  const cards = document.querySelectorAll('#explore-rooms-grid > div');
  cards.forEach(card => {
    if (card.querySelector('.create-room-dotted-card')) return;
    
    const h4 = card.querySelector('h4');
    const bannerText = card.querySelector('.banner-text');
    const title = (h4 ? h4.textContent : (bannerText ? bannerText.textContent : '')).toLowerCase();
    const desc = card.querySelector('p').textContent.toLowerCase();
    
    if (title.includes(query) || desc.includes(query)) {
      card.classList.remove('d-none');
    } else {
      card.classList.add('d-none');
    }
  });
});

// ============================================================
// Active Chat Room Actions
// ============================================================
function joinRoom(roomName) {
  leaveCurrentRoom();
  state.currentRoomName = roomName;
  localStorageSet('jc_room_name', roomName);

  document.getElementById('chat-room-name').textContent = roomName;
  document.getElementById('chat-room-online-pill').textContent = 'Loading...';
  document.getElementById('messages-container').innerHTML = '';
  document.getElementById('online-users-list').innerHTML = '';

  renderSidebarRooms();
  showActiveChatRoom();

  sendJson({
    type: "JOIN_ROOM",
    room: roomName
  });
}

function leaveCurrentRoom() {
  if (state.currentRoomName) {
    sendJson({
      type: "LEAVE_ROOM",
      room: state.currentRoomName
    });
    state.currentRoomName = null;
    localStorageRemove('jc_room_name');
  }
}

document.getElementById('leave-room-btn').addEventListener('click', () => {
  leaveCurrentRoom();
  showExploreRooms();
  sendJson({ type: "GET_ROOMS" });
});

document.getElementById('send-message-form').addEventListener('submit', (e) => {
  e.preventDefault();
  const input = document.getElementById('message-input');
  const content = input.value.trim();
  if (content && state.currentRoomName) {
    sendJson({
      type: "SEND_MESSAGE",
      room: state.currentRoomName,
      content: content
    });
    input.value = '';
  }
});

// ============================================================
// Message Render Engines
// ============================================================
function renderHistory(messages) {
  const container = document.getElementById('messages-container');
  container.innerHTML = '';

  let lastDate = null;
  messages.forEach(msg => {
    const msgDate = msg.timestamp ? new Date(msg.timestamp).toLocaleDateString(undefined, { weekday: 'long', year: 'numeric', month: 'long', day: 'numeric' }) : null;
    if (msgDate && msgDate !== lastDate) {
      appendDateSeparator(msgDate);
      lastDate = msgDate;
    }
    renderSingleMessage(msg);
  });
  scrollToBottom();
}

function handleIncomingChat(msg) {
  if (msg.room === state.currentRoomName) {
    renderSingleMessage(msg);
    scrollToBottom();
  }
}

function appendDateSeparator(dateText) {
  const container = document.getElementById('messages-container');
  const div = document.createElement('div');
  div.className = 'timestamp-divider my-3';
  
  const todayStr = new Date().toLocaleDateString(undefined, { weekday: 'long', year: 'numeric', month: 'long', day: 'numeric' });
  div.textContent = (dateText === todayStr) ? 'TODAY' : dateText;
  
  container.appendChild(div);
}

function renderSingleMessage(msg) {
  const container = document.getElementById('messages-container');
  const isSent = msg.sender === state.username;
  const time = msg.timestamp ? formatTime(msg.timestamp) : '';

  const row = document.createElement('div');
  row.className = `chat-msg-row ${isSent ? 'sent' : 'received'} mb-3`;

  if (isSent) {
    row.innerHTML = `
      <div class="chat-msg-bubble-wrapper">
        <div class="chat-sender-name text-end text-muted mb-1">${time} <span class="fw-semibold">You</span></div>
        <div class="chat-bubble">
          ${escapeHtml(msg.content)}
        </div>
      </div>
    `;
  } else {
    const avatarUrl = `https://api.dicebear.com/7.x/initials/svg?seed=${encodeURIComponent(msg.sender)}&backgroundColor=00639b,0d83d4,4a90d9`;
    row.innerHTML = `
      <img src="${avatarUrl}" class="chat-avatar" alt="Avatar">
      <div class="chat-msg-bubble-wrapper">
        <div class="chat-sender-name text-muted mb-1">${escapeHtml(msg.sender)} <span class="fw-normal ms-1">${time}</span></div>
        <div class="chat-bubble">
          ${escapeHtml(msg.content)}
        </div>
      </div>
    `;
  }
  container.appendChild(row);
}

function appendSystemMessage(text) {
  const container = document.getElementById('messages-container');
  const div = document.createElement('div');
  div.className = 'system-chat-msg text-center my-2 text-muted';
  div.style.fontStyle = 'italic';
  div.textContent = text;
  container.appendChild(div);
  scrollToBottom();
}

function renderRoomMembersList(members) {
  const list = document.getElementById('online-users-list');
  list.innerHTML = '';
  
  members.forEach(member => {
    const isOnline = state.onlineUsers.some(u => u.toLowerCase() === member.toLowerCase());
    const li = document.createElement('li');
    li.className = 'd-flex align-items-center mb-2 px-2 py-1';
    
    const statusDot = isOnline 
      ? '<span style="background-color: #28a745; width: 8px; height: 8px; border-radius: 50%; display: inline-block;" class="me-2"></span>'
      : '<span style="background-color: #6c757d; width: 8px; height: 8px; border-radius: 50%; display: inline-block;" class="me-2"></span>';
    
    li.innerHTML = `${statusDot} <span>${escapeHtml(member)}</span>`;
    list.appendChild(li);
  });
  
  const onlineCount = members.filter(member => state.onlineUsers.some(u => u.toLowerCase() === member.toLowerCase())).length;
  document.getElementById('chat-room-online-pill').textContent = `${onlineCount} online`;
}

function scrollToBottom() {
  const container = document.getElementById('messages-container');
  container.scrollTop = container.scrollHeight;
}

// Sidebars Members panel toggles
document.getElementById('btn-show-members').addEventListener('click', () => {
  document.getElementById('members-sidebar').classList.toggle('d-none');
});
document.getElementById('btn-close-members').addEventListener('click', () => {
  document.getElementById('members-sidebar').classList.add('d-none');
});

// ============================================================
// ADMIN PANEL OPERATIONS
// ============================================================
document.getElementById('btn-open-admin').addEventListener('click', (e) => {
  e.preventDefault();
  adminPanelModalInstance.show();
  sendJson({ type: "GET_USERS" });
  sendJson({ type: "GET_ROOMS" });
});

function renderAdminUsersList(users) {
  if (!users) return;
  document.getElementById('admin-total-users-badge').textContent = `${users.length} Users`;
  const tbody = document.getElementById('admin-users-tbody');
  tbody.innerHTML = '';
  
  users.forEach((user, index) => {
    const isOnline = state.onlineUsers.some(u => u.toLowerCase() === user.username.toLowerCase());
    const statusBadge = isOnline 
      ? '<span class="badge bg-success">Online</span>'
      : '<span class="badge bg-secondary">Offline</span>';
      
    const roleBadge = user.role === 'ADMIN'
      ? '<span class="badge bg-danger">ADMIN</span>'
      : '<span class="badge bg-info text-dark">USER</span>';

    const statusText = user.blocked 
      ? '<span class="badge bg-warning text-dark">Blocked</span>'
      : '<span class="badge bg-light text-dark">Active</span>';

    const actionButton = user.blocked
      ? `<button class="btn btn-sm btn-outline-success unblock-user-btn" data-username="${escapeHtml(user.username)}">Unblock</button>`
      : `<button class="btn btn-sm btn-outline-danger block-user-btn" data-username="${escapeHtml(user.username)}">Block</button>`;

    const actionsHtml = user.username.toLowerCase() === state.username.toLowerCase()
      ? '<span class="text-muted small">Current Admin</span>'
      : actionButton;

    const tr = document.createElement('tr');
    tr.innerHTML = `
      <td>${index + 1}</td>
      <td><strong>${escapeHtml(user.username)}</strong></td>
      <td>${roleBadge}</td>
      <td>JSON DB</td>
      <td>${statusBadge} ${statusText}</td>
      <td class="text-end">${actionsHtml}</td>
    `;
    tbody.appendChild(tr);
  });

  // Attach click listeners
  document.querySelectorAll('.block-user-btn').forEach(btn => {
    btn.addEventListener('click', () => {
      sendJson({ type: "BLOCK_USER", username: btn.dataset.username });
    });
  });
  document.querySelectorAll('.unblock-user-btn').forEach(btn => {
    btn.addEventListener('click', () => {
      sendJson({ type: "UNBLOCK_USER", username: btn.dataset.username });
    });
  });
}

function renderAdminRoomsList() {
  const tbody = document.getElementById('admin-rooms-tbody');
  if (!tbody) return;
  document.getElementById('admin-total-rooms-badge').textContent = `${state.roomsList.length} Rooms`;
  tbody.innerHTML = '';
  
  state.roomsList.forEach((room, index) => {
    const tr = document.createElement('tr');
    tr.innerHTML = `
      <td>${index + 1}</td>
      <td><strong>${escapeHtml(room.name)}</strong></td>
      <td>Active chat channel with ${room.memberCount} members</td>
      <td>System</td>
      <td><span class="badge bg-success">Active</span></td>
      <td class="text-end">
        <button class="btn btn-sm btn-outline-danger delete-room-btn" data-room-name="${escapeHtml(room.name)}">Delete</button>
      </td>
    `;
    tbody.appendChild(tr);
  });

  // Attach delete listeners
  document.querySelectorAll('.delete-room-btn').forEach(btn => {
    btn.addEventListener('click', () => {
      if (confirm(`Are you sure you want to permanently delete room "${btn.dataset.roomName}"?`)) {
        sendJson({ type: "DELETE_ROOM", room: btn.dataset.roomName });
      }
    });
  });
}

// Fallback handlers to trigger render updates if needed
function renderAdminUsers() {
  // Triggers user updates when state.onlineUsers updates
  if (adminPanelModalInstance && document.getElementById('adminPanelModal').classList.contains('show')) {
    sendJson({ type: "GET_USERS" });
  }
}

function renderAdminRooms() {
  renderAdminRoomsList();
}

// ============================================================
// Utilities
// ============================================================
function escapeHtml(str) {
  const div = document.createElement('div');
  div.textContent = str ?? '';
  return div.innerHTML;
}

function formatTime(isoString) {
  try {
    const d = new Date(isoString);
    return d.toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
  } catch (e) {
    return '';
  }
}

// LocalStorage helpers
function localStorageGet(key) {
  try { return localStorage.getItem(key); } catch (e) { return null; }
}
function localStorageSet(key, value) {
  try { localStorage.setItem(key, value); } catch (e) { /* ignore */ }
}
function localStorageRemove(key) {
  try { localStorage.removeItem(key); } catch (e) { /* ignore */ }
}
