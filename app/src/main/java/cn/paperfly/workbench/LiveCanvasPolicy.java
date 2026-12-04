package cn.paperfly.workbench;

/** Compatibility policies for app canvases on workbench displays. */
final class LiveCanvasPolicy {
    private LiveCanvasPolicy() {}

    static boolean stableCanvasAllowed(String manufacturer,int sdk) {
        return stableCanvasAllowed(manufacturer,null,sdk);
    }
    static boolean stableCanvasAllowed(String manufacturer,String device,int sdk) {
        return stableCanvasAllowed(manufacturer,device,sdk,null);
    }
    static boolean stableCanvasAllowed(String manufacturer,String device,int sdk,String packageName) {
        if(sdk<31)return false;
        if("lenovo".equalsIgnoreCase(manufacturer)&&"TB710FU".equalsIgnoreCase(device)&&sdk==35)return false;
        // On the Y900, apps can inherit the square buffer's smallest width instead of the pane's.
        if("lenovo".equalsIgnoreCase(manufacturer)&&"TB711FU".equalsIgnoreCase(device)&&sdk==37)return false;
        if("honor".equalsIgnoreCase(manufacturer)&&sdk==37)return false;
        if("xiaomi".equalsIgnoreCase(manufacturer)
                &&("violin".equalsIgnoreCase(device)||"dali".equalsIgnoreCase(device))
                &&sdk==37)return false;
        // On this ZUXOS build the ordinary Bilibili player positions chapters using
        // the display geometry. Keep that geometry equal to its rendered canvas.
        return !lenovoY700Gen4OnApi36(manufacturer,device,sdk)||!"tv.danmaku.bili".equals(packageName);
    }
    static boolean lenovoY700Gen4OnApi36(String manufacturer,String device,int sdk) {
        return sdk==36&&"lenovo".equalsIgnoreCase(manufacturer)&&"TB322FC".equalsIgnoreCase(device);
    }

    static boolean ignoreActivitySizeRestrictions(String manufacturer, String device, int sdk, String packageName) {
        if (sdk < 36) return false;
        if ("tv.danmaku.bilibilihd".equals(packageName) || "tv.danmaku.bili".equals(packageName)) return true;

        // These apps fill the physical landscape display on the 7S Pro, but letterbox on its virtual displays.
        return sdk == 37 && "xiaomi".equalsIgnoreCase(manufacturer) && "violin".equalsIgnoreCase(device)
                && ("com.quark.browser".equals(packageName) || "com.tencent.qqmusic".equals(packageName));
    }
}
