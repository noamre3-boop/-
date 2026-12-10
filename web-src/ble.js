// Smart cube connection: native Android BLE bridge (shimmed as Web Bluetooth) or browser Web Bluetooth
import {connectGanCube} from 'gan-web-bluetooth';

const N = window.CubeNative || null;
export const isNative = !!(N && N.isNative && N.isNative());

const hexToBytes = h => { const a = new Uint8Array(h.length / 2); for (let i = 0; i < a.length; i++) a[i] = parseInt(h.substr(i * 2, 2), 16); return a; };
const bytesToHex = b => { const u = b instanceof DataView ? new Uint8Array(b.buffer, b.byteOffset, b.byteLength) : new Uint8Array(b.buffer || b); let s = ''; for (const x of u) s += x.toString(16).padStart(2, '0'); return s; };

// ---- native event hub ----
const hub = {found: null, scanEnd: null, connected: null, disconnected: null, notify: new Map(), ops: new Map(), error: null};
let opSeq = 0;
window.__ble = {
  found: d => hub.found && hub.found(d),
  scanEnd: () => hub.scanEnd && hub.scanEnd(),
  connected: (addr, services) => hub.connected && hub.connected(addr, services),
  disconnected: status => hub.disconnected && hub.disconnected(status),
  notify: (uuid, hex) => { const set = hub.notify.get(uuid.toLowerCase()); if (set) for (const fn of set) fn(hex); },
  op: (id, ok) => { const p = hub.ops.get(id); if (p) { hub.ops.delete(id); ok ? p.res() : p.rej(new Error('BLE op failed')); } },
  error: code => hub.error && hub.error(code),
};
const nativeOp = (fn) => new Promise((res, rej) => { const id = 'o' + (++opSeq); hub.ops.set(id, {res, rej}); fn(id); });

function makeNativeDevice(dev) {
  const devListeners = new Set();
  const device = {
    id: dev.id, name: dev.name, mac: dev.id,
    addEventListener: (t, fn) => { if (t === 'gattserverdisconnected') devListeners.add(fn); },
    removeEventListener: (t, fn) => devListeners.delete(fn),
    gatt: {
      connected: false,
      connect: () => new Promise((res, rej) => {
        const to = setTimeout(() => { hub.connected = null; rej(new Error('תם הזמן לחיבור')); }, 15000);
        hub.connected = (addr, services) => {
          clearTimeout(to); hub.connected = null; device.gatt.connected = true;
          hub.disconnected = () => { device.gatt.connected = false; for (const fn of devListeners) fn({target: device}); };
          const server = {
            connected: true, device,
            getPrimaryServices: async () => services.map(s => makeService(s)),
          };
          res(server);
        };
        hub.disconnected = st => { clearTimeout(to); rej(new Error('החיבור נכשל (' + st + ')')); };
        N.connect(dev.id);
      }),
      disconnect: () => { N.disconnect(); },
    },
  };
  function makeService(s) {
    const svcUuid = s.uuid.toLowerCase();
    return {
      uuid: svcUuid,
      getCharacteristic: async (uuid) => {
        uuid = uuid.toLowerCase();
        if (!s.chars.map(c => c.toLowerCase()).includes(uuid)) throw new Error('characteristic not found');
        const ls = new Set();
        const ch = {
          uuid, value: null, service: {uuid: svcUuid},
          addEventListener: (t, fn) => { if (t === 'characteristicvaluechanged') ls.add(fn); },
          removeEventListener: (t, fn) => ls.delete(fn),
          startNotifications: async () => {
            let set = hub.notify.get(uuid); if (!set) hub.notify.set(uuid, set = new Set());
            set.add(onHex);
            await nativeOp(id => N.subscribe(id, svcUuid, uuid, true));
            return ch;
          },
          stopNotifications: async () => { const set = hub.notify.get(uuid); if (set) set.delete(onHex); try { await nativeOp(id => N.subscribe(id, svcUuid, uuid, false)); } catch (e) {} return ch; },
          writeValue: (buf) => nativeOp(id => N.write(id, svcUuid, uuid, bytesToHex(buf))),
          writeValueWithoutResponse: (buf) => nativeOp(id => N.write(id, svcUuid, uuid, bytesToHex(buf))),
        };
        function onHex(hex) { const b = hexToBytes(hex); ch.value = new DataView(b.buffer); for (const fn of ls) fn({target: ch}); }
        return ch;
      },
    };
  }
  return device;
}

// ---- public API ----
export const Smart = {
  conn: null, status: 'off', name: '', battery: null, mac: '',
  listeners: {move: new Set(), facelets: new Set(), status: new Set(), gyro: new Set()},
  on(type, fn) { this.listeners[type].add(fn); return () => this.listeners[type].delete(fn); },
  emit(type, v) { for (const fn of this.listeners[type]) fn(v); },
  setStatus(s) { this.status = s; this.emit('status', s); },

  // native scan: calls onFound for each cube; returns stop()
  scan(onFound, onEnd, onError) {
    if (!isNative) return () => {};
    hub.found = onFound; hub.scanEnd = onEnd; hub.error = onError;
    N.startScan();
    return () => { hub.found = null; try { N.stopScan(); } catch (e) {} };
  },

  async connect(device /* {id,name} for native */, askMac) {
    if (this.conn) await this.disconnect();
    this.setStatus('connecting');
    try {
      let conn;
      if (isNative) {
        const dev = makeNativeDevice(device);
        const saved = navigator.bluetooth; // keep
        navigator.__shim = {requestDevice: async () => dev};
        conn = await connectWithShim(() => connectGanCube(async () => dev.mac));
        void saved;
        this.mac = dev.mac; this.name = device.name;
      } else {
        if (!navigator.bluetooth) throw new Error('אין בלוטות׳ בדפדפן הזה');
        conn = await connectGanCube(async (dev, fallback) => {
          let saved = ''; try { saved = localStorage.getItem('ct.mac') || ''; } catch (e) {}
          if (!fallback) return saved || null;
          const v = await askMac(saved); if (v) try { localStorage.setItem('ct.mac', v); } catch (e) {}
          return v;
        });
        this.name = conn.deviceName || 'GAN';
      }
      this.conn = conn;
      conn.events$.subscribe(ev => {
        if (ev.type === 'MOVE') this.emit('move', ev);
        else if (ev.type === 'FACELETS') this.emit('facelets', ev);
        else if (ev.type === 'BATTERY') { this.battery = ev.batteryLevel; this.emit('status', this.status); }
        else if (ev.type === 'GYRO') this.emit('gyro', ev);
        else if (ev.type === 'DISCONNECT') { this.conn = null; this.setStatus('off'); }
      });
      this.setStatus('on');
      await conn.sendCubeCommand({type: 'REQUEST_FACELETS'});
      setTimeout(() => { if (this.conn) this.conn.sendCubeCommand({type: 'REQUEST_BATTERY'}).catch(() => {}); }, 600);
      return conn;
    } catch (e) { this.conn = null; this.setStatus('off'); throw e; }
  },
  async disconnect() { const c = this.conn; this.conn = null; if (c) { try { await c.disconnect(); } catch (e) {} } this.setStatus('off'); },
  requestFacelets() { if (this.conn) return this.conn.sendCubeCommand({type: 'REQUEST_FACELETS'}).catch(() => {}); },
  markSolved() { if (this.conn) return this.conn.sendCubeCommand({type: 'REQUEST_RESET'}).then(() => this.requestFacelets()).catch(() => {}); },
};

// gan-web-bluetooth calls navigator.bluetooth.requestDevice: swap in the shim for the call
async function connectWithShim(fn) {
  const orig = Object.getOwnPropertyDescriptor(Navigator.prototype, 'bluetooth') || Object.getOwnPropertyDescriptor(navigator, 'bluetooth');
  Object.defineProperty(navigator, 'bluetooth', {configurable: true, get: () => navigator.__shim});
  try { return await fn(); }
  finally { if (orig && orig.get && Object.getOwnPropertyDescriptor(navigator, 'bluetooth')) { delete navigator.bluetooth; } }
}
