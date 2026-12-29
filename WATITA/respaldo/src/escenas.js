// Dibuja en el lienzo la portada, el portal, una toma o su mezcla.
// variant identifica la escena. s indica el segundo del clip (de 0 a 5).
function paint(canvas, variant, s, mode) {
  const movie = mode === 'mix' || mode === 'raw';
  const h = movie
    ? 500
    : Math.round((400 * (canvas.clientHeight || 390)) / Math.max(1, canvas.clientWidth || 390));
  const scale = movie ? 1.5 : 1.65;
  if (canvas.width !== Math.round(400 * scale) || canvas.height !== Math.round(h * scale)) {
    canvas.width = Math.round(400 * scale);
    canvas.height = Math.round(h * scale);
  }
  const c = canvas.getContext('2d');
  if (!c) return;
  c.setTransform(scale, 0, 0, scale, 0, 0);
  const { sin, cos, PI, pow } = Math,
    tau = 2 * PI;
  const id = variant % 4,
    raw = mode === 'raw',
    intro = mode === 'intro',
    gate = mode === 'gate' || mode === 'locked',
    sealed = mode === 'locked';
  const t = Math.max(0, Math.min(1, s / 5)),
    twist = t * t * (3 - 2 * t);
  let seed = 14460 + variant * 817;
  const random = () => {
    seed = (Math.imul(1664525, seed) + 1013904223) >>> 0;
    return seed / 4294967296;
  };
  const rect = (x, y, w, d, f) => {
    c.fillStyle = f;
    c.fillRect(x, y, w, d);
  };
  const disk = (x, y, r, f) => {
    c.fillStyle = f;
    c.beginPath();
    c.arc(x, y, r, 0, tau);
    c.fill();
  };
  function ramp(y1, y2, colors) {
    const gr = c.createLinearGradient(0, y1, 0, y2);
    colors.forEach((color, i) => gr.addColorStop(i / (colors.length - 1), color));
    return gr;
  }
  function glow(x, y, r, a) {
    const g = c.createRadialGradient(x, y, 0, x, y, r);
    g.addColorStop(0, a);
    g.addColorStop(1, a.slice(0, 7) + '00');
    rect(x - r, y - r, r * 2, r * 2, g);
  }
  function path(v, color, w, closed = false) {
    c.beginPath();
    c.moveTo(v[0], v[1]);
    for (let i = 2; i < v.length; i += 2) c.lineTo(v[i], v[i + 1]);
    if (closed) c.closePath();
    if (w) {
      c.strokeStyle = color;
      c.lineWidth = w;
      c.stroke();
    } else {
      c.fillStyle = color;
      c.fill();
    }
  }
  const skies = [
    ['#080d28', '#282562', '#924988', '#ff9468', '#ffd591'],
    ['#060d24', '#0c3972', '#117684', '#67e5bd', '#ffc493'],
    ['#0f0b30', '#412684', '#a646ad', '#fc7190', '#ffce65'],
    ['#071432', '#1c3d82', '#836be4', '#d7a1ee', '#f9cd9b'],
    ['#100727', '#4a163e', '#c93435', '#ff7932', '#ffda88'],
    ['#040d2a', '#0c235b', '#055386', '#139d99', '#8cf0da'],
    ['#180e52', '#38289e', '#cb52a9', '#ffa0ae', '#ffe1d0'],
    ['#080d24', '#20204d', '#332051', '#a83e58', '#ff8755'],
    ['#0d1234', '#123466', '#265687', '#458cc1', '#a4e0fc'],
  ];
  const sky = raw
    ? ['#16293f', '#3c6584', '#a1bac6', '#ffcd9c', '#ffd494']
    : intro
      ? ['#030610', '#091c26', '#094038', '#277954', '#a6eb72']
      : gate
        ? sealed
          ? ['#0a101e', '#262c43', '#384054', '#695179', '#ac7e9a']
          : ['#050c20', '#132230', '#196052', '#3f9866', '#dcff80']
        : skies[variant] || skies[id];
  const horizon = h * (intro ? 0.49 : gate ? 0.62 : 0.61);
  rect(0, 0, 401, h + 1, ramp(0, horizon, sky));
  const cx = 200 + 10 * sin(t * PI);
  if (!raw) {
    for (let i = 0; i < 210; i++) {
      const x = random() * 409 - 3,
        y = random() * horizon * 0.9,
        r = 0.3 + random() ** 5 * 1.05;
      disk(x, y, r, 'rgba(234,255,240,' + (0.18 + random() * 0.65) + ')');
      if (i % 31 === 0) {
        rect(x - 3, y - 0.34, 6, 0.68, '#f7faffac');
        rect(x - 0.35, y - 3, 0.7, 6, '#f7faffac');
        glow(x, y, 8, '#9bfbff78');
      }
    }
    c.save();
    c.globalCompositeOperation = 'screen';
    for (let j = 0; j < 2; j++) {
      const g = ramp(0, horizon, ['#35ffc100', id === 2 && !gate ? '#ff75dd0a' : '#8effa00a', '#1ec4d100']);
      for (let i = 0; i < 48; i++) {
        c.strokeStyle = g;
        c.lineWidth = 1.1;
        c.beginPath();
        c.moveTo(-60, horizon * (0.75 - j * 0.31) - i);
        c.bezierCurveTo(128, 86 + i * 0.2, 140, 230 - 2 * i + t * 11, 465, 30 + 80 * j - i * 1.6);
        c.stroke();
      }
    }
    c.restore();
  }
  function planet(x, y, r, col, tilt) {
    c.save();
    c.translate(x, y);
    glow(0, 0, r * 1.75, col[0] + '88');
    c.rotate(tilt);
    const rings = (front) => {
      for (let i = 0; i < 10; i++) {
        c.strokeStyle = col[i % 2] + (i === 2 || i === 4 || i === 8 ? 'ba' : '47');
        c.lineWidth = r * (i === 4 ? 0.072 : 0.021);
        c.beginPath();
        c.ellipse(0, 0, (1.27 + i * 0.07) * r, r * (0.18 + i * 0.013), 0, front ? 0 : PI, front ? PI : tau);
        c.stroke();
      }
    };
    rings(false);
    disk(0, 0, r, ramp(-r, r, col));
    c.save();
    c.beginPath();
    c.arc(0, 0, r, 0, tau);
    c.clip();
    for (let i = 0; i < 26; i++) {
      const sy = -r + (2 * r * i) / 26;
      c.beginPath();
      c.moveTo(-r, sy);
      c.quadraticCurveTo(0, sy + r * (0.16 + 0.025 * sin(i)), r, sy);
      c.strokeStyle = i % 4 ? '#ffe3bb2e' : '#7c247330';
      c.lineWidth = i % 6 === 1 ? 4 : 1;
      c.stroke();
    }
    const shadow = c.createRadialGradient(-0.55 * r, -0.8 * r, 0, -0.55 * r, -0.8 * r, r * 1.88);
    shadow.addColorStop(0, '#fffec63e');
    shadow.addColorStop(0.56, '#14085700');
    shadow.addColorStop(1, '#180b45d9');
    rect(-r, -r, 2 * r, 2 * r, shadow);
    c.restore();
    rings(true);
    c.restore();
  }
  if (movie && !raw && variant < 4) {
    const xx = [285, 130, 221, 291][id] - t * 20,
      yy = [153, 151, 126, 157][id] - twist * 42;
    planet(
      xx,
      yy,
      [52, 65, 58, 71][id] * (0.88 + 0.18 * twist),
      [
        ['#ffe9ad', '#ff9772', '#e34a89'],
        ['#c9fff0', '#36efc7', '#1e6594'],
        ['#fff4b0', '#ff8974', '#a03098'],
        ['#f1d6ff', '#b69dfc', '#6024ba'],
      ][id],
      [-0.38, -0.28, 0.2, -0.41][id],
    );
    disk(xx - 84, yy - 42, 6, '#fdf9c4');
    glow(xx - 84, yy - 42, 18, '#ffcd8888');
  } else if (raw) {
    glow(270, horizon - 40, 98, '#fff4b293');
    disk(270, horizon - 40, 24, '#fff6c8');
  }
  // Los cielos de la galería son independientes de las tomas personales (0–3).
  if (movie && !raw && variant === 4) {
    const x = 198, y = 151, r = 62 + 9 * twist;
    glow(x, y, r * 2.2, '#ff743afa');
    for (let j = 0; j < 210; j++) {
      const a = j * 2.4 + t * 0.38, end = r * (1.06 + random() ** 3 * 0.72);
      path([x, y, x + cos(a) * end, y + sin(a) * end], '#ffce743f', 1.2);
    }
    disk(x, y, r, '#fff9c6');
    disk(x - 92 * (1 - twist) + 4, y + 2, r - 3, ramp(y-r, y+r, ['#110c2e','#280e27']));
    const a = -1.2 + t * 3.4;
    glow(x + r * cos(a), y + r * sin(a), 37, '#ffffe0ff');
  }
  if (movie && !raw && variant === 7) {
    glow(266, 125, 88, '#ffba6380');
    disk(266, 125, 45, '#fff1bf');
    disk(250, 109, 44, '#22204f');
  }
  if (movie && !raw && variant === 8) {
    glow(225, 113, 98, '#b6f5ffa0');
    disk(225, 113, 52, ramp(65, 165, ['#eaffff','#8cbdff']));
    for (const [x,y,r] of [[225,126,11],[200,95,9],[211,83,5],[255,111,7],[238,137,4]])
      disk(x,y,r,'#629aca41');
  }
  const fog = raw ? '#efc59732' : intro || gate ? '#bdffc325' : '#ffbdbc38';
  for (let i = 0; i < 26; i++) {
    const x = random() * 480 - 45 + 7 * t,
      y = horizon * (0.54 + 0.4 * random()),
      w = 20 + random() * 89;
    path([x - w, y, x - w * 0.4, y - 1 - random() * 3, x + w * 0.23, y - random() * 2, x + w, y + 1], fog);
  }
  const mountain = (k, base, amp, col) => {
    const pts = [-3, h + 2];
    for (let x = -4; x <= 408; x += 4) {
      const u = x + k * 212 + t * k * 2;
      pts.push(
        x,
        base -
          amp *
            (0.26 * sin(u * 0.021) +
              0.21 * cos(0.046 * u) +
              0.1 * cos(u * 0.113) +
              0.045 * sin(0.25 * u) +
              0.055 * random() +
              (0.76 * Math.abs(x - 200)) / 190),
      );
    }
    pts.push(408, h + 2);
    path(pts, col);
  };
  mountain(1, horizon - 14, 41, raw ? '#66788a' : intro || gate ? '#195651' : '#624073');
  if (movie && id !== 0) {
    const px = id === 1 ? 240 : 142,
      py = horizon - (id === 1 ? 101 : 72);
    path(
      [
        px - 166,
        horizon + 8,
        px - 37,
        py + 36,
        px - 14,
        py + 3,
        px + 11,
        py,
        px + 65,
        py + 58,
        px + 169,
        horizon + 6,
      ],
      ramp(py, horizon, ['#653c77', '#212859']),
    );
    path(
      [
        px - 65,
        py + 53,
        px - 38,
        py + 35,
        px - 14,
        py + 3,
        px + 10,
        py,
        px + 36,
        py + 29,
        px + 17,
        py + 20,
        px + 17,
        py + 37,
        px - 8,
        py + 11,
        px - 37,
        py + 53,
        px - 30,
        py + 34,
      ],
      raw ? '#ffdec1' : '#ffcfce',
    );
    path(
      [px + 10, py, px + 63, py + 55, px + 27, py + 38, px + 17, py + 21, px + 16, py + 34, px - 3, py + 9],
      '#a599d9',
    );
  }
  mountain(2, horizon + 20, 65, raw ? '#40576d' : intro || gate ? '#0b393d' : '#352f58');
  const lake = id === 1 || id === 3;
  for (let j = 0; j < 3; j++) {
    for (let x = -5; x < 405; ) {
      const w = 4 + random() * (j * 5 + 6),
        y = horizon + 17 + j * 14 - Math.abs(x - 210) * (0.13 + j * 0.025) - random() * (15 + j * 7),
        len = 60;
      const color = raw
        ? ['#4b6375', '#344e60', '#253c51'][j]
        : intro || gate
          ? ['#12434a', '#112f37', '#0b2027'][j]
          : ['#43335a', '#282445', '#171930'][j];
      rect(x, y, w + 1, len, color);
      for (let m = 2; m < w; m += 3.8)
        for (let n = 3; n < 32; n += 5)
          if (random() < 0.34) {
            rect(x + m, y + n, 1.5, 1.5, random() < 0.32 ? '#95edef9d' : raw ? '#ffdeb1a6' : '#ffcd7edc');
          }
      x += w;
    }
  }
  const water = horizon + 21;
  if (lake && movie) {
    rect(0, water, 402, h - water + 1, ramp(water, h, [sky[3], id === 1 ? '#265272' : '#4c4887', '#0c1232']));
    for (let i = 0; i < 580; i++) {
      const x = random() * 420 - 10,
        a = random(),
        y = water + (h - water) * a,
        l = 2 + random() * 22;
      const light = Math.abs(x - (id === 1 ? 125 : 270)) < random() * a * 97;
      rect(
        x + sin(t * 9 + i) * 3,
        y,
        l,
        1.2,
        light ? '#ffe8bc9e' : random() > 0.5 ? '#ffd5a853' : '#0a16474f',
      );
    }
    mountain(3, h + 66, 110, '#080f21');
    for (const side of [-1, 1]) {
      for (let n = 0; n < 14; n++) {
        const x = side < 0 ? n * 5 : 400 - n * 5,
          y = h - 10 - random() * 60,
          sz = (1 - n / 18) * 145 * (0.38 + random() * 0.7);
        rect(x - 1, y - sz, 2, sz + 40, '#080f21');
        for (let j = 0; j < 6; j++) {
          const py = y - sz + sz * 0.12 * j,
            w = sz * (0.06 + j * 0.018);
          path([x, py, x - w, py + sz * 0.39, x + w, py + sz * 0.39], '#080f21');
        }
      }
    }
  } else {
    rect(0, horizon + 40, 402, h - horizon, ramp(horizon, h, ['#284754', '#0e2234', '#071022']));
    const roadY = horizon + 25;
    const rx = 207;
    path(
      [rx - 13, roadY, rx + 13, roadY, 412, h + 3, -5, h + 3],
      ramp(roadY, h, raw ? ['#eca374', '#594759', '#211e32'] : ['#8b5592', '#226682', '#101b35']),
    );
    for (let k = 0; k < 160; k++) {
      const v = random(),
        l = 12 + 185 * v,
        x = rx + (random() - 0.5) * l * 1.94;
      rect(
        x,
        roadY + v * (h - roadY),
        random() * l * 0.17 + 0.8,
        0.7 + v,
        random() > 0.5 ? '#fdad8643' : '#76ecff42',
      );
    }
    for (const side of [-1, 1]) {
      for (let b = 0; b < 7; b++) {
        const d = 0.06 + 0.93 * pow(b / 6, 1.7),
          x = rx + side * (9 + d * 186 + twist * b * 0.8);
        const front = x + side * (d * 48 + 8),
          y = roadY + d * 135,
          top = roadY - 13 - d * (130 + random() * 101);
        const wall = side === 1 ? '#17192a' : '#161b30';
        const warm = side === 1 ? '#995076' : '#73395c';
        path(
          [x, top, front, top - d * 39, front, y + 15, x, y],
          ramp(top, y, [raw ? '#73595a' : gate || intro ? '#17413d' : warm, wall]),
        );
        path([x, top, x + side * 46, top + 7, x + side * 46, y + 20, x, y], '#10182a91');
        path([x - side * (8 * d + 1), top, x + side * (57 * d + 9), top - d * 44], wall, 3 + d * 7);
        for (let k = 0; k < 3; k++) {
          const wy = top + 17 * d + k * (39 * d + 9),
            wx = x + side * (2 + 6 * d),
            w = side * (3 + 17 * d),
            f = random() > 0.37 ? '#ffa855' : '#1b2836';
          path([wx, wy, wx + w, wy - d * 8, wx + w, wy + 17 * d, wx, wy + 23 * d], f);
          if (f === '#ffa855') glow(wx, wy + 7 * d, 20 * d, '#ffaa4d99');
          rect(wx + w * 0.48, wy - 2 * d, 1.8, 23 * d, '#402436');
        }
        path([x - side, top, x - side, y], wall, 3 * d);
        path([x, y - 10, x + side * 110, y + 36, x + side * 165, h + 4, x + side * 73, h + 4], wall);
      }
      const poleX = side === -1 ? 48 : 356;
      const py = horizon - 160;
      rect(poleX - 2, py, 4, 327, '#111727');
      for (const off of [0, 18]) rect(poleX - 16, py + off + 7, 33, 3, '#0b1222');
      const bulb = poleX - side * 26;
      path([poleX, py + 36, bulb, py + 51, bulb, py + 57], '#101526', 2);
      glow(bulb, py + 57, 35, '#ffaa3bbc');
      disk(bulb, py + 57, 3, '#fff1ad');
    }
    if (variant !== 2) {
      for (let k = 0; k < 3; k++) {
        c.strokeStyle = '#101525e3';
        c.lineWidth = k === 0 ? 1.8 : 1;
        c.beginPath();
        c.moveTo(-15, horizon - 182 + k * 10);
        c.quadraticCurveTo(177, horizon - 61 + k * 17, 427, horizon - 203 + k * 8);
        c.stroke();
      }
    }
  }
  if ((variant === 2 || variant === 3) && movie) {
    c.save();
    for (let k = 0; k < 2; k++) path([-12, 266 + k * 5, 416, 140 + k * 5], '#141328', 2);
    const x = 44 + twist * 301,
      y = 254 - x * 0.294;
    c.translate(x, y);
    c.rotate(0.04 * sin(6 * t));
    rect(-2, 0, 4, 26, '#121527');
    rect(-21, 19, 42, 4, '#0d1020');
    rect(-23, 24, 46, 36, '#ff7941');
    rect(-24, 27, 48, 20, '#252b56');
    rect(-20, 29, 15, 13, '#ffe39c');
    rect(0, 29, 18, 13, '#c0eefd');
    rect(-20, 57, 40, 5, '#24112b');
    c.restore();
  }
  if (movie && !raw && variant === 0) {
    const x = 200 + 66 * sin(PI * t * 1.2),
      y = 390 - 165 * twist;
    glow(x, y, 55, '#57ffcca7');
    for (let k = 0; k < 7; k++) {
      const q = Math.max(0, t - k * 0.022),
        xx = 200 + 66 * sin(PI * q * 1.2),
        yy = 390 - 165 * q * q * (3 - 2 * q);
      disk(xx, yy + 17 + k * 3, 3 - k * 0.24, '#8affefcc');
    }
    c.save();
    c.translate(x, y);
    c.rotate(-0.12 - 0.15 * sin(t * PI));
    path([-28, 0, -13, -4, 0, -20, 22, -17, 30, -4, 40, 1, 41, 12, -29, 12], '#ffc240');
    path([-7, -5, 2, -17, 18, -15, 24, -4], '#184160');
    rect(9, -16, 2, 14, '#ffc240');
    rect(-30, 8, 72, 4, '#d25530');
    rect(-32, 1, 7, 4, '#ec424d');
    rect(36, 1, 7, 4, '#faffc5');
    for (const dx of [-13, 26]) {
      disk(dx, 12, 8, '#191134');
      disk(dx, 12, 4, '#95ffcb');
    }
    c.restore();
  }
  if (movie && !raw && variant === 1) {
    for (let j = 0; j < 4; j++) {
      const a = 66 + j * 73 + 9 * sin(t * 3 + j),
        b = 280 - 36 * j - 55 * twist,
        r = 8 + j * 2;
      glow(a, b, r * 2, '#ffad67a2');
      disk(a, b, r, '#ffd48c');
      path([a - r, b, a + r, b, a + 3, b + r * 1.5, a - 3, b + r * 1.5], '#ff8147');
      rect(a - 2, b + r * 1.5 + 3, 4, 4, '#261b26');
    }
  }
  if (movie && !raw && variant === 5) {
    const medusa = (x, y, size, phase) => {
      c.save();
      c.translate(x, y);
      const pulse = sin(4 * PI * t + phase);
      c.scale(size * (1 + 0.08 * pulse), size * (1 - 0.06 * pulse));
      glow(0, -15, 104, '#35fdf870');
      for (let j = -7; j <= 7; j++) {
        const points = [], length = 145 + 26 * cos(j * 4) - 1.7 * j * j;
        for (let k = 0; k <= length; k += 3) {
          points.push(j * 6 + k * 0.11 * sin(k * 0.07 - t * 10 + j * 0.68), k - 2);
        }
        path(points, j % 2 ? '#76fffcaf' : '#f3b8ffdd', 1.25 + 0.8 * sin(j * 1.9));
      }
      const bell = ramp(-62, 10, ['#deffff','#41e5facc','#4039b9af','#eab3ff']);
      c.beginPath();
      c.moveTo(-61, 2);
      c.bezierCurveTo(-64,-80,62,-80,61,2);
      c.quadraticCurveTo(0,-15,-61,2);
      c.fillStyle = bell;
      c.fill();
      c.lineWidth = 1.5;
      c.strokeStyle = '#acffff';
      c.stroke();
      for (let j = -3; j <= 3; j++) {
        c.beginPath();
        c.moveTo(0,-57);
        c.quadraticCurveTo(j * 17,-48,j * 17,-4);
        c.strokeStyle = '#edffff96';
        c.stroke();
      }
      for (let j = 0; j < 67; j++) {
        const a = j * 2.4, r = random() * 53;
        disk(r * cos(a), -29 + r * sin(a) * 0.4, random() * 1.7, '#ffffffc7');
      }
      glow(0, -14, 41, '#ff9fffd9');
      c.restore();
    };
    medusa(94 + 14 * sin(t * 4), 143 - 41 * t, 0.47, 0);
    medusa(320 - 13 * t, 295 - 83 * t, 0.45, 3);
    medusa(207 + 14 * sin(t * 6), 248 - 118 * t, 1.17, 1);
  }
  if (movie && !raw && variant === 6) {
    const u = twist, x = 34 + 285 * u, y = 288 - 148 * u + 36 * sin(u * 6.28);
    const wake = [];
    for (let a = u - 0.6; a <= u; a += 0.012)
      wake.push(34 + 285 * a, 288 - 148 * a + 36 * sin(a * 6.28));
    path(wake, '#c2fbff71', 5);
    path(wake, '#bfffff', 1.8);
    c.save();
    c.translate(x, y);
    c.rotate(-0.14 + 0.28 * cos(u * 6.28));
    const zoom = 0.63 + 0.78 * sin(u * PI);
    c.scale(zoom, zoom);
    glow(0, 0, 90, '#7beaff87');
    path([-66,-20,74,-29,-27,4], '#fdfdfe');
    path([-27,4,74,-29,-14,32], '#86b3ec');
    path([-14,32,74,-29,-6,11], '#4b7fba');
    path([-16,7,74,-29,1,31], '#e4feff');
    c.restore();
  }
  if (movie && !raw && variant === 7) {
    const lantern = (x,y,z) => {
      c.save();
      c.translate(x,y);
      c.scale(z,z);
      glow(0,0,67,'#ff9222ad');
      path([-22,-30,20,-30,23,-6,13,24,-14,24,-24,-6],
        ramp(-30,24,['#db4826','#ff9346','#ffde75','#fff5d2']));
      path([-10,-28,-7,24,7,24,10,-28], '#fff4a937');
      rect(-14,22,27,3,'#874624');
      glow(0,19,31,'#ffffaacc');
      disk(0,17,4,'#fffce3');
      c.restore();
    };
    for (let j = 0; j < 31; j++) {
      const x = random() * 390 + 6, y = (random() * 375 + 375 - 85 * t) % 375;
      lantern(x + 7 * sin(t * 5 + j),y,0.09 + 0.34 * random());
    }
    lantern(153 + 49 * t,319 - 200 * t,1.2 + 0.38 * t);
    lantern(272 - 12 * t,395 - 164 * t,0.82);
  }
  if (movie && !raw && variant === 8) {
    const x = 186 + 39 * twist, y = 371 - 258 * twist;
    const radius = 55 * (1 - twist) + 8;
    for (let j = 1; j < 24; j++) {
      const u = Math.max(0, twist - j * 0.014);
      disk(186 + u * 39,371 - u * 258,radius * (1 - j / 25), '#ffc33427');
    }
    c.save();
    c.translate(x, y);
    c.rotate(t * 5);
    c.scale(radius, radius);
    glow(0,0,1.83,'#ffc65ae6');
    disk(0,0,1,ramp(-1,1,['#ffffff','#fff5be','#ffa837']));
    for (let j = 0; j < 6; j++) {
      const a = j * tau / 5, points = [], d = j === 5 ? 0 : 0.83;
      for (let k = 0; k < 5; k++) {
        const theta = a + k * tau / 5;
        points.push(d * cos(a) + 0.3 * cos(theta) * (d ? -1 : 1),
                    d * sin(a) + 0.3 * sin(theta) * (d ? -1 : 1));
      }
      path(points, '#1a2441');
      if (d) path([0,0,d * cos(a),d * sin(a)],'#3d4355',0.027);
    }
    c.restore();
    if (t > 0.76) glow(225,113,350 * (t - 0.76),'#ffffffd9');
  }
  if (gate || intro) {
    const cy = h * (intro ? 0.332 : 0.39),
      r = Math.min(104, h * 0.296) * (intro ? 1.23 : 1);
    glow(200, cy, 1.9 * r, sealed ? '#c9bbff47' : '#75ff325f');
    if (!intro) {
      disk(200, cy, r * 0.98, sealed ? '#080d1bea' : '#021b12eb');
      for (let k = 0; k < 96; k++) {
        const q = random() * tau,
          rad = r * random() * 0.86;
        disk(200 + rad * cos(q), cy + rad * sin(q), random() + 0.28, sealed ? '#ccaaff87' : '#baff7980');
      }
    }
    c.save();
    c.translate(200, cy);
    c.globalCompositeOperation = 'screen';
    for (let i = 0; i < 66; i++) {
      const a = random() * tau,
        len = 0.15 + random() * 2.65,
        rad = r * (0.78 + random() * 0.25),
        phase = random() * tau;
      c.beginPath();
      for (let j = 0; j < 76; j++) {
        const u = j / 75,
          v = a + len * u + t * 2.2,
          sz = rad + r * (0.14 * u + 0.023 * sin(6 * v + phase) + 0.013 * cos(13 * v + phase));
        c.lineTo(sz * cos(v), sz * sin(v));
      }
      c.lineWidth = 0.7 + 4.2 * random();
      c.strokeStyle = sealed ? '#bda9ff43' : i % 3 === 0 ? '#e1ff3a91' : '#46ff3152';
      c.stroke();
    }
    for (let i = 0; i < 145; i++) {
      const q = random() * tau + twist * 0.65,
        d = r * (0.92 + 0.87 * random()),
        dx = d * cos(q),
        dy = d * sin(q);
      const u = random() ** 3 * 2.6 + 0.31;
      disk(dx, dy, u, sealed ? '#aea5e47e' : '#e7ff7edc');
      if (u > 1.9) glow(dx, dy, 10, sealed ? '#7767ff54' : '#9dff498a');
    }
    c.restore();
  }
  if (movie && !raw) {
    for (let j = 0; j < 56; j++) {
      const a = j * 3.74 + t * 0.8,
        rr = 40 + random() * 260,
        x = 200 + rr * cos(a),
        y = 270 + rr * sin(a) - 40 * t;
      const z = 0.3 + random() * 1.9;
      glow(x, y, z * 4, '#afff7677');
      disk(x, y, z, '#ebffae');
    }
  }
  const shade = c.createRadialGradient(200, h * 0.45, 85, 200, h * 0.45, Math.max(300, h * 0.71));
  shade.addColorStop(0, '#08081200');
  shade.addColorStop(1, '#03041385');
  rect(0, 0, 401, h + 1, shade);
}
