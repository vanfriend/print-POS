package com.printshop.pos;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.os.Build;
import android.util.Base64;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.io.OutputStream;
import java.util.UUID;

@CapacitorPlugin(
  name = "BtPrinter",
  permissions = { @Permission(alias = "bt", strings = { Manifest.permission.BLUETOOTH_CONNECT }) }
)
public class BtPrinter extends Plugin {
  private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

  private boolean needPerm() {
    return Build.VERSION.SDK_INT >= 31 && getPermissionState("bt") != PermissionState.GRANTED;
  }

  @PluginMethod
  public void list(PluginCall call) {
    if (needPerm()) { requestPermissionForAlias("bt", call, "permDone"); return; }
    doList(call);
  }

  @PluginMethod
  public void print(PluginCall call) {
    if (needPerm()) { requestPermissionForAlias("bt", call, "permDone"); return; }
    doPrint(call);
  }

  @PluginMethod
  public void perm(PluginCall call) {
    if (needPerm()) { requestPermissionForAlias("bt", call, "permDone"); return; }
    JSObject r = new JSObject();
    r.put("granted", true);
    call.resolve(r);
  }

  @PluginMethod
  public void openSettings(PluginCall call) {
    Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getContext().getPackageName(), null));
    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    getContext().startActivity(i);
    call.resolve();
  }

  @PermissionCallback
  private void permDone(PluginCall call) {
    boolean ok = getPermissionState("bt") == PermissionState.GRANTED;
    String m = call.getMethodName();
    if ("perm".equals(m)) { JSObject r = new JSObject(); r.put("granted", ok); call.resolve(r); return; }
    if (!ok) { call.reject("Bluetooth permission denied. Open settings and allow Nearby devices."); return; }
    if ("list".equals(m)) doList(call); else doPrint(call);
  }

  private void doList(PluginCall call) {
    try {
      BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
      if (a == null || !a.isEnabled()) { call.reject("Turn Bluetooth on first"); return; }
      JSArray arr = new JSArray();
      for (BluetoothDevice d : a.getBondedDevices()) {
        JSObject o = new JSObject();
        o.put("name", d.getName() == null ? d.getAddress() : d.getName());
        o.put("address", d.getAddress());
        arr.put(o);
      }
      JSObject r = new JSObject();
      r.put("devices", arr);
      call.resolve(r);
    } catch (Exception e) {
      call.reject(String.valueOf(e.getMessage()));
    }
  }

  private void doPrint(PluginCall call) {
    final String addr = call.getString("address");
    final String data = call.getString("data");
    if (addr == null || data == null) { call.reject("Missing data"); return; }
    new Thread(() -> {
      BluetoothSocket s = null;
      try {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        s = a.getRemoteDevice(addr).createRfcommSocketToServiceRecord(SPP);
        s.connect();
        byte[] b = Base64.decode(data, Base64.DEFAULT);
        OutputStream o = s.getOutputStream();
        for (int i = 0; i < b.length; i += 512) {
          o.write(b, i, Math.min(512, b.length - i));
          o.flush();
          Thread.sleep(40);
        }
        Thread.sleep(1200);
        call.resolve();
      } catch (Exception e) {
        call.reject((e instanceof SecurityException ? "Bluetooth permission denied. " : "Could not reach the printer. ") + e.getMessage());
      } finally {
        try { if (s != null) s.close(); } catch (Exception ignore) {}
      }
    }).start();
  }
}
