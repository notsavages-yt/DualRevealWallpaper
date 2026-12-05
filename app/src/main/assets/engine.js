
const canvas = document.getElementById('cv');
const ctx = canvas.getContext('2d');
const off = document.createElement('canvas');
const offc = off.getContext('2d');

const scratch = document.createElement('canvas');
const scratchc = scratch.getContext('2d');

let currentMode = 'trail';
let brushRadius = 150;
let paused = false;
let framingSlot = 1;

const imgState = {
  1: { scale: 1.0, px: 0.0, py: 0.0 },
  2: { scale: 1.0, px: 0.0, py: 0.0 }
};

const bottom = new Image();
const topImg = new Image();

function makeGradient(c1, c2, label) {
  const c = document.createElement('canvas');
  c.width = 720; c.height = 1280;
  const g = c.getContext('2d');
  const grad = g.createLinearGradient(0, 0, 720, 1280);
  grad.addColorStop(0, c1);
  grad.addColorStop(1, c2);
  g.fillStyle = grad;
  g.fillRect(0, 0, 720, 1280);
  g.fillStyle = 'rgba(255,255,255,0.14)';
  g.font = 'bold 40px sans-serif';
  g.textAlign = 'center';
  g.fillText(label, 360, 640);
  return c.toDataURL();
}

bottom.src = makeGradient('#090d16', '#1e293b', '1. BASE IMAGE');
topImg.src = makeGradient('#b91c1c', '#f59e0b', '2. REVEAL IMAGE');

let pointer = { x: -9999, y: -9999, active: false };
let smooth = { x: -9999, y: -9999 };
let trail = [];
let ripples = [];
let curtainX = 0.5;
let tiles = [];
let lastTapTime = 0;

function initTiles() {
  tiles = [];
  for (let r = 0; r < 13; r++) {
    for (let c = 0; c < 7; c++) {
      tiles.push({ c, r, flip: 0, target: 0 });
    }
  }
}
initTiles();

function resize() {
  const w = window.innerWidth || 1080;
  const h = window.innerHeight || 1920;
  canvas.width = w; canvas.height = h;
  off.width = w; off.height = h;
  scratch.width = w; scratch.height = h;
  scratchc.clearRect(0, 0, w, h);
}
window.addEventListener('resize', resize);
resize();

window.setFramingSlot = function(slot) {
  framingSlot = slot;
  if (typeof syncFramingControls === 'function') {
    syncFramingControls(imgState[framingSlot]);
  }
};

window.updateFraming = function(scale, px, py) {
  imgState[framingSlot].scale = scale;
  imgState[framingSlot].px = px;
  imgState[framingSlot].py = py;
};

window.applyFullConfig = function(u1, u2, mode, size, bScale, bPx, bPy, tScale, tPx, tPy) {
  if (u1) bottom.src = u1;
  if (u2) topImg.src = u2;
  if (mode) {
    currentMode = mode;
    if (mode === 'scratch') scratchc.clearRect(0, 0, scratch.width, scratch.height);
    if (mode === 'tiles') tiles.forEach(t => { t.flip = 0; t.target = 0; });
  }
  if (size) brushRadius = size;
  if (typeof bScale === 'number') imgState[1].scale = bScale;
  if (typeof bPx === 'number') imgState[1].px = bPx;
  if (typeof bPy === 'number') imgState[1].py = bPy;
  if (typeof tScale === 'number') imgState[2].scale = tScale;
  if (typeof tPx === 'number') imgState[2].px = tPx;
  if (typeof tPy === 'number') imgState[2].py = tPy;

  if (typeof updateUIState === 'function') updateUIState(mode, size);
  if (typeof syncFramingControls === 'function') syncFramingControls(imgState[framingSlot]);
};

window.setPaused = function(p) {
  paused = p;
  if (!paused) requestAnimationFrame(loop);
};

window.onNativeTouch = function(type, x, y) {
  if (type === 'start') {
    const now = Date.now();
    if (now - lastTapTime < 300) {
      scratchc.clearRect(0, 0, scratch.width, scratch.height);
      tiles.forEach(t => { t.target = 0; });
    }
    lastTapTime = now;
    pointer.active = true;
    pointer.x = x; pointer.y = y;
    if (smooth.x < -1000) { smooth.x = x; smooth.y = y; }
    if (currentMode === 'ripple') {
      ripples.push({ x, y, r: 10, maxR: Math.max(canvas.width, canvas.height) * 0.75, alpha: 1 });
    }
  } else if (type === 'move') {
    pointer.active = true;
    pointer.x = x; pointer.y = y;
    if (currentMode === 'curtain') {
      curtainX = Math.max(0.02, Math.min(0.98, x / canvas.width));
    } else if (currentMode === 'ripple' && Math.random() < 0.25) {
      ripples.push({ x, y, r: 8, maxR: brushRadius * 2.2, alpha: 0.95 });
    } else if (currentMode === 'scratch') {
      scratchc.fillStyle = '#000';
      scratchc.beginPath();
      scratchc.arc(x, y, brushRadius * 0.55, 0, Math.PI * 2);
      scratchc.fill();
    } else if (currentMode === 'tiles') {
      const cw = canvas.width / 7;
      const ch = canvas.height / 13;
      tiles.forEach(t => {
        const tx = (t.c + 0.5) * cw;
        const ty = (t.r + 0.5) * ch;
        if (Math.hypot(x - tx, y - ty) < brushRadius * 0.85) {
          t.target = 1;
        }
      });
    }
  } else if (type === 'end') {
    pointer.active = false;
  }
};

canvas.addEventListener('pointerdown', e => window.onNativeTouch('start', e.clientX, e.clientY));
canvas.addEventListener('pointermove', e => {
  if (e.buttons > 0 || e.pointerType === 'touch') window.onNativeTouch('move', e.clientX, e.clientY);
});
canvas.addEventListener('pointerup', e => window.onNativeTouch('end', e.clientX, e.clientY));

function drawFramed(targetCtx, img, cw, ch, st) {
  if (!img.complete || !img.width || !img.height) return;
  const baseScale = Math.max(cw / img.width, ch / img.height);
  const finalScale = baseScale * Math.max(0.5, st.scale);
  const dw = img.width * finalScale;
  const dh = img.height * finalScale;
  const cx = cw * 0.5 + st.px * cw;
  const cy = ch * 0.5 + st.py * ch;
  targetCtx.drawImage(img, cx - dw * 0.5, cy - dh * 0.5, dw, dh);
}

function drawTopMasked(w, h) {
  if (!topImg.complete || !topImg.width) return;
  offc.globalCompositeOperation = 'source-in';
  drawFramed(offc, topImg, w, h, imgState[2]);
  ctx.drawImage(off, 0, 0, w, h);
}

function loop() {
  if (paused) return;
  const w = canvas.width;
  const h = canvas.height;

  ctx.clearRect(0, 0, w, h);
  drawFramed(ctx, bottom, w, h, imgState[1]);

  offc.clearRect(0, 0, w, h);
  offc.globalCompositeOperation = 'source-over';

  if (currentMode === 'trail') {
    if (pointer.active) {
      smooth.x += (pointer.x - smooth.x) * 0.22;
      smooth.y += (pointer.y - smooth.y) * 0.22;
      trail.unshift({ x: smooth.x, y: smooth.y });
    } else if (trail.length > 0) {
      trail.pop();
    }
    if (trail.length > 48) trail.length = 48;

    for (let i = 0; i < trail.length; i++) {
      const t = 1 - i / trail.length;
      const r = brushRadius * (0.25 + 0.75 * t);
      offc.beginPath();
      offc.arc(trail[i].x, trail[i].y, r, 0, Math.PI * 2);
      offc.fillStyle = 'rgba(0,0,0,' + Math.pow(t, 1.4) + ')';
      offc.fill();
    }
    drawTopMasked(w, h);

    if (trail.length > 0) {
      const head = trail[0];
      const glow = ctx.createRadialGradient(head.x, head.y, 0, head.x, head.y, brushRadius * 1.3);
      glow.addColorStop(0, 'rgba(255,245,215,0.28)');
      glow.addColorStop(0.5, 'rgba(244,196,48,0.12)');
      glow.addColorStop(1, 'rgba(0,0,0,0)');
      ctx.fillStyle = glow;
      ctx.beginPath();
      ctx.arc(head.x, head.y, brushRadius * 1.3, 0, Math.PI * 2);
      ctx.fill();
    }

  } else if (currentMode === 'curtain') {
    const split = w * curtainX;
    offc.fillStyle = '#000';
    offc.fillRect(0, 0, split, h);
    drawTopMasked(w, h);

    ctx.fillStyle = '#F4C430';
    ctx.fillRect(split - 2, 0, 4, h);

  } else if (currentMode === 'spotlight') {
    if (pointer.x > -100) {
      smooth.x += (pointer.x - smooth.x) * 0.25;
      smooth.y += (pointer.y - smooth.y) * 0.25;
      const r = brushRadius * 1.15;
      offc.beginPath();
      offc.arc(smooth.x, smooth.y, r, 0, Math.PI * 2);
      offc.fillStyle = '#000';
      offc.fill();
      drawTopMasked(w, h);

      ctx.beginPath();
      ctx.arc(smooth.x, smooth.y, r, 0, Math.PI * 2);
      ctx.strokeStyle = 'rgba(244,196,48,0.85)';
      ctx.lineWidth = 4;
      ctx.stroke();
    }

  } else if (currentMode === 'ripple') {
    for (let i = ripples.length - 1; i >= 0; i--) {
      const rp = ripples[i];
      rp.r += 9;
      rp.alpha -= 0.015;
      if (rp.alpha <= 0 || rp.r > rp.maxR) {
        ripples.splice(i, 1);
        continue;
      }
      offc.beginPath();
      offc.arc(rp.x, rp.y, rp.r, 0, Math.PI * 2);
      offc.lineWidth = 42;
      offc.strokeStyle = 'rgba(0,0,0,' + rp.alpha + ')';
      offc.stroke();
    }
    drawTopMasked(w, h);

  } else if (currentMode === 'scratch') {
    offc.drawImage(scratch, 0, 0);
    drawTopMasked(w, h);

  } else if (currentMode === 'tiles') {
    const cw = w / 7;
    const ch = h / 13;
    tiles.forEach(t => {
      t.flip += (t.target - t.flip) * 0.14;
      if (t.flip > 0.02) {
        offc.save();
        offc.translate((t.c + 0.5) * cw, (t.r + 0.5) * ch);
        offc.scale(t.flip, t.flip);
        offc.fillStyle = '#000';
        offc.fillRect(-cw * 0.48, -ch * 0.48, cw * 0.96, ch * 0.96);
        offc.restore();
      }
    });
    drawTopMasked(w, h);
  }

  requestAnimationFrame(loop);
}
requestAnimationFrame(loop);
