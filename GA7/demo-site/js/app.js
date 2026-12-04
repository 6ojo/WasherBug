import { createLaundryFeed, getWingsForFloor } from './sim.js';

const STORAGE_ROOM_KEY = 'washerbug:lastRoom';
const STORAGE_PHONE_KEY = 'washerbug:phone';

const feed = createLaundryFeed();

let selectedRoomId = loadStoredRoom();
let savedPhone = loadStoredPhone();
let currentRoute = parseHash();
let lastRenderSignature = '';
let activeBannerMachineId = null;
let lastNudgeFeedbackMachineId = null;
let lastStartFeedbackMachineId = null;
let activeSheet = null; // { type: 'claim' | 'nudge' | 'about', machineId?, mode?, opener? }

const els = {
  headerRoomBtn: document.getElementById('header-room-btn'),
  headerRoomLabel: document.getElementById('header-room-label'),
  yoursBar: document.getElementById('yours-bar'),
  yoursList: document.getElementById('yours-list'),
  appView: document.getElementById('app-view'),
  smsBanner: document.getElementById('sms-banner'),
  smsBannerBody: document.getElementById('sms-banner-body'),
  smsBannerText: document.getElementById('sms-banner-text'),
  smsBannerClose: document.getElementById('sms-banner-close'),
  sheetBackdrop: document.getElementById('sheet-backdrop'),
  sheetBox: document.getElementById('sheet-box'),
  aboutBtn: document.getElementById('about-btn'),
};

function loadStoredRoom() {
  try {
    const val = window.localStorage.getItem(STORAGE_ROOM_KEY);
    if (val && feed.getRoom(val)) return val;
  } catch (_err) {
    // Storage unavailable in private mode or restricted context.
  }
  return '4-east';
}

function saveStoredRoom(roomId) {
  if (!feed.getRoom(roomId)) return;
  selectedRoomId = roomId;
  try {
    window.localStorage.setItem(STORAGE_ROOM_KEY, roomId);
  } catch (_err) {
    // Ignore storage errors.
  }
}

function loadStoredPhone() {
  try {
    return window.localStorage.getItem(STORAGE_PHONE_KEY) || '';
  } catch (_err) {
    return '';
  }
}

function saveStoredPhone(phone) {
  savedPhone = phone;
  try {
    if (phone) window.localStorage.setItem(STORAGE_PHONE_KEY, phone);
    else window.localStorage.removeItem(STORAGE_PHONE_KEY);
  } catch (_err) {
    // Ignore storage errors.
  }
}

function parseHash() {
  const raw = (window.location.hash || '').replace(/^#\/?/, '').trim();
  if (!raw || raw === 'overview') return { view: 'overview' };
  const parts = raw.split('/');
  if (parts[0] === 'room' && parts[1] && feed.getRoom(parts[1])) {
    return { view: 'room', roomId: parts[1] };
  }
  if (parts[0] === 'machine' && parts[1] && feed.getMachine(parts[1])) {
    return { view: 'machine', machineId: parts[1] };
  }
  return { view: 'overview' };
}

function navigate(hash) {
  const cleanHash = hash.startsWith('#') ? hash : `#${hash}`;
  if (window.location.hash === cleanHash) {
    handleRouteChange();
  } else {
    window.location.hash = cleanHash;
  }
}

function escapeHtml(str) {
  return String(str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

/* ---------------------------------------------------------------- SVG icons */
const ICONS = {
  washer:
    '<svg class="wb-ic" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 6h3m11 0h.01"/><rect width="18" height="20" x="3" y="2" rx="2"/><circle cx="12" cy="13" r="5"/><path d="M12 18a2.5 2.5 0 0 0 0-5a2.5 2.5 0 0 1 0-5"/></svg>',
  dryer:
    '<svg class="wb-ic" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12.8 19.6A2 2 0 1 0 14 16H2m15.5-8a2.5 2.5 0 1 1 2 4H2m7.8-7.6A2 2 0 1 1 11 8H2"/></svg>',
  free:
    '<svg class="wb-ic wb-ic--sm" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><path d="m9 12 2 2 4-4"/></svg>',
  done:
    '<svg class="wb-ic wb-ic--sm" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7.5v5l3 1.5"/></svg>',
  wifiOff:
    '<svg class="wb-ic wb-ic--sm" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h.01M8.5 16.429a5 5 0 0 1 7 0M5 12.859a10 10 0 0 1 5.17-2.69m8.83 2.69a10 10 0 0 0-2.007-1.523M2 8.82a15 15 0 0 1 4.177-2.643M22 8.82a15 15 0 0 0-11.288-3.764M2 2l20 20"/></svg>',
  chevronRight:
    '<svg class="wb-ic" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m10 7 5 5-5 5"/></svg>',
  arrowLeft:
    '<svg class="wb-ic" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M6 12h13M11 7l-5 5 5 5"/></svg>',
  close:
    '<svg class="wb-ic wb-ic--md" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m7 7 10 10M17 7 7 17"/></svg>',
  check:
    '<svg class="wb-ic" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="m5 13 4 4L19 7"/></svg>',
};

function renderDrumSvg(machine) {
  if (machine.status === 'offline') {
    return '<svg class="wb-drum-svg" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h.01M8.5 16.429a5 5 0 0 1 7 0M5 12.859a10 10 0 0 1 5.17-2.69m8.83 2.69a10 10 0 0 0-2.007-1.523M2 8.82a15 15 0 0 1 4.177-2.643M22 8.82a15 15 0 0 0-11.288-3.764M2 2l20 20"/></svg>';
  }
  const spinClass = machine.status === 'running' ? ' wb-drum-svg--spinning' : '';
  if (machine.type === 'washer') {
    return `<svg class="wb-drum-svg${spinClass}" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
      <path d="M3 6h3m11 0h.01"/>
      <rect width="18" height="20" x="3" y="2" rx="2"/>
      <circle cx="12" cy="13" r="5"/>
      <g class="wb-drum-rotor wb-drum-rotor--washer">
        <path d="M12 18a2.5 2.5 0 0 0 0-5a2.5 2.5 0 0 1 0-5"/>
      </g>
    </svg>`;
  }
  return `<svg class="wb-drum-svg${spinClass}" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <path d="M3 6h3m11 0h.01"/>
    <rect width="18" height="20" x="3" y="2" rx="2"/>
    <circle cx="12" cy="13" r="5"/>
    <g class="wb-drum-rotor wb-drum-rotor--dryer">
      <path d="M12 9.2v2.4M15.3 14.9l-2.1-1.2M8.7 14.9l2.1-1.2"/>
      <circle cx="12" cy="13" r="1.2"/>
    </g>
  </svg>`;
}

function statusBadgeHtml(machine) {
  if (machine.status === 'free') {
    return `<span class="wb-badge wb-badge--free">${ICONS.free}<span>Free</span></span>`;
  }
  if (machine.status === 'running') {
    const label = machine.type === 'washer' ? 'Washing' : 'Drying';
    const ic = machine.type === 'washer' ? ICONS.washer : ICONS.dryer;
    return `<span class="wb-badge wb-badge--running">${ic.replace('class="wb-ic"', 'class="wb-ic wb-ic--sm"')}<span>${label}</span></span>`;
  }
  if (machine.status === 'done') {
    return `<span class="wb-badge wb-badge--done">${ICONS.done}<span>Done</span></span>`;
  }
  return `<span class="wb-badge wb-badge--offline">${ICONS.wifiOff}<span>Offline</span></span>`;
}

function formatPrimaryMetric(machine) {
  if (machine.status === 'free') return 'Free';
  if (machine.status === 'running') return `Running · ${machine.elapsedMin}\u00A0min`;
  if (machine.status === 'done') return `Done · ${machine.elapsedMin}\u00A0min`;
  return 'Offline';
}

function formatMetricSub(machine) {
  if (machine.status === 'free') return 'No cycle running · Ready to load';
  if (machine.status === 'running') {
    const verb = machine.type === 'washer' ? 'Washing' : 'Drying';
    return `${verb} · Started ${machine.elapsedMin}\u00A0min ago`;
  }
  if (machine.status === 'done') {
    return `Load still inside · Finished ${machine.elapsedMin}\u00A0min ago`;
  }
  return `No node update for ${machine.elapsedMin}\u00A0min`;
}

function plural(count, singular, pluralForm) {
  return `${count} ${count === 1 ? singular : pluralForm}`;
}

/* ---------------------------------------------------------------- header & yours strip */
function updateHeaderAndYours(snap) {
  const room = feed.getRoom(selectedRoomId) || snap.rooms[0];
  if (els.headerRoomLabel && room) {
    els.headerRoomLabel.textContent = room.label;
  }

  if (snap.claimed.length === 0) {
    els.yoursBar.hidden = true;
    els.yoursList.innerHTML = '';
    return;
  }

  els.yoursBar.hidden = false;
  els.yoursList.innerHTML = snap.claimed
    .map((m) => {
      const stateText = formatPrimaryMetric(m);
      return `<a class="wb-yours-item" href="./#/machine/${m.id}" data-spa-route="#/machine/${m.id}">
        ${statusBadgeHtml(m)}
        <span>${escapeHtml(m.name)} · ${escapeHtml(m.roomShortLabel)}</span>
        <span class="wb-num" data-live-elapsed="${m.id}">${escapeHtml(stateText)}</span>
      </a>`;
    })
    .join('');
}

/* ---------------------------------------------------------------- SMS banner */
function showSmsBanner(machine) {
  activeBannerMachineId = machine.id;
  els.smsBannerText.textContent = `WasherBug: ${machine.name} on ${machine.roomShortLabel} is done. Grab your laundry so the next person can use it.`;
  els.smsBanner.hidden = false;
}

function hideSmsBanner() {
  activeBannerMachineId = null;
  els.smsBanner.hidden = true;
}

/* ---------------------------------------------------------------- View 1: Overview */
function renderOverview(snap) {
  const savedRoom = feed.getRoom(selectedRoomId) || feed.getRoom('4-east') || snap.rooms[0];
  const savedFloor = savedRoom.floor;
  const savedWing = savedRoom.wing;
  const availableWings = getWingsForFloor(savedFloor);
  const eastAllowed = availableWings.includes('east');
  const westAllowed = availableWings.includes('west');

  const floorRowsHtml = [1, 2, 3, 4, 5]
    .map((floorNum) => {
      const floorRooms = snap.rooms.filter((r) => r.floor === floorNum);
      const isSingle = floorRooms.length === 1;
      const cardsHtml = floorRooms.map((r) => renderOverviewRoomCard(r, isSingle)).join('');
      return `<div class="wb-floor-row">
        <h3 class="wb-floor-label">Floor ${floorNum}</h3>
        ${cardsHtml}
      </div>`;
    })
    .join('');

  const waitingLine =
    snap.summary.doneCount > 0
      ? `${plural(snap.summary.doneCount, 'finished load', 'finished loads')} waiting for pickup`
      : 'No finished loads waiting right now';

  return `<div class="wrap wb-view__wrap">
    <div class="wb-overview-head">
      <div>
        <h1 id="overview-heading" class="wb-title">Honors Living Community laundry</h1>
        <p class="wb-building-summary">
          <span class="wb-num">${plural(snap.summary.freeWashers, 'washer', 'washers')} free</span>
          <span class="wb-dot-sep" aria-hidden="true">·</span>
          <span class="wb-num">${plural(snap.summary.freeDryers, 'dryer', 'dryers')} free</span>
        </p>
        <p class="wb-building-sub">${escapeHtml(waitingLine)} across floors 1 to 5.</p>
      </div>

      <div class="wb-picker-card" aria-label="Room picker">
        <div class="wb-picker-card__head">
          <p class="wb-picker-card__title">Open a laundry room</p>
          <span class="wb-picker-card__hint wb-num">${escapeHtml(savedRoom.label)}</span>
        </div>
        <div class="wb-picker-controls">
          <div class="wb-seg-group" role="group" aria-label="Choose floor">
            ${[1, 2, 3, 4, 5]
              .map(
                (f) => `<button type="button" class="wb-seg-btn wb-num" data-pick-floor="${f}" aria-pressed="${
                  f === savedFloor ? 'true' : 'false'
                }">F${f}</button>`
              )
              .join('')}
          </div>
          <div class="wb-seg-group" role="group" aria-label="Choose wing">
            <button type="button" class="wb-seg-btn" data-pick-wing="east" aria-pressed="${
              savedWing === 'east' ? 'true' : 'false'
            }"${eastAllowed ? '' : ' disabled'}>East</button>
            <button type="button" class="wb-seg-btn" data-pick-wing="west" aria-pressed="${
              savedWing === 'west' ? 'true' : 'false'
            }"${westAllowed ? '' : ' disabled'}>West</button>
          </div>
          <a class="btn btn--primary wb-picker-card__go" href="./#/room/${savedRoom.id}" data-spa-route="#/room/${savedRoom.id}" data-open-picked-room>
            Open ${escapeHtml(savedRoom.shortLabel)}
          </a>
        </div>
      </div>
    </div>

    <div class="wb-section-head">
      <h2 class="wb-section-title">Floors 1 to 5</h2>
      <p class="wb-section-meta">Two washer and dryer stacks per room</p>
    </div>

    <div class="wb-floors">
      ${floorRowsHtml}
    </div>
  </div>`;
}

function renderOverviewRoomCard(room, isSingle) {
  const isSaved = room.id === selectedRoomId;
  const doneBadge =
    room.doneCount > 0
      ? `<span class="wb-badge wb-badge--done">${ICONS.done}<span>${plural(room.doneCount, 'done load', 'done loads')} waiting</span></span>`
      : '';
  const offlineBadge =
    room.offlineStacks > 0
      ? `<span class="wb-badge wb-badge--offline">${ICONS.wifiOff}<span>${plural(room.offlineStacks, 'stack', 'stacks')} offline</span></span>`
      : '';
  const runningBadge =
    room.doneCount === 0 && room.offlineStacks === 0 && room.runningCount > 0
      ? `<span class="wb-badge wb-badge--neutral"><span>${room.runningCount} running</span></span>`
      : '';

  return `<a class="wb-room-card${isSaved ? ' wb-room-card--saved' : ''}${isSingle ? ' wb-room-card--single' : ''}" href="./#/room/${room.id}" data-spa-route="#/room/${room.id}">
    <div class="wb-room-card__top">
      <span class="wb-room-card__name">
        <span>${escapeHtml(room.wingLabel)}</span>
      </span>
      <span class="wb-room-card__chev">${ICONS.chevronRight}</span>
    </div>
    <div class="wb-room-card__counts">
      <span class="wb-count-item${room.freeWashers === 0 ? ' wb-count-item--zero' : ''}">
        ${ICONS.washer}
        <span class="wb-num">${plural(room.freeWashers, 'washer', 'washers')} free</span>
      </span>
      <span class="wb-count-item${room.freeDryers === 0 ? ' wb-count-item--zero' : ''}">
        ${ICONS.dryer}
        <span class="wb-num">${plural(room.freeDryers, 'dryer', 'dryers')} free</span>
      </span>
    </div>
    <div class="wb-room-card__meta">
      ${doneBadge}${offlineBadge}${runningBadge}
      <span class="wb-section-meta wb-num" data-live-freshness="${room.id}">Updated ${room.freshnessSec} s ago</span>
    </div>
  </a>`;
}

/* ---------------------------------------------------------------- View 2: Room */
function renderRoomView(roomId, snap) {
  const room = feed.getRoom(roomId);
  if (!room) return renderOverview(snap);

  const floorOptions = [1, 2, 3, 4, 5]
    .map((f) => `<option value="${f}"${f === room.floor ? ' selected' : ''}>Floor ${f}</option>`)
    .join('');

  const availableWings = getWingsForFloor(room.floor);
  const wingOptions = availableWings
    .map((wId) => {
      const label = wId === 'east' ? 'East' : 'West';
      return `<option value="${wId}"${wId === room.wing ? ' selected' : ''}>${label}</option>`;
    })
    .join('');

  const stacksHtml = room.stacks
    .map((stack) => {
      const nodeLabel = stack.offline ? 'Node offline' : `Node ${stack.nodeId} · Online`;
      const unitsHtml = stack.machines.map((m) => renderMachineTile(m)).join('');
      return `<div class="wb-stack">
        <div class="wb-stack__head">
          <h2 class="wb-stack__title">${escapeHtml(stack.label)}</h2>
          <span class="wb-stack__node wb-num">${escapeHtml(nodeLabel)}</span>
        </div>
        <div class="wb-stack__units">
          ${unitsHtml}
        </div>
      </div>`;
    })
    .join('');

  return `<div class="wrap wb-view__wrap">
    <div class="wb-subbar">
      <a class="wb-back-link" href="./#/" data-spa-route="#/">
        ${ICONS.arrowLeft}
        <span>All floors</span>
      </a>
      <div class="wb-room-switcher">
        <label class="wb-sr-only" for="room-floor-select">Floor</label>
        <select id="room-floor-select" class="wb-select" data-room-switch-floor>
          ${floorOptions}
        </select>
        <label class="wb-sr-only" for="room-wing-select">Wing</label>
        <select id="room-wing-select" class="wb-select" data-room-switch-wing${
          availableWings.length === 1 ? ' aria-label="Wing (only one wing on this floor)"' : ''
        }>
          ${wingOptions}
        </select>
      </div>
    </div>

    <div class="wb-room-header">
      <h1 id="room-heading" class="wb-title">${escapeHtml(room.label)}</h1>
      <p class="wb-freshness">
        <span class="wb-num" data-live-freshness="${room.id}">Updated ${room.freshnessSec} s ago</span>
        <span class="wb-dot-sep" aria-hidden="true">·</span>
        <span class="wb-num">${plural(room.freeWashers, 'washer', 'washers')} free</span>
        <span class="wb-dot-sep" aria-hidden="true">·</span>
        <span class="wb-num">${plural(room.freeDryers, 'dryer', 'dryers')} free</span>
      </p>
    </div>

    <div class="wb-stacks-grid">
      ${stacksHtml}
    </div>
  </div>`;
}

function renderMachineTile(machine) {
  const metricText = formatPrimaryMetric(machine);
  let subText = '';
  if (machine.status === 'free') {
    subText = 'Ready to load';
  } else if (machine.status === 'running') {
    subText = machine.claimedByYou ? 'Text alert active' : 'Tap for text alert';
  } else if (machine.status === 'done') {
    if (machine.claimedByYou) {
      subText = 'Your load is ready for pickup';
    } else if (machine.nudgeCooldownMin > 0) {
      subText = `Nudge sent · ${machine.nudgeCooldownMin} min cooldown`;
    } else {
      subText = 'Load still inside · Tap to nudge';
    }
  } else {
    subText = `No report for ${machine.elapsedMin} min`;
  }

  const yoursBadge = machine.claimedByYou ? '<span class="wb-badge wb-badge--yours">Yours</span>' : '';

  return `<a class="wb-machine-tile wb-machine-tile--${machine.status}" href="./#/machine/${machine.id}" data-spa-route="#/machine/${machine.id}">
    <div class="wb-drum-box wb-drum-box--${machine.status}">
      ${renderDrumSvg(machine)}
    </div>
    <div class="wb-machine-tile__body">
      <div class="wb-machine-tile__top">
        <span class="wb-machine-tile__name">${escapeHtml(machine.name)}</span>
        ${statusBadgeHtml(machine)}
        ${yoursBadge}
      </div>
      <div class="wb-machine-tile__state">
        <span class="wb-machine-tile__time wb-num" data-live-elapsed="${machine.id}">${escapeHtml(metricText)}</span>
      </div>
      <span class="wb-machine-tile__sub" data-live-sub="${machine.id}">${escapeHtml(subText)}</span>
    </div>
    <span class="wb-machine-tile__chev">${ICONS.chevronRight}</span>
  </a>`;
}

/* ---------------------------------------------------------------- View 3: Machine Detail */
function renderMachineDetail(machineId, snap) {
  const machine = feed.getMachine(machineId);
  if (!machine) return renderOverview(snap);
  const room = feed.getRoom(machine.roomId);
  const metricText = formatPrimaryMetric(machine);
  const metricSub = formatMetricSub(machine);

  const actionHtml = renderMachineActionPanel(machine);
  const mate = machine.stackMate;
  const mateMetric = mate ? formatPrimaryMetric(mate) : '';
  const mateHtml = mate
    ? `<a class="wb-mate-card" href="./#/machine/${mate.id}" data-spa-route="#/machine/${mate.id}">
        <div>
          <span class="wb-mate-card__label">Same stack (${escapeHtml(machine.stackLabel)})</span>
          <span class="wb-mate-card__name">${escapeHtml(mate.name)} · <span class="wb-num">${escapeHtml(mateMetric)}</span></span>
        </div>
        <span class="wb-room-card__chev">${ICONS.chevronRight}</span>
      </a>`
    : '';

  return `<div class="wrap wb-view__wrap">
    <div class="wb-subbar">
      <a class="wb-back-link" href="./#/room/${machine.roomId}" data-spa-route="#/room/${machine.roomId}">
        ${ICONS.arrowLeft}
        <span>${escapeHtml(machine.roomLabel)}</span>
      </a>
    </div>

    <div class="wb-detail-grid">
      <div class="wb-detail-card">
        <div class="wb-detail-card__head">
          <div>
            <p class="wb-detail-card__kicker">${escapeHtml(machine.roomLabel)} · ${escapeHtml(machine.stackLabel)}</p>
            <h1 id="machine-heading" class="wb-title">${escapeHtml(machine.name)}</h1>
          </div>
          <div class="wb-drum-box wb-drum-box--lg wb-drum-box--${machine.status}">
            ${renderDrumSvg(machine)}
          </div>
        </div>

        <div class="wb-machine-tile__top">
          ${statusBadgeHtml(machine)}
          ${machine.claimedByYou ? '<span class="wb-badge wb-badge--yours">Yours</span>' : ''}
        </div>

        <div class="wb-detail-metric">
          <p class="wb-detail-metric__value wb-num" data-live-elapsed="${machine.id}">${escapeHtml(metricText)}</p>
          <p class="wb-detail-metric__sub" data-live-metric-sub="${machine.id}">${escapeHtml(metricSub)}</p>
        </div>

        <div class="wb-detail-facts">
          <span class="wb-num" data-live-freshness="${room.id}">Updated ${room.freshnessSec} s ago</span>
          <span>Node ${escapeHtml(machine.nodeId)}</span>
          <span>Elapsed time only</span>
        </div>
      </div>

      <div class="wb-action-card">
        ${actionHtml}
        ${mateHtml}
      </div>
    </div>
  </div>`;
}

function renderMachineActionPanel(machine) {
  if (machine.status === 'free') {
    const mateRunning = machine.stackMate && machine.stackMate.status === 'running';
    if (mateRunning) {
      return `<h2 class="wb-action-card__title">Start a cycle</h2>
        <div class="wb-status-box">
          <span class="wb-status-box__icon">${ICONS.done}</span>
          <p>${escapeHtml(machine.stackMate.name)} in ${escapeHtml(machine.stackLabel)} is running right now. One WasherBug node monitors each stack at a time, so start ${escapeHtml(machine.name)} after ${escapeHtml(machine.stackMate.name)} finishes.</p>
        </div>
        <div class="wb-action-stack">
          <button type="button" class="btn btn--primary" disabled>Start and text me when done</button>
        </div>`;
    }
    return `<h2 class="wb-action-card__title">Start a cycle</h2>
      <p class="wb-action-card__copy">Claim ${escapeHtml(machine.name)} when you start your load and get a text message as soon as it finishes.</p>
      <div class="wb-action-stack">
        <button type="button" class="btn btn--primary" data-open-claim="start" data-machine-id="${machine.id}">Start and text me when done</button>
      </div>
      <p class="wb-action-card__note">Your phone number is used only for your completion text and private nudges for this load.</p>`;
  }

  if (machine.status === 'running') {
    if (machine.claimedByYou) {
      const startNotice =
        lastStartFeedbackMachineId === machine.id
          ? '<p class="wb-action-card__note" role="status">Cycle tracking is active for this load.</p>'
          : '';
      return `<h2 class="wb-action-card__title">Completion text</h2>
        <div class="wb-status-box wb-status-box--free" role="status">
          <span class="wb-status-box__icon">${ICONS.check}</span>
          <p>You'll get a text when this finishes.</p>
        </div>
        ${startNotice}
        <div class="wb-action-stack">
          <button type="button" class="btn btn--secondary" data-cancel-claim="${machine.id}">Cancel text alert</button>
        </div>`;
    }
    return `<h2 class="wb-action-card__title">Is this your load?</h2>
      <p class="wb-action-card__copy">Already started ${escapeHtml(machine.name)}? Add your number to get an SMS when the cycle finishes.</p>
      <div class="wb-action-stack">
        <button type="button" class="btn btn--primary" data-open-claim="claim" data-machine-id="${machine.id}">Text me when done</button>
      </div>
      <p class="wb-action-card__note">WasherBug sends one text after 2 minutes without machine vibration.</p>`;
  }

  if (machine.status === 'done') {
    if (machine.claimedByYou) {
      return `<h2 class="wb-action-card__title">Your laundry is done</h2>
        <div class="wb-status-box wb-status-box--done" role="status">
          <span class="wb-status-box__icon">${ICONS.done}</span>
          <p>Pick up your load from ${escapeHtml(machine.name)} so the next person on Floor ${machine.floor} can use it.</p>
        </div>
        <div class="wb-action-stack">
          <button type="button" class="btn btn--primary" data-mark-picked-up="${machine.id}">Mark load picked up</button>
        </div>`;
    }

    const onCooldown = machine.nudgeCooldownMin > 0;
    const justNudged = lastNudgeFeedbackMachineId === machine.id && onCooldown;
    const statusBox = justNudged
      ? `<div class="wb-status-box wb-status-box--free" role="status">
          <span class="wb-status-box__icon">${ICONS.check}</span>
          <p>Nudge sent. They got a text.</p>
        </div>`
      : '';
    const cooldownLine = onCooldown
      ? `<p class="wb-action-card__copy wb-num" data-live-cooldown="${machine.id}">You can nudge again in ${machine.nudgeCooldownMin} min</p>`
      : `<p class="wb-action-card__copy">Need ${escapeHtml(machine.name)}? Send a single reminder text directly to the person whose load finished.</p>`;

    return `<h2 class="wb-action-card__title">Finished load waiting</h2>
      ${statusBox}
      ${cooldownLine}
      <div class="wb-action-stack">
        <button type="button" class="btn btn--primary" data-open-nudge="${machine.id}"${onCooldown ? ' disabled' : ''}>Nudge the owner</button>
      </div>
      <p class="wb-action-card__note">Nudges are private and rate-limited to one text every 10 minutes.</p>`;
  }

  return `<h2 class="wb-action-card__title">Node offline</h2>
    <div class="wb-status-box">
      <span class="wb-status-box__icon">${ICONS.wifiOff}</span>
      <p>This WasherBug node has not reported for more than 5 minutes. Check ${escapeHtml(machine.name)} in person until the connection returns.</p>
    </div>`;
}

/* ---------------------------------------------------------------- Sheets */
function openClaimSheet(machineId, mode, opener) {
  const machine = feed.getMachine(machineId);
  if (!machine) return;
  activeSheet = { type: 'claim', machineId, mode, opener };

  const title = mode === 'start' ? `Start ${machine.name}` : `Text alert for ${machine.name}`;
  const submitLabel = mode === 'start' ? 'Start and send text alert' : 'Send text when done';
  const copy =
    mode === 'start'
      ? `Enter your mobile number to mark ${machine.name} (${machine.roomShortLabel}) as running and receive an SMS when the cycle ends.`
      : `Enter your mobile number to receive an SMS when ${machine.name} (${machine.roomShortLabel}) finishes.`;

  els.sheetBox.innerHTML = `
    <div class="wb-sheet__head">
      <h2 id="sheet-title" class="wb-sheet__title">${escapeHtml(title)}</h2>
      <button type="button" class="wb-sheet__close" data-close-sheet aria-label="Close dialog">${ICONS.close}</button>
    </div>
    <p class="wb-sheet__copy">${escapeHtml(copy)}</p>
    <form class="wb-form" id="claim-form" novalidate>
      <div class="wb-field">
        <label class="wb-field__label" for="claim-phone">Mobile phone number</label>
        <input
          class="wb-field__input"
          id="claim-phone"
          name="phone"
          type="tel"
          inputmode="tel"
          autocomplete="tel"
          value="${escapeHtml(savedPhone)}"
          aria-describedby="claim-phone-hint claim-phone-error"
        >
        <p class="wb-field__hint" id="claim-phone-hint">Enter a 10-digit mobile number.</p>
        <p class="wb-field__error" id="claim-phone-error" role="alert"></p>
      </div>
      <div class="wb-sheet__actions wb-sheet__actions--row">
        <button type="submit" class="btn btn--primary">${escapeHtml(submitLabel)}</button>
        <button type="button" class="btn btn--secondary" data-close-sheet>Cancel</button>
      </div>
    </form>
  `;

  showSheet('#claim-phone');
}

function openNudgeSheet(machineId, opener) {
  const machine = feed.getMachine(machineId);
  if (!machine || !machine.canNudge) return;
  activeSheet = { type: 'nudge', machineId, opener };

  els.sheetBox.innerHTML = `
    <div class="wb-sheet__head">
      <h2 id="sheet-title" class="wb-sheet__title">Nudge ${escapeHtml(machine.name)}'s owner</h2>
      <button type="button" class="wb-sheet__close" data-close-sheet aria-label="Close dialog">${ICONS.close}</button>
    </div>
    <p class="wb-sheet__copy">Send one private text asking the owner to pick up their finished load from ${escapeHtml(machine.name)} in ${escapeHtml(machine.roomShortLabel)}.</p>
    <p class="wb-action-card__note">Your phone number is never shared, and nudges pause for 10 minutes after each text.</p>
    <div class="wb-sheet__actions wb-sheet__actions--row">
      <button type="button" class="btn btn--primary" id="confirm-nudge-btn">Send private nudge</button>
      <button type="button" class="btn btn--secondary" data-close-sheet>Cancel</button>
    </div>
  `;

  showSheet('#confirm-nudge-btn');
}

function openAboutSheet(opener) {
  activeSheet = { type: 'about', opener };

  els.sheetBox.innerHTML = `
    <div class="wb-sheet__head">
      <h2 id="sheet-title" class="wb-sheet__title">About WasherBug</h2>
      <button type="button" class="wb-sheet__close" data-close-sheet aria-label="Close dialog">${ICONS.close}</button>
    </div>
    <p class="wb-sheet__copy">Each washer and dryer stack in Honors Living Community has one WasherBug node held to its side panel with magnets. Inside is an Arduino Nano 33 IoT with a built-in accelerometer that classifies stack vibration every 3 seconds as idle, washing, or drying and sends status updates over Wi-Fi.</p>
    <p class="wb-sheet__copy">A machine shows as running after 10 seconds of steady motion and as done after 2 minutes without motion. WasherBug reads vibration without wiring into the appliance timer, so it displays minutes elapsed instead of time remaining and sends private SMS alerts when a load finishes or gets nudged.</p>
    <div class="wb-sheet__actions">
      <button type="button" class="btn btn--primary" data-close-sheet>Close</button>
    </div>
  `;

  showSheet('[data-close-sheet]');
}

function showSheet(focusSelector) {
  els.sheetBackdrop.hidden = false;
  document.body.style.overflow = 'hidden';
  const focusEl = els.sheetBox.querySelector(focusSelector) || els.sheetBox.querySelector('button');
  if (focusEl) focusEl.focus();
}

function closeSheet() {
  if (!activeSheet) return;
  const opener = activeSheet.opener;
  activeSheet = null;
  els.sheetBackdrop.hidden = true;
  document.body.style.overflow = '';
  els.sheetBox.innerHTML = '';
  if (opener && typeof opener.focus === 'function' && document.contains(opener)) {
    opener.focus();
  }
}

function validatePhone(raw) {
  const digits = raw.replace(/\D/g, '');
  if (digits.length === 10) return { ok: true, normalized: digits };
  if (digits.length === 11 && digits.startsWith('1')) return { ok: true, normalized: digits.slice(1) };
  return { ok: false, message: 'Enter a 10-digit mobile number so WasherBug can send your text.' };
}

/* ---------------------------------------------------------------- Render orchestration */
function buildSignature(snap, route) {
  const parts = [
    route.view,
    route.roomId || '',
    route.machineId || '',
    selectedRoomId,
    lastNudgeFeedbackMachineId || '',
    lastStartFeedbackMachineId || '',
  ];
  for (const r of snap.rooms) {
    for (const s of r.stacks) {
      for (const m of s.machines) {
        parts.push(`${m.id}:${m.status}:${m.claimedByYou ? 1 : 0}:${m.nudgeCooldownMin}`);
      }
    }
  }
  return parts.join('|');
}

function renderFull(force = false) {
  const snap = feed.getSnapshot();
  const sig = buildSignature(snap, currentRoute);
  updateHeaderAndYours(snap);

  if (!force && sig === lastRenderSignature) {
    patchLiveCounters(snap);
    return;
  }
  lastRenderSignature = sig;

  if (currentRoute.view === 'room') {
    saveStoredRoom(currentRoute.roomId);
    els.appView.setAttribute('aria-labelledby', 'room-heading');
    els.appView.innerHTML = renderRoomView(currentRoute.roomId, snap);
    const room = feed.getRoom(currentRoute.roomId);
    document.title = room ? `${room.label} — WasherBug` : 'WasherBug: laundry status for Honors Living Community';
  } else if (currentRoute.view === 'machine') {
    const machine = feed.getMachine(currentRoute.machineId);
    if (machine) saveStoredRoom(machine.roomId);
    els.appView.setAttribute('aria-labelledby', 'machine-heading');
    els.appView.innerHTML = renderMachineDetail(currentRoute.machineId, snap);
    document.title = machine
      ? `${machine.name} (${machine.roomShortLabel}) — WasherBug`
      : 'WasherBug: laundry status for Honors Living Community';
  } else {
    els.appView.setAttribute('aria-labelledby', 'overview-heading');
    els.appView.innerHTML = renderOverview(snap);
    document.title = 'WasherBug: laundry status for Honors Living Community';
  }

  const saved = feed.getRoom(selectedRoomId);
  if (els.headerRoomLabel && saved) {
    els.headerRoomLabel.textContent = saved.label;
  }
}

function patchLiveCounters(snap) {
  for (const room of snap.rooms) {
    document.querySelectorAll(`[data-live-freshness="${room.id}"]`).forEach((el) => {
      el.textContent = `Updated ${room.freshnessSec} s ago`;
    });
    for (const stack of room.stacks) {
      for (const m of stack.machines) {
        document.querySelectorAll(`[data-live-elapsed="${m.id}"]`).forEach((el) => {
          el.textContent = formatPrimaryMetric(m);
        });
        document.querySelectorAll(`[data-live-metric-sub="${m.id}"]`).forEach((el) => {
          el.textContent = formatMetricSub(m);
        });
        document.querySelectorAll(`[data-live-cooldown="${m.id}"]`).forEach((el) => {
          if (m.nudgeCooldownMin > 0) {
            el.textContent = `You can nudge again in ${m.nudgeCooldownMin} min`;
          }
        });
      }
    }
  }
}

function handleRouteChange() {
  currentRoute = parseHash();
  closeSheet();
  renderFull(true);
  window.scrollTo({ top: 0, behavior: 'auto' });
}

/* ---------------------------------------------------------------- Event bindings */
window.addEventListener('hashchange', handleRouteChange);

// Intercept SPA links so normal clicks update the hash without a page reload,
// while keeping real href URLs for accessibility, middle-click, and open-in-new-tab.
document.addEventListener('click', (e) => {
  if (e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
  const link = e.target.closest('a[data-spa-route]');
  if (!link) return;
  e.preventDefault();
  navigate(link.getAttribute('data-spa-route'));
});

els.headerRoomBtn.addEventListener('click', () => {
  navigate(`#/room/${selectedRoomId}`);
});

els.aboutBtn.addEventListener('click', (e) => {
  openAboutSheet(e.currentTarget);
});

els.smsBannerClose.addEventListener('click', () => {
  hideSmsBanner();
});

els.smsBannerBody.addEventListener('click', () => {
  if (activeBannerMachineId) {
    const target = activeBannerMachineId;
    hideSmsBanner();
    navigate(`#/machine/${target}`);
  }
});

els.appView.addEventListener('click', (e) => {
  const floorBtn = e.target.closest('[data-pick-floor]');
  if (floorBtn) {
    const floor = Number(floorBtn.getAttribute('data-pick-floor'));
    const currentWing = selectedRoomId.split('-')[1] || 'east';
    const allowed = getWingsForFloor(floor);
    const nextWing = allowed.includes(currentWing) ? currentWing : allowed[0];
    saveStoredRoom(`${floor}-${nextWing}`);
    renderFull(true);
    return;
  }

  const wingBtn = e.target.closest('[data-pick-wing]');
  if (wingBtn && !wingBtn.disabled) {
    const wing = wingBtn.getAttribute('data-pick-wing');
    const currentFloor = Number(selectedRoomId.split('-')[0] || '4');
    if (getWingsForFloor(currentFloor).includes(wing)) {
      saveStoredRoom(`${currentFloor}-${wing}`);
      renderFull(true);
    }
    return;
  }

  const claimBtn = e.target.closest('[data-open-claim]');
  if (claimBtn) {
    const mode = claimBtn.getAttribute('data-open-claim');
    const machineId = claimBtn.getAttribute('data-machine-id');
    openClaimSheet(machineId, mode, claimBtn);
    return;
  }

  const cancelClaimBtn = e.target.closest('[data-cancel-claim]');
  if (cancelClaimBtn) {
    const machineId = cancelClaimBtn.getAttribute('data-cancel-claim');
    feed.cancelClaim(machineId);
    if (lastStartFeedbackMachineId === machineId) lastStartFeedbackMachineId = null;
    renderFull(true);
    return;
  }

  const pickedUpBtn = e.target.closest('[data-mark-picked-up]');
  if (pickedUpBtn) {
    const machineId = pickedUpBtn.getAttribute('data-mark-picked-up');
    feed.markPickedUp(machineId);
    if (activeBannerMachineId === machineId) hideSmsBanner();
    renderFull(true);
    return;
  }

  const nudgeBtn = e.target.closest('[data-open-nudge]');
  if (nudgeBtn) {
    const machineId = nudgeBtn.getAttribute('data-open-nudge');
    openNudgeSheet(machineId, nudgeBtn);
  }
});

els.appView.addEventListener('change', (e) => {
  const floorSelect = e.target.closest('[data-room-switch-floor]');
  const wingSelect = e.target.closest('[data-room-switch-wing]');
  if (floorSelect || wingSelect) {
    const fEl = document.getElementById('room-floor-select');
    const wEl = document.getElementById('room-wing-select');
    if (fEl && wEl) {
      const floor = Number(fEl.value);
      const allowed = getWingsForFloor(floor);
      const wing = allowed.includes(wEl.value) ? wEl.value : allowed[0];
      const nextRoomId = `${floor}-${wing}`;
      saveStoredRoom(nextRoomId);
      navigate(`#/room/${nextRoomId}`);
    }
  }
});

els.sheetBackdrop.addEventListener('click', (e) => {
  if (e.target === els.sheetBackdrop || e.target.closest('[data-close-sheet]')) {
    closeSheet();
    return;
  }

  if (e.target.closest('#confirm-nudge-btn') && activeSheet?.type === 'nudge') {
    const machineId = activeSheet.machineId;
    const res = feed.nudgeOwner(machineId);
    closeSheet();
    if (res.ok) {
      lastNudgeFeedbackMachineId = machineId;
      renderFull(true);
    }
  }
});

els.sheetBackdrop.addEventListener('submit', (e) => {
  const form = e.target.closest('#claim-form');
  if (!form || activeSheet?.type !== 'claim') return;
  e.preventDefault();

  const input = form.querySelector('#claim-phone');
  const errEl = form.querySelector('#claim-phone-error');
  const check = validatePhone(input.value);

  if (!check.ok) {
    input.setAttribute('aria-invalid', 'true');
    errEl.textContent = check.message;
    input.focus();
    return;
  }

  input.removeAttribute('aria-invalid');
  errEl.textContent = '';
  saveStoredPhone(input.value.trim());

  const { machineId, mode } = activeSheet;
  const result =
    mode === 'start'
      ? feed.claimAndStart(machineId, check.normalized)
      : feed.claimRunning(machineId, check.normalized);

  if (!result.ok) {
    input.setAttribute('aria-invalid', 'true');
    errEl.textContent = result.error;
    input.focus();
    return;
  }

  lastStartFeedbackMachineId = machineId;
  closeSheet();
  renderFull(true);
});

/* Hidden recording controls & Escape handling */
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') {
    if (activeSheet) {
      closeSheet();
      return;
    }
    if (!els.smsBanner.hidden) {
      hideSmsBanner();
      return;
    }
  }

  const tag = document.activeElement?.tagName;
  if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || document.activeElement?.isContentEditable) {
    return;
  }
  if (e.metaKey || e.ctrlKey || e.altKey) return;

  if (e.key === ']') {
    e.preventDefault();
    feed.advanceTimeMinutes(5);
    renderFull(false);
    return;
  }

  if (e.key === 'd' || e.key === 'D') {
    if (currentRoute.view === 'machine') {
      const done = feed.forceFinishMachine(currentRoute.machineId);
      if (done) {
        e.preventDefault();
        renderFull(true);
      }
    }
    return;
  }

  if (e.key === 'r' || e.key === 'R') {
    e.preventDefault();
    closeSheet();
    hideSmsBanner();
    lastNudgeFeedbackMachineId = null;
    lastStartFeedbackMachineId = null;
    saveStoredPhone('');
    feed.reset();
    renderFull(true);
  }
});

/* Feed subscription */
feed.subscribe((evt) => {
  if (evt.type === 'claimed-done' && evt.machine) {
    showSmsBanner(evt.machine);
    renderFull(true);
  } else if (evt.type === 'reset') {
    renderFull(true);
  } else if (evt.type === 'update') {
    renderFull(true);
  } else if (evt.type === 'tick') {
    renderFull(false);
  }
});

/* Initial boot */
renderFull(true);
