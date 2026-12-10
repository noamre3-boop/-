package com.noam.cubetrainer;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@SuppressLint({"MissingPermission", "SetJavaScriptEnabled"})
@SuppressWarnings("deprecation")
public class MainActivity extends Activity {
    private static final int REQ_PERM = 11, REQ_ENABLE = 12;
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private WebView web;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private ScanCallback scanCb;
    private BluetoothGatt gatt;
    private Runnable afterPermission, afterEnable;
    private float safeL = 0, safeR = 0;

    private static class Op { final String id; final Runnable run; Op(String id, Runnable run) { this.id = id; this.run = run; } }
    private final ArrayDeque<Op> ops = new ArrayDeque<>();
    private Op current = null;
    private final Runnable opTimeout = () -> opDone(false);
    private final Runnable scanTimeout = () -> { stopScanInternal(); js("window.__ble&&__ble.scanEnd()"); };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        BluetoothManager bm = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        adapter = bm != null ? bm.getAdapter() : null;

        WebView.setWebContentsDebuggingEnabled(true);
        web = new WebView(this);
        web.setBackgroundColor(0xFFE4EEFA);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setTextZoom(100);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) { pushInsets(); }
        });
        web.addJavascriptInterface(new Bridge(), "CubeNative");
        web.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 28) {
                DisplayCutout dc = insets.getDisplayCutout();
                float d = getResources().getDisplayMetrics().density;
                safeL = dc != null ? dc.getSafeInsetLeft() / d : 0;
                safeR = dc != null ? dc.getSafeInsetRight() / d : 0;
                pushInsets();
            }
            return v.onApplyWindowInsets(insets);
        });
        setContentView(web);
        hideBars();
        web.loadUrl("file:///android_asset/www/index.html");
    }

    private void pushInsets() {
        js("document.documentElement.style.setProperty('--sl','" + safeL + "px');document.documentElement.style.setProperty('--sr','" + safeR + "px')");
    }

    private void hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("(window.__back?window.__back():false)", v -> { if (!"true".equals(v)) finish(); });
    }

    @Override
    protected void onDestroy() {
        stopScanInternal();
        if (gatt != null) { try { gatt.disconnect(); gatt.close(); } catch (Exception ignored) { } gatt = null; }
        super.onDestroy();
    }

    private void js(String code) {
        ui.post(() -> { if (web != null) web.evaluateJavascript(code, null); });
    }

    // ---------- permissions / adapter ----------
    private String[] blePerms() {
        if (Build.VERSION.SDK_INT >= 31) return new String[]{Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT};
        return new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
    }

    private void withBle(Runnable r) {
        if (adapter == null) { js("window.__ble&&__ble.error('nobt')"); return; }
        List<String> miss = new ArrayList<>();
        for (String p : blePerms()) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) miss.add(p);
        if (!miss.isEmpty()) {
            afterPermission = r;
            requestPermissions(miss.toArray(new String[0]), REQ_PERM);
            return;
        }
        if (!adapter.isEnabled()) {
            afterEnable = r;
            try { startActivityForResult(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), REQ_ENABLE); }
            catch (Exception e) { js("window.__ble&&__ble.error('off')"); }
            return;
        }
        r.run();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code != REQ_PERM) return;
        boolean ok = res.length > 0;
        for (int x : res) if (x != PackageManager.PERMISSION_GRANTED) ok = false;
        Runnable r = afterPermission;
        afterPermission = null;
        if (ok && r != null) withBle(r);
        else js("window.__ble&&__ble.error('perm')");
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != REQ_ENABLE) return;
        Runnable r = afterEnable;
        afterEnable = null;
        if (adapter != null && adapter.isEnabled() && r != null) r.run();
        else js("window.__ble&&__ble.error('off')");
    }

    // ---------- scanning ----------
    private void doScan() {
        stopScanInternal();
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) { js("window.__ble&&__ble.error('off')"); return; }
        final Set<String> seen = new HashSet<>();
        scanCb = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult r) { report(r); }
            @Override public void onBatchScanResults(List<ScanResult> rs) { for (ScanResult r : rs) report(r); }
            @Override public void onScanFailed(int errorCode) { js("window.__ble&&__ble.error('scan" + errorCode + "')"); }
            private void report(ScanResult r) {
                BluetoothDevice d = r.getDevice();
                ScanRecord rec = r.getScanRecord();
                String name = rec != null ? rec.getDeviceName() : null;
                if (name == null) { try { name = d.getName(); } catch (Exception ignored) { } }
                if (name == null) return;
                if (!(name.startsWith("GAN") || name.startsWith("MG") || name.startsWith("AiCube"))) return;
                String addr = d.getAddress();
                if (!seen.add(addr)) return;
                try {
                    JSONObject o = new JSONObject();
                    o.put("id", addr);
                    o.put("name", name);
                    o.put("rssi", r.getRssi());
                    js("window.__ble&&__ble.found(" + o + ")");
                } catch (JSONException ignored) { }
            }
        };
        ScanSettings st = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        try { scanner.startScan(null, st, scanCb); }
        catch (Exception e) { js("window.__ble&&__ble.error('scan')"); return; }
        ui.removeCallbacks(scanTimeout);
        ui.postDelayed(scanTimeout, 12000);
    }

    private void stopScanInternal() {
        ui.removeCallbacks(scanTimeout);
        if (scanner != null && scanCb != null) { try { scanner.stopScan(scanCb); } catch (Exception ignored) { } }
        scanCb = null;
    }

    // ---------- GATT ----------
    private void doConnect(String addr) {
        stopScanInternal();
        if (gatt != null) { try { gatt.close(); } catch (Exception ignored) { } gatt = null; }
        ops.clear();
        current = null;
        ui.removeCallbacks(opTimeout);
        try {
            BluetoothDevice d = adapter.getRemoteDevice(addr);
            gatt = d.connectGatt(this, false, gattCb, BluetoothDevice.TRANSPORT_LE);
        } catch (Exception e) {
            js("window.__ble&&__ble.disconnected(-1)");
        }
    }

    private boolean discovered = false;

    private void discover(BluetoothGatt g) {
        if (discovered || g != gatt) return;
        discovered = true;
        try { if (!g.discoverServices()) js("window.__ble&&__ble.disconnected(-3)"); } catch (Exception e) { js("window.__ble&&__ble.disconnected(-3)"); }
    }

    private void doDisconnect() {
        if (gatt != null) { try { gatt.disconnect(); } catch (Exception ignored) { } }
    }

    private final BluetoothGattCallback gattCb = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            ui.post(() -> {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    try { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH); } catch (Exception ignored) { }
                    discovered = false;
                    ui.postDelayed(() -> { try { if (!g.requestMtu(185)) discover(g); } catch (Exception e) { discover(g); } }, 250);
                    ui.postDelayed(() -> discover(g), 1500);
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (gatt == g) {
                        try { g.close(); } catch (Exception ignored) { }
                        gatt = null;
                        ops.clear();
                        if (current != null) { String id = current.id; current = null; ui.removeCallbacks(opTimeout); js("window.__ble&&__ble.op(" + JSONObject.quote(id) + ",false)"); }
                    }
                    js("window.__ble&&__ble.disconnected(" + status + ")");
                }
            });
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
            ui.post(() -> discover(g));
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            ui.post(() -> {
                try {
                    JSONArray arr = new JSONArray();
                    for (BluetoothGattService s : g.getServices()) {
                        JSONObject o = new JSONObject();
                        o.put("uuid", s.getUuid().toString());
                        JSONArray cs = new JSONArray();
                        for (BluetoothGattCharacteristic c : s.getCharacteristics()) cs.put(c.getUuid().toString());
                        o.put("chars", cs);
                        arr.put(o);
                    }
                    js("window.__ble&&__ble.connected(" + JSONObject.quote(g.getDevice().getAddress()) + "," + arr + ")");
                } catch (JSONException e) {
                    js("window.__ble&&__ble.disconnected(-2)");
                }
            });
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            ui.post(() -> opDone(status == BluetoothGatt.GATT_SUCCESS));
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            ui.post(() -> opDone(status == BluetoothGatt.GATT_SUCCESS));
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c, byte[] value) {
            notifyJs(c.getUuid(), value);
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            notifyJs(c.getUuid(), c.getValue());
        }
    };

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private void notifyJs(UUID uuid, byte[] value) {
        if (value == null) return;
        char[] out = new char[value.length * 2];
        for (int i = 0; i < value.length; i++) { int v = value[i] & 0xFF; out[i * 2] = HEX[v >>> 4]; out[i * 2 + 1] = HEX[v & 0x0F]; }
        final String code = "window.__ble&&__ble.notify('" + uuid.toString() + "','" + new String(out) + "')";
        ui.post(() -> { if (web != null) web.evaluateJavascript(code, null); });
    }

    private BluetoothGattCharacteristic findChar(String svc, String chr) {
        if (gatt == null) return null;
        try {
            BluetoothGattService s = gatt.getService(UUID.fromString(svc));
            return s != null ? s.getCharacteristic(UUID.fromString(chr)) : null;
        } catch (Exception e) { return null; }
    }

    private void enqueue(String id, Runnable r) {
        ui.post(() -> { ops.add(new Op(id, r)); nextOp(); });
    }

    private void nextOp() {
        if (current != null || ops.isEmpty()) return;
        current = ops.poll();
        ui.postDelayed(opTimeout, 4000);
        try { current.run.run(); } catch (Exception e) { opDone(false); }
    }

    private void opDone(boolean ok) {
        if (current == null) return;
        String id = current.id;
        current = null;
        ui.removeCallbacks(opTimeout);
        js("window.__ble&&__ble.op(" + JSONObject.quote(id) + "," + ok + ")");
        ui.post(this::nextOp);
    }

    private void doSubscribe(String svc, String chr, boolean on) {
        BluetoothGattCharacteristic c = findChar(svc, chr);
        if (gatt == null || c == null) { opDone(false); return; }
        gatt.setCharacteristicNotification(c, on);
        BluetoothGattDescriptor d = c.getDescriptor(CCCD);
        if (d == null) { opDone(true); return; }
        byte[] val = !on ? BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
                : ((c.getProperties() & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0
                ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE : BluetoothGattDescriptor.ENABLE_INDICATION_VALUE);
        if (Build.VERSION.SDK_INT >= 33) {
            int r = gatt.writeDescriptor(d, val);
            if (r != BluetoothStatusCodes.SUCCESS) opDone(false);
        } else {
            d.setValue(val);
            if (!gatt.writeDescriptor(d)) opDone(false);
        }
    }

    private void doWrite(String svc, String chr, String hex) {
        BluetoothGattCharacteristic c = findChar(svc, chr);
        if (gatt == null || c == null) { opDone(false); return; }
        byte[] data = new byte[hex.length() / 2];
        for (int i = 0; i < data.length; i++) data[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        int type = (c.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                ? BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT : BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE;
        if (Build.VERSION.SDK_INT >= 33) {
            int r = gatt.writeCharacteristic(c, data, type);
            if (r != BluetoothStatusCodes.SUCCESS) opDone(false);
        } else {
            c.setWriteType(type);
            c.setValue(data);
            if (!gatt.writeCharacteristic(c)) opDone(false);
        }
    }

    // ---------- JS bridge ----------
    private class Bridge {
        @JavascriptInterface public boolean isNative() { return true; }
        @JavascriptInterface public void startScan() { ui.post(() -> withBle(MainActivity.this::doScan)); }
        @JavascriptInterface public void stopScan() { ui.post(MainActivity.this::stopScanInternal); }
        @JavascriptInterface public void connect(String addr) { ui.post(() -> withBle(() -> doConnect(addr))); }
        @JavascriptInterface public void disconnect() { ui.post(MainActivity.this::doDisconnect); }
        @JavascriptInterface public void subscribe(String id, String svc, String chr, boolean on) { enqueue(id, () -> doSubscribe(svc, chr, on)); }
        @JavascriptInterface public void write(String id, String svc, String chr, String hex) { enqueue(id, () -> doWrite(svc, chr, hex)); }
        @JavascriptInterface public void vibrate(int ms) {
            ui.post(() -> {
                try {
                    Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
                    if (v != null) v.vibrate(VibrationEffect.createOneShot(Math.max(1, ms), VibrationEffect.DEFAULT_AMPLITUDE));
                } catch (Exception ignored) { }
            });
        }
        @JavascriptInterface public void copyText(String text) {
            ui.post(() -> {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("cube", text));
                } catch (Exception ignored) { }
            });
        }
        @JavascriptInterface public void keepAwake(boolean on) {
            ui.post(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }
    }
}
