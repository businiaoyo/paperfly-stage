package cn.paperfly.workbench;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Non-modal tray popover for Bluetooth and keyboard/mouse devices.
 *
 * Like the snap surfaces, it never dims the desktop: only the panel consumes
 * input and a tap anywhere outside dismisses it immediately.
 */
final class DesktopTrayPopover extends FrameLayout {
    interface Actions {
        /** Null when this host has no Bluetooth power capability; the row is never rendered. */
        Runnable toggleBluetooth();
        void onOpenBluetoothSettings();
        void onRequestPermission();
    }

    private final Actions actions;
    private final Map<String, TextView> batteryViews = new HashMap<>();
    private boolean showing;

    DesktopTrayPopover(Context context, Actions actions) {
        super(context);
        this.actions = actions;
        setClickable(true);
        setFocusable(false);
        setBackgroundColor(0);
        setVisibility(View.GONE);
        setTranslationZ(WorkbenchUi.dp(context, 60));
    }

    void show(DesktopTrayMenu.Kind kind, DesktopTrayDevices.Snapshot snapshot,
              int anchorLeft, int anchorTop, int sceneW, int sceneH) {
        Context c = getContext();
        int width = Math.min(WorkbenchUi.dp(c, 276), Math.max(WorkbenchUi.dp(c, 180), sceneW - WorkbenchUi.dp(c, 24)));
        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(WorkbenchUi.menuPanel(c, 20));
        panel.setPadding(WorkbenchUi.dp(c, 4), WorkbenchUi.dp(c, 4),
                WorkbenchUi.dp(c, 4), WorkbenchUi.dp(c, 4));

        WorkbenchIcon.Kind glyph = DesktopTaskbar.iconForTray(
                DesktopDeviceInventory.trayIcon(snapshot.enabled, snapshot.devices));
        String title = DesktopTaskbar.labelForTray(
                DesktopDeviceInventory.trayIcon(snapshot.enabled, snapshot.devices));
        String status = !snapshot.supported ? "不可用"
                : snapshot.permissionMissing ? "待授权"
                : snapshot.enabled ? "已开启" : "已关闭";
        panel.addView(WorkbenchUi.row(c, glyph, title, status, false, false));

        if (snapshot.permissionMissing) {
            panel.addView(actionRow(c, "授予蓝牙设备权限", "允许读取已配对设备名称与电量",
                    actions::onRequestPermission));
        } else if (!snapshot.supported) {
            panel.addView(actionRow(c, "设备不支持蓝牙", "请检查系统蓝牙设置", null));
        } else {
            Runnable toggle = actions.toggleBluetooth();
            if (toggle != null) {
                panel.addView(actionRow(c, snapshot.enabled ? "关闭蓝牙" : "开启蓝牙",
                        "切换本机蓝牙开关", toggle));
            }
            List<DesktopDeviceInventory.Device> shown = DesktopDeviceInventory.sort(snapshot.devices);
            if (shown.isEmpty()) {
                panel.addView(actionRow(c, "暂无设备", "未发现已配对的键盘、鼠标、手写笔或蓝牙设备", null));
            } else {
                int maxRows = 8;
                for (int i = 0; i < Math.min(shown.size(), maxRows); i++) {
                    DesktopDeviceInventory.Device device = shown.get(i);
                    String detail = device.kind + (device.connected ? " · 已连接" : " · 未连接");
                    String pill = DesktopDeviceInventory.batteryLabel(device.battery);
                    panel.addView(deviceRow(c, device.address, device.name, detail, pill));
                }
                if (shown.size() > maxRows) {
                    panel.addView(actionRow(c, "还有 " + (shown.size() - maxRows) + " 个设备",
                            "在系统蓝牙设置中查看全部", actions::onOpenBluetoothSettings));
                }
            }
            panel.addView(actionRow(c, "打开系统蓝牙设置", "管理配对、连接与设备详情",
                    actions::onOpenBluetoothSettings));
        }

        panel.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(sceneH, MeasureSpec.AT_MOST));
        int h = panel.getMeasuredHeight();
        int x = Math.min(anchorLeft, Math.max(WorkbenchUi.dp(c, 8), sceneW - width - WorkbenchUi.dp(c, 8)));
        int y = anchorTop - h - WorkbenchUi.dp(c, 8);
        if (y < WorkbenchUi.dp(c, 8)) y = Math.min(sceneH - h - WorkbenchUi.dp(c, 8), anchorTop + WorkbenchUi.dp(c, 36));
        y = Math.max(WorkbenchUi.dp(c, 8), y);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(width, h);
        lp.leftMargin = x;
        lp.topMargin = y;
        batteryViews.clear();
        removeAllViews();
        addView(panel, lp);
        showing = true;
        setVisibility(View.VISIBLE);
        bringToFront();
    }

    private LinearLayout actionRow(Context c, String title, String detail, Runnable click) {
        LinearLayout row = WorkbenchUi.row(c, null, title, detail, click != null, false);
        if (click != null) row.setOnClickListener(v -> { dismiss(); click.run(); });
        return row;
    }

    private LinearLayout deviceRow(Context c, String address, String name, String detail, String battery) {
        LinearLayout row = WorkbenchUi.row(c, null, name, detail, false, false);
        TextView pill = WorkbenchUi.text(c, battery, 11,
                battery.endsWith("%") ? WorkbenchUi.SUCCESS : WorkbenchUi.MUTED);
        if (address != null && !address.isEmpty()) batteryViews.put(address, pill);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(WorkbenchUi.dp(c, 8), WorkbenchUi.dp(c, 3),
                WorkbenchUi.dp(c, 8), WorkbenchUi.dp(c, 3));
        pill.setBackground(WorkbenchUi.shape(c, 0x22ffffff, 99));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = WorkbenchUi.dp(c, 12);
        row.addView(pill, lp);
        return row;
    }

    /** Update an in-flight GATT battery pill without rebuilding the popover. */
    void updateBattery(String address, int battery) {
        TextView pill = batteryViews.get(address);
        if (pill == null) return;
        String label = DesktopDeviceInventory.batteryLabel(battery);
        pill.setText(label);
        pill.setTextColor(label.endsWith("%") ? WorkbenchUi.SUCCESS : WorkbenchUi.MUTED);
    }

    boolean isShowing() { return showing; }

    void dismiss() {
        if (!showing) return;
        showing = false;
        setVisibility(View.GONE);
        batteryViews.clear();
        removeAllViews();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!showing) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            dismiss();
            return false;
        }
        return true;
    }
}
