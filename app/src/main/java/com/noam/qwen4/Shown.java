package com.noam.qwen4;

/** One whole small game for every way of playing. The model reads the one that fits, to see how the parts of the toolbox work together, and then writes its own. All of them pass the test of G.report. */
final class Shown {
    static String of(boolean three, String control) {
        if (three) switch (control) { case "drive": return DRIVE; case "fly": return FLY; case "run": return LANES; default: return WALK; }
        switch (control) { case "side": return SIDE; case "drag": return DRAG; case "run": return RUN; case "flap": return FLAP; case "swipe": return SWIPE; case "tap": case "none": return TAP; default: return FREE; }
    }
    private static final String DRAG = """
        const GAME = { title:'שף הכוכבים', how:'גוררים את הספינה, אוספים מרכיבים ומתחמקים מהמטאורים', scene:'space', control:'drag', health:4 };
        let hero, combo, boss;
        function start() {
          combo = 0; boss = null;
          G.scroll.y = 90;
          hero = G.hero({ look:'ship', x:200, y:G.H - 190, w:56, h:64 });
          G.every(0.32, () => G.shoot({ quiet:true, speed:620, color:'#7fe9ff' }));
          G.every(() => 0.95 / G.hard, () => G.add('rock', { look:'asteroid', x:G.rnd(30, 370), y:-40, size:G.rnd(38, 70), vy:G.rnd(110, 190) * G.hard, vx:G.rnd(-30, 30), spin:G.rnd(-2, 2), health:2 }));
          G.every(2.6, () => G.add('food', { look:G.pick(['apple', 'cake', 'banana', 'egg']), x:G.rnd(40, 360), y:-30, size:40, vy:150, spin:1 }));
          G.when('bullet', 'rock', (b, r) => { G.remove(b); r.health--; r.vy *= 0.8; if (r.health > 0) return; G.remove(r); G.points(1); G.burst(r, '#c9b8a8'); G.sound('boom'); });
          G.when('hero', 'food', (h, f) => { G.remove(f); combo++; G.points(combo); G.pop('x' + combo, f, '#ffd23f'); G.sound('coin'); });
          G.when('hero', 'rock', (h, r) => { G.remove(r); combo = 0; G.burst(r, '#ff5a14'); G.hurt(1); });
          G.when('hero', 'shot', (h, s) => { G.remove(s); combo = 0; G.hurt(1); });
          // new after 25 seconds, and again after each one that is beaten: a big ufo that shoots
          G.every(25, () => {
            if (boss && !boss.dead) return;
            G.nextLevel(); 
            boss = G.add('boss', { look:'ufo', x:200, y:150, w:130, h:80, vx:90, bounce:'sides', keep:true, health:14 + G.level * 6, maxHealth:14 + G.level * 6 });
            boss.fire = 0;
          });
          G.when('bullet', 'boss', (b, u) => { G.remove(b); u.health--; if (u.health <= 0) { G.remove(u); G.points(30); G.shake(14); G.sound('boom'); G.burst(u, { n:40, color:['#ffb02e', '#ff5a14', '#ffffff'] }); } });
        }
        function update(dt) {
          if (boss && !boss.dead) { boss.fire += dt; if (boss.fire > 1.3 / G.hard) { boss.fire = 0; G.shoot({ from:boss, at:hero, kind:'shot', speed:230, color:'#ff3b5c', quiet:true }); } }
        }
        """;
    private static final String DRIVE = """
        const GAME = { title:'שליח הפיצות', how:'מכוונים עם הג׳ויסטיק. קופסאות מאיצות, שמן מחליק', scene:'city', control:'drive', buttons:{ turbo:'🚀' }, health:0, score:false, laps:3 };
        let hero, t, fuel, slip;
        function start() {
          fuel = 1; slip = 0;
          t = G.track({ bends:10, width:15 });
          G.decorate(110, { area:170 });
          const p = t.at(0);
          hero = G.hero({ look:'car', color:'#e5343d', x:p.x, z:p.z, turn:p.turn, speed:27 });
          for (let i = 0; i < 5; i++) G.racer({ speed:G.rnd(20, 25.5) });
          for (let i = 1; i < 16; i++) { const q = t.at(i / 16, G.rnd(-5, 5)); G.add(i % 3 ? 'pizza' : 'oil', { look:i % 3 ? { shape:'crate', color:'#ffb02e' } : { parts:[{ shape:'tube', color:'#15151c', w:3, h:0.06 }] }, x:q.x, z:q.z, size:i % 3 ? 1.3 : undefined, keep:true, spin:i % 3 ? 2 : 0 }); }
          G.when('hero', 'pizza', (h, z) => { fuel = Math.min(3, fuel + 1); G.sound('power'); G.pop('🚀', z); G.remove(z); G.after(9, () => { const q = t.at(G.rnd(0, 1), G.rnd(-5, 5)); G.add('pizza', { look:{ shape:'crate', color:'#ffb02e' }, x:q.x, z:q.z, size:1.3, keep:true, spin:2 }); }); });
          G.when('hero', 'oil', () => { slip = 1; G.sound('splash'); });
          G.when('hero', 'racer', (h, r) => { h.v *= 0.7; r.v *= 0.8; G.shake(8); G.sound('hit'); });
        }
        function update(dt) {
          G.hud('🚀', fuel);
          if (G.pressed('turbo') && fuel > 0) { fuel--; hero.v = 44; G.sound('boom'); G.flash('#ffb02e', 0.25); }
          if (slip > 0) { slip -= dt; hero.turn += Math.sin(G.time * 12) * dt * 1.6; }
        }
        """;
    private static final String FLAP = """
        const GAME = { title:'הצוללת הקטנה', how:'כל לחיצה מעלה את הדג. עוברים בין האלמוגים', scene:'underwater', control:'flap', health:1 };
        let hero, gates;
        function start() {
          gates = 0;
          G.scroll.x = 130;
          hero = G.hero({ look:'fish', x:110, y:380, w:54, h:42, gravity:1050, jump:390 });
          G.every(() => 2.1 / Math.sqrt(G.hard), gate);
          G.every(3.3, () => G.add('pearl', { look:'circle', color:'#fdf3ff', x:430, y:G.rnd(200, G.H - 260), size:24, float:true }));
          G.when('hero', 'coral', () => { G.burst(hero, '#ff8a3d'); G.hurt(1); });
          G.when('hero', 'pearl', (h, p) => { G.remove(p); G.points(3); G.sound('coin'); G.pop('+3', p); });
          G.when('hero', 'pass', (h, p) => { G.remove(p); gates++; G.points(1); if (gates % 10 == 0) G.nextLevel(); });
          G.when('hero', 'shark', () => G.hurt(1));
          G.after(22, () => G.every(5, () => G.add('shark', { look:'shark', x:480, y:hero.y, w:92, h:50, vx:-110, update(e) { e.vy = Math.sin(G.time * 3) * 60; } })));
        }
        function gate() {
          const gap = Math.max(170, 250 - G.time), mid = G.rnd(230, G.H - 300), top = mid - gap / 2, low = G.H - (mid + gap / 2);
          G.add('coral', { look:{ shape:'pipe', color:'#f27a6a' }, x:450, y:top / 2, w:66, h:top });
          G.add('coral', { look:{ shape:'pipe', color:'#f27a6a' }, x:450, y:G.H - low / 2, w:66, h:low });
          G.add('pass', { x:490, y:mid, w:10, h:gap, hidden:true });
        }
        """;
    private static final String FLY = """
        const GAME = { title:'צייד הטבעות', how:'עפים דרך הטבעות ויורים ברחפנים', scene:'sky', control:'fly', buttons:{ fire:'💥' }, health:4, time:120 };
        let hero, streak;
        function start() {
          streak = 0;
          G.scatter('cloud', 60, { area:200, solid:false }); G.scatter('tower', 14, { area:160, min:30 });
          hero = G.hero({ look:'plane', color:'#e5484d', x:0, y:14, z:0, speed:21 });
          for (let i = 1; i < 9; i++) ring(i * 28);
          G.every(() => 4 / G.hard, () => G.add('drone', { look:'ufo', x:hero.x + G.rnd(-30, 30), y:G.rnd(8, 24), z:hero.z + Math.cos(hero.turn) * 70, health:2, maxHealth:2, wait:0, update(e, dt) { G.chase(e, hero, 6); e.wait += dt; if (e.wait > 2.4) { e.wait = 0; G.shoot({ from:e, at:hero, kind:'shot', speed:26, color:'#ff3b5c' }); } } }));
          G.when('hero', 'ring', (h, r) => { G.remove(r); streak++; G.points(5 * streak); G.pop('+' + 5 * streak, r, '#ffd23f'); G.sound('coin'); ring(120); });
          G.when('bullet', 'drone', (b, d) => { G.remove(b); d.health--; if (d.health <= 0) { G.remove(d); G.points(10); G.burst(d, '#ffb02e'); G.sound('boom'); } });
          G.when('hero', 'shot', (h, s) => { G.remove(s); streak = 0; G.hurt(1); });
          G.when('hero', 'drone', (h, d) => { G.remove(d); G.burst(d, '#ff5a14'); G.hurt(1); });
        }
        function ring(far) { const a = hero.turn + G.rnd(-0.5, 0.5); G.add('ring', { look:{ parts:[{ shape:'ring', color:'#ffd23f', glow:true, size:7, y:0 }] }, x:hero.x + Math.sin(a) * far, y:G.rnd(8, 24), z:hero.z + Math.cos(a) * far, w:7, h:7, d:3, turn:a, keep:true, noturn:true }); }
        function update(dt) { if (G.pressed('fire')) G.shoot({ speed:80 }); }
        """;
    private static final String FREE = """
        const GAME = { title:'השומר של הדבש', how:'אוספים פרחים, מביאים לכוורת ומתחמקים מהדובים', scene:'meadow', floor:'grass', control:'free', buttons:{ sting:'⚡' }, health:3 };
        let hero, hive, honey, queen;
        function start() {
          honey = 0; queen = false;
          hero = G.hero({ look:'bee', x:200, y:600, w:50, h:44, speed:230 });
          hive = G.add('hive', { look:'barrel', color:'#f2b632', x:200, y:160, w:74, h:84, keep:true });
          for (let i = 0; i < 6; i++) flower();
          G.every(() => 3.2 / G.hard, bear);
          G.when('hero', 'flower', (h, f) => { if (honey >= 5) { G.pop('מלא!', h); return; } honey++; G.remove(f); flower(); G.sound('pop'); G.burst(f, '#f472b0'); });
          G.when('hero', 'hive', () => { if (!honey) return; G.points(honey * honey); G.pop('+' + honey * honey, hive, '#ffd23f'); G.sound('coin'); honey = 0; });
          G.when('hero', 'bear', () => { honey = 0; G.hurt(1); });
          G.when('bullet', 'bear', (b, e) => { G.remove(b); e.health--; G.burst(e, '#7a4f33'); if (e.health <= 0) { G.remove(e); G.points(2); G.sound('hit'); } });
          G.when('hero', 'queen', (h, q) => { G.remove(q); G.points(25); G.pop('+25', q); G.shake(6); });
          G.after(25, () => { G.say('המלכה עפה!'); G.every(9, () => G.add('queen', { look:'bee', color:'#ff7ad1', x:-20, y:G.rnd(200, 600), size:64, vx:190, float:true })); });
        }
        function flower() { G.add('flower', { look:'flower', color:G.pick(['#f472b0', '#ffffff', '#8a4fd8']), x:G.rnd(40, 360), y:G.rnd(260, G.H - 170), size:38, keep:true }); }
        function bear() {
          const left = G.chance(0.5);
          G.add('bear', { look:'bear', x:left ? -30 : 430, y:G.rnd(200, G.H - 200), w:58, h:58, health:2, maxHealth:2, update(e) { G.chase(e, hero, 62 * G.hard); } });
        }
        function update(dt) {
          G.hud('🍯', honey);
          if (G.pressed('sting')) { const e = G.nearest(hero, 'bear'); if (e) G.shoot({ at:e, speed:460, color:'#ffd23f' }); }
        }
        """;
    private static final String RUN = """
        const GAME = { title:'הדואר של האוגר', how:'לוחצים כדי לקפוץ, אפשר גם פעמיים באוויר', scene:'desert', control:'run', health:3 };
        let hero, speed;
        function start() {
          G.ground();
          hero = G.hero({ look:'fox', x:95, y:G.H - 160, w:58, h:50, jump:720, jumps:2 });
          next();
          G.every(1.1, () => { const y = G.H - 160 - G.rnd(0, 170); for (let i = 0; i < 3; i++) G.add('letter', { look:'card', color:'#fff7e0', x:460 + i * 42, y, w:26, h:20, float:true }); });
          G.when('hero', 'letter', (h, l) => { G.remove(l); G.points(1); G.sound('coin'); });
          G.when('hero', 'cactus', () => G.hurt(1));
          G.when('hero', 'bird', (h, b) => { if (h.vy > 60 && h.y < b.y) { G.remove(b); h.vy = -560; G.points(10); G.pop('+10', b); } else G.hurt(1); });
          G.after(18, () => { G.say('זהירות, ציפורים'); G.every(2.8, () => G.add('bird', { look:'bird', x:470, y:G.H - 250 - G.rnd(0, 120), w:46, h:36, vx:-70 })); });
          G.after(40, () => { G.say('סופה!'); G.every(0.12, () => G.add('sand', { look:'circle', color:'#e2c283', x:420, y:G.rnd(100, G.H - 130), size:G.rnd(3, 8), vx:-420, alpha:0.7 })); });
        }
        function next() {
          const n = G.time > 25 && G.chance(0.4) ? 2 : 1;
          for (let i = 0; i < n; i++) G.add('cactus', { look:G.pick(['cactus', 'rock']), x:450 + i * 38, y:G.H - 120 - 27, w:40, h:54 });
          G.after(G.rnd(1.1, 2.1) / Math.sqrt(G.hard), next);
        }
        function update(dt) {
          speed = 210 * G.hard;
          G.scroll.x = speed;
          G.hud('מטרים', Math.floor(G.time * 7));
        }
        """;
    private static final String LANES = """
        const GAME = { title:'בריחה מהמוזיאון', how:'מחליקים ימינה ושמאלה, למעלה כדי לקפוץ', scene:'neon', control:'run', health:3 };
        let hero, power;
        const LANES = [-2.6, 0, 2.6];
        function start() {
          power = 0;
          hero = G.hero({ look:'ninja', x:0, z:0, speed:11, jump:9 });
          for (let z = 25; z < 70; z += 15) row(z);
          G.every(() => 1.25 / Math.sqrt(G.hard), () => row(hero.z + 70));
          G.every(0.5, () => { for (const s of [-1, 1]) G.add('side', { look:{ shape:'building', color:G.pick(['#3b2a7a', '#5a2a8a', '#2a3b7a']) }, x:s * G.rnd(9, 13), z:hero.z + 95, w:6, h:G.rnd(8, 22), d:6 }); });
          G.when('hero', 'coin', (h, c) => { G.remove(c); G.points(power > 0 ? 2 : 1); G.sound('coin'); });
          G.when('hero', 'block', (h, b) => { if (power > 0) { G.remove(b); G.burst(b, '#ff4fa3'); G.points(5); } else G.hurt(1); });
          G.when('hero', 'mask', (h, m) => { G.remove(m); power = 6; G.say('בלתי נראה!'); G.sound('power'); });
        }
        function row(z) {
          const free = G.int(0, 2), tall = G.time > 20;
          for (let i = 0; i < 3; i++) {
            const x = LANES[i];
            if (i == free) { if (G.chance(0.12)) G.add('mask', { look:'star', color:'#ff4fa3', x, z, size:1.3 }); else for (let k = 0; k < 4; k++) G.add('coin', { look:'coin', x, z:z + k * 2, size:0.9 }); }
            else if (G.chance(0.75)) G.add('block', tall && G.chance(0.5) ? { look:{ shape:'pillar', tex:'neon' }, x, z, size:4 } : { look:{ shape:'crate', color:'#8a4fd8' }, x, z, w:2, h:0.9, d:1 });
            else G.add('block', { look:'robot', x, z:z + 6, size:1.9, vz:-4 * G.hard });
          }
        }
        function update(dt) { if (power > 0) { power -= dt; hero.blink = G.time + 0.1; } G.hud('מטרים', Math.floor(hero.z)); }
        """;
    private static final String SIDE = """
        const GAME = { title:'שומר הפנסים', how:'מדליקים את כל הפנסים לפני שהצל תופס אותך', scene:'night', control:'side', health:3 };
        let hero, lit, all;
        function start() {
          lit = 0; all = 12;
          G.world(2700, G.H);
          G.ground();
          hero = G.hero({ look:'wizard', x:80, y:G.H - 200, w:50, h:58, speed:230, jump:700, jumps:2 });
          for (let i = 0; i < all; i++) {
            const x = 300 + i * 190, y = G.H - 220 - (i % 3) * 105;
            G.platform(x, y, 120);
            G.add('lamp', { look:'lamp', x, y:y - 42, w:34, h:62, keep:true, on:false });
            if (i % 2) G.add('bat', { look:'bat', x, y:y - 135, w:46, h:36, keep:true, home:x, update(e) { G.patrol(e, e.home - 90, e.home + 90, 70 * G.hard); } });
            if (i % 4 == 3) G.add('spike', { look:'spike', x:x + 95, y:G.H - 134, w:60, h:28, keep:true });
          }
          G.when('hero', 'lamp', (h, l) => {
            if (l.on) return;
            l.on = true; lit++;
            G.points(10); G.sound('power'); G.burst(l, '#ffe27a'); G.pop(lit + '/' + all, l, '#ffe27a');
            if (lit == all) G.win('כל הפנסים דולקים');
          });
          G.when('hero', 'bat', (h, b) => {
            if (h.vy > 80 && h.y < b.y) { G.remove(b); G.points(5); h.vy = -480; G.burst(b, '#5a4b7a'); }
            else G.hurt(1);
          });
          G.when('hero', 'spike', () => G.hurt(1));
          G.when('hero', 'shadow', () => G.hurt(1));
          // new after 20 seconds: a shadow that follows the light
          G.after(20, () => { G.say('הצל התעורר'); G.add('shadow', { look:'ghost', color:'#3a2a68', x:hero.x + 380, y:200, w:70, h:78, keep:true, update(e) { G.chase(e, hero, 55 * G.hard); } }); });
          G.every(6, () => G.add('star', { look:'star', x:hero.x + G.rnd(-150, 250), y:-20, vy:150, size:30, spin:3 }));
          G.when('hero', 'star', (h, s) => { G.remove(s); G.heal(1); });
        }
        function update(dt) {
          for (const l of G.all('lamp')) if (l.on && G.chance(0.05)) G.trail(l, '#ffe27a');
        }
        """;
    private static final String SWIPE = """
        const GAME = { title:'רכבת הלילה', how:'מחליקים כדי לפנות, ואוספים נוסעים', scene:'night', control:'swipe', health:1 };
        let b, cars, dir, want, speed, fog;
        function start() {
          b = G.grid({ cols:11, rows:16 });
          dir = want = 'up'; speed = 0.2; cars = []; fog = [];
          for (let i = 0; i < 3; i++) cars.push(b.put(G.add('car', { look:i ? 'crate' : 'train', size:b.size * 0.92 }), 5, 10 + i));
          person();
          G.onSwipe(d => { const o = { up:'down', down:'up', left:'right', right:'left' }; if (d != o[dir]) want = d; });
          G.every(() => speed, step);
          // new after 15 seconds: rocks fall on the track, and later a bonus that runs away
          G.every(9, () => { const f = b.free(); if (G.time > 14 && f) { b.put(G.add('rock', { look:'rock', size:b.size * 0.9 }), f[0], f[1]); G.sound('boom'); G.shake(5); } });
          G.every(12, () => { const f = b.free(); if (f && G.time > 20) b.put(G.add('gem', { look:'gem', size:b.size * 0.8, life:6 }), f[0], f[1]); });
        }
        function person() { const f = b.free(); if (f) b.put(G.add('person', { look:'person', size:b.size * 0.9, color:G.pick(['#e5484d', '#35c9ee', '#ffd23f']) }), f[0], f[1]); }
        function step() {
          dir = want;
          const head = cars[0], [c, r] = b.step(head.col, head.row, dir, true), hit = b.get(c, r);
          if (hit && (hit.kind == 'rock' || hit.kind == 'car')) { G.burst(head, '#ff5a14'); G.shake(12); G.hurt(1); return; }
          let at = [c, r], grow = false;
          if (hit) { b.drop(hit); grow = true; G.points(hit.kind == 'gem' ? 5 : 1); G.pop(hit.kind == 'gem' ? '+5' : '+1', head); G.sound('coin'); if (hit.kind == 'person') person(); speed = Math.max(0.09, speed * 0.98); }
          const last = [cars[cars.length - 1].col, cars[cars.length - 1].row];
          for (const e of cars) { const was = [e.col, e.row]; if (Math.abs(at[0] - was[0]) + Math.abs(at[1] - was[1]) > 1) b.put(e, at[0], at[1]); else b.put(e, at[0], at[1], speed); at = was; }
          if (grow) cars.push(b.put(G.add('car', { look:'crate', color:G.pick(['#b98148', '#8a5a34', '#c98a52']), size:b.size * 0.92 }), last[0], last[1]));
          cars[0].angle = { up:0, right:Math.PI / 2, down:Math.PI, left:-Math.PI / 2 }[dir];
        }
        """;
    private static final String TAP = """
        const GAME = { title:'מעבדת השיקויים', how:'לוחצים על שיקוי ואז על שכן כדי להחליף. שלושה ברצף מתפוצצים', scene:'castle', control:'tap', health:0, time:90, timeWins:true };
        const KINDS = [['potion', '#e5343d'], ['gem', '#35c9ee'], ['star', '#ffd23f'], ['mushroom', '#8a4fd8'], ['apple', '#46b04a']];
        let b, chosen, busy, chain;
        function start() {
          b = G.grid({ cols:7, rows:9 });
          chosen = null; busy = false; chain = 0;
          b.each((v, c, r) => b.put(piece(), c, r));
          while (b.lines(3).length) for (const e of b.lines(3)) { const { col, row } = e; b.drop(e); b.put(piece(), col, row); }
          b.onTap((c, r) => {
            const e = b.get(c, r);
            if (busy || !e) return;
            if (e.kind == 'bomb') { blow(e); return; }
            if (!chosen) { chosen = e; e.scale = 1.2; G.sound('click'); return; }
            const a = chosen; chosen = null; a.scale = 1;
            if (Math.abs(a.col - c) + Math.abs(a.row - r) != 1) return;
            b.swap(a, e); busy = true;
            G.after(0.2, () => { if (b.lines(3).length) { chain = 0; clear(); } else { b.swap(a, e); G.sound('hit'); busy = false; } });
          });
        }
        function piece() { const t = G.int(0, KINDS.length - 1); return G.add('piece', { look:KINDS[t][0], color:KINDS[t][1], type:t, size:b.size * 0.8, y:-50 }); }
        function clear() {
          const l = b.lines(3);
          if (!l.length) { busy = false; return; }
          chain++;
          G.points(l.length * chain); G.pop('x' + chain, l[0], '#ffd23f'); G.sound('pop');
          const big = l.length > 3 ? [l[0].col, l[0].row] : null;
          for (const e of l) { G.burst(e, e.color); b.drop(e); }
          if (big) b.put(G.add('bomb', { look:'bomb', size:b.size * 0.85 }), big[0], big[1]);
          fill();
        }
        function fill() { for (const [c, r] of b.fall(0.18)) { const e = piece(); e.x = b.x(c); e.y = b.top - 40; b.put(e, c, r, 0.25); } G.after(0.32, clear); }
        function blow(m) {
          busy = true; G.sound('boom'); G.shake(12);
          const { col, row } = m;
          for (let c = col - 1; c <= col + 1; c++) for (let r = row - 1; r <= row + 1; r++) { const e = b.get(c, r); if (e) { G.burst(e, '#ffb02e'); b.drop(e); G.points(1); } }
          fill();
        }
        """;
    private static final String WALK = """
        const GAME = { title:'המגדלור האחרון', how:'אוספים גבישים למגדלור ויורים ביצורי הערפל', scene:'snow', view:'behind', control:'walk', buttons:{ fire:'🔥' }, health:5, hills:3 };
        let hero, tower, bag, stored;
        function start() {
          bag = 0; stored = 0;
          G.decorate(110);
          hero = G.hero({ look:'robot', holds:'gun', x:0, z:0, speed:7.5, jump:8.6 });
          tower = G.add('tower', { look:'tower', x:0, z:16, solid:true, keep:true });
          G.box(-9, 0, 10, 5, 1.2, 5, 'planks'); G.box(-9, 1.2, 10, 3, 1.2, 3, 'planks');
          for (let i = 0; i < 8; i++) crystal();
          G.every(() => 3 / G.hard, fiend);
          G.when('hero', 'crystal', (h, c) => { bag++; G.remove(c); crystal(); G.sound('coin'); G.pop('+1', c, '#7fd6f5'); });
          G.when('bullet', 'fiend', (b, e) => { G.remove(b); e.health--; G.burst(e, '#8a4fd8'); if (e.health <= 0) { G.remove(e); G.points(2); G.sound('hit'); if (G.chance(0.2)) G.add('heart', { look:'heart', x:e.x, z:e.z, keep:true, life:12 }); } });
          G.when('hero', 'fiend', () => G.hurt(1));
          G.when('hero', 'shot', (h, s) => { G.remove(s); G.hurt(1); });
          G.when('hero', 'heart', (h, l) => { G.remove(l); G.heal(1); });
          // new after 30 seconds: a giant that throws ice from far away
          G.every(30, () => { G.say('ענק הקרח בא'); G.add('fiend', { look:{ shape:'monster', color:'#7fc4e8' }, x:hero.x + 30, z:hero.z + 30, size:4, health:12, maxHealth:12, wait:0, update(e, dt) { G.chase(e, hero, 1.6); e.wait += dt; if (e.wait > 2) { e.wait = 0; G.shoot({ from:e, at:hero, kind:'shot', speed:15, color:'#bfe6f7', size:0.6 }); } } }); });
        }
        function crystal() { const a = G.rnd(0, 6.28), d = G.rnd(12, 45); G.add('crystal', { look:'crystal', x:Math.sin(a) * d, z:Math.cos(a) * d, size:1.1, keep:true, spin:1 }); }
        function fiend() { const a = G.rnd(0, 6.28); G.add('fiend', { look:G.pick(['ghost', 'monster', 'spider']), x:hero.x + Math.sin(a) * 24, z:hero.z + Math.cos(a) * 24, health:2, maxHealth:2, update(e) { G.chase(e, hero, 2.6 * G.hard); } }); }
        function update(dt) {
          if (G.pressed('fire')) G.shoot({ speed:46 });
          G.hud('💎', bag);
          if (bag && G.dist(hero, tower) < 5) { stored += bag; G.points(bag * 5); G.pop('+' + bag * 5, hero, '#ffd23f'); bag = 0; G.sound('power'); if (stored >= 25) G.win('המגדלור דולק'); }
        }
        """;
}
